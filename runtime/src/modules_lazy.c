/*
 * modules_lazy.c - Clean-room module layout table for The Killing Antidote (Win64 UE DX11).
 * Loads TheKillingAntidote-Win64-Shipping.exe and any present companion x86-64 DLLs
 * (PhysX, APEX, NvCloth, Oodle) from the user's PC copy at runtime.
 * Entries after index 0 are optional and silently skipped if statically linked or absent.
 */
#ifdef W64_LAZY_JIT
#include "w64_gen.h"

static const uint32_t k_zero_disp = 0;

const w64_modspec_t w64_modspecs[] = {
    { "TheKillingAntidote", "TheKillingAntidote/Binaries/Win64/TheKillingAntidote-Win64-Shipping.exe", 0x140000000ull, NULL, &k_zero_disp, NULL, 0 },
    /* Optional UE4 Win64 PhysX / APEX / NvCloth / Oodle DLLs (skipped if absent or statically linked) */
    { "PxFoundation_x64",   "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/PxFoundation_x64.dll",     0x180000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PxPvdSDK_x64",       "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/PxPvdSDK_x64.dll",         0x181000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PhysX3Common_x64",   "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/PhysX3Common_x64.dll",     0x182000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PhysX3_x64",         "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/PhysX3_x64.dll",           0x184000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PhysX3Cooking_x64",  "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/PhysX3Cooking_x64.dll",    0x186000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "ApexFramework_x64",  "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/ApexFramework_x64.dll",    0x188000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "APEX_Clothing_x64",  "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/APEX_Clothing_x64.dll",    0x18A000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "APEX_Legacy_x64",    "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/APEX_Legacy_x64.dll",      0x18C000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "NvCloth_x64",        "Engine/Binaries/ThirdParty/PhysX3/Win64/VS2015/NvCloth_x64.dll",          0x18E000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "oo2core_9_win64",    "TheKillingAntidote/Binaries/Win64/oo2core_9_win64.dll",                   0x190000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "oo2core_8_win64",    "TheKillingAntidote/Binaries/Win64/oo2core_8_win64.dll",                   0x191000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "tbb",                "Engine/Binaries/ThirdParty/Intel/TBB/IntelTBB-4.0/lib/Win64/vc14/tbb.dll",0x192000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "tbb12",              "TheKillingAntidote/Binaries/Win64/tbb12.dll",                             0x193000000ull, NULL, &k_zero_disp, NULL, 0 },
};

const int w64_nmodspecs = (int)(sizeof(w64_modspecs) / sizeof(w64_modspecs[0]));
#endif /* W64_LAZY_JIT */
