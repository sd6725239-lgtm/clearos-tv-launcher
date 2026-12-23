package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

/**
 * Manages two serene TV controls:
 * 1. Calm / Night Mode: soft warm dark tint overlay over any app + silences non-critical status pills.
 * 2. Sleep Timer: Off / 15 / 30 / 60 min countdown that sleeps the TV via HomeKeyService.
 */
final class CalmSleepManager {
    private static final String PREFS = "clearos_prefs";
    private static final String KEY_CALM = "calm_mode";
    private static final int[] TIMER_STEPS = {0, 15, 30, 60};

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WindowManager wm;
    private static View dimView;
    private static int sleepMinutes;
    private static final Runnable sleepTask = () -> {
        sleepMinutes = 0;
        HomeKeyService service = HomeKeyService.running;
        if (service != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
            } else {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG);
            }
        }
    };

    private CalmSleepManager() {
    }

    static boolean isCalm(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_CALM, false);
    }

    static void toggleCalm(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences sp = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean next = !sp.getBoolean(KEY_CALM, false);
        sp.edit().putBoolean(KEY_CALM, next).apply();
        syncCalm(app);
        Toast.makeText(app, next ? "Calm mode on" : "Calm mode off", Toast.LENGTH_SHORT).show();
    }

    static void syncCalm(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (isCalm(app) && Settings.canDrawOverlays(app)) {
            showDim(app);
        } else {
            hideDim();
        }
    }

    static int getSleepMinutes() {
        return sleepMinutes;
    }

    static String sleepLabel() {
        return sleepMinutes <= 0 ? "Off" : (sleepMinutes + " min");
    }

    static void cycleSleepTimer(Context ctx) {
        int idx = 0;
        for (int i = 0; i < TIMER_STEPS.length; i++) {
            if (TIMER_STEPS[i] == sleepMinutes) {
                idx = i;
                break;
            }
        }
        sleepMinutes = TIMER_STEPS[(idx + 1) % TIMER_STEPS.length];
        MAIN.removeCallbacks(sleepTask);
        if (sleepMinutes > 0) {
            MAIN.postDelayed(sleepTask, sleepMinutes * 60_000L);
            Toast.makeText(ctx.getApplicationContext(),
                    "Sleep timer set for " + sleepMinutes + " min", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(ctx.getApplicationContext(), "Sleep timer off", Toast.LENGTH_SHORT).show();
        }
    }

    private static void showDim(Context ctx) {
        if (dimView != null) return;
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        View v = new View(ctx);
        // Gentle warm dark tint for relaxed late-night / yoga viewing
        v.setBackgroundColor(Color.parseColor("#55120A05"));
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER;
        try {
            wm.addView(v, lp);
            dimView = v;
        } catch (RuntimeException ignored) {
            dimView = null;
        }
    }

    static void hideDim() {
        if (dimView != null && wm != null) {
            try {
                wm.removeView(dimView);
            } catch (RuntimeException ignored) {
            }
        }
        dimView = null;
    }
}
