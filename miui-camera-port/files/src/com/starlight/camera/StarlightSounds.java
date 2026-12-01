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
 * Starlight Audio Synthesizer for MIUI Camera 6.1 (Compat20 · ColorOS 17).
 * Provides 6 selectable packs hooked directly into MiuiCameraSound (a0/d6.smali):
 *   - genshin    : Genshin Live (ethereal celesta/harp dialog chimes & Teyvat Kamera shutter)
 *   - mechanical : Pro Mechanical (Leica M / DSLR multi-transient mirror slap, curtain & brass detent)
 *   - sakura     : Sakura Chime (Japanese pentatonic wind-chime harmonics)
 *   - mecha      : Cyber Mecha (crisp anime HUD lock-on servo & electronic shutter)
 *   - crystal    : Crystal (luminous ColorOS glass harp arpeggios)
 *   - stock      : Stock MIUI (passes through to native MIUI OGG audio)
 *
 * Credits: Starlight.
 */
public final class StarlightSounds {
    private static final int SAMPLE_RATE = 44100;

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
            return PACK_GENSHIN;
        }
        String pack = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_SOUND_PACK, PACK_GENSHIN);
        if (pack == null || pack.trim().isEmpty()) {
            return PACK_GENSHIN;
        }
        return pack.toLowerCase(Locale.US);
    }

    public static String packLabel(String pack) {
        if (PACK_GENSHIN.equalsIgnoreCase(pack)) return "Genshin Live (Kamera & Dialog)";
        if (PACK_MECHANICAL.equalsIgnoreCase(pack)) return "Pro Mechanical (Leica / DSLR)";
        if (PACK_SAKURA.equalsIgnoreCase(pack)) return "Sakura Chime (Anime Bell)";
        if (PACK_MECHA.equalsIgnoreCase(pack)) return "Cyber Mecha (Anime HUD)";
        if (PACK_CRYSTAL.equalsIgnoreCase(pack)) return "Crystal (Glass Harp)";
        if (PACK_STOCK.equalsIgnoreCase(pack)) return "Stock MIUI Camera";
        return "Genshin Live (Kamera & Dialog)";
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

    public static void previewPack(Context context, String pack) {
        init(context);
        if (PACK_STOCK.equalsIgnoreCase(pack)) {
            return;
        }
        String target = pack == null ? PACK_GENSHIN : pack.toLowerCase(Locale.US);
        StarlightLogger.i("AUDIO", "Preview sound pack=" + target);
        playCue(target, CUE_SHUTTER);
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
                    Thread.sleep(Math.min(waitMs, 480L));
                } catch (InterruptedException ignored) {
                }
            } catch (Throwable t) {
                StarlightLogger.w("AUDIO", "playCue(" + pack + "," + cue + "): " + t.getMessage());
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
        if (PACK_GENSHIN.equals(pack)) {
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
     * Genshin Live (Teyvat Kamera & Dialog):
     * Airy harp/celesta harmonic triad + twinkling star-wish resonance + warm wooden Kamera click.
     */
    private static short[] synthGenshin(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                // Authentic Teyvat Kamera snap + sparkling E-major celesta bloom (E6-G#6-B6-E7)
                return mixNotes(310, new double[][]{
                        {0.0, 22.0, 820.0, 0.34, 1.0},      // crisp Kamera aperture snap
                        {6.0, 160.0, 659.25, 0.36, 3.0},    // warm E5 harp body
                        {18.0, 180.0, 1318.51, 0.44, 3.0},  // E6 celesta
                        {46.0, 185.0, 1661.22, 0.40, 3.0},  // G#6 bright harp
                        {78.0, 210.0, 1975.53, 0.38, 0.0},  // B6 shimmer
                        {112.0, 190.0, 2637.02, 0.28, 0.0}, // E7 star sparkle
                        {112.0, 150.0, 3951.07, 0.12, 0.0}  // B7 airy overtone
                });
            case CUE_VIDEO_START:
                // Ascending Teyvat quest/dialog accept arpeggio (A5 - C#6 - E6 - A6)
                return mixNotes(290, new double[][]{
                        {0.0, 110.0, 880.00, 0.38, 3.0},
                        {52.0, 130.0, 1108.73, 0.42, 3.0},
                        {104.0, 150.0, 1318.51, 0.44, 3.0},
                        {156.0, 130.0, 1760.00, 0.36, 0.0}
                });
            case CUE_VIDEO_STOP:
                // Soft descending dialog close chime (E6 - B5 - A5)
                return mixNotes(260, new double[][]{
                        {0.0, 120.0, 1318.51, 0.40, 3.0},
                        {64.0, 135.0, 987.77, 0.38, 3.0},
                        {124.0, 130.0, 880.00, 0.36, 0.0}
                });
            case CUE_FOCUS:
                // Crisp Genshin dialog-advance twinkle (B5 -> F#6)
                return mixNotes(180, new double[][]{
                        {0.0, 95.0, 987.77, 0.36, 3.0},
                        {42.0, 130.0, 1479.98, 0.40, 0.0},
                        {42.0, 100.0, 2959.96, 0.14, 0.0}
                });
            case CUE_TIMER_TICK:
                // Delicate lyre pluck tick
                return mixNotes(100, new double[][]{
                        {0.0, 88.0, 1318.51, 0.36, 3.0}
                });
            default: // UI Dialog Click
                // Signature Genshin soft glass-harp UI menu tap
                return mixNotes(95, new double[][]{
                        {0.0, 62.0, 1174.66, 0.30, 3.0},
                        {16.0, 74.0, 1760.00, 0.24, 0.0}
                });
        }
    }

    /**
     * Pro Mechanical (Leica M / Full-Frame DSLR):
     * Realistic multi-stage physical camera mechanics:
     *  - Shutter: Front titanium curtain snap + mirror box thump + rear curtain closure + damped brass resonance.
     *  - UI Click: Crisp knurled aperture ring / shutter-speed dial detent.
     */
    private static short[] synthProMechanical(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return synthDslrShutter(195);
            case CUE_VIDEO_START:
                return synthMechanicalDial(135, 1150.0, 1650.0);
            case CUE_VIDEO_STOP:
                return synthMechanicalDial(135, 1650.0, 920.0);
            case CUE_FOCUS:
                // Dual optical AF motor micro-tick + confirmation pip
                return mixNotes(110, new double[][]{
                        {0.0, 18.0, 2100.0, 0.28, 1.0},
                        {34.0, 22.0, 2650.0, 0.32, 1.0},
                        {38.0, 60.0, 2960.0, 0.22, 0.0}
                });
            case CUE_TIMER_TICK:
                // Mechanical clockwork escapement tick
                return synthMechanicalDial(58, 2200.0, 1850.0);
            default: // UI Click (knurled lens aperture ring click)
                return synthMechanicalDial(42, 2600.0, 1900.0);
        }
    }

    private static short[] synthDslrShutter(int totalMs) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        Random rng = new Random(19540903L); // deterministic Leica M3 seed

        // Stage 1 (0-18ms): Mirror flip low-mid mechanical thump + metallic release latch
        addMechBurst(buf, rng, 0, 18, 195.0, 1850.0, 0.58, 0.32);
        // Stage 2 (14-36ms): First titanium focal-plane curtain crisp metallic snap
        addMechBurst(buf, rng, 14, 24, 520.0, 3400.0, 0.72, 0.46);
        // Stage 3 (58-88ms): Second curtain closure + damped brass body thud
        addMechBurst(buf, rng, 58, 32, 240.0, 2600.0, 0.62, 0.38);
        // Stage 4 (94-165ms): Subtle spring settle / mirror return click
        addMechBurst(buf, rng, 94, 48, 380.0, 1450.0, 0.24, 0.16);

        return toPcm16(buf);
    }

    private static short[] synthMechanicalDial(int totalMs, double f1, double f2) {
        int len = Math.max(1, (SAMPLE_RATE * totalMs) / 1000);
        double[] buf = new double[len];
        Random rng = new Random((long) (f1 * 17 + f2));
        addMechBurst(buf, rng, 0, Math.min(22, totalMs), f1 * 0.35, f1, 0.42, 0.34);
        if (totalMs > 45) {
            addMechBurst(buf, rng, 38, Math.min(28, totalMs - 38), f2 * 0.35, f2, 0.36, 0.24);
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
            lp = lp * 0.58 + white * 0.42; // band-shaped mechanical friction noise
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

    private static short[] synthSakura(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return mixNotes(220, new double[][]{
                        {0.0, 28.0, 980.0, 0.28, 1.0},
                        {8.0, 145.0, 1174.66, 0.48, 0.0},
                        {8.0, 130.0, 2349.32, 0.22, 0.0},
                        {52.0, 165.0, 1760.00, 0.44, 0.0},
                        {52.0, 140.0, 3520.00, 0.16, 0.0}
                });
            case CUE_VIDEO_START:
                return mixNotes(240, new double[][]{
                        {0.0, 110.0, 1046.50, 0.42, 0.0},
                        {65.0, 150.0, 1318.51, 0.46, 0.0},
                        {120.0, 120.0, 1567.98, 0.44, 0.0}
                });
            case CUE_VIDEO_STOP:
                return mixNotes(220, new double[][]{
                        {0.0, 110.0, 1567.98, 0.42, 0.0},
                        {70.0, 145.0, 1046.50, 0.44, 0.0}
                });
            case CUE_FOCUS:
                return mixNotes(160, new double[][]{
                        {0.0, 95.0, 1479.98, 0.38, 0.0},
                        {48.0, 110.0, 2217.46, 0.34, 0.0}
                });
            case CUE_TIMER_TICK:
                return mixNotes(95, new double[][]{{0.0, 80.0, 1760.00, 0.38, 0.0}});
            default:
                return mixNotes(85, new double[][]{
                        {0.0, 72.0, 1567.98, 0.30, 0.0},
                        {0.0, 55.0, 3135.96, 0.14, 0.0}
                });
        }
    }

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
                return mixNotes(70, new double[][]{{0.0, 55.0, 1480.0, 0.38, 2.0}});
            default:
                return mixNotes(60, new double[][]{{0.0, 48.0, 1920.0, 0.28, 2.0}});
        }
    }

    private static short[] synthCrystal(int cue) {
        switch (cue) {
            case CUE_SHUTTER:
                return mixNotes(240, new double[][]{
                        {0.0, 140.0, 1318.51, 0.42, 0.0},
                        {36.0, 160.0, 1975.53, 0.42, 0.0},
                        {74.0, 160.0, 2637.02, 0.36, 0.0},
                        {74.0, 130.0, 3951.07, 0.14, 0.0}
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
                return mixNotes(90, new double[][]{{0.0, 75.0, 2349.32, 0.34, 0.0}});
            default:
                return mixNotes(75, new double[][]{
                        {0.0, 62.0, 2093.00, 0.26, 0.0},
                        {18.0, 50.0, 2637.02, 0.18, 0.0}
                });
        }
    }

    /**
     * waveType: 0=bell sine, 1=click transient, 2=cyber triangle, 3=celesta/harp pluck.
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
                double attack = Math.min(1.0, i / (SAMPLE_RATE * 0.003));
                double env = attack * Math.exp(-5.0 * progress);
                double sample;
                if (wave == 1) {
                    double carrier = Math.sin(2.0 * Math.PI * freq * t);
                    double click = Math.sin(2.0 * Math.PI * (freq * 2.73) * t);
                    sample = (carrier * 0.65 + click * 0.35) * Math.exp(-18.0 * progress);
                } else if (wave == 2) {
                    double phase = (freq * t) % 1.0;
                    double tri = 4.0 * Math.abs(phase - 0.5) - 1.0;
                    double over = Math.sin(2.0 * Math.PI * freq * 2.0 * t) * 0.22;
                    sample = (tri * 0.78 + over) * env;
                } else if (wave == 3) {
                    // Ethereal Genshin harp/celesta harmonic envelope
                    double f1 = Math.sin(2.0 * Math.PI * freq * t);
                    double f2 = Math.sin(2.0 * Math.PI * (freq * 2.0) * t) * 0.28 * Math.exp(-3.5 * progress);
                    double f3 = Math.sin(2.0 * Math.PI * (freq * 3.0) * t) * 0.12 * Math.exp(-6.5 * progress);
                    sample = (f1 + f2 + f3) * attack * Math.exp(-4.2 * progress);
                } else {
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
