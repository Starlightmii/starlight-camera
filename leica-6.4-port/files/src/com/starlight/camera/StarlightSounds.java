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
 * Starlight Pro Acoustic Shutter & Camera UI Sound Engine for Xiaomi Leica Camera v6.4 (ColorOS 17).
 *
 * Curated studio-grade camera mechanical, rangefinder, leaf-shutter, and optical tactile UI packs
 * (defaults to Stock Leica HyperOS 6.4). Each pack synthesizes physically modeled multi-stage
 * curtain/leaf acoustics, focus lock chirps, recording tally tones, timer ticks, and UI clicks.
 *
 * Credits: Starlight.
 */
public final class StarlightSounds {
    private static final int SAMPLE_RATE = 44100;

    public static final String PACK_STOCK = "stock";
    public static final String PACK_LEICA_M11 = "leica_m11";
    public static final String PACK_LEICA_M6_FILM = "leica_m6";
    public static final String PACK_LEICA_Q3_LEAF = "leica_q3";
    public static final String PACK_HASSELBLAD_X2D = "hasselblad_x2d";
    public static final String PACK_PRO_DSLR = "mechanical";
    public static final String PACK_VINTAGE_SLR = "vintage_slr";
    public static final String PACK_STUDIO_OPTIC = "studio_optic";
    public static final String PACK_CINEMA_SLATE = "cinema_slate";

    public static final String[] PACK_KEYS = {
            PACK_STOCK,
            PACK_LEICA_M11,
            PACK_LEICA_M6_FILM,
            PACK_LEICA_Q3_LEAF,
            PACK_HASSELBLAD_X2D,
            PACK_PRO_DSLR,
            PACK_VINTAGE_SLR,
            PACK_STUDIO_OPTIC,
            PACK_CINEMA_SLATE
    };

    public static final String[] PACK_LABELS = {
            "Stock Leica HyperOS 6.4 (Default)",
            "Leica M11 Rangefinder (Damped Brass Whisper)",
            "Leica M6 Classic 35mm (Cloth Focal-Plane Curtain)",
            "Leica Q3 (Whisper-Quiet Central Leaf Shutter)",
            "Hasselblad X2D (Medium-Format Leaf Click)",
            "Pro Full-Frame DSLR (Crisp Titanium Mirror Snap)",
            "Vintage Film SLR (Mirror Slap + Film Wind)",
            "Studio Optical Reference (Clean Tactile Click)",
            "Cinema Tally & Dial (Pro Broadcast Audio)"
    };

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
        if (ctx == null) return PACK_STOCK;
        String pack = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_SOUND_PACK, PACK_STOCK);
        if (pack == null || pack.trim().isEmpty()) return PACK_STOCK;
        return pack.toLowerCase(Locale.US);
    }

    public static String packLabel(String pack) {
        if (pack != null) {
            for (int i = 0; i < PACK_KEYS.length; i++) {
                if (PACK_KEYS[i].equalsIgnoreCase(pack)) {
                    return PACK_LABELS[i];
                }
            }
        }
        return PACK_LABELS[0];
    }

    public static boolean interceptMiuiSound(int miuiSoundId) {
        Context ctx = sContext;
        if (ctx == null) return false;
        String pack = activePack(ctx);
        if (PACK_STOCK.equals(pack)) return false;
        playCue(pack, mapMiuiSoundId(miuiSoundId));
        return true;
    }

    public static void playUiClick(Context context) {
        Context ctx = context != null ? context : sContext;
        if (ctx == null) return;
        if (!StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_UI_SOUNDS, false)) return;
        String pack = activePack(ctx);
        // Even on Stock pack, when user explicitly enables UI button sounds, play crisp Leica brass tick
        playCue(PACK_STOCK.equals(pack) ? PACK_LEICA_M11 : pack, CUE_UI_CLICK);
    }

    public static void playCompleteChime(Context context) {
        Context ctx = context != null ? context : sContext;
        if (ctx == null) return;
        String pack = activePack(ctx);
        if (PACK_STOCK.equals(pack)) return;
        playCue(pack, CUE_FOCUS);
    }

    public static void previewPack(Context context, String pack) {
        init(context);
        if (PACK_STOCK.equalsIgnoreCase(pack)) {
            return;
        }
        final String target = pack == null ? PACK_LEICA_M11 : pack.toLowerCase(Locale.US);
        StarlightLogger.i("AUDIO", "Auditioning pro sound pack (UI + Shutter)=" + target);
        AUDIO_EXEC.execute(() -> {
            playPcmBlocking(getOrSynthesize(target, CUE_UI_CLICK));
            try {
                Thread.sleep(165L);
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

    /**
     * Zero-pads short PCM clips to at least {@code minBufBytes / 2} samples so AudioTrack.MODE_STATIC
     * never plays trailing uninitialized buffer bytes on short UI detent/click ticks.
     */
    static short[] padForStaticTrack(short[] pcm, int minBufBytes) {
        if (pcm == null) return new short[0];
        int minSamples = Math.max(0, (minBufBytes + 1) / 2);
        if (pcm.length >= minSamples) {
            return pcm;
        }
        short[] padded = new short[minSamples];
        System.arraycopy(pcm, 0, padded, 0, pcm.length);
        return padded;
    }

    static short[] synthesizeForTest(String pack, int cue) {
        return getOrSynthesize(pack, cue);
    }

    private static void playPcmBlocking(short[] pcm) {
        if (pcm == null || pcm.length == 0) return;
        AudioTrack track = null;
        try {
            int minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            short[] safePcm = padForStaticTrack(pcm, minBuf);
            int bytes = safePcm.length * 2;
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
                    .setBufferSizeInBytes(bytes)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            track.write(safePcm, 0, safePcm.length);
            track.play();
            long waitMs = ((safePcm.length * 1000L) / SAMPLE_RATE) + 22L;
            try {
                Thread.sleep(Math.min(waitMs, 520L));
            } catch (InterruptedException ignored) {
            }
        } catch (Throwable t) {
            StarlightLogger.w("AUDIO", "playPcmBlocking: " + t.getMessage());
        } finally {
            if (track != null) {
                try { track.stop(); } catch (Throwable ignored) {}
                try { track.release(); } catch (Throwable ignored) {}
            }
        }
    }

    private static synchronized short[] getOrSynthesize(String pack, int cue) {
        String key = pack + "_" + cue;
        short[] cached = PCM_CACHE.get(key);
        if (cached != null) return cached;

        short[] generated;
        if (PACK_LEICA_M11.equals(pack)) {
            generated = synthLeicaM11(cue);
        } else if (PACK_LEICA_M6_FILM.equals(pack)) {
            generated = synthLeicaM6(cue);
        } else if (PACK_LEICA_Q3_LEAF.equals(pack)) {
            generated = synthLeicaQ3Leaf(cue);
        } else if (PACK_HASSELBLAD_X2D.equals(pack)) {
            generated = synthHasselbladX2D(cue);
        } else if (PACK_PRO_DSLR.equals(pack)) {
            generated = synthProDslr(cue);
        } else if (PACK_VINTAGE_SLR.equals(pack)) {
            generated = synthVintageSlr(cue);
        } else if (PACK_CINEMA_SLATE.equals(pack)) {
            generated = synthCinemaSlate(cue);
        } else {
            generated = synthStudioOptic(cue);
        }
        PCM_CACHE.put(key, generated);
        return generated;
    }

    // 1. Leica M11: iconic ultra-refined damped brass rangefinder shutter
    private static short[] synthLeicaM11(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 108) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(11012022L);
                // First curtain damped brass release + second curtain tight settle + micro body resonance
                addMechBurst(buf, rng, 0, 12, 235.0, 2150.0, 0.44, 0.16);
                addMechBurst(buf, rng, 26, 14, 195.0, 1680.0, 0.38, 0.12);
                addMechBurst(buf, rng, 46, 26, 360.0, 1140.0, 0.16, 0.06);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return mixNotes(115, new double[][]{
                        {0.0, 44.0, 659.25, 0.24, 0.0},
                        {40.0, 68.0, 987.77, 0.26, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(115, new double[][]{
                        {0.0, 44.0, 987.77, 0.24, 0.0},
                        {40.0, 68.0, 659.25, 0.24, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(70, new double[][]{
                        {0.0, 12.0, 2100.0, 0.20, 1.0},
                        {18.0, 44.0, 2793.83, 0.18, 0.0}
                });
            case CUE_TIMER_TICK:
                return synthBrassDetent(22, 1860.0, 0.24);
            default:
                return synthBrassDetent(18, 1520.0, 0.22);
        }
    }

    // 2. Leica M6: classic horizontal rubberized cloth curtain with rich mechanical cadence
    private static short[] synthLeicaM6(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 155) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(19840601L);
                addMechBurst(buf, rng, 0, 18, 175.0, 1360.0, 0.58, 0.42);
                addMechBurst(buf, rng, 19, 32, 295.0, 2320.0, 0.48, 0.50);
                addMechBurst(buf, rng, 64, 24, 158.0, 1480.0, 0.50, 0.28);
                addMechBurst(buf, rng, 96, 22, 260.0, 920.0, 0.18, 0.12);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return synthApertureDial(98, 520.0, 1880.0, 0.36);
            case CUE_VIDEO_STOP:
                return synthApertureDial(98, 410.0, 1420.0, 0.36);
            case CUE_FOCUS:
                return synthBrassDetent(34, 2180.0, 0.28);
            case CUE_TIMER_TICK:
                return synthBrassDetent(24, 1600.0, 0.26);
            default:
                return synthBrassDetent(20, 1380.0, 0.26);
        }
    }

    // 3. Leica Q3: ultra-discreet, lightning-fast central leaf shutter
    private static short[] synthLeicaQ3Leaf(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 64) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(20230525L);
                addMechBurst(buf, rng, 0, 8, 340.0, 3150.0, 0.32, 0.10);
                addMechBurst(buf, rng, 11, 10, 290.0, 2640.0, 0.26, 0.08);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return mixNotes(95, new double[][]{
                        {0.0, 36.0, 783.99, 0.20, 0.0},
                        {34.0, 56.0, 1174.66, 0.22, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(95, new double[][]{
                        {0.0, 36.0, 1174.66, 0.20, 0.0},
                        {34.0, 56.0, 783.99, 0.20, 0.0}
                });
            case CUE_FOCUS:
                return synthBrassDetent(22, 2960.0, 0.20);
            case CUE_TIMER_TICK:
                return synthBrassDetent(16, 2240.0, 0.18);
            default:
                return synthBrassDetent(14, 1980.0, 0.18);
        }
    }

    // 4. Hasselblad X2D: deep medium-format precision metallic leaf click
    private static short[] synthHasselbladX2D(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 132) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(20220907L);
                addMechBurst(buf, rng, 0, 14, 210.0, 3550.0, 0.56, 0.22);
                addMechBurst(buf, rng, 15, 18, 145.0, 2480.0, 0.46, 0.18);
                addMechBurst(buf, rng, 44, 20, 180.0, 3920.0, 0.50, 0.20);
                addMechBurst(buf, rng, 72, 28, 320.0, 1400.0, 0.18, 0.08);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return synthApertureDial(105, 620.0, 2600.0, 0.40);
            case CUE_VIDEO_STOP:
                return synthApertureDial(105, 480.0, 2000.0, 0.40);
            case CUE_FOCUS:
                return mixNotes(88, new double[][]{
                        {0.0, 14.0, 2637.02, 0.24, 1.0},
                        {22.0, 54.0, 3520.00, 0.22, 0.0}
                });
            case CUE_TIMER_TICK:
                return synthBrassDetent(22, 2480.0, 0.28);
            default:
                return synthBrassDetent(18, 2840.0, 0.26);
        }
    }

    // 5. Pro Full-Frame DSLR: crisp titanium mirror slap + high-speed blade return
    private static short[] synthProDslr(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 185) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(19540903L);
                addMechBurst(buf, rng, 0, 15, 290.0, 3900.0, 0.72, 0.36);
                addMechBurst(buf, rng, 16, 22, 180.0, 4600.0, 0.80, 0.40);
                addMechBurst(buf, rng, 56, 26, 230.0, 3400.0, 0.70, 0.32);
                addMechBurst(buf, rng, 88, 36, 440.0, 1750.0, 0.24, 0.14);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return synthApertureDial(115, 920.0, 3400.0, 0.46);
            case CUE_VIDEO_STOP:
                return synthApertureDial(115, 680.0, 2600.0, 0.46);
            case CUE_FOCUS:
                return mixNotes(105, new double[][]{
                        {0.0, 16.0, 2800.0, 0.34, 1.0},
                        {34.0, 18.0, 3520.0, 0.38, 1.0}
                });
            case CUE_TIMER_TICK:
                return synthBrassDetent(28, 3200.0, 0.36);
            default:
                return synthBrassDetent(22, 3750.0, 0.34);
        }
    }

    // 6. Vintage Film SLR: heavy mechanical mirror slap + 35mm ratchet film advance
    private static short[] synthVintageSlr(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 380) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(19760412L);
                addMechBurst(buf, rng, 0, 26, 118.0, 1420.0, 0.82, 0.54);
                addMechBurst(buf, rng, 22, 34, 340.0, 2850.0, 0.66, 0.48);
                addMechBurst(buf, rng, 78, 30, 165.0, 2100.0, 0.62, 0.42);
                int[] gearTimes = {145, 178, 211, 244, 278};
                double[] gearFreqs = {880.0, 960.0, 1040.0, 1120.0, 740.0};
                for (int i = 0; i < gearTimes.length; i++) {
                    addMechBurst(buf, rng, gearTimes[i], 22, gearFreqs[i], gearFreqs[i] * 3.1, 0.40, 0.44);
                }
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return synthApertureDial(140, 190.0, 1300.0, 0.56);
            case CUE_VIDEO_STOP:
                return synthApertureDial(140, 320.0, 1100.0, 0.56);
            case CUE_FOCUS:
                return synthApertureDial(70, 620.0, 1650.0, 0.48);
            case CUE_TIMER_TICK:
                return synthApertureDial(46, 520.0, 1450.0, 0.44);
            default:
                return synthApertureDial(40, 420.0, 1850.0, 0.48);
        }
    }

    // 7. Studio Optical Reference: clean neutral tactile micro-click
    private static short[] synthStudioOptic(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 92) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(20260401L);
                addMechBurst(buf, rng, 0, 10, 310.0, 2900.0, 0.46, 0.14);
                addMechBurst(buf, rng, 20, 12, 260.0, 2300.0, 0.34, 0.10);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return mixNotes(130, new double[][]{
                        {0.0, 50.0, 880.00, 0.28, 0.0},
                        {48.0, 76.0, 1318.51, 0.30, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(130, new double[][]{
                        {0.0, 50.0, 1318.51, 0.28, 0.0},
                        {48.0, 76.0, 880.00, 0.28, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(82, new double[][]{
                        {0.0, 32.0, 1975.53, 0.22, 0.0},
                        {30.0, 46.0, 2637.02, 0.22, 0.0}
                });
            case CUE_TIMER_TICK:
                return synthBrassDetent(20, 2093.0, 0.24);
            default:
                return synthBrassDetent(16, 2349.32, 0.22);
        }
    }

    // 8. Cinema Tally & Dial: authentic cinema camera tally beep + crisp shutter slate
    private static short[] synthCinemaSlate(int cue) {
        switch (cue) {
            case CUE_SHUTTER: {
                int len = (SAMPLE_RATE * 118) / 1000;
                double[] buf = new double[len];
                Random rng = new Random(24000L);
                addMechBurst(buf, rng, 0, 14, 240.0, 2680.0, 0.56, 0.28);
                addMechBurst(buf, rng, 18, 16, 170.0, 1950.0, 0.48, 0.20);
                return toPcm16(softLimitAndWarm(buf));
            }
            case CUE_VIDEO_START:
                return mixNotes(170, new double[][]{
                        {0.0, 62.0, 1000.0, 0.34, 0.0},
                        {78.0, 84.0, 1500.0, 0.36, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(160, new double[][]{
                        {0.0, 62.0, 1500.0, 0.34, 0.0},
                        {74.0, 78.0, 1000.0, 0.32, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(72, new double[][]{
                        {0.0, 60.0, 2000.0, 0.26, 0.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(52, new double[][]{
                        {0.0, 42.0, 1000.0, 0.28, 0.0}
                });
            default:
                return synthBrassDetent(18, 1800.0, 0.24);
        }
    }

    private static short[] synthBrassDetent(int totalMs, double freq, double amp) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        for (int i = 0; i < len; i++) {
            double t = i / (double) SAMPLE_RATE;
            double p = i / (double) len;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.0005)) * Math.exp(-15.5 * p);
            double s = Math.sin(2.0 * Math.PI * freq * t) * 0.65
                    + Math.sin(2.0 * Math.PI * (freq * 1.48) * t) * 0.35;
            buf[i] = s * env * amp;
        }
        return toPcm16(buf);
    }

    private static short[] synthApertureDial(int totalMs, double bodyHz, double clickHz, double amp) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        Random rng = new Random((long) (bodyHz * 31 + clickHz));
        addMechBurst(buf, rng, 0, Math.min(24, totalMs), bodyHz, clickHz, amp, 0.42);
        if (totalMs > 52) {
            addMechBurst(buf, rng, 34, totalMs - 34, bodyHz * 1.22, clickHz * 1.18, amp * 0.76, 0.32);
        }
        return toPcm16(softLimitAndWarm(buf));
    }

    private static void addMechBurst(double[] buf, Random rng, int startMs, int durMs,
                                     double bodyHz, double clickHz, double amp, double noiseMix) {
        int start = (startMs * SAMPLE_RATE) / 1000;
        int dur = Math.max(1, (durMs * SAMPLE_RATE) / 1000);
        double lp = 0.0;
        for (int i = 0; i < dur && (start + i) < buf.length; i++) {
            double t = i / (double) SAMPLE_RATE;
            double p = i / (double) dur;
            double attack = Math.min(1.0, i / (SAMPLE_RATE * 0.0007));
            double bodyEnv = attack * Math.exp(-10.2 * p);
            double snapEnv = attack * Math.exp(-23.5 * p);
            double white = rng.nextDouble() * 2.0 - 1.0;
            lp = lp * 0.58 + white * 0.42;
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
                double attack = Math.min(1.0, i / (SAMPLE_RATE * 0.0020));
                double env = attack * Math.exp(-5.0 * progress);
                double sample;
                if (wave == 1) {
                    double carrier = Math.sin(2.0 * Math.PI * freq * t);
                    double click = Math.sin(2.0 * Math.PI * (freq * 2.73) * t);
                    sample = (carrier * 0.65 + click * 0.35) * Math.exp(-18.0 * progress);
                } else {
                    double fund = Math.sin(2.0 * Math.PI * freq * t);
                    double h2 = Math.sin(2.0 * Math.PI * (freq * 2.004) * t) * 0.18 * Math.exp(-3.2 * progress);
                    sample = (fund + h2) * env;
                }
                buf[start + i] += sample * amp;
            }
        }
        return toPcm16(softLimitAndWarm(buf));
    }

    private static double[] softLimitAndWarm(double[] buf) {
        double prev = 0.0;
        for (int i = 0; i < buf.length; i++) {
            double warm = buf[i] * 0.88 + prev * 0.12;
            prev = warm;
            buf[i] = Math.tanh(warm * 1.15);
        }
        return buf;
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
