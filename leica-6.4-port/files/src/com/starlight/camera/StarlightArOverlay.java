package com.starlight.camera;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Starlight Optional AR Face Props & Draggable Emoji Sticker Overlay for Xiaomi Leica Camera v6.4.
 *
 * Pure Stock UI Design:
 * - Hidden by default (KEY_AR_ENABLED = false); zero views attached until enabled from Core Settings.
 * - Configured cleanly from Core Settings (toggle AR on/off, pick Face Prop, add/clear Emoji Stickers).
 * - When active on the viewfinder, props & stickers can be freely dragged with zero interference to
 *   stock Leica tap-to-focus or swipe gestures, and are composited onto captured photos.
 *
 * Credits: Starlight.
 */
public final class StarlightArOverlay {
    public static final int PROP_NONE = 0;
    public static final int PROP_AVIATOR = 1;
    public static final int PROP_CYBER_VISOR = 2;
    public static final int PROP_CROWN = 3;
    public static final int PROP_STAR_HALO = 4;
    public static final int PROP_ANIME_EARS = 5;

    public static final String[] PROP_LABELS = {
            "None (Off)", "Aviator Glasses", "Cyber Visor", "Gold Crown", "Star Halo", "Anime Ears"
    };

    public static final String[] EMOJI_PALETTE = {
            "\u2728", "\ud83d\udd25", "\u2764\ufe0f", "\u2b50", "\ud83d\udcf8",
            "\ud83d\ude0e", "\ud83d\udc51", "\ud83c\udf38", "\u26a1", "\ud83c\udfac"
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final class StickerItem {
        final String emoji;
        float normX;
        float normY;
        float scale = 1.0f;

        StickerItem(String emoji, float nx, float ny) {
            this.emoji = emoji;
            this.normX = nx;
            this.normY = ny;
        }
    }

    private static volatile boolean sEnabled = false;
    private static volatile int sActiveProp = PROP_NONE;
    private static volatile float sPropNormX = 0.50f;
    private static volatile float sPropNormY = 0.38f;
    private static volatile float sPropScale = 1.0f;
    private static final List<StickerItem> sStickers = new ArrayList<>();

    private static ArCanvasView sCanvasView;

    private StarlightArOverlay() {
    }

    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return sEnabled;
        return StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_AR_ENABLED, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        sEnabled = enabled;
        if (ctx != null) {
            StarlightGlass.prefs(ctx).edit().putBoolean(StarlightGlass.KEY_AR_ENABLED, enabled).apply();
        }
        syncUi(ctx);
    }

    public static int getActiveProp(Context ctx) {
        if (ctx == null) return sActiveProp;
        int saved = StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_AR_PROP, PROP_NONE);
        return (saved >= 0 && saved < PROP_LABELS.length) ? saved : PROP_NONE;
    }

    public static void setActiveProp(Context ctx, int propId) {
        int clamped = (propId >= 0 && propId < PROP_LABELS.length) ? propId : PROP_NONE;
        sActiveProp = clamped;
        sPropNormX = 0.50f;
        sPropNormY = 0.38f;
        if (ctx != null) {
            StarlightGlass.prefs(ctx).edit()
                    .putInt(StarlightGlass.KEY_AR_PROP, clamped)
                    .putBoolean(StarlightGlass.KEY_AR_ENABLED, clamped != PROP_NONE || stickerCount() > 0 || isEnabled(ctx))
                    .apply();
        }
        sEnabled = ctx == null ? (clamped != PROP_NONE || stickerCount() > 0) : isEnabled(ctx);
        syncUi(ctx);
    }

    public static void addSticker(Context ctx, String emoji) {
        if (emoji == null || emoji.isEmpty()) return;
        synchronized (sStickers) {
            if (sStickers.size() >= 8) {
                sStickers.remove(0);
            }
            float offset = (sStickers.size() % 4) * 0.06f;
            sStickers.add(new StickerItem(emoji, 0.35f + offset, 0.45f + offset * 0.5f));
        }
        sEnabled = true;
        if (ctx != null) {
            StarlightGlass.prefs(ctx).edit().putBoolean(StarlightGlass.KEY_AR_ENABLED, true).apply();
        }
        syncUi(ctx);
    }

    public static int stickerCount() {
        synchronized (sStickers) {
            return sStickers.size();
        }
    }

    public static void clearAll(Context ctx) {
        sActiveProp = PROP_NONE;
        synchronized (sStickers) {
            sStickers.clear();
        }
        if (ctx != null) {
            StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_AR_PROP, PROP_NONE).apply();
        }
        syncUi(ctx);
    }

    public static boolean hasActiveElements() {
        if (!sEnabled) return false;
        synchronized (sStickers) {
            return sActiveProp != PROP_NONE || !sStickers.isEmpty();
        }
    }

    static String activeSummary(Context ctx) {
        if (!isEnabled(ctx)) {
            return "Off (hidden on viewfinder)";
        }
        int prop = getActiveProp(ctx);
        int count = stickerCount();
        String propTxt = prop == PROP_NONE ? "No prop" : PROP_LABELS[prop];
        return propTxt + " \u00b7 " + count + (count == 1 ? " sticker" : " stickers");
    }

    static void syncFromPrefs(Context ctx) {
        if (ctx == null) return;
        sEnabled = isEnabled(ctx);
        sActiveProp = getActiveProp(ctx);
        syncUi(ctx);
    }

    static void ensureAttached(Activity activity, FrameLayout host) {
        if (activity == null || host == null) return;
        sEnabled = isEnabled(activity);
        sActiveProp = getActiveProp(activity);
        if (!sEnabled) {
            if (sCanvasView != null) {
                sCanvasView.setVisibility(View.GONE);
            }
            return;
        }
        if (sCanvasView == null || sCanvasView.getParent() != host) {
            if (sCanvasView != null && sCanvasView.getParent() instanceof ViewGroup) {
                ((ViewGroup) sCanvasView.getParent()).removeView(sCanvasView);
            }
            ArCanvasView canvasView = new ArCanvasView(activity);
            canvasView.setTag("starlight_ar_canvas");
            host.addView(canvasView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sCanvasView = canvasView;
        }
        sCanvasView.setVisibility(View.VISIBLE);
        sCanvasView.invalidate();
    }

    private static void syncUi(Context ctx) {
        MAIN.post(() -> {
            if (sEnabled) {
                Activity act = StarlightGlass.currentActivity();
                if (act != null && !act.isFinishing()) {
                    View raw = act.findViewById(android.R.id.content);
                    if (raw instanceof FrameLayout) {
                        ensureAttached(act, (FrameLayout) raw);
                    }
                }
            }
            if (sCanvasView != null) {
                sCanvasView.setVisibility(sEnabled ? View.VISIBLE : View.GONE);
                sCanvasView.invalidate();
            }
        });
    }

    static void destroy() {
        sCanvasView = null;
    }

    /**
     * Composites active AR props & draggable stickers onto a newly saved JPEG MediaStore photo.
     */
    public static void compositeOntoPhotoUri(Context ctx, Uri uri) {
        if (ctx == null || uri == null || !hasActiveElements()) {
            return;
        }
        try {
            ContentResolver cr = ctx.getContentResolver();
            Bitmap src;
            try (InputStream is = cr.openInputStream(uri)) {
                if (is == null) return;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inMutable = true;
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                src = BitmapFactory.decodeStream(is, null, opts);
            }
            if (src == null) return;
            Bitmap mutable = src.isMutable() ? src : src.copy(Bitmap.Config.ARGB_8888, true);
            if (mutable != src) src.recycle();
            if (mutable == null) return;

            Canvas c = new Canvas(mutable);
            drawArElements(c, mutable.getWidth(), mutable.getHeight());
            try (OutputStream os = cr.openOutputStream(uri, "w")) {
                if (os != null) {
                    mutable.compress(Bitmap.CompressFormat.JPEG, 95, os);
                    os.flush();
                }
            }
            mutable.recycle();
            StarlightLogger.i("AR", "Composited active AR/Stickers onto captured photo");
        } catch (Throwable t) {
            StarlightLogger.w("AR", "compositeOntoPhotoUri: " + t.getMessage());
        }
    }

    private static void drawArElements(Canvas canvas, float w, float h) {
        if (!sEnabled || w <= 0f || h <= 0f) return;
        float unit = Math.min(w, h);
        if (sActiveProp != PROP_NONE) {
            drawProp(canvas, sActiveProp, sPropNormX * w, sPropNormY * h, unit * 0.24f * sPropScale);
        }
        synchronized (sStickers) {
            if (!sStickers.isEmpty()) {
                Paint emojiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                emojiPaint.setTextAlign(Paint.Align.CENTER);
                for (StickerItem st : sStickers) {
                    emojiPaint.setTextSize(unit * 0.14f * st.scale);
                    Paint.FontMetrics fm = emojiPaint.getFontMetrics();
                    float cy = st.normY * h - (fm.ascent + fm.descent) * 0.5f;
                    canvas.drawText(st.emoji, st.normX * w, cy, emojiPaint);
                }
            }
        }
    }

    private static void drawProp(Canvas canvas, int propId, float cx, float cy, float size) {
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(4f, size * 0.045f));

        if (propId == PROP_AVIATOR) {
            float lensW = size * 0.72f;
            float lensH = size * 0.52f;
            float gap = size * 0.12f;
            fill.setColor(0xBB101828);
            stroke.setColor(0xFFE5C158);
            RectF left = new RectF(cx - gap - lensW, cy - lensH * 0.5f, cx - gap, cy + lensH * 0.5f);
            RectF right = new RectF(cx + gap, cy - lensH * 0.5f, cx + gap + lensW, cy + lensH * 0.5f);
            canvas.drawRoundRect(left, lensH * 0.42f, lensH * 0.42f, fill);
            canvas.drawRoundRect(right, lensH * 0.42f, lensH * 0.42f, fill);
            canvas.drawRoundRect(left, lensH * 0.42f, lensH * 0.42f, stroke);
            canvas.drawRoundRect(right, lensH * 0.42f, lensH * 0.42f, stroke);
            canvas.drawLine(cx - gap, cy - lensH * 0.25f, cx + gap, cy - lensH * 0.25f, stroke);
        } else if (propId == PROP_CYBER_VISOR) {
            RectF visor = new RectF(cx - size * 0.92f, cy - size * 0.26f, cx + size * 0.92f, cy + size * 0.26f);
            fill.setShader(new LinearGradient(visor.left, visor.top, visor.right, visor.bottom,
                    0xCC06B6D4, 0xCCEC4899, Shader.TileMode.CLAMP));
            stroke.setColor(0xFF7CE0FF);
            canvas.drawRoundRect(visor, size * 0.16f, size * 0.16f, fill);
            canvas.drawRoundRect(visor, size * 0.16f, size * 0.16f, stroke);
        } else if (propId == PROP_CROWN) {
            Path p = new Path();
            float bw = size * 0.85f;
            float bh = size * 0.55f;
            p.moveTo(cx - bw, cy + bh * 0.5f);
            p.lineTo(cx - bw * 0.85f, cy - bh * 0.45f);
            p.lineTo(cx - bw * 0.35f, cy + bh * 0.05f);
            p.lineTo(cx, cy - bh * 0.65f);
            p.lineTo(cx + bw * 0.35f, cy + bh * 0.05f);
            p.lineTo(cx + bw * 0.85f, cy - bh * 0.45f);
            p.lineTo(cx + bw, cy + bh * 0.5f);
            p.close();
            fill.setColor(0xFFF59E0B);
            stroke.setColor(0xFFFFF3C4);
            canvas.drawPath(p, fill);
            canvas.drawPath(p, stroke);
        } else if (propId == PROP_STAR_HALO) {
            stroke.setColor(0xFF7CE0FF);
            stroke.setStrokeWidth(Math.max(5f, size * 0.055f));
            RectF halo = new RectF(cx - size * 0.85f, cy - size * 0.24f, cx + size * 0.85f, cy + size * 0.24f);
            canvas.drawOval(halo, stroke);
            fill.setColor(0xFFFFFFFF);
            canvas.drawCircle(cx, cy - size * 0.24f, size * 0.07f, fill);
        } else if (propId == PROP_ANIME_EARS) {
            fill.setColor(0xFF1A1A22);
            stroke.setColor(0xFFFF88B8);
            Path left = new Path();
            left.moveTo(cx - size * 0.85f, cy + size * 0.2f);
            left.lineTo(cx - size * 0.62f, cy - size * 0.65f);
            left.lineTo(cx - size * 0.18f, cy + size * 0.05f);
            left.close();
            Path right = new Path();
            right.moveTo(cx + size * 0.85f, cy + size * 0.2f);
            right.lineTo(cx + size * 0.62f, cy - size * 0.65f);
            right.lineTo(cx + size * 0.18f, cy + size * 0.05f);
            right.close();
            canvas.drawPath(left, fill);
            canvas.drawPath(left, stroke);
            canvas.drawPath(right, fill);
            canvas.drawPath(right, stroke);
        }
    }

    private static final class ArCanvasView extends View {
        private int dragStickerIdx = -1;
        private boolean draggingProp = false;

        ArCanvasView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            drawArElements(canvas, getWidth(), getHeight());
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!hasActiveElements()) {
                return false;
            }
            float w = Math.max(1f, getWidth());
            float h = Math.max(1f, getHeight());
            float x = event.getX();
            float y = event.getY();
            float hitR = Math.min(w, h) * 0.14f;

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragStickerIdx = -1;
                    draggingProp = false;
                    synchronized (sStickers) {
                        for (int i = sStickers.size() - 1; i >= 0; i--) {
                            StickerItem st = sStickers.get(i);
                            if (Math.hypot(x - st.normX * w, y - st.normY * h) <= hitR) {
                                dragStickerIdx = i;
                                return true;
                            }
                        }
                    }
                    if (sActiveProp != PROP_NONE && Math.hypot(x - sPropNormX * w, y - sPropNormY * h) <= hitR * 1.4f) {
                        draggingProp = true;
                        return true;
                    }
                    return false;

                case MotionEvent.ACTION_MOVE:
                    if (dragStickerIdx >= 0) {
                        synchronized (sStickers) {
                            if (dragStickerIdx < sStickers.size()) {
                                StickerItem st = sStickers.get(dragStickerIdx);
                                st.normX = Math.max(0.06f, Math.min(0.94f, x / w));
                                st.normY = Math.max(0.10f, Math.min(0.86f, y / h));
                            }
                        }
                        invalidate();
                        return true;
                    }
                    if (draggingProp) {
                        sPropNormX = Math.max(0.10f, Math.min(0.90f, x / w));
                        sPropNormY = Math.max(0.12f, Math.min(0.82f, y / h));
                        invalidate();
                        return true;
                    }
                    return false;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    boolean wasDragging = draggingProp || dragStickerIdx >= 0;
                    draggingProp = false;
                    dragStickerIdx = -1;
                    return wasDragging;

                default:
                    return false;
            }
        }
    }
}
