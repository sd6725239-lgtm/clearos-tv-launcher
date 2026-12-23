package com.gathin.tvhome;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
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

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Compact floating top-right frosted-glass pill overlay (WRAP_CONTENT) for system status events:
 * Wi-Fi, Ethernet, Bluetooth, USB storage, Audio output/headphones, and Low battery.
 */
final class SystemStatusBanner {
    private static final long DISPLAY_MS = 4_000L;
    private static final long WIFI_DEBOUNCE_MS = 2_000L;
    private static final long STARTUP_QUIET_MS = 3_500L;

    private static final String ACTION_BT_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String EXTRA_BT_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL";

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Deque<String> eventQueue = new ArrayDeque<>();
    private final long startedAt;

    private WindowManager windowManager;
    private View pillView;
    private boolean showing;
    private boolean stopped;

    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback wifiCallback;
    private ConnectivityManager.NetworkCallback ethernetCallback;
    private Runnable pendingWifiEvent;
    private boolean lastWifiConnected;
    private boolean lastWifiValidated;
    private boolean wifiSeen;
    private boolean ethernetSeen;

    private AudioManager audioManager;
    private AudioDeviceCallback audioCallback;
    private boolean audioInitialized;

    private BroadcastReceiver bluetoothReceiver;
    private BroadcastReceiver usbReceiver;
    private BroadcastReceiver batteryReceiver;

    SystemStatusBanner(Context context) {
        this.context = context.getApplicationContext();
        this.startedAt = System.currentTimeMillis();
    }

    void start() {
        windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        registerNetworkCallbacks();
        registerBluetoothReceiver();
        registerUsbReceiver();
        registerAudioCallback();
        registerBatteryReceiver();
    }

    void stop() {
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        eventQueue.clear();
        dismissImmediate();

        if (connectivityManager != null) {
            if (wifiCallback != null) {
                try {
                    connectivityManager.unregisterNetworkCallback(wifiCallback);
                } catch (RuntimeException ignored) {
                }
            }
            if (ethernetCallback != null) {
                try {
                    connectivityManager.unregisterNetworkCallback(ethernetCallback);
                } catch (RuntimeException ignored) {
                }
            }
        }
        if (audioManager != null && audioCallback != null) {
            try {
                audioManager.unregisterAudioDeviceCallback(audioCallback);
            } catch (RuntimeException ignored) {
            }
        }
        safeUnregister(bluetoothReceiver);
        safeUnregister(usbReceiver);
        safeUnregister(batteryReceiver);
    }

    private void safeUnregister(BroadcastReceiver r) {
        if (r == null) return;
        try {
            context.unregisterReceiver(r);
        } catch (RuntimeException ignored) {
        }
    }

    private boolean isStartupQuiet() {
        return System.currentTimeMillis() - startedAt < STARTUP_QUIET_MS;
    }

    void enqueue(String message) {
        if (stopped || message == null || message.isEmpty()) return;
        if (CalmSleepManager.isCalm(context)) return;
        handler.post(() -> {
            if (stopped) return;
            if (!Settings.canDrawOverlays(context)) return;
            eventQueue.addLast(message);
            if (!showing) showNext();
        });
    }

    private void showNext() {
        if (stopped || eventQueue.isEmpty()) {
            showing = false;
            return;
        }
        if (windowManager == null || !Settings.canDrawOverlays(context)) {
            eventQueue.clear();
            showing = false;
            return;
        }
        showing = true;
        String message = eventQueue.removeFirst();

        LinearLayout pill = new LinearLayout(context);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);

        // Color-coded Google TV-style accent + real vector icon based on status event
        String lower = message.toLowerCase(java.util.Locale.US);
        int accentColor = Color.parseColor("#FF38BDF8"); // sky blue (default / USB / audio)
        int badgeBgColor = Color.parseColor("#2E38BDF8");
        int iconRes = R.drawable.ic_status_wifi;
        String title = message;
        String subtitle = null;

        if (lower.contains("wi-fi") || lower.contains("wifi")) {
            if (lower.contains("disconnect")) {
                accentColor = Color.parseColor("#FFF87171");
                badgeBgColor = Color.parseColor("#2EF87171");
                iconRes = R.drawable.ic_status_wifi_off;
                title = "Wi-Fi disconnected";
                subtitle = "Check your network";
            } else if (lower.contains("no internet")) {
                accentColor = Color.parseColor("#FFFBBF24");
                badgeBgColor = Color.parseColor("#2EFBBF24");
                iconRes = R.drawable.ic_status_wifi_off;
                title = "No internet connection";
                subtitle = "Connected without internet";
            } else {
                accentColor = Color.parseColor("#FF34D399");
                badgeBgColor = Color.parseColor("#2E34D399");
                iconRes = R.drawable.ic_status_wifi;
                title = "Wi-Fi connected";
                int p1 = message.indexOf('(');
                int p2 = message.indexOf(')');
                if (p1 >= 0 && p2 > p1 + 1) subtitle = message.substring(p1 + 1, p2);
            }
        } else if (lower.contains("ethernet")) {
            boolean off = lower.contains("disconnect");
            accentColor = Color.parseColor(off ? "#FFF87171" : "#FF34D399");
            badgeBgColor = Color.parseColor(off ? "#2EF87171" : "#2E34D399");
            iconRes = R.drawable.ic_status_ethernet;
            title = off ? "Ethernet disconnected" : "Ethernet connected";
        } else if (lower.contains("low battery") || lower.contains("battery low")) {
            accentColor = Color.parseColor("#FFF87171");
            badgeBgColor = Color.parseColor("#2EF87171");
            iconRes = R.drawable.ic_status_battery;
            title = "Low battery";
            subtitle = message.replace("Low battery on ", "").replace("Battery low", "Replace battery soon");
        } else if (lower.contains("new battery")) {
            accentColor = Color.parseColor("#FF34D399");
            badgeBgColor = Color.parseColor("#2E34D399");
            iconRes = R.drawable.ic_status_battery;
            title = "New battery detected";
            subtitle = message.replace("New battery detected on ", "");
        } else if (lower.contains("battery high")) {
            accentColor = Color.parseColor("#FF34D399");
            badgeBgColor = Color.parseColor("#2E34D399");
            iconRes = R.drawable.ic_status_battery;
            title = "Battery full";
            subtitle = message.replace(" battery high", "");
        } else if (lower.contains("usb")) {
            boolean removed = lower.contains("removed");
            accentColor = Color.parseColor(removed ? "#FFFBBF24" : "#FF38BDF8");
            badgeBgColor = Color.parseColor(removed ? "#2EFBBF24" : "#2E38BDF8");
            iconRes = R.drawable.ic_status_usb;
            title = removed ? "USB drive removed" : "USB drive connected";
        } else if (lower.contains("headphone") || lower.contains("speaker") || lower.contains("audio")) {
            accentColor = Color.parseColor("#FF38BDF8");
            badgeBgColor = Color.parseColor("#2E38BDF8");
            iconRes = R.drawable.ic_status_headphones;
            title = lower.contains("headphone") ? "Headphones connected" : "TV speakers active";
            subtitle = "Audio output updated";
        } else if (lower.contains("connected") || lower.contains("disconnected")) {
            boolean off = lower.contains("disconnected");
            accentColor = Color.parseColor(off ? "#FFF87171" : "#FF34D399");
            badgeBgColor = Color.parseColor(off ? "#2EF87171" : "#2E34D399");
            iconRes = R.drawable.ic_status_bluetooth;
            title = off ? "Bluetooth disconnected" : "Bluetooth connected";
            subtitle = message.replace(" disconnected", "").replace(" connected", "");
        }

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E6101520"));
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), Color.parseColor("#33FFFFFF"));
        pill.setBackground(bg);
        pill.setPadding(dp(14), dp(11), dp(20), dp(11));

        android.widget.ImageView badge = new android.widget.ImageView(context);
        badge.setImageResource(iconRes);
        badge.setColorFilter(accentColor);
        badge.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        int iconPad = dp(7);
        badge.setPadding(iconPad, iconPad, iconPad, iconPad);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setShape(GradientDrawable.OVAL);
        badgeBg.setColor(badgeBgColor);
        badge.setBackground(badgeBg);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        badgeLp.rightMargin = dp(12);
        pill.addView(badge, badgeLp);

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView label = new TextView(context);
        label.setText(title);
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setMaxLines(1);
        textCol.addView(label);

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView sub = new TextView(context);
            sub.setText(subtitle.trim());
            sub.setTextColor(Color.parseColor("#B3FFFFFF"));
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setMaxLines(1);
            textCol.addView(sub);
        }

        pill.addView(textCol);

        pill.setAlpha(0f);
        pill.setTranslationX(dp(36));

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
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = dp(24);
        params.y = dp(24);

        try {
            windowManager.addView(pill, params);
            pillView = pill;
        } catch (RuntimeException e) {
            showing = false;
            return;
        }

        pill.animate().alpha(1f).translationX(0f).setDuration(260).start();
        handler.postDelayed(() -> dismissAndContinue(pill), DISPLAY_MS);
    }

    private void dismissAndContinue(View view) {
        if (pillView != view) {
            showing = false;
            return;
        }
        view.animate().alpha(0f).translationX(dp(36)).setDuration(240).withEndAction(() -> {
            if (windowManager != null) {
                try {
                    windowManager.removeView(view);
                } catch (RuntimeException ignored) {
                }
            }
            if (pillView == view) pillView = null;
            showing = false;
            if (!stopped && !eventQueue.isEmpty()) {
                handler.postDelayed(this::showNext, 180L);
            }
        }).start();
    }

    private void dismissImmediate() {
        if (pillView != null && windowManager != null) {
            try {
                windowManager.removeView(pillView);
            } catch (RuntimeException ignored) {
            }
            pillView = null;
        }
        showing = false;
    }

    private void registerNetworkCallbacks() {
        connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivityManager == null) return;

        NetworkRequest wifiReq = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();
        wifiCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                scheduleWifiCheck(true, true);
            }

            @Override
            public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                boolean validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                scheduleWifiCheck(true, validated);
            }

            @Override
            public void onLost(Network network) {
                scheduleWifiCheck(false, false);
            }
        };
        try {
            connectivityManager.registerNetworkCallback(wifiReq, wifiCallback);
        } catch (RuntimeException ignored) {
        }

        NetworkRequest ethReq = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build();
        ethernetCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                if (!ethernetSeen) {
                    ethernetSeen = true;
                    if (isStartupQuiet()) return;
                }
                enqueue("Ethernet connected");
            }

            @Override
            public void onLost(Network network) {
                if (!ethernetSeen) {
                    ethernetSeen = true;
                    if (isStartupQuiet()) return;
                }
                enqueue("Ethernet disconnected");
            }
        };
        try {
            connectivityManager.registerNetworkCallback(ethReq, ethernetCallback);
        } catch (RuntimeException ignored) {
        }
    }

    private void scheduleWifiCheck(boolean connected, boolean validated) {
        if (pendingWifiEvent != null) handler.removeCallbacks(pendingWifiEvent);
        pendingWifiEvent = () -> {
            if (!wifiSeen) {
                wifiSeen = true;
                lastWifiConnected = connected;
                lastWifiValidated = validated;
                if (isStartupQuiet()) return;
            }
            if (connected == lastWifiConnected && validated == lastWifiValidated) return;
            lastWifiConnected = connected;
            lastWifiValidated = validated;

            if (!connected) {
                enqueue("Wi-Fi disconnected");
            } else if (!validated) {
                enqueue("No internet connection");
            } else {
                String ssid = readWifiSsid();
                enqueue(ssid != null ? "Wi-Fi connected (" + ssid + ")" : "Wi-Fi connected");
            }
        };
        handler.postDelayed(pendingWifiEvent, WIFI_DEBOUNCE_MS);
    }

    private String readWifiSsid() {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        try {
            WifiManager wm = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return null;
            WifiInfo info = wm.getConnectionInfo();
            if (info == null) return null;
            String raw = info.getSSID();
            if (raw == null || raw.isEmpty() || "<unknown ssid>".equalsIgnoreCase(raw)) return null;
            if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() > 2) {
                raw = raw.substring(1, raw.length() - 1);
            }
            return raw;
        } catch (SecurityException ignored) {
            return null;
        }
    }

    private final java.util.Map<String, Boolean> btLastState = new java.util.HashMap<>();
    private final java.util.Map<String, Long> btLastShownMs = new java.util.HashMap<>();
    private static final long BT_COOLDOWN_MS = 10_000L;

    private void registerBluetoothReceiver() {
        bluetoothReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (isStartupQuiet()) return;
                String action = intent.getAction();
                boolean isConnect = BluetoothDevice.ACTION_ACL_CONNECTED.equals(action);
                boolean isDisconnect = BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action);
                if (!isConnect && !isDisconnect) return;

                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                String name = safeBluetoothName(device);
                String key = (device != null && device.getAddress() != null)
                        ? device.getAddress() : name;

                Boolean prev = btLastState.get(key);
                if (prev != null && prev == isConnect) return; // Ignore duplicate state

                long now = System.currentTimeMillis();
                Long lastMs = btLastShownMs.get(key);
                if (lastMs != null && (now - lastMs) < BT_COOLDOWN_MS) {
                    btLastState.put(key, isConnect);
                    return; // Suppress rapid flapping
                }

                btLastState.put(key, isConnect);
                btLastShownMs.put(key, now);
                enqueue(name + (isConnect ? " connected" : " disconnected"));
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        registerSafe(bluetoothReceiver, filter);
    }

    private String safeBluetoothName(BluetoothDevice device) {
        if (device == null) return "Bluetooth device";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            return "Bluetooth device";
        }
        try {
            String n = device.getName();
            return (n != null && !n.trim().isEmpty()) ? n.trim() : "Bluetooth device";
        } catch (SecurityException ignored) {
            return "Bluetooth device";
        }
    }

    private void registerUsbReceiver() {
        usbReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (isStartupQuiet()) return;
                String action = intent.getAction();
                if (Intent.ACTION_MEDIA_MOUNTED.equals(action)) {
                    enqueue("USB drive connected");
                } else if (Intent.ACTION_MEDIA_UNMOUNTED.equals(action)
                        || Intent.ACTION_MEDIA_REMOVED.equals(action)) {
                    enqueue("USB drive removed");
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_MEDIA_MOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        filter.addAction(Intent.ACTION_MEDIA_REMOVED);
        filter.addDataScheme("file");
        registerSafe(usbReceiver, filter);
    }

    private void registerAudioCallback() {
        audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audioManager == null) return;
        audioCallback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                if (!audioInitialized) {
                    audioInitialized = true;
                    return;
                }
                if (isStartupQuiet()) return;
                for (AudioDeviceInfo d : addedDevices) {
                    if (isHeadphoneType(d.getType())) {
                        enqueue("Headphones connected");
                        return;
                    }
                }
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                if (!audioInitialized || isStartupQuiet()) return;
                for (AudioDeviceInfo d : removedDevices) {
                    if (isHeadphoneType(d.getType())) {
                        enqueue("Audio output switched to TV speakers");
                        return;
                    }
                }
            }
        };
        audioManager.registerAudioDeviceCallback(audioCallback, handler);
    }

    private static boolean isHeadphoneType(int type) {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == AudioDeviceInfo.TYPE_USB_HEADSET;
    }

    private void registerBatteryReceiver() {
        final android.content.SharedPreferences batteryPrefs =
                context.getSharedPreferences("bt_battery", Context.MODE_PRIVATE);
        batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                if (isStartupQuiet()) return;
                String action = intent.getAction();
                if (Intent.ACTION_BATTERY_LOW.equals(action)) {
                    enqueue("Battery low");
                } else if (ACTION_BT_BATTERY.equals(action)) {
                    int level = intent.getIntExtra(EXTRA_BT_BATTERY_LEVEL, -1);
                    if (level < 0 || level > 100) return;
                    BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    String name = safeBluetoothName(device);
                    String key = (device != null && device.getAddress() != null)
                            ? device.getAddress() : name;

                    int prev = batteryPrefs.getInt("lvl_" + key, -1);
                    String lastState = batteryPrefs.getString("state_" + key, "");
                    batteryPrefs.edit().putInt("lvl_" + key, level).apply();

                    if (prev >= 0 && prev <= 35 && level >= 80) {
                        batteryPrefs.edit().putString("state_" + key, "high").apply();
                        enqueue("New battery detected on " + name + " (" + level + "%)");
                    } else if (level <= 20 && !"low".equals(lastState)) {
                        batteryPrefs.edit().putString("state_" + key, "low").apply();
                        enqueue("Low battery on " + name + " (" + level + "%)");
                    } else if (level >= 95 && !"high".equals(lastState)) {
                        batteryPrefs.edit().putString("state_" + key, "high").apply();
                        enqueue(name + " battery high (" + level + "%)");
                    } else if (level > 30 && level < 85 && !"mid".equals(lastState)) {
                        batteryPrefs.edit().putString("state_" + key, "mid").apply();
                    }
                }
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_BATTERY_LOW);
        filter.addAction(ACTION_BT_BATTERY);
        registerSafe(batteryReceiver, filter);
    }

    private void registerSafe(BroadcastReceiver receiver, IntentFilter filter) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }
}
