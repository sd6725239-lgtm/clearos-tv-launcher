package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Automates Force stop (+ optional Clear cache, NEVER Clear data/storage) through HomeKeyService
 * behind a full-screen dark frosted-glass SYSTEM_ALERT_WINDOW overlay.
 */
final class RamCleaner {
    private static final long APP_TIMEOUT_MS = 1_500L;
    private static final long MESSAGE_ROTATE_MS = 1_200L;
    private static final long NEXT_APP_DELAY_MS = 180L;

    private static final String[] STATUS_MESSAGES = {
            "Cleaning RAM...",
            "Freeing up storage...",
            "Closing background apps...",
            "Optimizing system..."
    };

    private static final Set<String> WHITELIST = new HashSet<>(Arrays.asList(
            "com.gathin.tvhome",
            "com.android.tv.settings",
            "com.android.settings",
            "com.android.systemui",
            "com.android.vending",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.katniss",
            "com.google.android.inputmethod.latin",
            "com.google.android.apps.mediashell",
            "com.mi.bluetooth",
            "com.mediatek.tis",
            "com.mitv.livetv",
            "com.xiaomi.tvqs.overseas.y24"
    ));

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean cleaning;
    private static final Deque<String> queue = new ArrayDeque<>();
    private static int cleanedCount;
    private static String currentPkg;
    private static int currentStep; // 0 = looking for Force stop / Clear cache, 1 = waiting for OK dialog, 2 = done with app
    private static boolean clickedForceStop;
    private static boolean clickedClearCache;
    private static int messageIndex;
    private static int savedEventTypes;
    private static boolean savedEventTypesValid;

    private static WindowManager windowManager;
    private static View overlayView;
    private static TextView statusText;
    private static TextView subText;

    private static final Runnable rotateMessage = new Runnable() {
        @Override
        public void run() {
            if (!cleaning || statusText == null) return;
            messageIndex = (messageIndex + 1) % STATUS_MESSAGES.length;
            statusText.animate().alpha(0f).setDuration(150).withEndAction(() -> {
                if (!cleaning || statusText == null) return;
                statusText.setText(STATUS_MESSAGES[messageIndex]);
                statusText.animate().alpha(1f).setDuration(220).start();
            }).start();
            MAIN.postDelayed(this, MESSAGE_ROTATE_MS);
        }
    };

    private static final Runnable appTimeout = () -> {
        HomeKeyService service = HomeKeyService.running;
        if (!cleaning || service == null) return;
        advanceFromCurrent(service);
    };

    private RamCleaner() {
    }

    static boolean isCleaning() {
        return cleaning;
    }

    static void start(Context context, String[] candidatePackages) {
        if (cleaning) {
            Toast.makeText(context, "Already cleaning RAM...", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Settings.canDrawOverlays(context)) {
            Toast.makeText(context, "Allow 'Display over other apps' for ClearOS RAM Cleaner", Toast.LENGTH_LONG).show();
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + context.getPackageName()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (ActivityNotFoundException | SecurityException ignored) {
            }
            return;
        }
        HomeKeyService service = HomeKeyService.running;
        if (service == null) {
            Toast.makeText(context, "Enable ClearOS Accessibility Service first", Toast.LENGTH_LONG).show();
            try {
                context.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException | SecurityException ignored) {
            }
            return;
        }

        queue.clear();
        String self = context.getPackageName();
        if (candidatePackages != null) {
            for (String pkg : candidatePackages) {
                if (queue.size() >= 5) break;
                if (pkg == null || pkg.isEmpty()) continue;
                if (pkg.equals(self) || WHITELIST.contains(pkg)) continue;
                if (pkg.startsWith("com.android.") || pkg.startsWith("android")) continue;
                queue.add(pkg);
            }
        }

        if (queue.isEmpty()) {
            // Fall back to lightweight background kill if nothing is queued
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long mb = mi.availMem / (1024L * 1024L);
                Toast.makeText(context, "System already clean (" + mb + " MB free)", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(context, "No background apps to clean", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        cleaning = true;
        cleanedCount = 0;
        messageIndex = 0;
        enableAccessibilityEvents(service);
        showOverlay(service);
        MAIN.postDelayed(rotateMessage, MESSAGE_ROTATE_MS);
        processNext(service);
    }

    static void cancelIfRunning(HomeKeyService service) {
        if (!cleaning) return;
        cleaning = false;
        queue.clear();
        MAIN.removeCallbacks(rotateMessage);
        MAIN.removeCallbacks(appTimeout);
        restoreAccessibilityEvents(service);
        hideOverlay(false);
    }

    static void onAccessibilityEvent(HomeKeyService service, AccessibilityEvent event) {
        if (!cleaning || event == null) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return;
        try {
            // Step 1: confirmation dialog ("OK" / "Force stop")
            if (currentStep == 1) {
                if (clickButtonByExactText(root, "ok")
                        || clickButtonByExactText(root, "force stop")) {
                    clickedForceStop = true;
                    currentStep = 2;
                    MAIN.postDelayed(() -> advanceIfStillOnApp(service, currentPkg), 180L);
                }
                return;
            }

            if (currentStep == 2) return;

            // Step 0: on App Info screen — try Clear cache (optional), then Force stop.
            // SAFETY: NEVER click Clear data or Clear storage.
            if (!clickedClearCache) {
                AccessibilityNodeInfo clearCache = findSafeNode(root, "clear cache");
                if (clearCache != null && clearCache.isEnabled()) {
                    if (performClick(clearCache)) {
                        clickedClearCache = true;
                    }
                }
            }

            AccessibilityNodeInfo forceStop = findSafeNode(root, "force stop");
            if (forceStop != null) {
                if (forceStop.isEnabled()) {
                    if (performClick(forceStop)) {
                        currentStep = 1;
                        return;
                    }
                } else {
                    // Already stopped — move immediately to next app
                    advanceFromCurrent(service);
                }
            }
        } finally {
            root.recycle();
        }
    }

    private static void processNext(HomeKeyService service) {
        if (!cleaning) return;
        MAIN.removeCallbacks(appTimeout);
        currentPkg = queue.pollFirst();
        if (currentPkg == null) {
            finish(service);
            return;
        }
        currentStep = 0;
        clickedForceStop = false;
        clickedClearCache = false;
        if (subText != null) {
            int remaining = queue.size() + 1;
            subText.setText(remaining + (remaining == 1 ? " app remaining" : " apps remaining"));
        }
        MAIN.postDelayed(appTimeout, APP_TIMEOUT_MS);
        try {
            Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + currentPkg))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            service.startActivity(info);
        } catch (ActivityNotFoundException | SecurityException e) {
            processNext(service);
        }
    }

    private static void advanceIfStillOnApp(HomeKeyService service, String pkg) {
        if (!cleaning || pkg == null || !pkg.equals(currentPkg)) return;
        advanceFromCurrent(service);
    }

    private static void advanceFromCurrent(HomeKeyService service) {
        if (!cleaning) return;
        MAIN.removeCallbacks(appTimeout);
        if (clickedForceStop || clickedClearCache) {
            cleanedCount++;
        }
        // Also ensure background processes are trimmed for good measure
        if (currentPkg != null) {
            try {
                ActivityManager am = (ActivityManager) service.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) am.killBackgroundProcesses(currentPkg);
            } catch (Throwable ignored) {
            }
        }
        currentPkg = null;
        currentStep = 2;
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        MAIN.postDelayed(() -> processNext(service), NEXT_APP_DELAY_MS);
    }

    private static void finish(HomeKeyService service) {
        cleaning = false;
        MAIN.removeCallbacks(rotateMessage);
        MAIN.removeCallbacks(appTimeout);
        restoreAccessibilityEvents(service);

        Intent home = new Intent(service, MainActivity.class)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            service.startActivity(home);
        } catch (ActivityNotFoundException | SecurityException ignored) {
        }

        final int count = cleanedCount;
        hideOverlay(true);
        MAIN.postDelayed(() -> {
            String msg = count == 1
                    ? "Cleaned 1 background app"
                    : "Cleaned " + count + " background apps";
            Toast.makeText(service.getApplicationContext(), msg, Toast.LENGTH_LONG).show();
        }, 300L);
    }

    private static void enableAccessibilityEvents(HomeKeyService service) {
        AccessibilityServiceInfo info = service.getServiceInfo();
        if (info == null) return;
        savedEventTypes = info.eventTypes;
        savedEventTypesValid = true;
        info.eventTypes |= AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
        service.setServiceInfo(info);
    }

    private static void restoreAccessibilityEvents(HomeKeyService service) {
        if (!savedEventTypesValid) return;
        AccessibilityServiceInfo info = service.getServiceInfo();
        if (info != null) {
            info.eventTypes = savedEventTypes;
            service.setServiceInfo(info);
        }
        savedEventTypesValid = false;
    }

    private static AccessibilityNodeInfo findSafeNode(AccessibilityNodeInfo root, String targetLower) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(targetLower);
        if (nodes == null) return null;
        for (AccessibilityNodeInfo node : nodes) {
            if (node == null) continue;
            CharSequence txt = node.getText();
            CharSequence desc = node.getContentDescription();
            String combined = ((txt != null ? txt.toString() : "") + " " + (desc != null ? desc.toString() : ""))
                    .toLowerCase(Locale.US).trim();
            // Hard safety guard: never touch Clear data / Clear storage / Uninstall
            if (combined.contains("clear data") || combined.contains("clear storage")
                    || combined.contains("delete data") || combined.contains("uninstall")) {
                continue;
            }
            if (combined.contains(targetLower)) {
                return node;
            }
        }
        return null;
    }

    private static boolean clickButtonByExactText(AccessibilityNodeInfo root, String exactLower) {
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(exactLower);
        if (nodes == null) return false;
        for (AccessibilityNodeInfo node : nodes) {
            if (node == null) continue;
            CharSequence txt = node.getText();
            if (txt == null) continue;
            String label = txt.toString().toLowerCase(Locale.US).trim();
            if (label.equals(exactLower) && node.isEnabled()) {
                if (performClick(node)) return true;
            }
        }
        return false;
    }

    private static boolean performClick(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node;
        int depth = 0;
        while (cur != null && depth < 4) {
            if (cur.isClickable() && cur.isEnabled()) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
            cur = cur.getParent();
            depth++;
        }
        return false;
    }

    private static void showOverlay(Context context) {
        if (overlayView != null) return;
        windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) return;

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setGravity(Gravity.CENTER);
        container.setBackgroundColor(Color.parseColor("#FF0A0D14"));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#33FFFFFF"));
        cardBg.setCornerRadius(dp(context, 24));
        cardBg.setStroke(dp(context, 1), Color.parseColor("#44FFFFFF"));

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(cardBg);
        int padH = dp(context, 48);
        int padV = dp(context, 36);
        card.setPadding(padH, padV, padH, padV);

        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminate(true);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(context, 52), dp(context, 52));
        spLp.bottomMargin = dp(context, 22);
        card.addView(spinner, spLp);

        statusText = new TextView(context);
        statusText.setText(STATUS_MESSAGES[0]);
        statusText.setTextColor(Color.WHITE);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        statusText.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        statusText.setGravity(Gravity.CENTER);
        card.addView(statusText);

        subText = new TextView(context);
        subText.setText("Optimizing ClearOS...");
        subText.setTextColor(Color.parseColor("#B3FFFFFF"));
        subText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        subText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(context, 8);
        card.addView(subText, subLp);

        container.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        container.setAlpha(0f);

        int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;

        try {
            windowManager.addView(container, params);
            overlayView = container;
            container.animate().alpha(1f).setDuration(220).start();
        } catch (RuntimeException e) {
            overlayView = null;
        }
    }

    private static void hideOverlay(boolean animate) {
        final View view = overlayView;
        final WindowManager wm = windowManager;
        overlayView = null;
        statusText = null;
        subText = null;
        if (view == null || wm == null) return;
        if (animate) {
            view.animate().alpha(0f).setDuration(240).withEndAction(() -> {
                try {
                    wm.removeView(view);
                } catch (RuntimeException ignored) {
                }
            }).start();
        } else {
            try {
                wm.removeView(view);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }
}
