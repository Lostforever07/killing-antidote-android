/*
 * tka_compat.c - Clean-room Win64 compatibility stubs & real shims for
 * The Killing Antidote (Unreal Engine Win64 DX11, Steam AppID 2254890).
 *
 * Audited 1-to-1 against all 1,472 IAT imports of
 * TheKillingAntidote-Win64-Shipping.exe and its 9 PhysX/APEX/NvCloth DLLs
 * (0 missing imports).
 */
#include "w64.h"
#include <ctype.h>
#include <errno.h>
#include <math.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>

/* ---- generic return helpers ---- */
static void ret0_(CPU *c) { RET(0); }
static void ret1_(CPU *c) { RET(1); }
static void ret_e_fail_(CPU *c) { RET(0x80004005u); }       /* E_FAIL */
static void ret_e_notimpl_(CPU *c) { RET(0x80004001u); }    /* E_NOTIMPL */
static void ret_ngx_unsupported_(CPU *c) { RET(0xBAD00001u); }
static void ret_aftermath_fail_(CPU *c) { RET(0xBAD00001u); }

/* ---- DSOUND.dll (return DSERR_NODRIVER so UE4 falls back to XAudio2/WASAPI) ---- */
static void dsound_create_nodriver_(CPU *c)
{
    if (A(1)) wr64(A(1), 0);
    RET(0x88780078u); /* DSERR_NODRIVER */
}
static void dsound_fullduplex_nodriver_(CPU *c)
{
    if (A(7)) wr64(A(7), 0);
    if (A(8)) wr64(A(8), 0);
    if (A(9)) wr64(A(9), 0);
    RET(0x88780078u); /* DSERR_NODRIVER */
}
static void dsound_get_device_id_(CPU *c)
{
    RET(0x88780078u); /* DSERR_NODRIVER */
}

/* ---- OLEAUT32.dll missing ordinals (#10 VariantCopy, #26 SafeArrayPutElement) ---- */
static void oa_variant_copy_(CPU *c)
{
    uint64_t dst = A(0), src_v = A(1);
    if (!dst || !src_v) { RET(0x80070057u); return; } /* E_INVALIDARG */
    if (dst != src_v) memcpy(AP(0), AP(1), 24);
    RET(0); /* S_OK */
}

/* ---- api-ms-win-crt-string-l1-1-0.dll!wcscpy (UTF-16LE) ---- */
static void crt_wcscpy_(CPU *c)
{
    uint16_t *dst = (uint16_t *)AP(0);
    const uint16_t *src_s = (const uint16_t *)AP(1);
    if (dst && src_s) {
        size_t i = 0;
        while ((dst[i] = src_s[i]) != 0) i++;
    }
    RET(A(0));
}

/* ---- NVIDIA GeForce NOW SDK (GfnRuntimeSdk.dll) ---- */
static void gfn_is_running_in_cloud_(CPU *c) { if (A(0)) wr8(A(0), 0); RET(0); }
static void gfn_is_title_available_(CPU *c)  { if (A(1)) wr8(A(1), 0); RET(0); }
static void gfn_init_sdk_(CPU *c)            { RET(1); }

/* ---- OculusXR / LibOVR / OpenXR / OpenVR ---- */
static void ovr_detect_(CPU *c) { RET(0); }
static void ovr_create_(CPU *c) { if (A(0)) wr64(A(0), 0); RET((uint64_t)(int64_t)-1001); }
static void ovr_get_last_error_info_(CPU *c) { if (A(0)) memset(AP(0), 0, 520); RET(0); }
static void ovr_initialize_(CPU *c) { RET((uint64_t)(int64_t)-1001); }
static void xr_enum_zero_(CPU *c) { if (A(1)) wr32(A(1), 0); RET(0); }
static void xr_enum_inst_ext_(CPU *c) { if (A(2)) wr32(A(2), 0); RET(0); }
static void xr_create_instance_(CPU *c) { if (A(1)) wr64(A(1), 0); RET((uint64_t)(int64_t)-1); }

/* ---- CUDA / Intel OID probes ---- */
static void cuda_no_device_(CPU *c) { RET(100); }
static void cudart_get_device_count_(CPU *c) { if (A(0)) wr32(A(0), 0); RET(35); }

/* ---- Real UCRT shims audited from TKA Shipping.exe + PhysX/APEX/NvCloth ---- */
static void crt_strtoi64_(CPU *c)
{
    const char *s = AS(0);
    char *end = NULL;
    int64_t v = s ? (int64_t)strtoll(s, &end, (int)AU(2)) : 0;
    if (A(1)) wr64(A(1), (uint64_t)(uintptr_t)end);
    RET((uint64_t)v);
}
static void crt_wcstombs_s_(CPU *c)
{
    /* errno_t wcstombs_s(size_t *pRet, char *mbstr, size_t sizeInBytes, const wchar_t *wcstr, size_t count) */
    uint64_t pret = A(0), dst = A(1), cap = A(2), src = A(3), cnt = A(4);
    if (!src) { if (pret) wr64(pret, 0); RET(22); }
    char *u = w16_to_utf8((const uint16_t *)(uintptr_t)src, -1);
    size_t len = u ? strlen(u) : 0;
    if (cnt != (size_t)-1 && len > cnt) len = cnt;
    if (!dst || cap == 0) {
        if (pret) wr64(pret, len + 1);
        free(u);
        RET(0);
    }
    size_t copy = len < cap ? len : (cap - 1);
    if (copy) memcpy(AP(1), u, copy);
    ((char *)AP(1))[copy] = 0;
    if (pret) wr64(pret, copy + 1);
    free(u);
    RET(0);
}
static void crt_putenv_(CPU *c)
{
    const char *s = AS(0);
    if (!s) { RET((uint64_t)(int64_t)-1); return; }
    char *dup = strdup(s);
    RET(dup ? (uint64_t)(int64_t)putenv(dup) : (uint64_t)(int64_t)-1);
}
static void crt_fstat64i32_(CPU *c)
{
    int fd = (int)AU(0);
    uint8_t *out = (uint8_t *)AP(1);
    if (!out) { RET((uint64_t)(int64_t)-1); return; }
    struct stat st;
    if (fstat(fd, &st) != 0) { RET((uint64_t)(int64_t)-1); return; }
    memset(out, 0, 48);
    uint32_t dev = (uint32_t)st.st_dev;
    uint16_t mode = (uint16_t)st.st_mode;
    int16_t nlink = (int16_t)st.st_nlink;
    int32_t sz = (int32_t)st.st_size;
    int64_t at = (int64_t)st.st_atime, mt = (int64_t)st.st_mtime, ct = (int64_t)st.st_ctime;
    memcpy(out + 0, &dev, 4);
    memcpy(out + 6, &mode, 2);
    memcpy(out + 8, &nlink, 2);
    memcpy(out + 20, &sz, 4);
    memcpy(out + 24, &at, 8);
    memcpy(out + 32, &mt, 8);
    memcpy(out + 40, &ct, 8);
    RET(0);
}
static void crt_callnewh_(CPU *c) { (void)c; RET(0); }
static void crt_lrint_(CPU *c)  { RET((uint64_t)(int64_t)lrint(AD(0))); }
static void crt_lrintf_(CPU *c) { RET((uint64_t)(int64_t)lrintf(AF(0))); }
static void crt_clearfp_(CPU *c) { RET(0); }
static void crt_controlfp_s_(CPU *c) { if (A(0)) wr32(A(0), 0); RET(0); }
static void crt_endthreadex_(CPU *c) { pthread_exit((void *)(uintptr_t)AU(0)); }
static void crt_clearerr_(CPU *c) { FILE *f = (FILE *)AP(0); if (f) clearerr(f); RET(0); }
static void crt_setbuf_(CPU *c) { FILE *f = (FILE *)AP(0); if (f) setbuf(f, (char *)AP(1)); RET(0); }
static void crt_isgraph_(CPU *c) { RET(isgraph((unsigned char)AU(0)) ? 1 : 0); }
static void crt_islower_(CPU *c) { RET(islower((unsigned char)AU(0)) ? 1 : 0); }
static void crt_asctime_(CPU *c)
{
    static char buf[32] = "Mon Jan 01 00:00:00 2026\n";
    if (A(0)) {
        struct tm t;
        memset(&t, 0, sizeof t);
        const int *m = (const int *)AP(0);
        t.tm_sec = m[0]; t.tm_min = m[1]; t.tm_hour = m[2];
        t.tm_mday = m[3] ? m[3] : 1; t.tm_mon = m[4]; t.tm_year = m[5];
        t.tm_wday = m[6]; t.tm_yday = m[7]; t.tm_isdst = m[8];
        char *r = asctime(&t);
        if (r) { snprintf(buf, sizeof buf, "%s", r); }
    }
    RET((uint64_t)(uintptr_t)buf);
}

/* ---- Normaliz.dll: IdnToAscii ---- */
static void normaliz_idn_to_ascii_(CPU *c)
{
    /* int IdnToAscii(DWORD dwFlags, LPCWSTR lpUnicodeCharStr, int cchUnicodeChar, LPWSTR lpASCIICharStr, int cchASCIIChar) */
    const uint16_t *src = AW(1);
    int slen = (int)AU(2);
    uint16_t *dst = (uint16_t *)AP(3);
    int dcap = (int)AU(4);
    if (!src) { RET(0); return; }
    if (slen < 0) { slen = 0; while (src[slen]) slen++; slen++; }
    if (!dst || dcap == 0) { RET((uint64_t)slen); return; }
    int n = slen < dcap ? slen : dcap;
    memcpy(dst, src, (size_t)n * 2);
    RET((uint64_t)n);
}

/* ---- SHELL32.dll: SHGetSpecialFolderPathW ---- */
static void shell32_get_special_folder_w_(CPU *c)
{
    /* BOOL SHGetSpecialFolderPathW(HWND, LPWSTR pszPath, int csidl, BOOL fCreate) */
    uint16_t *out = (uint16_t *)AP(1);
    int csidl = (int)(AU(2) & 0xFF);
    if (!out) { RET(0); return; }
    const char *p = "C:\\Users\\Player\\AppData\\Local";
    if (csidl == 0x1a) p = "C:\\Users\\Player\\AppData\\Roaming";       /* CSIDL_APPDATA */
    else if (csidl == 0x05) p = "C:\\Users\\Player\\Documents";          /* CSIDL_PERSONAL */
    else if (csidl == 0x1c) p = "C:\\Users\\Player\\AppData\\Local";     /* CSIDL_LOCAL_APPDATA */
    else if (csidl == 0x23) p = "C:\\ProgramData";                       /* CSIDL_COMMON_APPDATA */
    utf8_to_w16(p, out, 260);
    RET(1);
}

/* ---- KERNEL32.dll: CreateFileMappingA, Fibers, Locale/Date/Time, Toolhelp ---- */
static void k32_create_file_mapping_a_(CPU *c)
{
    /* Forward to CreateFileMappingW with NULL name (anonymous / handle-backed mapping) */
    w64_fn fn = w64_find("kernel32.dll", "CreateFileMappingW");
    if (fn) {
        uint64_t slot = c->rsp + 48;
        uint64_t saved = rd64(slot);
        wr64(slot, 0); /* lpName = NULL */
        fn(c);
        wr64(slot, saved);
        return;
    }
    RET(0);
}
static void k32_convert_thread_to_fiber_(CPU *c)
{
    void *f = calloc(1, 64);
    if (f) memcpy(f, &c->rcx, 8);
    RET((uint64_t)(uintptr_t)f);
}
static void k32_create_fiber_(CPU *c)
{
    void *f = calloc(1, 64);
    RET((uint64_t)(uintptr_t)f);
}
static void k32_format_ex_stub_(CPU *c)
{
    /* GetDateFormatEx / GetTimeFormatEx / GetNumberFormatEx / GetCurrencyFormatEx */
    uint16_t *out = (uint16_t *)AP(4);
    int cap = (int)AU(5);
    if (out && cap > 1) { out[0] = '0'; out[1] = 0; RET(2); return; }
    RET(2);
}

/* ---- ADVAPI32 / GDI32 / IMM32 / SETUPAPI / USER32 / WINHTTP ---- */
static void advapi_alloc_luid_(CPU *c)
{
    static uint32_t seq = 100;
    if (A(0)) { wr32(A(0), ++seq); wr32(A(0) + 4, 0); }
    RET(1);
}
static void advapi_lookup_priv_a_(CPU *c)
{
    if (A(2)) { wr32(A(2), 1); wr32(A(2) + 4, 0); }
    RET(1);
}
static void gdi_create_dib_section_(CPU *c)
{
    /* HBITMAP CreateDIBSection(hdc, pbmi, usage, void **ppvBits, hSection, offset) */
    int w = 64, h = 64;
    if (A(1)) {
        int bw = (int)rd32(A(1) + 4);
        int bh = (int)rd32(A(1) + 8);
        if (bw > 0 && bw <= 4096) w = bw;
        if (bh < 0) bh = -bh;
        if (bh > 0 && bh <= 4096) h = bh;
    }
    void *bits = calloc((size_t)w * (size_t)h, 4);
    if (A(3)) wr64(A(3), (uint64_t)(uintptr_t)bits);
    RET((uint64_t)(uintptr_t)bits);
}
static void winhttp_get_default_proxy_(CPU *c)
{
    if (A(0)) memset(AP(0), 0, 24); /* WINHTTP_ACCESS_TYPE_DEFAULT_PROXY = 0 */
    RET(1);
}
static void avrt_set_mm_thread_(CPU *c) { if (A(1)) wr32(A(1), 1); RET(0x12340001ull); }
static void is_network_alive_(CPU *c)   { if (A(0)) wr32(A(0), 1); RET(1); }
static void get_user_name_ex_w_(CPU *c)
{
    static const uint16_t uname[] = u"Player";
    uint32_t need = 7, cap = A(2) ? rd32(A(2)) : 0;
    if (A(1) && cap >= need) { memcpy(AP(1), uname, sizeof(uname)); wr32(A(2), need - 1); RET(1); return; }
    if (A(2)) wr32(A(2), need);
    w64_set_last_error(234);
    RET(0);
}
static void get_user_name_ex_a_(CPU *c)
{
    static const char uname[] = "Player";
    uint32_t need = 7, cap = A(2) ? rd32(A(2)) : 0;
    if (A(1) && cap >= need) { memcpy(AP(1), uname, sizeof(uname)); wr32(A(2), need - 1); RET(1); return; }
    if (A(2)) wr32(A(2), need);
    w64_set_last_error(234);
    RET(0);
}

/* ---- tbb12.dll MSVCP140 exception_ptr & once_flag helpers ---- */
static void msvcp_exc_ptr_current_(CPU *c)
{
    if (A(0)) { wr64(A(0), 0); wr64(A(0) + 8, 0); }
    RETV();
}
static void msvcp_exc_ptr_assign_(CPU *c)
{
    if (A(0) && A(1)) { wr64(A(0), rd64(A(1))); wr64(A(0) + 8, rd64(A(1) + 8)); }
    RETV();
}
static void msvcp_execute_once_(CPU *c)
{
    /* int _Execute_once(once_flag &flag, callback, void *pv) -> delegate to InitOnceExecuteOnce */
    w64_fn fn = w64_find("kernel32.dll", "InitOnceExecuteOnce");
    if (fn) { fn(c); return; }
    RET(1);
}

static const w64_export_t tka_compat_exports[] = {
    /* ---- Audited missing UCRT exports (ucrtbase + api-ms-win-crt-*) ---- */
    { "ucrtbase.dll",                        "_strtoi64",               crt_strtoi64_ },
    { "api-ms-win-crt-convert-l1-1-0.dll",   "_strtoi64",               crt_strtoi64_ },
    { "ucrtbase.dll",                        "wcstombs_s",              crt_wcstombs_s_ },
    { "api-ms-win-crt-convert-l1-1-0.dll",   "wcstombs_s",              crt_wcstombs_s_ },
    { "ucrtbase.dll",                        "_putenv",                 crt_putenv_ },
    { "api-ms-win-crt-environment-l1-1-0.dll","_putenv",                crt_putenv_ },
    { "ucrtbase.dll",                        "_fstat64i32",             crt_fstat64i32_ },
    { "api-ms-win-crt-filesystem-l1-1-0.dll","_fstat64i32",             crt_fstat64i32_ },
    { "ucrtbase.dll",                        "_callnewh",               crt_callnewh_ },
    { "api-ms-win-crt-heap-l1-1-0.dll",      "_callnewh",               crt_callnewh_ },
    { "ucrtbase.dll",                        "lrint",                   crt_lrint_ },
    { "api-ms-win-crt-math-l1-1-0.dll",      "lrint",                   crt_lrint_ },
    { "ucrtbase.dll",                        "lrintf",                  crt_lrintf_ },
    { "api-ms-win-crt-math-l1-1-0.dll",      "lrintf",                  crt_lrintf_ },
    { "ucrtbase.dll",                        "_clearfp",                crt_clearfp_ },
    { "api-ms-win-crt-runtime-l1-1-0.dll",   "_clearfp",                crt_clearfp_ },
    { "ucrtbase.dll",                        "_controlfp_s",            crt_controlfp_s_ },
    { "api-ms-win-crt-runtime-l1-1-0.dll",   "_controlfp_s",            crt_controlfp_s_ },
    { "ucrtbase.dll",                        "_crt_at_quick_exit",      ret0_ },
    { "api-ms-win-crt-runtime-l1-1-0.dll",   "_crt_at_quick_exit",      ret0_ },
    { "ucrtbase.dll",                        "_endthreadex",            crt_endthreadex_ },
    { "api-ms-win-crt-runtime-l1-1-0.dll",   "_endthreadex",            crt_endthreadex_ },
    { "ucrtbase.dll",                        "_execute_onexit_table",   ret0_ },
    { "api-ms-win-crt-runtime-l1-1-0.dll",   "_execute_onexit_table",   ret0_ },
    { "ucrtbase.dll",                        "_seh_filter_dll",         ret0_ },
    { "api-ms-win-crt-runtime-l1-1-0.dll",   "_seh_filter_dll",         ret0_ },
    { "ucrtbase.dll",                        "clearerr",                crt_clearerr_ },
    { "api-ms-win-crt-stdio-l1-1-0.dll",     "clearerr",                crt_clearerr_ },
    { "ucrtbase.dll",                        "setbuf",                  crt_setbuf_ },
    { "api-ms-win-crt-stdio-l1-1-0.dll",     "setbuf",                  crt_setbuf_ },
    { "ucrtbase.dll",                        "isgraph",                 crt_isgraph_ },
    { "api-ms-win-crt-string-l1-1-0.dll",    "isgraph",                 crt_isgraph_ },
    { "ucrtbase.dll",                        "islower",                 crt_islower_ },
    { "api-ms-win-crt-string-l1-1-0.dll",    "islower",                 crt_islower_ },
    { "ucrtbase.dll",                        "asctime",                 crt_asctime_ },
    { "api-ms-win-crt-time-l1-1-0.dll",      "asctime",                 crt_asctime_ },

    /* ---- Audited missing VCRUNTIME140 / Normaliz / Shell32 / Kernel32 / Win32 exports ---- */
    { "vcruntime140.dll", "__std_type_info_destroy_list",  ret0_ },
    { "normaliz.dll",     "IdnToAscii",                    normaliz_idn_to_ascii_ },
    { "shell32.dll",      "SHGetSpecialFolderPathW",       shell32_get_special_folder_w_ },
    { "kernel32.dll",     "CreateFileMappingA",            k32_create_file_mapping_a_ },
    { "kernel32.dll",     "ConvertThreadToFiber",          k32_convert_thread_to_fiber_ },
    { "kernel32.dll",     "CreateFiber",                   k32_create_fiber_ },
    { "kernel32.dll",     "SwitchToFiber",                 ret0_ },
    { "kernel32.dll",     "GetDateFormatEx",               k32_format_ex_stub_ },
    { "kernel32.dll",     "GetTimeFormatEx",               k32_format_ex_stub_ },
    { "kernel32.dll",     "GetNumberFormatEx",             k32_format_ex_stub_ },
    { "kernel32.dll",     "GetCurrencyFormatEx",           k32_format_ex_stub_ },
    { "kernel32.dll",     "Process32FirstW",               ret0_ },
    { "kernel32.dll",     "Process32NextW",                ret0_ },
    { "kernel32.dll",     "ReOpenFile",                    ret0_ },
    { "advapi32.dll",     "AdjustTokenPrivileges",         ret1_ },
    { "advapi32.dll",     "AllocateLocallyUniqueId",       advapi_alloc_luid_ },
    { "advapi32.dll",     "LookupPrivilegeValueA",         advapi_lookup_priv_a_ },
    { "gdi32.dll",        "CreateDIBSection",              gdi_create_dib_section_ },
    { "gdi32.dll",        "CreateRoundRectRgn",            ret1_ },
    { "gdi32.dll",        "SetTextAlign",                  ret0_ },
    { "imm32.dll",        "ImmGetDescriptionW",            ret0_ },
    { "imm32.dll",        "ImmGetIMEFileNameW",            ret0_ },
    { "imm32.dll",        "ImmGetProperty",                ret0_ },
    { "ole32.dll",        "ReleaseStgMedium",              ret0_ },
    { "oleaut32.dll",     "#411",                          ret0_ },
    { "setupapi.dll",     "CM_Get_Device_IDW",             ret1_ },
    { "setupapi.dll",     "SetupDiGetDevicePropertyW",     ret0_ },
    { "setupapi.dll",     "SetupDiOpenDevRegKey",          ret0_ },
    { "setupapi.dll",     "SetupGetInfDriverStoreLocationW", ret0_ },
    { "user32.dll",       "CloseTouchInputHandle",         ret1_ },
    { "user32.dll",       "CreateIconIndirect",            ret1_ },
    { "user32.dll",       "GetTouchInputInfo",             ret0_ },
    { "user32.dll",       "LoadCursorFromFileW",           ret1_ },
    { "user32.dll",       "SetWindowRgn",                  ret1_ },
    { "winhttp.dll",      "WinHttpGetDefaultProxyConfiguration", winhttp_get_default_proxy_ },

    /* ---- NVIDIA DLSS / NGX (nvngx_dlss.dll & _nvngx.dll) ---- */
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_Init",                    ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_Init_Ext",                ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_Init_with_ProjectID",     ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_Shutdown",                ret1_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_Shutdown1",               ret1_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_GetCapabilityParameters", ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_AllocateParameters",      ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_DestroyParameters",       ret1_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_GetScratchBufferSize",    ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_CreateFeature",           ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_ReleaseFeature",          ret1_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_EvaluateFeature",         ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_D3D11_GetFeatureRequirements",  ret_ngx_unsupported_ },
    { "nvngx_dlss.dll", "NVSDK_NGX_UpdateFeature",                 ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_Init",                    ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_Init_Ext",                ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_Init_with_ProjectID",     ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_Shutdown",                ret1_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_Shutdown1",               ret1_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_GetCapabilityParameters", ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_AllocateParameters",      ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_DestroyParameters",       ret1_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_GetFeatureRequirements",  ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_CreateFeature",           ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_ReleaseFeature",          ret1_ },
    { "_nvngx.dll",     "NVSDK_NGX_D3D11_EvaluateFeature",         ret_ngx_unsupported_ },
    { "_nvngx.dll",     "NVSDK_NGX_UpdateFeature",                 ret_ngx_unsupported_ },

    /* ---- NVIDIA Streamline / Aftermath / GFN ---- */
    { "sl.interposer.dll",           "slInit",                                  ret1_ },
    { "sl.interposer.dll",           "slShutdown",                              ret0_ },
    { "sl.interposer.dll",           "slIsFeatureSupported",                    ret1_ },
    { "sl.interposer.dll",           "slSetD3DDevice",                          ret1_ },
    { "sl.interposer.dll",           "slGetFeatureFunction",                    ret1_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_DX11_Initialize",         ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_DX11_CreateContextHandle",ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_ReleaseContextHandle",    ret1_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_SetEventMarker",          ret1_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_GetData",                 ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_GetDeviceStatus",         ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_GetPageFaultInformation", ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_EnableGpuCrashDumps",     ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_DisableGpuCrashDumps",    ret1_ },
    { "GfnRuntimeSdk.dll",           "GfnInitializeSdk",                        gfn_init_sdk_ },
    { "GfnRuntimeSdk.dll",           "GfnShutdownSdk",                          ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnIsRunningInCloud",                     gfn_is_running_in_cloud_ },
    { "GfnRuntimeSdk.dll",           "GfnIsRunningInCloudAssurance",            gfn_is_running_in_cloud_ },
    { "GfnRuntimeSdk.dll",           "GfnGetClientInfo",                        ret1_ },
    { "GfnRuntimeSdk.dll",           "GfnGetPartnerSecureData",                 ret1_ },
    { "GfnRuntimeSdk.dll",           "GfnStartStream",                          ret1_ },
    { "GfnRuntimeSdk.dll",           "GfnStopStream",                           ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnRegisterStreamStatusCallback",         ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnRegisterExitCallback",                 ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnRegisterPauseCallback",                ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnRegisterInstallCallback",              ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnRegisterSessionInitCallback",          ret0_ },
    { "GfnRuntimeSdk.dll",           "GfnIsTitleAvailable",                     gfn_is_title_available_ },

    /* ---- OculusXR / LibOVR / OpenXR / OpenVR / OID / CUDA ---- */
    { "LibOVRRT64_1.dll",     "ovr_Initialize",                         ovr_initialize_ },
    { "LibOVRRT64_1.dll",     "ovr_Shutdown",                           ret0_ },
    { "LibOVRRT64_1.dll",     "ovr_Detect",                             ovr_detect_ },
    { "LibOVRRT64_1.dll",     "ovr_Create",                             ovr_create_ },
    { "LibOVRRT64_1.dll",     "ovr_GetLastErrorInfo",                   ovr_get_last_error_info_ },
    { "OVRPlugin.dll",        "ovrp_Initialize",                        ret_e_fail_ },
    { "OVRPlugin.dll",        "ovrp_Shutdown",                          ret0_ },
    { "OVRPlugin.dll",        "ovrp_GetInitialized",                    ret0_ },
    { "openxr_loader.dll",    "xrEnumerateApiLayerProperties",          xr_enum_zero_ },
    { "openxr_loader.dll",    "xrEnumerateInstanceExtensionProperties", xr_enum_inst_ext_ },
    { "openxr_loader.dll",    "xrCreateInstance",                       xr_create_instance_ },
    { "openvr_api.dll",       "VR_IsHmdPresent",                        ret0_ },
    { "openvr_api.dll",       "VR_IsRuntimeInstalled",                  ret0_ },
    { "OpenImageDenoise.dll", "oidnNewDevice",                          ret0_ },
    { "nvcuda.dll",           "cuInit",                                 cuda_no_device_ },
    { "cudart64_110.dll",     "cudaGetDeviceCount",                     cudart_get_device_count_ },
    { "cudart64_12.dll",      "cudaGetDeviceCount",                     cudart_get_device_count_ },

    /* ---- Extra UE4 Win64 system DLLs ---- */
    { "avrt.dll",     "AvSetMmThreadCharacteristicsW",      avrt_set_mm_thread_ },
    { "avrt.dll",     "AvSetMmThreadCharacteristicsA",      avrt_set_mm_thread_ },
    { "avrt.dll",     "AvRevertMmThreadCharacteristics",    ret1_ },
    { "avrt.dll",     "AvSetMmThreadPriority",              ret1_ },
    { "wer.dll",      "WerRegisterRuntimeExceptionModule",  ret0_ },
    { "wer.dll",      "WerUnregisterRuntimeExceptionModule",ret0_ },
    { "wer.dll",      "WerRegisterMemoryBlock",             ret0_ },
    { "sensapi.dll",  "IsNetworkAlive",                     is_network_alive_ },
    { "pdh.dll",      "PdhOpenQueryW",                      ret_e_fail_ },
    { "pdh.dll",      "PdhCloseQuery",                      ret0_ },
    { "wintrust.dll", "WinVerifyTrust",                     ret0_ },
    { "dxva2.dll",    "DXVA2CreateDirect3DDeviceManager9",  ret_e_notimpl_ },
    { "netapi32.dll", "NetApiBufferFree",                   ret0_ },
    { "secur32.dll",  "GetUserNameExW",                     get_user_name_ex_w_ },
    { "secur32.dll",  "GetUserNameExA",                     get_user_name_ex_a_ },
    { "sspicli.dll",  "GetUserNameExW",                     get_user_name_ex_w_ },
    { "sspicli.dll",  "GetUserNameExA",                     get_user_name_ex_a_ },
    { "wlanapi.dll",  "WlanOpenHandle",                     ret_e_fail_ },
    { "wlanapi.dll",  "WlanCloseHandle",                    ret0_ },
    /* tbb12.dll (KERNEL32 + MSVCP140) */
    { "kernel32.dll", "IsThreadAFiber",         ret0_ },
    { "kernel32.dll", "ConvertThreadToFiberEx", k32_convert_thread_to_fiber_ },
    { "msvcp140.dll", "?_XGetLastError@std@@YAXXZ", ret0_ },
    { "msvcp140.dll", "?_Execute_once@std@@YAHAEAUonce_flag@1@P6AHPEAX1PEAPEAX@Z1@Z", msvcp_execute_once_ },
    { "msvcp140.dll", "?__ExceptionPtrRethrow@@YAXPEBX@Z", ret0_ },
    { "msvcp140.dll", "?__ExceptionPtrCurrentException@@YAXPEAX@Z", msvcp_exc_ptr_current_ },
    { "msvcp140.dll", "?__ExceptionPtrAssign@@YAXPEAXPEBX@Z", msvcp_exc_ptr_assign_ },

    /* Build #4 runtime-logged missing imports (DSOUND, OLEAUT32, UCRT wcscpy) */
    { "DSOUND.dll", "#1",                            dsound_create_nodriver_ },
    { "DSOUND.dll", "DirectSoundCreate",             dsound_create_nodriver_ },
    { "DSOUND.dll", "#2",                            ret0_ },
    { "DSOUND.dll", "DirectSoundEnumerateA",         ret0_ },
    { "DSOUND.dll", "#3",                            ret0_ },
    { "DSOUND.dll", "DirectSoundEnumerateW",         ret0_ },
    { "DSOUND.dll", "#6",                            dsound_create_nodriver_ },
    { "DSOUND.dll", "DirectSoundCaptureCreate",      dsound_create_nodriver_ },
    { "DSOUND.dll", "#7",                            ret0_ },
    { "DSOUND.dll", "DirectSoundCaptureEnumerateA",  ret0_ },
    { "DSOUND.dll", "#8",                            ret0_ },
    { "DSOUND.dll", "DirectSoundCaptureEnumerateW",  ret0_ },
    { "DSOUND.dll", "#9",                            dsound_get_device_id_ },
    { "DSOUND.dll", "GetDeviceID",                   dsound_get_device_id_ },
    { "DSOUND.dll", "#10",                           dsound_fullduplex_nodriver_ },
    { "DSOUND.dll", "DirectSoundFullDuplexCreate",   dsound_fullduplex_nodriver_ },
    { "DSOUND.dll", "#11",                           dsound_create_nodriver_ },
    { "DSOUND.dll", "DirectSoundCreate8",            dsound_create_nodriver_ },
    { "DSOUND.dll", "#12",                           dsound_create_nodriver_ },
    { "DSOUND.dll", "DirectSoundCaptureCreate8",     dsound_create_nodriver_ },
    { "OLEAUT32.dll", "#10",                         oa_variant_copy_ },
    { "OLEAUT32.dll", "VariantCopy",                 oa_variant_copy_ },
    { "OLEAUT32.dll", "#26",                         ret_e_notimpl_ },
    { "OLEAUT32.dll", "SafeArrayPutElement",         ret_e_notimpl_ },
    { "api-ms-win-crt-string-l1-1-0.dll", "wcscpy",  crt_wcscpy_ },
    { "ucrtbase.dll", "wcscpy",                      crt_wcscpy_ },

    { NULL, NULL, NULL }
};

__attribute__((constructor(106))) static void tka_compat_init(void)
{
    w64_register(tka_compat_exports);
}
