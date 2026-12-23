package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Optional tiny bottom-right frosted-glass pill showing live download/upload speed via TrafficStats.
 * Non-focusable, non-touchable, zero impact on remote D-pad or playback behind it.
 */
final class NetworkSpeedOverlay {
    private static final String PREFS = "clearos_prefs";
    private static final String KEY_ENABLED = "net_speed_enabled";
    private static final long INTERVAL_MS = 1_000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WindowManager windowManager;
    private static View overlayView;
    private static TextView speedText;
    private static boolean running;
    private static long lastRx;
    private static long lastTx;
    private static long lastTime;

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running || speedText == null) return;
            long now = System.currentTimeMillis();
            long rx = TrafficStats.getTotalRxBytes();
            long tx = TrafficStats.getTotalTxBytes();
            long dt = Math.max(1L, now - lastTime);
            if (rx != TrafficStats.UNSUPPORTED && tx != TrafficStats.UNSUPPORTED
                    && lastRx >= 0 && lastTx >= 0) {
                double rxBps = Math.max(0, (rx - lastRx) * 1000.0 / dt);
                double txBps = Math.max(0, (tx - lastTx) * 1000.0 / dt);
                speedText.setText("\u2193 " + formatRate(rxBps) + "   \u2191 " + formatRate(txBps));
            }
            lastRx = rx;
            lastTx = tx;
            lastTime = now;
            MAIN.postDelayed(this, INTERVAL_MS);
        }
    };

    private NetworkSpeedOverlay() {
    }

    static boolean isEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true);
    }

    static void toggle(Context ctx) {
        Context app = ctx.getApplicationContext();
        boolean next = !isEnabled(app);
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, next).apply();
        if (next) {
            if (!Settings.canDrawOverlays(app)) {
                Toast.makeText(app, "Allow 'Display over other apps' first", Toast.LENGTH_SHORT).show();
                return;
            }
            start(app);
        } else {
            stop();
        }
    }

    static void sync(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (isEnabled(app) && Settings.canDrawOverlays(app)) {
            start(app);
        } else {
            stop();
        }
    }

    private static void start(Context ctx) {
        if (running) return;
        if (!Settings.canDrawOverlays(ctx)) return;
        windowManager = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) return;

        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#CC0D121D"));
        bg.setCornerRadius(dp(ctx, 16));
        bg.setStroke(dp(ctx, 1), Color.parseColor("#2EFFFFFF"));
        pill.setBackground(bg);
        pill.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));

        speedText = new TextView(ctx);
        speedText.setText("\u2193 0 KB/s   \u2191 0 KB/s");
        speedText.setTextColor(Color.parseColor("#E6FFFFFF"));
        speedText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        speedText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        speedText.setMaxLines(1);
        pill.addView(speedText);

        int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.BOTTOM | Gravity.END;
        params.x = dp(ctx, 20);
        params.y = dp(ctx, 20);

        try {
            windowManager.addView(pill, params);
            overlayView = pill;
            running = true;
            lastRx = TrafficStats.getTotalRxBytes();
            lastTx = TrafficStats.getTotalTxBytes();
            lastTime = System.currentTimeMillis();
            MAIN.postDelayed(tick, INTERVAL_MS);
        } catch (RuntimeException e) {
            overlayView = null;
            running = false;
        }
    }

    static void stop() {
        running = false;
        MAIN.removeCallbacks(tick);
        if (overlayView != null && windowManager != null) {
            try {
                windowManager.removeView(overlayView);
            } catch (RuntimeException ignored) {
            }
        }
        overlayView = null;
        speedText = null;
    }

    private static String formatRate(double bytesPerSec) {
        if (bytesPerSec >= 1_000_000.0) {
            return String.format(Locale.US, "%.1f MB/s", bytesPerSec / 1_000_000.0);
        }
        if (bytesPerSec >= 1_000.0) {
            return String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1_000.0);
        }
        return String.format(Locale.US, "%.0f B/s", bytesPerSec);
    }

    private static int dp(Context ctx, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, ctx.getResources().getDisplayMetrics()));
    }
}
