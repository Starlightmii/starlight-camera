package com.starlight.camera;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Starlight Anime UI & Shutter Sound Engine for MIUI Camera 6.1 (ColorOS 17).
 * Provides 4 selectable packs:
 *   - sakura  : Sakura Chime (delicate pentatonic wind-chime harmonics)
 *   - mecha   : Cyber Mecha  (crisp anime HUD lock-on servo & electronic shutter)
 *   - crystal : Crystal      (luminous glass harp arpeggios & shimmer)
 *   - stock   : Stock MIUI   (passes directly through to native MIUI OGG audio)
 *
 * Hooked directly into MiuiCameraSound (a0/d6.smali) for zero-bloat synthesized audio.
 * Credits: Starlight.
 */
public final class StarlightSounds {
    private static final String TAG = "StarlightSounds";
    private static final int SAMPLE_RATE = 44100;

    public static final String PACK_STOCK = "stock";
    public static final String PACK_SAKURA = "sakura";
    public static final String PACK_MECHA = "mecha";
    public static final String PACK_CRYSTAL = "crystal";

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
            return PACK_SAKURA;
        }
        String pack = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_SOUND_PACK, PACK_SAKURA);
        if (pack == null || pack.trim().isEmpty()) {
            return PACK_SAKURA;
        }
        return pack.toLowerCase(Locale.US);
    }

    public static String packLabel(String pack) {
        if (PACK_MECHA.equalsIgnoreCase(pack)) return "Cyber Mecha (Anime HUD)";
        if (PACK_CRYSTAL.equalsIgnoreCase(pack)) return "Crystal (Glass Harp)";
        if (PACK_STOCK.equalsIgnoreCase(pack)) return "Stock MIUI Camera";
        return "Sakura Chime (Anime Bell)";
    }

    /**
     * Hooked from MIUI's MiuiCameraSound (a0/d6.smali -> i(FI)V).
     * Returns true if Starlight synthesized anime audio handled the cue;
     * returns false for "stock" so MIUI plays its original OGG sound.
     */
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

    public static void previewPack(Context context, String pack) {
        init(context);
        if (PACK_STOCK.equalsIgnoreCase(pack)) {
            return;
        }
        playCue(pack == null ? PACK_SAKURA : pack.toLowerCase(Locale.US), CUE_SHUTTER);
    }

    private static int mapMiuiSoundId(int miuiSoundId) {
        // Standard MIUI MiuiCameraSound IDs:
        // 0 = SHUTTER_CLICK, 1 = FOCUS_COMPLETE, 2 = START_VIDEO_RECORDING,
        // 3 = STOP_VIDEO_RECORDING, 4 = FAST_BURST, 5 = SHUTTER_DELAY / TIMER, 6+ = UI/misc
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
        AUDIO_EXEC.execute(() -> {
            AudioTrack track = null;
            try {
                short[] pcm = getOrSynthesize(pack, cue);
                if (pcm == null || pcm.length == 0) {
                    return;
                }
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
                long waitMs = (long) ((pcm.length * 1000L) / SAMPLE_RATE) + 35L;
                try {
                    Thread.sleep(Math.min(waitMs, 420L));
                } catch (InterruptedException ignored) {
                }
            } catch (Throwable t) {
                Log.w(TAG, "playCue: " + t.getMessage());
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
        });
    }

    private static synchronized short[] getOrSynthesize(String pack, int cue) {
        String key = pack + "_" + cue;
        short[] cached = PCM_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        short[] generated;
        if (PACK_MECHA.equals(pack)) {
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
     * Sakura Chime: Japanese furin wind-chime pentatonic harmonics (D6 - F#6 - A6 - D7).
     */
    private static short[] synthSakura(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                // Delicate shutter click + sparkling double pentatonic chime
                return mixNotes(220, new double[][]{
                        {0.0, 28.0, 980.0, 0.28, 1.0},     // soft mechanical click transient
                        {8.0, 145.0, 1174.66, 0.48, 0.0},  // D6 bell
                        {8.0, 130.0, 2349.32, 0.22, 0.0},  // D7 shimmer overtone
                        {52.0, 165.0, 1760.00, 0.44, 0.0}, // A6 bright bloom
                        {52.0, 140.0, 3520.00, 0.16, 0.0}  // A7 sparkle
                });
            case CUE_VIDEO_START:
                return mixNotes(240, new double[][]{
                        {0.0, 110.0, 1046.50, 0.42, 0.0},  // C6
                        {65.0, 150.0, 1318.51, 0.46, 0.0}, // E6
                        {120.0, 120.0, 1567.98, 0.44, 0.0} // G6
                });
            case CUE_VIDEO_STOP:
                return mixNotes(220, new double[][]{
                        {0.0, 110.0, 1567.98, 0.42, 0.0},  // G6
                        {70.0, 145.0, 1046.50, 0.44, 0.0}  // C6
                });
            case CUE_FOCUS:
                return mixNotes(160, new double[][]{
                        {0.0, 95.0, 1479.98, 0.38, 0.0},   // F#6
                        {48.0, 110.0, 2217.46, 0.34, 0.0}  // C#7
                });
            case CUE_TIMER_TICK:
                return mixNotes(95, new double[][]{
                        {0.0, 80.0, 1760.00, 0.38, 0.0}
                });
            default: // UI Click
                return mixNotes(85, new double[][]{
                        {0.0, 72.0, 1567.98, 0.30, 0.0},
                        {0.0, 55.0, 3135.96, 0.14, 0.0}
                });
        }
    }

    /**
     * Cyber Mecha: crisp anime tactical visor lock-on & futuristic camera shutter snap.
     */
    private static short[] synthMecha(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return synthSweepAndChirp(185, 1950.0, 620.0, 2400.0, 0.55);
            case CUE_VIDEO_START:
                return mixNotes(200, new double[][]{
                        {0.0, 65.0, 880.0, 0.40, 2.0},
                        {55.0, 75.0, 1320.0, 0.44, 2.0},
                        {115.0, 85.0, 1760.0, 0.48, 2.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(190, new double[][]{
                        {0.0, 75.0, 1320.0, 0.42, 2.0},
                        {65.0, 115.0, 660.0, 0.42, 2.0}
                });
            case CUE_FOCUS:
                return mixNotes(120, new double[][]{
                        {0.0, 48.0, 1680.0, 0.36, 2.0},
                        {46.0, 65.0, 2240.0, 0.38, 2.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(70, new double[][]{
                        {0.0, 55.0, 1480.0, 0.38, 2.0}
                });
            default:
                return mixNotes(60, new double[][]{
                        {0.0, 48.0, 1920.0, 0.28, 2.0}
                });
        }
    }

    /**
     * Crystal: translucent ColorOS glass harp arpeggios & soft ice shimmer.
     */
    private static short[] synthCrystal(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return mixNotes(240, new double[][]{
                        {0.0, 140.0, 1318.51, 0.42, 0.0},  // E6
                        {36.0, 160.0, 1975.53, 0.42, 0.0}, // B6
                        {74.0, 160.0, 2637.02, 0.36, 0.0}, // E7
                        {74.0, 130.0, 3951.07, 0.14, 0.0}  // B7
                });
            case CUE_VIDEO_START:
                return mixNotes(220, new double[][]{
                        {0.0, 115.0, 1174.66, 0.40, 0.0},
                        {60.0, 150.0, 1760.00, 0.45, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(210, new double[][]{
                        {0.0, 110.0, 1760.00, 0.40, 0.0},
                        {60.0, 140.0, 1174.66, 0.42, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(140, new double[][]{
                        {0.0, 110.0, 2093.00, 0.36, 0.0},
                        {35.0, 100.0, 2637.02, 0.30, 0.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(90, new double[][]{
                        {0.0, 75.0, 2349.32, 0.34, 0.0}
                });
            default:
                return mixNotes(75, new double[][]{
                        {0.0, 62.0, 2093.00, 0.26, 0.0},
                        {18.0, 50.0, 2637.02, 0.18, 0.0}
                });
        }
    }

    /**
     * Notes tuple: {startMs, durMs, freqHz, amp, waveType (0=sine bell, 1=click noise, 2=soft triangle-synth)}.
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
                // Smooth 3ms attack + exponential decay
                double attack = Math.min(1.0, i / (SAMPLE_RATE * 0.003));
                double env = attack * Math.exp(-5.2 * progress);
                double sample;
                if (wave == 1) {
                    // Crisp damped mechanical shutter transient
                    double carrier = Math.sin(2.0 * Math.PI * freq * t);
                    double click = Math.sin(2.0 * Math.PI * (freq * 2.73) * t);
                    sample = (carrier * 0.65 + click * 0.35) * Math.exp(-18.0 * progress);
                } else if (wave == 2) {
                    // Soft cyber triangle + harmonic
                    double phase = (freq * t) % 1.0;
                    double tri = 4.0 * Math.abs(phase - 0.5) - 1.0;
                    double over = Math.sin(2.0 * Math.PI * freq * 2.0 * t) * 0.22;
                    sample = (tri * 0.78 + over) * env;
                } else {
                    // Pure bell sine + subtle 2nd harmonic
                    double fund = Math.sin(2.0 * Math.PI * freq * t);
                    double h2 = Math.sin(2.0 * Math.PI * (freq * 2.003) * t) * 0.18 * Math.exp(-3.0 * progress);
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
        int sweepLen = (int) (SAMPLE_RATE * 0.055);
        double phase = 0.0;
        for (int i = 0; i < sweepLen && i < len; i++) {
            double p = i / (double) sweepLen;
            double f = fStart + (fEnd - fStart) * p;
            phase += 2.0 * Math.PI * f / SAMPLE_RATE;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.002)) * Math.exp(-4.5 * p);
            buf[i] += Math.sin(phase) * env * amp;
        }
        int chirpStart = (int) (SAMPLE_RATE * 0.060);
        int chirpLen = (int) (SAMPLE_RATE * 0.110);
        for (int i = 0; i < chirpLen && (chirpStart + i) < len; i++) {
            double p = i / (double) chirpLen;
            double t = i / (double) SAMPLE_RATE;
            double env = Math.min(1.0, i / (SAMPLE_RATE * 0.002)) * Math.exp(-6.0 * p);
            double s = Math.sin(2.0 * Math.PI * fChirp * t) * 0.7
                    + Math.sin(2.0 * Math.PI * (fChirp * 1.5) * t) * 0.3;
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
