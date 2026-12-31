package com.sottr.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Generates Unreal Engine Saved/Config/WindowsNoEditor/Engine.ini and
 * GameUserSettings.ini for The Killing Antidote from Launcher preferences.
 *
 * Replaces Sekiro's hardcoded RVA binary patches with native UE4 console
 * variables (cloth physics, draw distance, AO, volumetric fog, reflections,
 * shadows, resolution scale, FPS cap, and DLSS hard-off).
 */
final class UeEngineIniWriter {
    private static final String TAG = "TKAEgineIni";

    static void writeConfig(Context ctx, SharedPreferences prefs, File saveDir, int resW, int resH, int fpsCap) {
        if (saveDir == null) return;
        File cfgDir = new File(saveDir, "Config/WindowsNoEditor");
        if (!cfgDir.exists() && !cfgDir.mkdirs()) {
            Log.w(TAG, "Could not create config dir: " + cfgDir.getAbsolutePath());
            return;
        }

        String preset = prefs.getString(Launcher.PREF_PRESET, "low");
        if (preset == null) preset = "low";

        // Core toggles (supports both preset modes and 12 real UE4 Custom toggles)
        boolean clothOff = false; // TKA hair mesh requires p.ClothPhysics=1
        boolean isCustom = "custom".equals(preset);
        int[] cv = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        if (isCustom) {
            String rawCustom = prefs.getString(Launcher.PREF_CUSTOM_GFX, "");
            if (rawCustom != null && !rawCustom.isEmpty()) {
                String[] parts = rawCustom.split(",");
                for (int i = 0; i < Math.min(12, parts.length); i++) {
                    try { cv[i] = Integer.parseInt(parts[i].trim()) > 0 ? 1 : 0; } catch (Exception ignored) {}
                }
            }
        }
        // Custom indices: 0=AA, 1=AO, 2=HighShadows, 3=SSR, 4=VolFog, 5=Bloom,
        //                 6=MotionBlur, 7=DoF, 8=ViewDist, 9=Foliage, 10=PostProcess, 11=VFX
        boolean aoOff = isCustom ? (cv[1] == 0) : prefs.getBoolean(Launcher.PREF_GFX_AO_OFF, "low".equals(preset));
        boolean volOff = isCustom ? (cv[4] == 0) : prefs.getBoolean(Launcher.PREF_GFX_VOL_OFF, "low".equals(preset));
        boolean ssrOff = isCustom ? (cv[3] == 0) : prefs.getBoolean(Launcher.PREF_GFX_SSR_OFF, "low".equals(preset));
        boolean shadowLow = isCustom ? (cv[2] == 0) : prefs.getBoolean(Launcher.PREF_GFX_SHADOW_LOW, "low".equals(preset));
        boolean lodLow = isCustom ? (cv[8] == 0) : prefs.getBoolean(Launcher.PREF_GFX_LOD_LOW, "low".equals(preset));
        boolean motionBlur = isCustom ? (cv[6] != 0) : prefs.getBoolean(Launcher.PREF_MOTION_BLUR, false);
        boolean dof = isCustom ? (cv[7] != 0) : prefs.getBoolean(Launcher.PREF_DOF, false);
        boolean bloomHigh = isCustom ? (cv[5] != 0) : !"low".equals(preset);
        // AA is always controlled by the main Launcher Anti-aliasing row (Off / FXAA / TAA)
        String aa = Launcher.aaMode(prefs);
        String grassMode = isCustom ? (cv[9] != 0 ? "100" : "off") : prefs.getString(Launcher.PREF_GRASS_MODE, "off");
        int gfxScale = prefs.getInt(Launcher.PREF_GFX_SCALE, 100);
        if (gfxScale < 35) gfxScale = 35;
        if (gfxScale > 100) gfxScale = 100;

        // Draw distance & LOD derived from preset + LOD/Grass switches
        float viewDist;
        float foliageDist;
        float meshLodScale;
        if (lodLow) {
            viewDist = 0.45f;
            meshLodScale = 1.8f;
        } else if ("balanced".equals(preset)) {
            viewDist = 0.70f;
            meshLodScale = 1.25f;
        } else {
            viewDist = 1.0f;
            meshLodScale = 1.0f;
        }
        foliageDist = "off".equals(grassMode) ? 0.30f : ("50".equals(grassMode) ? 0.65f : 1.0f);

        // Shadow quality: Performance (Low) and Custom -> Shadows OFF disable dynamic shadows
        // completely (r.ShadowQuality=0, sg.ShadowQuality=0) for max RenderThread FPS;
        // Balanced keeps soft 1024px PCF shadows (2 cascades), High/Max use 2048px (3 cascades).
        boolean shadowOff = "low".equals(preset) || (isCustom && (cv[2] == 0));
        boolean highShadows = isCustom ? (cv[2] != 0) : ("high".equals(preset) || "max".equals(preset));
        int shadowRes = shadowOff ? 256 : (shadowLow ? 1024 : (highShadows ? 2048 : 1024));
        int shadowCascades = shadowOff ? 0 : ("low".equals(preset) ? 1 : (highShadows ? 3 : 2));
        int shadowQual = shadowOff ? 0 : (shadowLow ? 2 : (highShadows ? 3 : 2));

        // AA quality: sg.AntiAliasingQuality (0=Off, 1=FXAA/Medium, 2=Lightest TAA/High)
        // and r.PostProcessAAQuality (0=Off, 2=FXAA, 3=Lightest TAA)
        int aaQual = "off".equals(aa) ? 0 : ("smaa".equals(aa) ? 1 : 2);
        int ppAaQual = "off".equals(aa) ? 0 : ("smaa".equals(aa) ? 2 : 3);
        int aaMethod = "off".equals(aa) ? 0 : ("smaa".equals(aa) ? 1 : 2); // 0=None, 1=FXAA, 2=TAA

        // Texture pool + silent Mip LOD bias (safe for Android devices while avoiding OOM)
        String texQual = prefs.getString(Launcher.PREF_TEX_QUAL, "high");
        int poolMb = "potato".equals(texQual) ? 512
                : ("ultralow".equals(texQual) ? 768
                : ("low".equals(texQual) ? 1024
                : ("medium".equals(texQual) ? 1536 : 2048)));
        boolean nonAdreno = isNonAdrenoDevice();
        boolean lowRam8Gb = false;
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                if (mi.totalMem > 0L && mi.totalMem <= (9L << 30)) {
                    lowRam8Gb = true;
                    int ramPoolCap = nonAdreno ? 512 : 1024;
                    if (poolMb > ramPoolCap) {
                        poolMb = ramPoolCap;
                    }
                }
            }
        } catch (Throwable ignored) {}
        float mipBias = 0.0f;
        try {
            String rawBias = prefs.getString(Launcher.PREF_MIP_LOD_BIAS, null);
            if (rawBias != null && !rawBias.isEmpty()) {
                mipBias = Float.parseFloat(rawBias);
            } else {
                mipBias = "low".equals(texQual) ? 2.0f : ("medium".equals(texQual) ? 1.0f : 0.0f);
            }
        } catch (Throwable ignored) { mipBias = 0.0f; }
        if (nonAdreno && lowRam8Gb && mipBias < 1.5f) {
            mipBias = 1.5f;
        }
        if (mipBias < 0.0f) mipBias = 0.0f;
        if (mipBias > 2.0f) mipBias = 2.0f;

        StringBuilder eng = new StringBuilder(2048);
        eng.append("; Auto-generated by The Killing Antidote Android Launcher\n");
        eng.append("[SystemSettings]\n");
        eng.append("p.ClothPhysics=").append(clothOff ? 0 : 1).append('\n');
        eng.append("r.AmbientOcclusionLevels=").append(aoOff ? 0 : 1).append('\n');
        eng.append("r.AmbientOcclusionRadiusScale=").append(aoOff ? "0.0" : "0.75").append('\n');
        eng.append("r.VolumetricFog=").append(volOff ? 0 : 1).append('\n');
        eng.append("r.Fog=").append(volOff ? 0 : 1).append('\n');
        eng.append("r.SSR.Quality=").append(ssrOff ? 0 : 1).append('\n');
        eng.append(String.format(Locale.US, "r.ViewDistanceScale=%.2f\n", viewDist));
        eng.append(String.format(Locale.US, "foliage.LODDistanceScale=%.2f\n", foliageDist));
        boolean foliageOff = "off".equals(grassMode);
        eng.append("foliage.DensityScale=").append(foliageOff ? "0.0" : "1.0").append('\n');
        eng.append("grass.DensityScale=").append(foliageOff ? "0.0" : "1.0").append('\n');
        eng.append(String.format(Locale.US, "r.StaticMeshLODDistanceScale=%.2f\n", meshLodScale));
        eng.append("r.Shadow.MaxResolution=").append(shadowRes).append('\n');
        eng.append("r.Shadow.CSM.MaxCascades=").append(shadowCascades).append('\n');
        eng.append("r.Shadow.CSM.TransitionScale=1.0\n");
        eng.append("r.Shadow.RadiusThreshold=").append(shadowLow ? "0.06" : "0.04").append('\n');
        eng.append("r.Shadow.DistanceScale=").append(shadowLow ? "0.65" : "1.0").append('\n');
        eng.append("r.Shadow.PerObject=").append(shadowLow ? 0 : 1).append('\n');
        eng.append("r.Shadow.CacheWholeSceneShadows=1\n");
        eng.append("r.Shadow.MaxNumPointShadowCacheUpdatesPerFrame=1\n");
        eng.append("r.ShadowQuality=").append(shadowQual).append('\n');
        boolean isLow = "low".equals(preset);
        int bloomQ = bloomHigh ? 3 : 0;
        // v1.0.1: Keep UE4 lens flare off (renders as blurry boxy artifacts at mobile res); Bloom stays controlled by bloomHigh
        int lensFlareQ = 0;
        int lightShaftQ = (isLow || (isCustom && volOff && !bloomHigh)) ? 0 : 1;
        eng.append("r.BloomQuality=").append(bloomQ).append('\n');
        eng.append("r.LightShaftQuality=").append(lightShaftQ).append('\n');
        eng.append("r.LensFlareQuality=").append(lensFlareQ).append('\n');
        eng.append("r.DistanceFieldShadowing=").append(shadowLow ? 0 : 1).append('\n');
        eng.append("r.DistanceFieldAO=").append(aoOff ? 0 : 1).append('\n');
        boolean lowShading = isLow || (isCustom && cv[10] == 0 && cv[11] == 0);
        eng.append("r.ParticleLightQuality=").append(lowShading ? 0 : 1).append('\n');
        if (lowShading) {
            eng.append("r.DetailMode=0\n");
            eng.append("r.RefractionQuality=0\n");
            eng.append("r.TranslucencyLightingVolumeDim=24\n");
            eng.append("r.MaterialQualityLevel=0\n");
            eng.append("r.SubsurfaceQuality=0\n");
            eng.append("r.CapsuleShadows=0\n");
            eng.append("r.ContactShadows=0\n");
            eng.append("r.TranslucencyVolumeBlur=0\n");
            eng.append("r.SSS.SampleSet=0\n");
            eng.append("r.EmitterSpawnRateScale=0.6\n");
            eng.append("fx.MaxCPUParticlesPerEmitter=32\n");
            eng.append("r.SkeletalMeshLODBias=2\n");
            eng.append("r.Decal.FadeScreenSizeMult=2.0\n");
            eng.append("r.AllowPointLightCubemapShadows=0\n");
            if (!dof) {
                eng.append("r.SeparateTranslucency=0\n");
            }
        }
        // Offload RenderThread draw-list, occlusion, and visibility work onto worker cores
        eng.append("r.RHICmdBypass=0\n");
        eng.append("r.ParallelRendering=1\n");
        eng.append("r.ParallelInitViews=1\n");
        eng.append("r.ParallelShadows=1\n");
        eng.append("r.ParallelBasePass=1\n");
        eng.append("r.ParallelTranslucency=1\n");
        eng.append("r.OcclusionCullParallelPrimFetch=1\n");
        // Build #24: UE4 + DXVK RenderThread CPU cutters (occlusion stalls, draw-call batching, shadow cache)
        eng.append("r.NumBufferedOcclusionQueries=3\n");
        eng.append("r.HZBOcclusion=1\n");
        eng.append("r.DownsampledOcclusionQueries=1\n");
        eng.append("gc.TimeBetweenPurgingPendingKillObjects=90\n");
        eng.append("r.MeshDrawCommands.DynamicInstancing=1\n");
        eng.append("r.MeshDrawCommands.UseCachedCommands=1\n");
        eng.append("r.CachedShadowsCastFromMovablePrimitives=0\n");
        eng.append("r.EarlyZPass=2\n");
        eng.append("r.EarlyZPassOnlyMaterialMasking=1\n");
        eng.append("r.OneFrameThreadLag=1\n");
        eng.append("r.GTSyncType=0\n");
        if (isLow || lodLow) {
            eng.append("r.LightMaxDrawDistanceScale=0.6\n");
        }
        // Build #24: OLED / Filmic clarity filter (crisp contrast + zero chromatic aberration)
        eng.append("r.Color.Min=-0.002\n");
        eng.append("r.Color.Mid=0.495\n");
        eng.append("r.Color.Max=1.01\n");
        eng.append("r.TonemapperFilm=1\n");
        eng.append("r.Tonemapper.GrainQuantization=0\n");
        eng.append("r.Tonemapper.Quality=1\n");
        eng.append("r.SceneColorFringeQuality=0\n");
        eng.append("r.TemporalAACurrentFrameWeight=0.2\n");
        eng.append("r.TemporalAASamples=4\n");
        eng.append("r.ToneMapper.Sharpen=0.5\n");
        eng.append("r.MotionBlurQuality=").append(motionBlur ? 3 : 0).append('\n');
        eng.append("r.DepthOfFieldQuality=").append(dof ? 2 : 0).append('\n');
        eng.append("r.PostProcessAAQuality=").append(ppAaQual).append('\n');
        eng.append("r.DefaultFeature.AntiAliasing=").append(aaMethod).append('\n');
        eng.append("r.ScreenPercentage=").append(gfxScale).append('\n');
        eng.append("r.Streaming.PoolSize=").append(poolMb).append('\n');
        eng.append(String.format(Locale.US, "r.MipMapLODBias=%.1f\n", mipBias));
        eng.append("r.VSync=0\n");
        // Build #44: Let hp_d3d11 zero-spin pacer own W64_FPS_CAP (no double-pacing with UE4).
        eng.append("t.MaxFPS=0\n");
        // Hard-disable NVIDIA DLSS / Streamline on Adreno/Turnip
        eng.append("r.NGX.DLSS.Enable=0\n");
        eng.append("r.Streamline.DLSSG.Enable=0\n");
        // Prevent double-upscaling when Launcher SGSR1 / FSR1 is active
        boolean launcherUpscaleOn = !"off".equals(Launcher.upscaleMode(prefs));
        if (launcherUpscaleOn) {
            eng.append("r.FidelityFX.FSR2.Enabled=0\n");
        }
        eng.append("r.D3D11.UseAllowTearing=0\n");
        // Build #41: Safe UE4 4.27 GameThread audio/anim CPU cutters (keeps p.ClothPhysics=1)
        eng.append("a.URO.Enable=1\n");
        eng.append("a.URO.ForceInterpolation=1\n");
        eng.append("a.Budget.Enabled=1\n");
        eng.append("p.Substepping=0\n");
        eng.append("p.MaxSubsteps=1\n");
        eng.append("au.DisableOcclusion=1\n");
        eng.append("au.DisableBinauralSpatialization=1\n");
        eng.append("au.DisableReverbSubmix=1\n");
        eng.append("au.BypassPlayWhenSilent=1\n");
        eng.append("au.FlushAudioRenderThreadOnGC=0\n");
        if (nonAdreno) {
            // Build #32: Force single-threaded UE4 GC on Mali/non-Adreno devices to prevent
            // FMallocBinned2 early-free races during Menu -> Gameplay IncrementalPurgeGarbage.
            eng.append("gc.AllowParallelGC=0\n");
            eng.append("gc.MultithreadedDestructionEnabled=0\n");
            Log.i(TAG, "Non-Adreno SoC detected: single-threaded UE4 GC enabled in Engine.ini");
        } else {
            eng.append("a.ParallelAnimUpdate=1\n");
            eng.append("a.ParallelAnimEvaluation=1\n");
            eng.append("a.ParallelAnimInterpolation=1\n");
            eng.append("a.ParallelBlendPhysics=1\n");
        }
        eng.append('\n');
        eng.append("[/Script/Engine.RendererSettings]\n");
        eng.append("r.NGX.DLSS.Enable=0\n");
        if (launcherUpscaleOn) {
            eng.append("r.FidelityFX.FSR2.Enabled=0\n");
        }
        eng.append("r.DefaultFeature.MotionBlur=").append(motionBlur ? "True" : "False").append('\n');
        eng.append("r.DefaultFeature.DepthOfField=").append(dof ? "True" : "False").append('\n');
        eng.append("r.DefaultFeature.AmbientOcclusion=").append(aoOff ? "False" : "True").append('\n');
        eng.append("r.DefaultFeature.Bloom=").append(bloomQ > 0 ? "True" : "False").append('\n');
        eng.append("r.DefaultFeature.LensFlare=").append(lensFlareQ > 0 ? "True" : "False").append('\n');
        if (nonAdreno) {
            eng.append('\n');
            eng.append("[/Script/Engine.GarbageCollectionSettings]\n");
            eng.append("gc.AllowParallelGC=False\n");
            eng.append("gc.MultithreadedDestructionEnabled=False\n");
        }

        writeUtf8(new File(cfgDir, "Engine.ini"), eng.toString());

        // Always update GameUserSettings.ini on launch so Launcher graphics/shadow changes take effect
        File gusFile = new File(cfgDir, "GameUserSettings.ini");
        int sg = ("low".equals(preset) || isCustom) ? 0 : ("balanced".equals(preset) ? 1 : 2);
        int sgShadow = shadowOff ? 0 : Math.max(1, shadowLow ? 1 : (highShadows ? 2 : 1));
        int sgPost = isCustom ? (cv[10] != 0 ? 2 : 0) : sg;
        // v1.0.1: Lock sg.EffectsQuality=0 globally; >=1 corrupts character skin to cyan/green under DXVK + Android Vulkan
        // (Custom VFX toggle still safely controls Engine.ini particle lights & emitter caps via lowShading)
        int sgEffects = 0;
        int sgView = isCustom ? (cv[8] != 0 ? 2 : 0) : (lodLow ? 0 : sg);
        int sgFoliage = isCustom ? (cv[9] != 0 ? 2 : 0) : ("off".equals(grassMode) ? 0 : sg);
        StringBuilder gus = new StringBuilder(512);
        gus.append("[/Script/Engine.GameUserSettings]\n");
        gus.append("bUseVSync=False\n");
        gus.append("ResolutionSizeX=").append(resW > 0 ? resW : 1280).append('\n');
        gus.append("ResolutionSizeY=").append(resH > 0 ? resH : 720).append('\n');
        gus.append("LastUserConfirmedResolutionSizeX=").append(resW > 0 ? resW : 1280).append('\n');
        gus.append("LastUserConfirmedResolutionSizeY=").append(resH > 0 ? resH : 720).append('\n');
        gus.append("FullscreenMode=1\n");
        gus.append("FrameRateLimit=0.000000\n");
        gus.append('\n');
        gus.append("[ScalabilityGroups]\n");
        gus.append("sg.ResolutionQuality=").append(gfxScale).append(".000000\n");
        gus.append("sg.ViewDistanceQuality=").append(sgView).append('\n');
        gus.append("sg.AntiAliasingQuality=").append(aaQual).append('\n');
        gus.append("sg.ShadowQuality=").append(sgShadow).append('\n');
        gus.append("sg.PostProcessQuality=").append(sgPost).append('\n');
        int sgTex = ("low".equals(texQual) || "ultralow".equals(texQual) || "potato".equals(texQual)) ? 0 : ("medium".equals(texQual) ? 1 : 2);
        gus.append("sg.TextureQuality=").append(sgTex).append('\n');
        gus.append("sg.EffectsQuality=").append(sgEffects).append('\n');
        gus.append("sg.FoliageQuality=").append(sgFoliage).append('\n');
        gus.append("sg.ShadingQuality=").append(sg).append('\n');
        writeUtf8(gusFile, gus.toString());

        // Build #39: TKA hardcodes sg.ViewDistanceQuality=4 (Cinematic) at runtime;
        // lock Low/lodLow draw distance to 0.45 via Scalability.ini without affecting higher presets.
        File scalFile = new File(cfgDir, "Scalability.ini");
        if (isLow || lodLow) {
            StringBuilder scal = new StringBuilder(384);
            scal.append("; Auto-generated by The Killing Antidote Android Launcher\n");
            String[] tiers = {"0", "1", "2", "3", "4", "Cine"};
            for (String tier : tiers) {
                scal.append("[ViewDistanceQuality@").append(tier).append("]\n");
                scal.append(String.format(Locale.US, "r.ViewDistanceScale=%.2f\n\n", viewDist));
            }
            writeUtf8(scalFile, scal.toString());
        } else if (scalFile.exists()) {
            scalFile.delete();
        }

        // Build #44: Auto-seed MirrorRes=0 (Low) in Settings.sav on Low preset so mirrors never reset to Medium.
        if (isLow) {
            seedMirrorResLow(new File(saveDir, "SaveGames/Settings.sav"));
        }
    }

    private static void seedMirrorResLow(File savFile) {
        if (savFile == null || !savFile.isFile() || savFile.length() < 64 || savFile.length() > 65536) return;
        try {
            byte[] data = new byte[(int) savFile.length()];
            try (java.io.FileInputStream is = new java.io.FileInputStream(savFile)) {
                int off = 0, rd;
                while (off < data.length && (rd = is.read(data, off, data.length - off)) > 0) off += rd;
                if (off != data.length) return;
            }
            if (data.length < 64 || data[0] != 'G' || data[1] != 'V' || data[2] != 'A' || data[3] != 'S') return;
            byte[] key = new byte[] {
                0x0a, 0x00, 0x00, 0x00, 'M', 'i', 'r', 'r', 'o', 'r', 'R', 'e', 's', 0x00,
                0x0c, 0x00, 0x00, 0x00, 'I', 'n', 't', 'P', 'r', 'o', 'p', 'e', 'r', 't', 'y', 0x00,
                0x04, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00
            };
            int pos = indexOfBytes(data, key);
            if (pos >= 0 && pos + key.length + 4 <= data.length) {
                int valOff = pos + key.length;
                if (data[valOff] == 0 && data[valOff + 1] == 0 && data[valOff + 2] == 0 && data[valOff + 3] == 0) {
                    return;
                }
                data[valOff] = 0;
                data[valOff + 1] = 0;
                data[valOff + 2] = 0;
                data[valOff + 3] = 0;
                try (FileOutputStream os = new FileOutputStream(savFile)) {
                    os.write(data);
                    os.flush();
                }
                return;
            }
            byte[] tail = new byte[] { 0x05, 0x00, 0x00, 0x00, 'N', 'o', 'n', 'e', 0x00, 0x00, 0x00, 0x00, 0x00 };
            if (data.length >= tail.length) {
                int tailStart = data.length - tail.length;
                boolean match = true;
                for (int i = 0; i < tail.length; i++) {
                    if (data[tailStart + i] != tail[i]) { match = false; break; }
                }
                if (match) {
                    byte[] out = new byte[data.length + key.length + 4];
                    System.arraycopy(data, 0, out, 0, tailStart);
                    System.arraycopy(key, 0, out, tailStart, key.length);
                    // 4 zero bytes for int32 MirrorRes=0 already zero-initialized
                    System.arraycopy(tail, 0, out, tailStart + key.length + 4, tail.length);
                    try (FileOutputStream os = new FileOutputStream(savFile)) {
                        os.write(out);
                        os.flush();
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "seedMirrorResLow skipped: " + t.getMessage());
        }
    }

    private static int indexOfBytes(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static boolean isNonAdrenoDevice() {
        String hw = android.os.Build.HARDWARE != null ? android.os.Build.HARDWARE.toLowerCase(Locale.US) : "";
        String board = android.os.Build.BOARD != null ? android.os.Build.BOARD.toLowerCase(Locale.US) : "";
        String socMfg = "";
        String socModel = "";
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            if (android.os.Build.SOC_MANUFACTURER != null) socMfg = android.os.Build.SOC_MANUFACTURER.toLowerCase(Locale.US);
            if (android.os.Build.SOC_MODEL != null) socModel = android.os.Build.SOC_MODEL.toLowerCase(Locale.US);
        }
        boolean isQcom = hw.contains("qcom") || hw.contains("qualcomm")
                || socMfg.contains("qualcomm") || socMfg.contains("qti")
                || socModel.startsWith("sm") || socModel.startsWith("sdm") || socModel.startsWith("qcs")
                || board.contains("taro") || board.contains("kalama") || board.contains("pineapple") || board.contains("sun");
        return !isQcom;
    }

    private static void writeUtf8(File f, String content) {
        try (FileOutputStream os = new FileOutputStream(f)) {
            os.write(content.getBytes(StandardCharsets.UTF_8));
            os.flush();
        } catch (Exception e) {
            Log.w(TAG, "Failed to write " + f.getAbsolutePath() + ": " + e.getMessage());
        }
    }
}
