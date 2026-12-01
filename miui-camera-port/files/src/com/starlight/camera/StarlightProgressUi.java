package com.starlight.camera;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Method;

/**
 * Unified Live Upscaling Notification + ColorOS 17 Liquid Glass On-Screen Processing Ring.
 * Shows real-time GPU/Lanczos3 photo & video upscaling progress both inside the camera
 * viewfinder (non-blocking circular glass ring + stage readout) and in the Android
 * notification shade with an ongoing progress bar.
 * Credits: Starlight.
 */
final class StarlightProgressUi {
    private static final String TAG = "StarlightProgressUi";
    private static final String CHANNEL_ID = "starlight_upscale_progress";
    private static final int NOTIF_ID = 0x5A19;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static LinearLayout sCapsule;
    private static RingProgressView sRing;
    private static TextView sTitle;
    private static TextView sDetail;
    private static Runnable sHideTask;

    private StarlightProgressUi() {
    }

    static LinearLayout createOverlayView(Activity activity) {
        LinearLayout box = new LinearLayout(activity);
        box.setTag("starlight_processing_capsule");
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(
                StarlightGlass.dp(activity, 12),
                StarlightGlass.dp(activity, 7),
                StarlightGlass.dp(activity, 14),
                StarlightGlass.dp(activity, 7));
        box.setBackground(StarlightGlass.makeGlassBg(
                activity, StarlightGlass.dp(activity, 20), 0xE2101D2D, 0xCC070F19, 0x7CE0FF));
        box.setElevation(StarlightGlass.dp(activity, 8));
        box.setVisibility(View.GONE);
        box.setAlpha(0f);

        RingProgressView ring = new RingProgressView(activity);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                StarlightGlass.dp(activity, 28), StarlightGlass.dp(activity, 28));
        rLp.rightMargin = StarlightGlass.dp(activity, 10);
        box.addView(ring, rLp);

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(activity);
        title.setTextColor(0xFFF3F9FF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine(true);

        TextView detail = new TextView(activity);
        detail.setTextColor(0xCC9EDBFF);
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f);
        detail.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        try {
            detail.setFontFeatureSettings("tnum");
        } catch (Throwable ignored) {
        }
        detail.setSingleLine(true);

        textCol.addView(title);
        textCol.addView(detail);
        box.addView(textCol);

        sCapsule = box;
        sRing = ring;
        sTitle = title;
        sDetail = detail;
        return box;
    }

    static FrameLayout.LayoutParams createLayoutParams(Activity activity, int topMarginPx) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = topMarginPx;
        return lp;
    }

    static void updateTopMargin(int topMarginPx) {
        LinearLayout cap = sCapsule;
        if (cap != null && cap.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cap.getLayoutParams();
            if (lp.topMargin != topMarginPx) {
                lp.topMargin = topMarginPx;
                cap.setLayoutParams(lp);
            }
        }
    }

    static void destroy() {
        sCapsule = null;
        sRing = null;
        sTitle = null;
        sDetail = null;
    }

    static void update(final Context context, final String title, final String detail,
                       final int percent, final boolean gpuActive) {
        final int clamped = Math.max(0, Math.min(100, percent));
        final String fullTitle = title + (gpuActive ? " \u00b7 GPU" : " \u00b7 CPU");

        // 1. Update on-screen ColorOS 17 Liquid Glass processing ring
        MAIN.post(() -> {
            if (sHideTask != null) {
                MAIN.removeCallbacks(sHideTask);
                sHideTask = null;
            }
            if (sCapsule != null && sRing != null && sTitle != null && sDetail != null) {
                sTitle.setText(fullTitle);
                sDetail.setText(detail + " \u00b7 " + clamped + "%");
                sRing.setProgress(clamped, gpuActive ? 0xFF7CE0FF : 0xFFFFD180);
                if (sCapsule.getVisibility() != View.VISIBLE) {
                    sCapsule.setVisibility(View.VISIBLE);
                    sCapsule.setScaleX(0.92f);
                    sCapsule.setScaleY(0.92f);
                    sCapsule.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(200)
                            .setInterpolator(new OvershootInterpolator(1.3f))
                            .start();
                }
            }
        });

        // 2. Post/update live Android progress notification (if enabled in Settings)
        if (context != null && StarlightGlass.prefs(context).getBoolean(StarlightGlass.KEY_LIVE_NOTIF, true)) {
            postNotification(context, fullTitle, detail + " (" + clamped + "%)", clamped, true);
            invokeLegacyNotifier(context, fullTitle + " \u00b7 " + detail, clamped);
        }
    }

    static void complete(final Context context, final String summary) {
        MAIN.post(() -> {
            if (sCapsule != null && sRing != null && sTitle != null && sDetail != null) {
                sTitle.setText("StarUpscale Complete");
                sDetail.setText(summary);
                sRing.setProgress(100, 0xFF69F0AE);
                sHideTask = () -> hideOverlayNow();
                MAIN.postDelayed(sHideTask, 2200L);
            }
        });
        if (context != null) {
            if (StarlightGlass.prefs(context).getBoolean(StarlightGlass.KEY_LIVE_NOTIF, true)) {
                postNotification(context, "StarUpscale Complete", summary, 100, false);
                MAIN.postDelayed(() -> cancelNotification(context), 4500L);
            } else {
                cancelNotification(context);
            }
            stopLegacyNotifier(context);
            StarlightSounds.playCompleteChime(context);
        }
    }

    static void dismiss(final Context context) {
        MAIN.post(StarlightProgressUi::hideOverlayNow);
        if (context != null) {
            cancelNotification(context);
            stopLegacyNotifier(context);
        }
    }

    private static void hideOverlayNow() {
        LinearLayout cap = sCapsule;
        if (cap != null && cap.getVisibility() == View.VISIBLE) {
            cap.animate()
                    .alpha(0f)
                    .scaleX(0.94f)
                    .scaleY(0.94f)
                    .setDuration(180)
                    .withEndAction(() -> {
                        if (sCapsule != null) {
                            sCapsule.setVisibility(View.GONE);
                        }
                    }).start();
        }
    }

    private static void ensureChannel(Context context, NotificationManager nm) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Starlight Upscaling Progress",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Live progress while Starlight GPU upscales photos and videos");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    private static void postNotification(Context context, String title, String text,
                                         int percent, boolean ongoing) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            ensureChannel(context, nm);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(context, CHANNEL_ID)
                    : new Notification.Builder(context);
            b.setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setOnlyAlertOnce(true)
                    .setOngoing(ongoing);
            if (ongoing) {
                b.setProgress(100, percent, percent <= 5);
            } else {
                b.setProgress(0, 0, false).setAutoCancel(true);
            }
            nm.notify(NOTIF_ID, b.build());
        } catch (Throwable t) {
            Log.w(TAG, "postNotification: " + t.getMessage());
        }
    }

    private static void cancelNotification(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(NOTIF_ID);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void invokeLegacyNotifier(Context context, String text, int pct) {
        try {
            Class<?> cls = Class.forName("com.starlight.camera.StarlightProgressNotifier");
            Method m = cls.getMethod("update", Context.class, String.class, int.class);
            m.invoke(null, context, text, pct);
        } catch (Throwable ignored) {
        }
    }

    private static void stopLegacyNotifier(Context context) {
        try {
            Class<?> cls = Class.forName("com.starlight.camera.StarlightProgressNotifier");
            Method m = cls.getMethod("stop", Context.class);
            m.invoke(null, context);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Luminous circular sweep progress ring for the ColorOS 17 Liquid Glass processing pill.
     */
    private static final class RingProgressView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private int progress = 0;

        RingProgressView(Context context) {
            super(context);
            float d = context.getResources().getDisplayMetrics().density;
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(2.6f * d);
            trackPaint.setColor(0x38FFFFFF);

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeWidth(2.8f * d);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setColor(0xFF7CE0FF);

            textPaint.setColor(0xFFF3F9FF);
            textPaint.setTextSize(8.2f * d);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        void setProgress(int pct, int accentColor) {
            this.progress = Math.max(0, Math.min(100, pct));
            arcPaint.setColor(accentColor);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float pad = arcPaint.getStrokeWidth() * 0.7f;
            oval.set(pad, pad, getWidth() - pad, getHeight() - pad);
            canvas.drawArc(oval, 0f, 360f, false, trackPaint);
            float sweep = Math.max(18f, (progress / 100f) * 360f);
            canvas.drawArc(oval, -90f, sweep, false, arcPaint);
            float cy = (getHeight() * 0.5f) - ((textPaint.descent() + textPaint.ascent()) * 0.5f);
            canvas.drawText(String.valueOf(progress), getWidth() * 0.5f, cy, textPaint);
        }
    }
}
