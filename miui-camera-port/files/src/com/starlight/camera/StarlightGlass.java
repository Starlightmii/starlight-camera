package com.starlight.camera;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.ref.WeakReference;

public final class StarlightGlass {
    private static final String TAG = "StarlightGlass";
    public static final String PREFS = "starlight_glass";
    public static final String KEY_AUTO = "auto_upscale";
    public static final String KEY_SCALE = "upscale_scale";
    public static final String KEY_GLASS = "glass_intensity";
    public static final String KEY_PORT = "live_port";
    public static final String KEY_AUTH = "live_auth";
    public static final String KEY_USER = "live_user";
    public static final String KEY_PASS = "live_pass";
    private static final int REQ_LIVE = 0x5A17;
    private static final int ACCENT = 0xFF7AD7FF;
    private static final int TEXT = 0xFFEAF7FF;
    private static final int TEXT_DIM = 0xB3D8EDFF;
    private static WeakReference<Activity> sActivity;
    private static Context sAppContext;
    private static Handler sMain;
    private static TextView sStatusView;
    private static Runnable sHideStatus;
    private static ContentObserver sObserver;
    private static boolean sObserverRegistered;
    private static Runnable sAutoRunnable;
    private static Dialog sPanel;

    private StarlightGlass() {
    }

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Activity currentActivity() {
        return sActivity == null ? null : sActivity.get();
    }

    public static void install(Activity activity) {
        if (activity == null || !"com.android.camera.Camera".equals(activity.getClass().getName())) {
            return;
        }
        sActivity = new WeakReference<>(activity);
        sAppContext = activity.getApplicationContext();
        sMain = new Handler(Looper.getMainLooper());
        registerAutoObserver(sAppContext);
        activity.getWindow().getDecorView().post(new Runnable() {
            @Override
            public void run() {
                Activity current = sActivity == null ? null : sActivity.get();
                if (current != null) {
                    installOverlay(current);
                }
            }
        });
    }

    public static void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_LIVE || data == null) {
            return;
        }
        Activity activity = sActivity == null ? null : sActivity.get();
        if (activity == null) {
            return;
        }
        if (resultCode == Activity.RESULT_OK) {
            StarlightLiveService.start(activity, resultCode, data);
            status("Live stream starting...");
        } else {
            status("Screen capture permission denied");
        }
    }

    public static void status(final String text) {
        Handler handler = sMain;
        if (handler == null) {
            Log.i(TAG, text);
            return;
        }
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (sStatusView == null) {
                    Log.i(TAG, text);
                    return;
                }
                if (sHideStatus != null) {
                    sMain.removeCallbacks(sHideStatus);
                }
                sStatusView.setText(text);
                sStatusView.setVisibility(View.VISIBLE);
                sStatusView.animate().alpha(1.0f).setDuration(180).start();
                sHideStatus = new Runnable() {
                    @Override
                    public void run() {
                        if (sStatusView != null) {
                            sStatusView.animate().alpha(0.0f).setDuration(260).withEndAction(new Runnable() {
                                @Override
                                public void run() {
                                    if (sStatusView != null) {
                                        sStatusView.setVisibility(View.GONE);
                                    }
                                }
                            }).start();
                        }
                    }
                };
                sMain.postDelayed(sHideStatus, 5200L);
            }
        });
    }

    private static void registerAutoObserver(Context context) {
        if (context == null || sObserverRegistered) {
            return;
        }
        try {
            sObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (sAppContext == null || !prefs(sAppContext).getBoolean(KEY_AUTO, false)) {
                        return;
                    }
                    final Context app = sAppContext;
                    if (sMain != null) {
                        if (sAutoRunnable != null) {
                            sMain.removeCallbacks(sAutoRunnable);
                        }
                        sAutoRunnable = new Runnable() {
                            @Override
                            public void run() {
                                StarlightUpscale.auto(app);
                            }
                        };
                        sMain.postDelayed(sAutoRunnable, 2400L);
                    }
                }
            };
            context.getContentResolver().registerContentObserver(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, sObserver);
            sObserverRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "auto observer: " + t);
        }
    }

    private static void installOverlay(final Activity activity) {
        try {
            ViewGroup root = activity.findViewById(android.R.id.content);
            if (root == null) {
                root = (ViewGroup) activity.getWindow().getDecorView();
            }
            if (root.findViewWithTag("starlight_glass_root") != null) {
                return;
            }
            FrameLayout overlay = new FrameLayout(activity);
            overlay.setTag("starlight_glass_root");
            overlay.setClipChildren(false);
            overlay.setClipToPadding(false);
            overlay.setClickable(false);
            overlay.setFocusable(false);
            overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

            View topScrim = new View(activity);
            GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x72000000, 0x22000000, 0x00000000});
            topScrim.setBackground(top);
            topScrim.setClickable(false);
            topScrim.setFocusable(false);
            topScrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            overlay.addView(topScrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 170), Gravity.TOP));

            View bottomScrim = new View(activity);
            GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{0x90000000, 0x2A000000, 0x00000000});
            bottomScrim.setBackground(bottom);
            bottomScrim.setClickable(false);
            bottomScrim.setFocusable(false);
            bottomScrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            overlay.addView(bottomScrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 260), Gravity.BOTTOM));

            LinearLayout rail = new LinearLayout(activity);
            rail.setOrientation(LinearLayout.VERTICAL);
            rail.setGravity(Gravity.CENTER_HORIZONTAL);
            rail.setPadding(dp(activity, 5), dp(activity, 7), dp(activity, 5), dp(activity, 7));
            rail.setBackground(ripple(activity, dp(activity, 27), 0xE80D1B28, 0xC407111B));
            rail.setElevation(dp(activity, 10));
            rail.setClipToOutline(true);
            rail.setOutlineProvider(GlassDrawable.outline(27, activity.getResources().getDisplayMetrics().density));

            View dot = new View(activity);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(ACCENT);
            dot.setBackground(dotBg);
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(activity, 5), dp(activity, 5));
            dotLp.bottomMargin = dp(activity, 5);
            rail.addView(dot, dotLp);

            TextView star = makeButton(activity, "\u2726", 21.0f, 44);
            star.setContentDescription("Starlight settings");
            star.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    haptic(v);
                    showPanel(activity);
                }
            });
            rail.addView(star, buttonLp(activity));

            TextView sr = makeButton(activity, "SR", 11.5f, 44);
            sr.setContentDescription("StarUpscale latest photo");
            sr.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    haptic(v);
                    StarlightUpscale.latestPhoto(activity, scale(activity));
                }
            });
            sr.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    haptic(v);
                    cycleScale(activity);
                    return true;
                }
            });
            LinearLayout.LayoutParams srLp = buttonLp(activity);
            srLp.topMargin = dp(activity, 5);
            rail.addView(sr, srLp);

            View divider = new View(activity);
            divider.setBackgroundColor(0x24FFFFFF);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 1));
            divLp.topMargin = dp(activity, 5);
            divLp.bottomMargin = dp(activity, 5);
            rail.addView(divider, divLp);

            TextView live = makeButton(activity, "LIVE", 9.0f, 44);
            live.setContentDescription("Starlight live stream");
            live.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    haptic(v);
                    showLiveDialog(activity);
                }
            });
            rail.addView(live, buttonLp(activity));

            FrameLayout.LayoutParams railLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.START | Gravity.CENTER_VERTICAL);
            railLp.leftMargin = dp(activity, 9);
            overlay.addView(rail, railLp);

            TextView status = new TextView(activity);
            status.setTextColor(TEXT);
            status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
            status.setTypeface(Typeface.create("sans-serif-medium", 0));
            status.setGravity(Gravity.CENTER);
            status.setPadding(dp(activity, 14), dp(activity, 9), dp(activity, 14), dp(activity, 9));
            status.setBackground(ripple(activity, dp(activity, 18), 0xD90C1926, 0xB807111A));
            status.setElevation(dp(activity, 8));
            status.setVisibility(View.GONE);
            status.setAlpha(0.0f);
            status.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams statusLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            statusLp.bottomMargin = dp(activity, 160);
            overlay.addView(status, statusLp);

            root.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            sStatusView = status;
            sMain = new Handler(Looper.getMainLooper());
            rail.setAlpha(0.0f);
            rail.setTranslationX(-dp(activity, 22));
            rail.animate().alpha(1.0f).translationX(0.0f).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator()).start();
            status("Starlight glass ready");
        } catch (Throwable t) {
            Log.e(TAG, "installOverlay", t);
        }
    }

    private static LinearLayout.LayoutParams buttonLp(Context context) {
        return new LinearLayout.LayoutParams(dp(context, 44), dp(context, 44));
    }

    private static TextView makeButton(Activity activity, String text, float size, int heightDp) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextColor(TEXT);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTypeface(Typeface.create("sans-serif-medium", 0));
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setLetterSpacing(text.length() > 2 ? 0.08f : 0.0f);
        view.setShadowLayer(7.0f, 0.0f, 1.0f, 0xCC000000);
        view.setBackground(ripple(activity, dp(activity, 16), 0xC90E1D2B, 0xA807111A));
        view.setMinWidth(dp(activity, 44));
        view.setMinHeight(dp(activity, heightDp));
        view.setElevation(dp(activity, 3));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start();
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(150)
                            .setInterpolator(new DecelerateInterpolator()).start();
                }
                return false;
            }
        });
        return view;
    }

    private static Drawable ripple(Context context, float radius, int topColor, int bottomColor) {
        GlassDrawable glass = new GlassDrawable(radius, topColor, bottomColor, 0x35FFFFFF, 0x30FFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), glass, null);
    }

    private static void haptic(View view) {
        try {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        } catch (Throwable ignored) {
        }
    }

    private static int scale(Context context) {
        int value = prefs(context).getInt(KEY_SCALE, 2);
        return Math.max(2, Math.min(4, value));
    }

    private static void cycleScale(Context context) {
        int next = scale(context) + 1;
        if (next > 4) {
            next = 2;
        }
        prefs(context).edit().putInt(KEY_SCALE, next).apply();
        toast(context, "StarUpscale " + next + "x");
        status("StarUpscale set to " + next + "x");
    }

    public static void showPanel(final Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (sPanel != null && sPanel.isShowing()) {
            return;
        }
        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.36f);
        }
        FrameLayout root = new FrameLayout(activity);
        root.setPadding(dp(activity, 16), dp(activity, 58), dp(activity, 16), dp(activity, 58));
        root.setClickable(true);
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16));
        panel.setBackground(new GlassDrawable(dp(activity, 28), 0xF20D1C2A, 0xE607111A, 0x40FFFFFF, 0x36FFFFFF));
        panel.setElevation(dp(activity, 18));
        panel.setClipToOutline(true);
        panel.setOutlineProvider(GlassDrawable.outline(28, activity.getResources().getDisplayMetrics().density));
        panel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
            }
        });

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(activity);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(activity);
        title.setText("Starlight");
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21.0f);
        title.setTypeface(Typeface.create("sans-serif-medium", 0));
        title.setLetterSpacing(0.02f);
        TextView subtitle = new TextView(activity);
        subtitle.setText("Liquid glass \u00b7 StarUpscale \u00b7 Live");
        subtitle.setTextColor(TEXT_DIM);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.0f);
        subtitle.setLetterSpacing(0.04f);
        titles.addView(title);
        titles.addView(subtitle);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        TextView close = makeButton(activity, "\u00d7", 21.0f, 38);
        close.setContentDescription("Close");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        header.addView(close, new LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)));
        panel.addView(header);

        panel.addView(section(activity, "STARLIGHT SR"));

        Switch auto = new Switch(activity);
        auto.setText("Auto StarUpscale");
        auto.setTextColor(TEXT);
        auto.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        auto.setChecked(prefs(activity).getBoolean(KEY_AUTO, false));
        auto.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs(activity).edit().putBoolean(KEY_AUTO, isChecked).apply();
            status(isChecked ? "Auto StarUpscale on" : "Auto StarUpscale off");
        });
        panel.addView(auto);

        LinearLayout scaleRow = new LinearLayout(activity);
        scaleRow.setGravity(Gravity.CENTER_VERTICAL);
        scaleRow.setPadding(0, dp(activity, 8), 0, dp(activity, 7));
        TextView scaleLabel = new TextView(activity);
        scaleLabel.setText("Scale");
        scaleLabel.setTextColor(TEXT_DIM);
        scaleLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
        scaleRow.addView(scaleLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        final TextView[] scaleButtons = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int value = i + 2;
            TextView button = makeButton(activity, value + "x", 12.0f, 36);
            button.setMinWidth(dp(activity, 48));
            button.setOnClickListener(v -> {
                haptic(v);
                prefs(activity).edit().putInt(KEY_SCALE, value).apply();
                updateScaleButtons(activity, scaleButtons);
                status("StarUpscale set to " + value + "x");
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 36));
            lp.leftMargin = dp(activity, 6);
            scaleRow.addView(button, lp);
            scaleButtons[i] = button;
        }
        panel.addView(scaleRow);
        updateScaleButtons(activity, scaleButtons);

        panel.addView(action(activity, "Upscale latest photo", v -> {
            haptic(v);
            StarlightUpscale.latestPhoto(activity, scale(activity));
        }));
        panel.addView(action(activity, "Enhance latest video", v -> {
            haptic(v);
            StarlightUpscale.latestVideo(activity);
        }));

        panel.addView(section(activity, "LIVE STREAM"));
        TextView hint = new TextView(activity);
        hint.setText("Stream the camera screen to any browser on your Wi-Fi. Optional login.");
        hint.setTextColor(TEXT_DIM);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hint.setLineSpacing(dp(activity, 2), 1.0f);
        panel.addView(hint);
        panel.addView(action(activity, "Live stream settings...", v -> {
            haptic(v);
            dialog.dismiss();
            showLiveDialog(activity);
        }));

        TextView footer = new TextView(activity);
        footer.setText("Credits: Starlight \u00b7 MiuiCamera 6.1");
        footer.setTextColor(0x66D8EDFF);
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(activity, 12), 0, 0);
        panel.addView(footer);

        scroll.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        dialog.setContentView(root);
        dialog.setOnDismissListener(d -> {
            if (sPanel == dialog) {
                sPanel = null;
            }
        });
        sPanel = dialog;
        dialog.show();
        Window shown = dialog.getWindow();
        if (shown != null) {
            shown.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    private static void updateScaleButtons(Context context, TextView[] buttons) {
        int selected = scale(context);
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i] == null) {
                continue;
            }
            int value = i + 2;
            boolean active = value == selected;
            buttons[i].setTextColor(active ? 0xFF06121C : TEXT);
            buttons[i].setBackground(ripple(context, dp(context, 12),
                    active ? 0xE87AD7FF : 0xC90E1D2B,
                    active ? 0xD04FB6E8 : 0xA807111A));
            buttons[i].setElevation(dp(context, active ? 5 : 2));
        }
    }

    public static void showLiveDialog(final Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.36f);
        }
        FrameLayout root = new FrameLayout(activity);
        root.setPadding(dp(activity, 16), dp(activity, 58), dp(activity, 16), dp(activity, 58));
        root.setClickable(true);
        root.setOnClickListener(v -> dialog.dismiss());

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16));
        panel.setBackground(new GlassDrawable(dp(activity, 28), 0xF20D1C2A, 0xE607111A, 0x40FFFFFF, 0x36FFFFFF));
        panel.setElevation(dp(activity, 18));
        panel.setClipToOutline(true);
        panel.setOutlineProvider(GlassDrawable.outline(28, activity.getResources().getDisplayMetrics().density));
        panel.setOnClickListener(v -> {
        });

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText("Live stream");
        title.setTextColor(TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21.0f);
        title.setTypeface(Typeface.create("sans-serif-medium", 0));
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        TextView close = makeButton(activity, "\u00d7", 21.0f, 38);
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)));
        panel.addView(header);

        final EditText port = field(activity, "Port", String.valueOf(prefs(activity).getInt(KEY_PORT, 8080)), InputType.TYPE_CLASS_NUMBER);
        final EditText user = field(activity, "Username", prefs(activity).getString(KEY_USER, "starlight"), InputType.TYPE_CLASS_TEXT);
        final EditText pass = field(activity, "Password", prefs(activity).getString(KEY_PASS, ""), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        panel.addView(port);
        panel.addView(user);
        panel.addView(pass);

        Switch auth = new Switch(activity);
        auth.setText("Require login");
        auth.setTextColor(TEXT);
        auth.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        auth.setChecked(prefs(activity).getBoolean(KEY_AUTH, false));
        panel.addView(auth);

        TextView url = new TextView(activity);
        url.setTextColor(0xFF9BE7FF);
        url.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        url.setPadding(0, dp(activity, 6), 0, dp(activity, 6));
        url.setText(StarlightLiveService.isRunning() ? StarlightLiveService.getUrl(activity) : "Not streaming");
        panel.addView(url);

        panel.addView(action(activity, "Start stream", v -> {
            haptic(v);
            int p;
            try {
                p = Integer.parseInt(port.getText().toString().trim());
            } catch (Throwable t) {
                p = 0;
            }
            if (p < 1024 || p > 65535) {
                toast(activity, "Port must be 1024-65535");
                return;
            }
            boolean needAuth = auth.isChecked();
            String u = user.getText().toString().trim();
            String pw = pass.getText().toString();
            if (needAuth && (u.isEmpty() || pw.isEmpty())) {
                toast(activity, "Enter username and password");
                return;
            }
            prefs(activity).edit()
                    .putInt(KEY_PORT, p)
                    .putBoolean(KEY_AUTH, needAuth)
                    .putString(KEY_USER, u)
                    .putString(KEY_PASS, pw)
                    .apply();
            dialog.dismiss();
            requestScreenCapture(activity);
        }));
        panel.addView(action(activity, "Stop stream", v -> {
            haptic(v);
            StarlightLiveService.stop(activity);
            status("Live stream stopped");
            dialog.dismiss();
        }));

        TextView note = new TextView(activity);
        note.setText("Only use this on a trusted local network. The stream is not encrypted.");
        note.setTextColor(0x88D8EDFF);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        note.setPadding(0, dp(activity, 8), 0, 0);
        panel.addView(note);

        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        dialog.setContentView(root);
        dialog.show();
        Window shown = dialog.getWindow();
        if (shown != null) {
            shown.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
    }

    private static void requestScreenCapture(Activity activity) {
        try {
            MediaProjectionManager manager = (MediaProjectionManager) activity.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (manager == null) {
                toast(activity, "MediaProjection unavailable");
                return;
            }
            status("Approve screen capture to start the stream");
            activity.startActivityForResult(manager.createScreenCaptureIntent(), REQ_LIVE);
        } catch (Throwable t) {
            Log.e(TAG, "requestScreenCapture", t);
            toast(activity, "Could not start screen capture");
        }
    }

    private static TextView section(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextColor(0x99BFE8FF);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        view.setLetterSpacing(0.16f);
        view.setTypeface(Typeface.create("sans-serif-medium", 0));
        view.setPadding(0, dp(context, 16), 0, dp(context, 5));
        return view;
    }

    private static TextView action(Activity activity, String text, View.OnClickListener listener) {
        TextView view = makeButton(activity, text, 13.0f, 46);
        view.setGravity(Gravity.CENTER);
        view.setBackground(ripple(activity, dp(activity, 15), 0xD90E1D2B, 0xB807111A));
        view.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 46));
        lp.topMargin = dp(activity, 7);
        view.setLayoutParams(lp);
        return view;
    }

    private static EditText field(Context context, String hint, String value, int inputType) {
        EditText edit = new EditText(context);
        edit.setHint(hint);
        edit.setText(value);
        edit.setSingleLine(true);
        edit.setInputType(inputType);
        edit.setTextColor(TEXT);
        edit.setHintTextColor(0x66D8EDFF);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.0f);
        edit.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        edit.setBackground(ripple(context, dp(context, 14), 0xD90E1D2B, 0xB807111A));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 46));
        lp.topMargin = dp(context, 7);
        edit.setLayoutParams(lp);
        return edit;
    }

    private static void toast(Context context, String text) {
        try {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
