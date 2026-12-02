package com.starlight.camera;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Starlight Re-Engineered 10-Pack Acoustic Sound Engine for MIUI Camera 6.1 (Compat22 · ColorOS 17).
 *
 * Compat22 Acoustic Overhaul:
 *  - Every single pack now has its own unmistakable synthesis topology, timbre, pitch contour,
 *    and rhythm for BOTH shutter clicks AND UI button taps (zero shared clones!).
 *  - Previewing a pack in Settings plays a crisp UI Tap followed 185ms later by the full Shutter
 *    so the sonic personality of each pack is immediately unmistakable.
 *
 * Credits: Starlight.
 */
public final class StarlightSounds {
    private static final int SAMPLE_RATE = 44100;

    public static final String PACK_LEICA_M11 = "leica_m11";
    public static final String PACK_VINTAGE_SLR = "vintage_slr";
    public static final String PACK_RETRO_ARCADE = "retro_arcade";
    public static final String PACK_SCIFI_HUD = "scifi_hud";
    public static final String PACK_GENSHIN = "genshin";
    public static final String PACK_MECHANICAL = "mechanical";
    public static final String PACK_SAKURA = "sakura";
    public static final String PACK_MECHA = "mecha";
    public static final String PACK_CRYSTAL = "crystal";
    public static final String PACK_STOCK = "stock";

    public static final int CUE_SHUTTER = 0;
    public static final int CUE_FOCUS = 1;
    public static final int CUE_VIDEO_START = 2;
    public static final int CUE_VIDEO_STOP = 3;
    public static final int CUE_TIMER_TICK = 4;
    public static final int CUE_UI_CLICK = 5;

    private static final ExecutorService AUDIO_EXEC = Executors.newSingleThreadExecutor();
    private static final Map<String, short[]> PCM_CACHE = new HashMap<>();
    private static volatile Context sContext;

    private StarlightSounds() {
    }

    public static void init(Context context) {
        if (context != null) {
            sContext = context.getApplicationContext();
        }
    }

    public static String activePack(Context context) {
        Context ctx = context != null ? context : sContext;
        if (ctx == null) {
            return PACK_LEICA_M11;
        }
        String pack = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_SOUND_PACK, PACK_LEICA_M11);
        if (pack == null || pack.trim().isEmpty()) {
            return PACK_LEICA_M11;
        }
        return pack.toLowerCase(Locale.US);
    }

    public static String packLabel(String pack) {
        if (PACK_LEICA_M11.equalsIgnoreCase(pack)) return "Leica M11 (Damped Brass Whisper)";
        if (PACK_VINTAGE_SLR.equalsIgnoreCase(pack)) return "Vintage Film SLR (Mirror Slap + Wind)";
        if (PACK_RETRO_ARCADE.equalsIgnoreCase(pack)) return "Retro Arcade (8-Bit Coin Chiptune)";
        if (PACK_SCIFI_HUD.equalsIgnoreCase(pack)) return "Sci-Fi HUD (Photonic FM Sweep)";
        if (PACK_GENSHIN.equalsIgnoreCase(pack)) return "Genshin Live (Celesta Harp Arpeggio)";
        if (PACK_MECHANICAL.equalsIgnoreCase(pack)) return "Pro Mechanical (Full-Frame DSLR)";
        if (PACK_SAKURA.equalsIgnoreCase(pack)) return "Sakura Chime (Pentatonic Wind Bell)";
        if (PACK_MECHA.equalsIgnoreCase(pack)) return "Cyber Mecha (Servo Actuator Lock)";
        if (PACK_CRYSTAL.equalsIgnoreCase(pack)) return "Crystal (Diamond Glass Harp)";
        if (PACK_STOCK.equalsIgnoreCase(pack)) return "Stock MIUI Camera";
        return "Leica M11 (Damped Brass Whisper)";
    }

    public static boolean interceptMiuiSound(int miuiSoundId) {
        Context ctx = sContext;
        if (ctx == null) {
            return false;
        }
        String pack = activePack(ctx);
        if (PACK_STOCK.equals(pack)) {
            return false;
        }
        int cue = mapMiuiSoundId(miuiSoundId);
        playCue(pack, cue);
        return true;
    }

    public static void playUiClick(Context context) {
        Context ctx = context != null ? context : sContext;
        if (ctx == null) {
            return;
        }
        if (!StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_UI_SOUNDS, true)) {
            return;
        }
        String pack = activePack(ctx);
        if (PACK_STOCK.equals(pack)) {
            return;
        }
        playCue(pack, CUE_UI_CLICK);
    }

    public static void playCompleteChime(Context context) {
        Context ctx = context != null ? context : sContext;
        if (ctx == null) {
            return;
        }
        String pack = activePack(ctx);
        if (PACK_STOCK.equals(pack)) {
            return;
        }
        playCue(pack, CUE_FOCUS);
    }

    /**
     * Dual audition: plays UI Tap followed 185ms later by the pack's full Shutter sound
     * so the acoustic distinction between all 10 packs is unmistakable immediately.
     */
    public static void previewPack(Context context, String pack) {
        init(context);
        if (PACK_STOCK.equalsIgnoreCase(pack)) {
            return;
        }
        final String target = pack == null ? PACK_LEICA_M11 : pack.toLowerCase(Locale.US);
        StarlightLogger.i("AUDIO", "Auditioning sound pack (UI + Shutter)=" + target);
        AUDIO_EXEC.execute(() -> {
            playPcmBlocking(getOrSynthesize(target, CUE_UI_CLICK));
            try {
                Thread.sleep(175L);
            } catch (InterruptedException ignored) {
            }
            playPcmBlocking(getOrSynthesize(target, CUE_SHUTTER));
        });
    }

    private static int mapMiuiSoundId(int miuiSoundId) {
        switch (miuiSoundId) {
            case 0:
            case 4:
            case 6:
                return CUE_SHUTTER;
            case 1:
                return CUE_FOCUS;
            case 2:
                return CUE_VIDEO_START;
            case 3:
                return CUE_VIDEO_STOP;
            case 5:
            case 7:
                return CUE_TIMER_TICK;
            default:
                return CUE_UI_CLICK;
        }
    }

    private static void playCue(final String pack, final int cue) {
        AUDIO_EXEC.execute(() -> playPcmBlocking(getOrSynthesize(pack, cue)));
    }

    private static void playPcmBlocking(short[] pcm) {
        if (pcm == null || pcm.length == 0) {
            return;
        }
        AudioTrack track = null;
        try {
            int bytes = pcm.length * 2;
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();
            track = new AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(Math.max(bytes, AudioTrack.getMinBufferSize(
                            SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            track.write(pcm, 0, pcm.length);
            track.play();
            long waitMs = (long) ((pcm.length * 1000L) / SAMPLE_RATE) + 25L;
            try {
                Thread.sleep(Math.min(waitMs, 580L));
            } catch (InterruptedException ignored) {
            }
        } catch (Throwable t) {
            StarlightLogger.w("AUDIO", "playPcmBlocking: " + t.getMessage());
        } finally {
            if (track != null) {
                try {
                    track.stop();
                } catch (Throwable ignored) {
                }
                try {
                    track.release();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static synchronized short[] getOrSynthesize(String pack, int cue) {
        String key = pack + "_" + cue;
        short[] cached = PCM_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        short[] generated;
        if (PACK_LEICA_M11.equals(pack)) {
            generated = synthLeicaM11(cue);
        } else if (PACK_VINTAGE_SLR.equals(pack)) {
            generated = synthVintageSlr(cue);
        } else if (PACK_RETRO_ARCADE.equals(pack)) {
            generated = synthRetroArcade(cue);
        } else if (PACK_SCIFI_HUD.equals(pack)) {
            generated = synthSciFiHud(cue);
        } else if (PACK_GENSHIN.equals(pack)) {
            generated = synthGenshin(cue);
        } else if (PACK_MECHANICAL.equals(pack)) {
            generated = synthProMechanical(cue);
        } else if (PACK_MECHA.equals(pack)) {
            generated = synthMecha(cue);
        } else if (PACK_CRYSTAL.equals(pack)) {
            generated = synthCrystal(cue);
        } else {
            generated = synthSakura(cue);
        }
        PCM_CACHE.put(key, generated);
        return generated;
    }

    /**
     * 1. Leica M11 — Whisper-Quiet Damped Brass Focal-Plane Rangefinder
     *    Short, hushed, velvety low-noise brass whisper (95ms). UI tap: delicate soft brass detent.
     */
    private static short[] synthLeicaM11(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 98) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(11012022L);
                addMechBurst(buf, rng, 0, 11, 240.0, 1950.0, 0.34, 0.14);
                addMechBurst(buf, rng, 28, 13, 210.0, 1620.0, 0.30, 0.10);
                addMechBurst(buf, rng, 46, 22, 390.0, 1180.0, 0.12, 0.05);
                return toPcm16(buf);
            }
            case CUE_VIDEO_START:
                return mixNotes(110, new double[][]{
                        {0.0, 45.0, 587.33, 0.24, 0.0},
                        {42.0, 62.0, 880.00, 0.26, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(110, new double[][]{
                        {0.0, 45.0, 880.00, 0.24, 0.0},
                        {42.0, 62.0, 587.33, 0.24, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(68, new double[][]{
                        {0.0, 12.0, 1950.0, 0.18, 1.0},
                        {18.0, 44.0, 2637.02, 0.16, 0.0}
                });
            case CUE_TIMER_TICK:
                return synthWoodOrBrassTick(24, 1780.0, 0.22);
            default: // Whisper-soft brass rangefinder aperture detent
                return synthWoodOrBrassTick(20, 1480.0, 0.20);
        }
    }

    /**
     * 2. Vintage Film SLR (1970s 35mm) — Heavy Reflex Mirror Slap + Audible 5-Tooth Film Advance Wind!
     *    Long, unmistakable mechanical theater (390ms). UI tap: chunky vintage chrome dial clack.
     */
    private static short[] synthVintageSlr(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 395) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(19760412L);
                // Heavy low-end mirror thud + metallic slap
                addMechBurst(buf, rng, 0, 26, 118.0, 1420.0, 0.84, 0.56);
                // Cloth curtain zip
                addMechBurst(buf, rng, 22, 34, 340.0, 2850.0, 0.68, 0.52);
                // Mirror return clack
                addMechBurst(buf, rng, 78, 30, 165.0, 2100.0, 0.64, 0.44);
                // Distinct 5-tooth mechanical ratchet film advance wind (zz-zz-zz-zz-clack!)
                int[] gearTimes = {145, 178, 211, 244, 278};
                double[] gearFreqs = {880.0, 960.0, 1040.0, 1120.0, 740.0};
                for (int i = 0; i < gearTimes.length; i++) {
                    addMechBurst(buf, rng, gearTimes[i], 22, gearFreqs[i], gearFreqs[i] * 3.1, 0.42, 0.48);
                }
                return toPcm16(buf);
            }
            case CUE_VIDEO_START: {
                int len = (SAMPLE_RATE * 170) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(7701L);
                addMechBurst(buf, rng, 0, 28, 190.0, 1300.0, 0.62, 0.45);
                addMechBurst(buf, rng, 55, 36, 320.0, 2200.0, 0.54, 0.35);
                return toPcm16(buf);
            }
            case CUE_VIDEO_STOP: {
                int len = (SAMPLE_RATE * 170) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(7702L);
                addMechBurst(buf, rng, 0, 28, 320.0, 2200.0, 0.58, 0.40);
                addMechBurst(buf, rng, 60, 42, 150.0, 1100.0, 0.64, 0.42);
                return toPcm16(buf);
            }
            case CUE_FOCUS:
                return synthChunkyDial(74, 620.0, 1650.0, 0.52);
            case CUE_TIMER_TICK:
                return synthChunkyDial(48, 520.0, 1450.0, 0.48);
            default: // Heavy vintage shutter-speed dial clunk
                return synthChunkyDial(44, 420.0, 1850.0, 0.54);
        }
    }

    /**
     * 3. Retro Arcade — Unmistakable 8-Bit NES/GameBoy Square-Wave Coin Pickup & Chiptune Blips!
     */
    private static short[] synthRetroArcade(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                // Iconic 8-bit coin arpeggio: B5 -> E6 with crisp 25% pulse wave
                return mixNotes(260, new double[][]{
                        {0.0, 62.0, 987.77, 0.48, 4.0},
                        {58.0, 195.0, 1318.51, 0.52, 4.0}
                });
            case CUE_VIDEO_START:
                return mixNotes(280, new double[][]{
                        {0.0, 56.0, 523.25, 0.44, 4.0},
                        {54.0, 56.0, 659.25, 0.46, 4.0},
                        {108.0, 56.0, 783.99, 0.48, 4.0},
                        {162.0, 112.0, 1046.50, 0.52, 4.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(240, new double[][]{
                        {0.0, 66.0, 783.99, 0.46, 4.0},
                        {64.0, 66.0, 659.25, 0.44, 4.0},
                        {128.0, 104.0, 523.25, 0.44, 4.0}
                });
            case CUE_FOCUS:
                return mixNotes(135, new double[][]{
                        {0.0, 48.0, 880.00, 0.40, 4.0},
                        {46.0, 82.0, 1760.00, 0.42, 4.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(68, new double[][]{
                        {0.0, 56.0, 1046.50, 0.40, 4.0}
                });
            default: // Double 8-bit menu blip (C6 -> G6)
                return mixNotes(82, new double[][]{
                        {0.0, 32.0, 1046.50, 0.36, 4.0},
                        {30.0, 46.0, 1567.98, 0.34, 4.0}
                });
        }
    }

    /**
     * 4. Sci-Fi HUD — Deep Photonic FM Laser Sweep + Sub-Bass Lock & Holographic Telemetry Chirp!
     */
    private static short[] synthSciFiHud(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return synthPhotonicFmShutter(255);
            case CUE_VIDEO_START:
                return synthSweepAndChirp(240, 380.0, 2100.0, 1560.0, 0.56);
            case CUE_VIDEO_STOP:
                return synthSweepAndChirp(230, 2100.0, 360.0, 620.0, 0.54);
            case CUE_FOCUS:
                return synthSweepAndChirp(140, 920.0, 2460.0, 2940.0, 0.44);
            case CUE_TIMER_TICK:
                return mixNotes(78, new double[][]{
                        {0.0, 64.0, 2093.0, 0.36, 5.0}
                });
            default: // Holographic upward FM blip
                return synthSweepAndChirp(85, 1100.0, 2850.0, 2400.0, 0.38);
        }
    }

    /**
     * 5. Genshin Live — Shimmering Teyvat Celesta/Harp Major-9th Arpeggio & Warm Menu Chime!
     */
    private static short[] synthGenshin(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return mixNotes(360, new double[][]{
                        {0.0, 18.0, 920.0, 0.28, 1.0},
                        {4.0, 200.0, 659.25, 0.42, 3.0},    // E5
                        {36.0, 210.0, 830.61, 0.44, 3.0},   // G#5
                        {68.0, 220.0, 987.77, 0.46, 3.0},   // B5
                        {100.0, 240.0, 1318.51, 0.48, 3.0}, // E6
                        {132.0, 220.0, 1479.98, 0.34, 0.0}, // F#6 (maj9 sparkle!)
                        {132.0, 180.0, 2959.96, 0.14, 0.0}
                });
            case CUE_VIDEO_START:
                return mixNotes(310, new double[][]{
                        {0.0, 120.0, 880.00, 0.42, 3.0},
                        {55.0, 140.0, 1108.73, 0.46, 3.0},
                        {110.0, 160.0, 1318.51, 0.48, 3.0},
                        {165.0, 140.0, 1760.00, 0.40, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(270, new double[][]{
                        {0.0, 125.0, 1318.51, 0.42, 3.0},
                        {66.0, 135.0, 987.77, 0.40, 3.0},
                        {132.0, 135.0, 880.00, 0.38, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(195, new double[][]{
                        {0.0, 105.0, 987.77, 0.40, 3.0},
                        {46.0, 140.0, 1479.98, 0.44, 3.0},
                        {46.0, 105.0, 2959.96, 0.16, 0.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(110, new double[][]{
                        {0.0, 96.0, 1318.51, 0.40, 3.0}
                });
            default: // Warm Teyvat harp pluck (D6 -> A6)
                return mixNotes(120, new double[][]{
                        {0.0, 80.0, 1174.66, 0.38, 3.0},
                        {22.0, 92.0, 1760.00, 0.32, 3.0}
                });
        }
    }

    /**
     * 6. Pro Mechanical — Snappy Modern Full-Frame Titanium DSLR "Ka-Chunk" (185ms, crisp & punchy)
     */
    private static short[] synthProMechanical(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 185) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(19540903L);
                // Crisp titanium front curtain snap
                addMechBurst(buf, rng, 0, 15, 290.0, 3900.0, 0.72, 0.38);
                // Punchy damped mirror/blade actuation
                addMechBurst(buf, rng, 16, 22, 180.0, 4600.0, 0.80, 0.42);
                // Tight rear curtain close (52ms later)
                addMechBurst(buf, rng, 56, 26, 230.0, 3400.0, 0.70, 0.34);
                addMechBurst(buf, rng, 88, 36, 440.0, 1750.0, 0.24, 0.14);
                return toPcm16(buf);
            }
            case CUE_VIDEO_START:
                return synthChunkyDial(115, 920.0, 3400.0, 0.48);
            case CUE_VIDEO_STOP:
                return synthChunkyDial(115, 680.0, 2600.0, 0.48);
            case CUE_FOCUS:
                return mixNotes(110, new double[][]{
                        {0.0, 16.0, 2800.0, 0.36, 1.0},
                        {36.0, 18.0, 3520.0, 0.40, 1.0}
                });
            case CUE_TIMER_TICK:
                return synthWoodOrBrassTick(30, 3200.0, 0.38);
            default: // Crisp high-pitch titanium aperture-ring detent click
                return synthWoodOrBrassTick(24, 3850.0, 0.38);
        }
    }

    /**
     * 7. Sakura Chime — Japanese Pentatonic Furin Wind-Chime Bell (D6-A6-E7 with airy metallic decay)
     */
    private static short[] synthSakura(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return mixNotes(340, new double[][]{
                        {0.0, 260.0, 1174.66, 0.48, 0.0},
                        {0.0, 210.0, 3240.00, 0.22, 0.0}, // Inharmonic furin bell partial
                        {62.0, 265.0, 1760.00, 0.46, 0.0},
                        {62.0, 200.0, 4850.00, 0.16, 0.0}
                });
            case CUE_VIDEO_START:
                return mixNotes(270, new double[][]{
                        {0.0, 130.0, 1046.50, 0.44, 0.0},
                        {70.0, 150.0, 1318.51, 0.46, 0.0},
                        {135.0, 130.0, 1567.98, 0.46, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(250, new double[][]{
                        {0.0, 120.0, 1567.98, 0.44, 0.0},
                        {75.0, 165.0, 1046.50, 0.46, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(180, new double[][]{
                        {0.0, 110.0, 1479.98, 0.40, 0.0},
                        {52.0, 125.0, 2217.46, 0.38, 0.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(110, new double[][]{{0.0, 95.0, 1975.53, 0.38, 0.0}});
            default: // Single glassy furin chime ding
                return mixNotes(135, new double[][]{
                        {0.0, 120.0, 2349.32, 0.34, 0.0},
                        {0.0, 90.0, 5820.00, 0.14, 0.0}
                });
        }
    }

    /**
     * 8. Cyber Mecha — Heavy Robotic Servo Whir Down + Metallic Lock-On Beep!
     */
    private static short[] synthMecha(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return synthMechaServoShutter(240);
            case CUE_VIDEO_START:
                return mixNotes(230, new double[][]{
                        {0.0, 62.0, 440.0, 0.46, 2.0},
                        {58.0, 62.0, 880.0, 0.48, 2.0},
                        {116.0, 108.0, 1320.0, 0.50, 2.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(220, new double[][]{
                        {0.0, 70.0, 1320.0, 0.46, 2.0},
                        {68.0, 140.0, 440.0, 0.48, 2.0}
                });
            case CUE_FOCUS:
                return mixNotes(140, new double[][]{
                        {0.0, 46.0, 1480.0, 0.40, 2.0},
                        {48.0, 82.0, 2220.0, 0.42, 2.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(75, new double[][]{{0.0, 60.0, 1280.0, 0.40, 2.0}});
            default: // Robotic double-staccato servo blip
                return mixNotes(92, new double[][]{
                        {0.0, 30.0, 640.0, 0.38, 2.0},
                        {38.0, 44.0, 1920.0, 0.38, 2.0}
                });
        }
    }

    /**
     * 9. Crystal — Sparkling High-Register Diamond Glass-Harp Chord (C7-E7-G7-B7)
     */
    private static short[] synthCrystal(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return mixNotes(320, new double[][]{
                        {0.0, 200.0, 2093.00, 0.36, 0.0},
                        {30.0, 210.0, 2637.02, 0.36, 0.0},
                        {60.0, 220.0, 3135.96, 0.34, 0.0},
                        {90.0, 220.0, 3951.07, 0.28, 0.0}
                });
            case CUE_VIDEO_START:
                return mixNotes(240, new double[][]{
                        {0.0, 130.0, 1760.00, 0.38, 0.0},
                        {62.0, 170.0, 2637.02, 0.40, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(230, new double[][]{
                        {0.0, 125.0, 2637.02, 0.38, 0.0},
                        {62.0, 160.0, 1760.00, 0.38, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(160, new double[][]{
                        {0.0, 110.0, 2637.02, 0.34, 0.0},
                        {38.0, 115.0, 3520.00, 0.30, 0.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(95, new double[][]{{0.0, 82.0, 3135.96, 0.32, 0.0}});
            default: // High crystal glass-ping droplet
                return mixNotes(110, new double[][]{
                        {0.0, 95.0, 3520.00, 0.30, 0.0},
                        {20.0, 80.0, 4186.01, 0.20, 0.0}
                });
        }
    }

    // -------------------------------------------------------------------------
    // Distinct DSP Synthesis Primitives
    // -------------------------------------------------------------------------

    private static short[] synthPhotonicFmShutter(int totalMs) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        double phase = 0.0;
        for (int i = 0; i < len; i++) {
            double t = i / (double) SAMPLE_RATE;
            double p = i / (double) len;
            // Sub-bass optical lock + sweeping FM photonic carrier
            double sub = Math.sin(2.0 * Math.PI * (140.0 - 70.0 * p) * t) * Math.exp(-8.0 * p) * 0.45;
            double freq = 620.0 + 2280.0 * Math.pow(p, 0.65);
            double mod = Math.sin(2.0 * Math.PI * 340.0 * t) * 420.0 * Math.exp(-4.0 * p);
            phase += 2.0 * Math.PI * (freq + mod) / SAMPLE_RATE;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.003)) * Math.exp(-5.2 * p);
            buf[i] = (Math.sin(phase) * env * 0.56) + sub;
        }
        return toPcm16(buf);
    }

    private static short[] synthMechaServoShutter(int totalMs) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        Random rng = new Random(90210L);
        // Robotic servo buzz sweep down
        int servoLen = (SAMPLE_RATE * 95) / 1000;
        double phase = 0.0;
        for (int i = 0; i < servoLen && i < len; i++) {
            double p = i / (double) servoLen;
            double f = 1480.0 - 1120.0 * p;
            phase += 2.0 * Math.PI * f / SAMPLE_RATE;
            double saw = 2.0 * (((phase / (2.0 * Math.PI)) % 1.0 + 1.0) % 1.0) - 1.0;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.002)) * (1.0 - 0.55 * p);
            buf[i] += saw * env * 0.34;
        }
        // Heavy metallic clamp
        addMechBurst(buf, rng, 88, 28, 220.0, 2600.0, 0.66, 0.42);
        // High tactical lock-on confirmation double-beep
        int bStart = (SAMPLE_RATE * 124) / 1000;
        int bLen = (SAMPLE_RATE * 90) / 1000;
        for (int i = 0; i < bLen && (bStart + i) < len; i++) {
            double t = i / (double) SAMPLE_RATE;
            double p = i / (double) bLen;
            double tri = 4.0 * Math.abs(((2480.0 * t) % 1.0) - 0.5) - 1.0;
            buf[bStart + i] += tri * Math.exp(-6.5 * p) * 0.42;
        }
        return toPcm16(buf);
    }

    private static short[] synthWoodOrBrassTick(int totalMs, double freq, double amp) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        for (int i = 0; i < len; i++) {
            double t = i / (double) SAMPLE_RATE;
            double p = i / (double) len;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.0005)) * Math.exp(-16.0 * p);
            double s = Math.sin(2.0 * Math.PI * freq * t) * 0.65
                    + Math.sin(2.0 * Math.PI * (freq * 1.48) * t) * 0.35;
            buf[i] = s * env * amp;
        }
        return toPcm16(buf);
    }

    private static short[] synthChunkyDial(int totalMs, double bodyHz, double clickHz, double amp) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        Random rng = new Random((long) (bodyHz * 31 + clickHz));
        addMechBurst(buf, rng, 0, Math.min(24, totalMs), bodyHz, clickHz, amp, 0.46);
        if (totalMs > 52) {
            addMechBurst(buf, rng, 34, totalMs - 34, bodyHz * 1.22, clickHz * 1.18, amp * 0.78, 0.34);
        }
        return toPcm16(buf);
    }

    private static void addMechBurst(double[] buf, Random rng, int startMs, int durMs,
                                     double bodyHz, double clickHz, double amp, double noiseMix) {
        int start = (startMs * SAMPLE_RATE) / 1000;
        int dur = Math.max(1, (durMs * SAMPLE_RATE) / 1000);
        double lp = 0.0;
        for (int i = 0; i < dur && (start + i) < buf.length; i++) {
            double t = i / (double) SAMPLE_RATE;
            double p = i / (double) dur;
            double attack = Math.min(1.0, i / (SAMPLE_RATE * 0.0008));
            double bodyEnv = attack * Math.exp(-10.5 * p);
            double snapEnv = attack * Math.exp(-24.0 * p);
            double white = rng.nextDouble() * 2.0 - 1.0;
            lp = lp * 0.56 + white * 0.44;
            double body = Math.sin(2.0 * Math.PI * bodyHz * t) * 0.65
                    + Math.sin(2.0 * Math.PI * (bodyHz * 1.62) * t) * 0.35;
            double metallic = Math.sin(2.0 * Math.PI * clickHz * t) * 0.60
                    + Math.sin(2.0 * Math.PI * (clickHz * 2.17) * t) * 0.40;
            double sample = (body * bodyEnv * 0.55)
                    + (metallic * snapEnv * 0.45)
                    + (lp * snapEnv * noiseMix);
            buf[start + i] += sample * amp;
        }
    }

    /**
     * waveType: 0=bell sine, 1=click transient, 2=cyber triangle, 3=celesta/harp pluck,
     *           4=8-bit 25% pulse wave, 5=FM photonic tone.
     */
    private static short[] mixNotes(int totalMs, double[][] notes) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        for (double[] n : notes) {
            int start = (int) ((n[0] * SAMPLE_RATE) / 1000.0);
            int dur = Math.max(1, (int) ((n[1] * SAMPLE_RATE) / 1000.0));
            double freq = n[2];
            double amp = n[3];
            int wave = (int) n[4];
            for (int i = 0; i < dur && (start + i) < len; i++) {
                double t = i / (double) SAMPLE_RATE;
                double progress = i / (double) dur;
                double attack = Math.min(1.0, i / (SAMPLE_RATE * 0.0022));
                double env = attack * Math.exp(-4.8 * progress);
                double sample;
                if (wave == 1) {
                    double carrier = Math.sin(2.0 * Math.PI * freq * t);
                    double click = Math.sin(2.0 * Math.PI * (freq * 2.73) * t);
                    sample = (carrier * 0.65 + click * 0.35) * Math.exp(-18.0 * progress);
                } else if (wave == 2) {
                    double phase = (freq * t) % 1.0;
                    double tri = 4.0 * Math.abs(phase - 0.5) - 1.0;
                    double over = Math.sin(2.0 * Math.PI * freq * 2.0 * t) * 0.25;
                    sample = (tri * 0.78 + over) * env;
                } else if (wave == 3) {
                    double f1 = Math.sin(2.0 * Math.PI * freq * t);
                    double f2 = Math.sin(2.0 * Math.PI * (freq * 2.0) * t) * 0.30 * Math.exp(-3.4 * progress);
                    double f3 = Math.sin(2.0 * Math.PI * (freq * 3.0) * t) * 0.14 * Math.exp(-6.2 * progress);
                    sample = (f1 + f2 + f3) * attack * Math.exp(-3.9 * progress);
                } else if (wave == 4) {
                    double phase = (freq * t) % 1.0;
                    double sq = phase < 0.25 ? 0.90 : -0.90;
                    double smooth = Math.sin(2.0 * Math.PI * freq * t) * 0.20;
                    sample = (sq * 0.80 + smooth) * attack * Math.exp(-3.5 * progress);
                } else if (wave == 5) {
                    double fm = Math.sin(2.0 * Math.PI * (freq * 0.5) * t) * 1.4;
                    sample = Math.sin(2.0 * Math.PI * freq * t + fm) * env;
                } else {
                    double fund = Math.sin(2.0 * Math.PI * freq * t);
                    double h2 = Math.sin(2.0 * Math.PI * (freq * 2.004) * t) * 0.20 * Math.exp(-3.0 * progress);
                    sample = (fund + h2) * env;
                }
                buf[start + i] += sample * amp;
            }
        }
        return toPcm16(buf);
    }

    private static short[] synthSweepAndChirp(int totalMs, double fStart, double fEnd, double fChirp, double amp) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        int sweepLen = Math.min(len, (int) (SAMPLE_RATE * 0.055));
        double phase = 0.0;
        for (int i = 0; i < sweepLen; i++) {
            double p = i / (double) sweepLen;
            double f = fStart + (fEnd - fStart) * p;
            phase += 2.0 * Math.PI * f / SAMPLE_RATE;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.002)) * Math.exp(-4.0 * p);
            buf[i] += Math.sin(phase) * env * amp;
        }
        int chirpStart = Math.min(len, (int) (SAMPLE_RATE * 0.052));
        int chirpLen = Math.min(len - chirpStart, (int) (SAMPLE_RATE * 0.110));
        for (int i = 0; i < chirpLen; i++) {
            double p = i / (double) chirpLen;
            double t = i / (double) SAMPLE_RATE;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.002)) * Math.exp(-5.5 * p);
            double s = Math.sin(2.0 * Math.PI * fChirp * t) * 0.72
                    + Math.sin(2.0 * Math.PI * (fChirp * 1.5) * t) * 0.28;
            buf[chirpStart + i] += s * env * (amp * 0.85);
        }
        return toPcm16(buf);
    }

    private static short[] toPcm16(double[] buf) {
        short[] out = new short[buf.length];
        for (int i = 0; i < buf.length; i++) {
            double v = Math.max(-0.96, Math.min(0.96, buf[i]));
            out[i] = (short) Math.round(v * 32767.0);
        }
        return out;
    }
}
