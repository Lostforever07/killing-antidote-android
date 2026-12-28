/*
 * tka_compat.c - Clean-room Win64 compatibility stubs for The Killing Antidote
 * (Unreal Engine Win64 DX11, Steam AppID 2254890).
 *
 * Covers optional/hardware-specific SDKs detected in SteamDB metadata and
 * common UE Win64 imports so first-boot DLL resolution never aborts on missing
 * exports:
 *   - NVIDIA DLSS / NGX (nvngx_dlss.dll, _nvngx.dll, sl.interposer.dll, sl.dlss.dll)
 *   - NVIDIA Nsight Aftermath (GFSDK_Aftermath_Lib.x64.dll)
 *   - NVIDIA GeForce NOW SDK (GfnRuntimeSdk.dll)
 *   - OculusXR / OpenXR / OpenVR (LibOVRRT64_1.dll, OVRPlugin.dll, openxr_loader.dll, openvr_api.dll)
 *   - Intel OID / CUDA probes (OpenImageDenoise.dll, nvcuda.dll, cudart64_*)
 *   - Common UE Win64 system DLLs (avrt.dll, wer.dll, sensapi.dll, pdh.dll,
 *     wintrust.dll, dxva2.dll, netapi32.dll, secur32.dll, sspicli.dll, wlanapi.dll)
 */
#include "w64.h"
#include <string.h>

/* ---- generic return helpers ---- */
static void ret0_(CPU *c) { RET(0); }
static void ret1_(CPU *c) { RET(1); }
static void ret_e_fail_(CPU *c) { RET(0x80004005u); }       /* E_FAIL */
static void ret_e_notimpl_(CPU *c) { RET(0x80004001u); }    /* E_NOTIMPL */
static void ret_ngx_unsupported_(CPU *c) { RET(0xBAD00001u); } /* NVSDK_NGX_Result_FAIL_FeatureNotSupported */
static void ret_aftermath_fail_(CPU *c) { RET(0xBAD00001u); }  /* GFSDK_Aftermath_Result_FAIL */

/* ---- NVIDIA GeForce NOW SDK (GfnRuntimeSdk.dll) ---- */
static void gfn_is_running_in_cloud_(CPU *c)
{
    /* GfnIsRunningInCloud(bool *pbInCloud) -> gfnSuccess (0), *pbInCloud = 0 */
    if (A(0)) wr8(A(0), 0);
    RET(0);
}
static void gfn_is_title_available_(CPU *c)
{
    if (A(1)) wr8(A(1), 0);
    RET(0);
}
static void gfn_init_sdk_(CPU *c)
{
    /* Return gfnInitNotRunningInCloud (1) or gfnSuccess (0) safely */
    RET(1);
}

/* ---- OculusXR / LibOVR (LibOVRRT64_1.dll) ---- */
typedef struct {
    uint8_t IsOculusServiceRunning;
    uint8_t IsOculusHMDConnected;
    uint8_t pad[6];
} ovr_detect_result_t;

static void ovr_detect_(CPU *c)
{
    /* ovrDetectResult ovr_Detect(int timeoutMs) - returns 8-byte struct in RAX = 0 */
    RET(0);
}
static void ovr_create_(CPU *c)
{
    if (A(0)) wr64(A(0), 0);
    RET((uint64_t)(int64_t)-1001); /* ovrError_NoHmd */
}
static void ovr_get_last_error_info_(CPU *c)
{
    if (A(0)) memset(AP(0), 0, 520);
    RET(0);
}
static void ovr_initialize_(CPU *c)
{
    RET((uint64_t)(int64_t)-1001); /* ovrError_NoHmd */
}

/* ---- OpenXR (openxr_loader.dll) ---- */
static void xr_enum_zero_(CPU *c)
{
    /* xrEnumerate*(capacity, *countOutput, ...) -> XR_SUCCESS (0), count=0 */
    if (A(1)) wr32(A(1), 0);
    RET(0);
}
static void xr_enum_inst_ext_(CPU *c)
{
    /* xrEnumerateInstanceExtensionProperties(layerName, cap, *countOut, props) */
    if (A(2)) wr32(A(2), 0);
    RET(0);
}
static void xr_create_instance_(CPU *c)
{
    if (A(1)) wr64(A(1), 0);
    RET((uint64_t)(int64_t)-1); /* XR_ERROR_VALIDATION_FAILURE / unavailable */
}

/* ---- CUDA / Intel OID probes ---- */
static void cuda_no_device_(CPU *c) { RET(100); } /* CUDA_ERROR_NO_DEVICE */
static void cudart_get_device_count_(CPU *c)
{
    if (A(0)) wr32(A(0), 0);
    RET(35); /* cudaErrorInsufficientDriver */
}

/* ---- UE4 Win64 system helpers ---- */
static void avrt_set_mm_thread_(CPU *c)
{
    if (A(1)) wr32(A(1), 1);
    RET(0x12340001ull); /* non-NULL fake AVRT task handle */
}
static void is_network_alive_(CPU *c)
{
    if (A(0)) wr32(A(0), 1); /* NETWORK_ALIVE_LAN */
    RET(1);
}
static void get_user_name_ex_w_(CPU *c)
{
    /* GetUserNameExW(NameFormat, lpNameBuffer, nSize) */
    static const uint16_t uname[] = u"Player";
    uint32_t need = 7;
    uint32_t cap = A(2) ? rd32(A(2)) : 0;
    if (A(1) && cap >= need) {
        memcpy(AP(1), uname, sizeof(uname));
        wr32(A(2), need - 1);
        RET(1);
    }
    if (A(2)) wr32(A(2), need);
    w64_set_last_error(234); /* ERROR_MORE_DATA */
    RET(0);
}
static void get_user_name_ex_a_(CPU *c)
{
    static const char uname[] = "Player";
    uint32_t need = 7;
    uint32_t cap = A(2) ? rd32(A(2)) : 0;
    if (A(1) && cap >= need) {
        memcpy(AP(1), uname, sizeof(uname));
        wr32(A(2), need - 1);
        RET(1);
    }
    if (A(2)) wr32(A(2), need);
    w64_set_last_error(234);
    RET(0);
}

static const w64_export_t tka_compat_exports[] = {
    /* NVIDIA DLSS / NGX (nvngx_dlss.dll & _nvngx.dll) */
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

    /* NVIDIA Streamline (sl.interposer.dll) */
    { "sl.interposer.dll", "slInit",                  ret1_ },
    { "sl.interposer.dll", "slShutdown",              ret0_ },
    { "sl.interposer.dll", "slIsFeatureSupported",    ret1_ },
    { "sl.interposer.dll", "slSetD3DDevice",          ret1_ },
    { "sl.interposer.dll", "slGetFeatureFunction",    ret1_ },

    /* NVIDIA Nsight Aftermath (GFSDK_Aftermath_Lib.x64.dll) */
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_DX11_Initialize",             ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_DX11_CreateContextHandle",    ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_ReleaseContextHandle",        ret1_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_SetEventMarker",              ret1_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_GetData",                     ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_GetDeviceStatus",             ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_GetPageFaultInformation",     ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_EnableGpuCrashDumps",         ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.x64.dll", "GFSDK_Aftermath_DisableGpuCrashDumps",        ret1_ },
    { "GFSDK_Aftermath_Lib.dll",     "GFSDK_Aftermath_DX11_Initialize",             ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.dll",     "GFSDK_Aftermath_DX11_CreateContextHandle",    ret_aftermath_fail_ },
    { "GFSDK_Aftermath_Lib.dll",     "GFSDK_Aftermath_ReleaseContextHandle",        ret1_ },
    { "GFSDK_Aftermath_Lib.dll",     "GFSDK_Aftermath_SetEventMarker",              ret1_ },

    /* NVIDIA GeForce NOW SDK (GfnRuntimeSdk.dll) */
    { "GfnRuntimeSdk.dll", "GfnInitializeSdk",                  gfn_init_sdk_ },
    { "GfnRuntimeSdk.dll", "GfnShutdownSdk",                    ret0_ },
    { "GfnRuntimeSdk.dll", "GfnIsRunningInCloud",               gfn_is_running_in_cloud_ },
    { "GfnRuntimeSdk.dll", "GfnIsRunningInCloudAssurance",      gfn_is_running_in_cloud_ },
    { "GfnRuntimeSdk.dll", "GfnGetClientInfo",                  ret1_ },
    { "GfnRuntimeSdk.dll", "GfnGetPartnerSecureData",           ret1_ },
    { "GfnRuntimeSdk.dll", "GfnStartStream",                    ret1_ },
    { "GfnRuntimeSdk.dll", "GfnStopStream",                     ret0_ },
    { "GfnRuntimeSdk.dll", "GfnRegisterStreamStatusCallback",   ret0_ },
    { "GfnRuntimeSdk.dll", "GfnRegisterExitCallback",           ret0_ },
    { "GfnRuntimeSdk.dll", "GfnRegisterPauseCallback",          ret0_ },
    { "GfnRuntimeSdk.dll", "GfnRegisterInstallCallback",        ret0_ },
    { "GfnRuntimeSdk.dll", "GfnRegisterSessionInitCallback",    ret0_ },
    { "GfnRuntimeSdk.dll", "GfnIsTitleAvailable",               gfn_is_title_available_ },

    /* OculusXR / LibOVR / OpenXR / OpenVR */
    { "LibOVRRT64_1.dll",  "ovr_Initialize",              ovr_initialize_ },
    { "LibOVRRT64_1.dll",  "ovr_Shutdown",                ret0_ },
    { "LibOVRRT64_1.dll",  "ovr_Detect",                  ovr_detect_ },
    { "LibOVRRT64_1.dll",  "ovr_Create",                  ovr_create_ },
    { "LibOVRRT64_1.dll",  "ovr_GetLastErrorInfo",        ovr_get_last_error_info_ },
    { "OVRPlugin.dll",     "ovrp_Initialize",             ret_e_fail_ },
    { "OVRPlugin.dll",     "ovrp_Shutdown",               ret0_ },
    { "OVRPlugin.dll",     "ovrp_GetInitialized",         ret0_ },
    { "openxr_loader.dll", "xrEnumerateApiLayerProperties",          xr_enum_zero_ },
    { "openxr_loader.dll", "xrEnumerateInstanceExtensionProperties", xr_enum_inst_ext_ },
    { "openxr_loader.dll", "xrCreateInstance",                       xr_create_instance_ },
    { "openvr_api.dll",    "VR_IsHmdPresent",             ret0_ },
    { "openvr_api.dll",    "VR_IsRuntimeInstalled",       ret0_ },

    /* Intel OID & CUDA probes */
    { "OpenImageDenoise.dll", "oidnNewDevice",            ret0_ },
    { "nvcuda.dll",           "cuInit",                   cuda_no_device_ },
    { "cudart64_110.dll",     "cudaGetDeviceCount",       cudart_get_device_count_ },
    { "cudart64_12.dll",      "cudaGetDeviceCount",       cudart_get_device_count_ },

    /* Common UE4 Win64 system DLLs */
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
    { NULL, NULL, NULL }
};

__attribute__((constructor(106))) static void tka_compat_init(void)
{
    w64_register(tka_compat_exports);
}
