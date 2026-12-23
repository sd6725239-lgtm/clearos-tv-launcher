package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Remote-friendly settings owned by the launcher; system settings stay one row away. */
public final class LauncherSettingsActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    static final String EXTRA_REORDER = "com.gathin.tvhome.extra.REORDER_FROM_SETTINGS";
    private SharedPreferences choices;
    private final TextView[] columnChoices = new TextView[4];
    private final TextView[] rowChoices = new TextView[4];
    private static final int[] DOCK_OPACITIES = {100, 70, 50, 30};
    private final TextView[] dockChoices = new TextView[DOCK_OPACITIES.length];
    private static final String[] CLOCK_FORMATS = {"system", "12", "24"};
    private final TextView[] clockChoices = new TextView[CLOCK_FORMATS.length];
    private TextView wallpaperChoice;
    private TextView animationsChoice;
    private TextView advancedChoice;
    private TextView followThemeChoice;
    private TextView openOnStartChoice;
    private int columns;
    private int rowsBelowDock;
    private int dockOpacity;
    private String clockFormat;
    private boolean animations;
    private boolean advancedEffects;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        Config config = Config.load(this);
        View reorderChoice = findViewById(R.id.reorderChoice);
        reorderChoice.setVisibility(config.launcherSettingsButton ? View.VISIBLE : View.GONE);
        reorderChoice.setOnClickListener(v -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
            finish();
        });
        columns = config.columns;
        rowsBelowDock = config.rowsBelowDock;
        dockOpacity = config.dockOpacity;
        clockFormat = config.clockFormat;
        animations = config.animations;
        advancedEffects = config.animations && config.advancedEffects;

        int[] ids = {R.id.columns4, R.id.columns5, R.id.columns6, R.id.columns7};
        for (int i = 0; i < ids.length; i++) {
            final int value = i + 4;
            columnChoices[i] = findViewById(ids[i]);
            columnChoices[i].setOnClickListener(v -> {
                if (columns == value) return;
                columns = value;
                choices.edit().putInt("columns", value).apply();
                changed();
                refresh();
            });
        }
        int[] rowIds = {R.id.rows0, R.id.rows1, R.id.rows2, R.id.rows3};
        for (int i = 0; i < rowIds.length; i++) {
            final int value = i;
            rowChoices[i] = findViewById(rowIds[i]);
            rowChoices[i].setOnClickListener(v -> {
                if (rowsBelowDock == value) return;
                rowsBelowDock = value;
                choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, value).apply();
                changed();
                refresh();
            });
        }
        int[] dockIds = {R.id.dock100, R.id.dock70, R.id.dock50, R.id.dock30};
        for (int i = 0; i < dockIds.length; i++) {
            final int value = DOCK_OPACITIES[i];
            dockChoices[i] = findViewById(dockIds[i]);
            dockChoices[i].setOnClickListener(v -> {
                if (dockOpacity == value) return;
                dockOpacity = value;
                choices.edit().putInt(Config.DOCK_OPACITY_KEY, value).apply();
                changed();
                refresh();
            });
        }
        int[] clockIds = {R.id.clockSystem, R.id.clock12, R.id.clock24};
        for (int i = 0; i < clockIds.length; i++) {
            final String value = CLOCK_FORMATS[i];
            clockChoices[i] = findViewById(clockIds[i]);
            clockChoices[i].setOnClickListener(v -> {
                if (value.equals(clockFormat)) return;
                clockFormat = value;
                choices.edit().putString(Config.CLOCK_FORMAT_KEY, value).apply();
                changed();
                refresh();
            });
        }
        // Mirror text alignment without globally opting the launcher into RTL. Numeric rows
        // still need explicit ordering in Android's no-supportsRtl compatibility mode.
        if (getResources().getBoolean(R.bool.rtl_menu_bar))
            findViewById(android.R.id.content).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (getResources().getBoolean(R.bool.rtl_app_grid)) {
            reverseRow(columnChoices);
            reverseRow(rowChoices);
            reverseRow(dockChoices);
            reverseRow(clockChoices);
        }
        wallpaperChoice = findViewById(R.id.wallpaperChoice);
        wallpaperChoice.setOnClickListener(v -> showWallpaperPicker());
        findViewById(R.id.addPhotoChoice).setOnClickListener(v -> pickPhotoFromFiles());
        findViewById(R.id.switchThemeChoice).setOnClickListener(v -> showThemeSwitcher());
        findViewById(R.id.ramManagerChoice).setOnClickListener(v -> showRamManager());
        findViewById(R.id.traktChoice).setOnClickListener(v -> showTraktDialog());
        addExtraControls((View) findViewById(R.id.traktChoice));
        animationsChoice = findViewById(R.id.animationsChoice);
        animationsChoice.setOnClickListener(v -> {
            animations = !animations;
            if (!animations) advancedEffects = false;
            choices.edit().putBoolean("animations", animations)
                    .putBoolean("advanced_effects", advancedEffects).apply();
            changed();
            refresh();
        });
        advancedChoice = findViewById(R.id.advancedChoice);
        advancedChoice.setOnClickListener(v -> {
            if (advancedEffects) {
                setAdvanced(false);
            } else {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.advanced_effects)
                        .setMessage(R.string.advanced_effects_warning)
                        .setPositiveButton(R.string.enable, (dialog, which) -> setAdvanced(true))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            }
        });
        openOnStartChoice = findViewById(R.id.openOnStartChoice);
        if (config.openOnStartChoice) {
            openOnStartChoice.setVisibility(View.VISIBLE);
            openOnStartChoice.setOnClickListener(v -> showOpenOnStartPicker());
        }
        followThemeChoice = findViewById(R.id.followThemeChoice);
        followThemeChoice.setOnClickListener(v -> {
            if (!hasOnTvChoices()) return;
            choices.edit().remove("columns").remove(Config.ROWS_BELOW_DOCK_KEY).remove("animations")
                    .remove("advanced_effects").remove(Config.WALLPAPER_CHOICE_KEY)
                    .remove(Config.DOCK_OPACITY_KEY).remove(Config.CLOCK_FORMAT_KEY).remove(OpenOnStart.KEY).commit();
            Config current = Config.load(this);
            columns = current.columns;
            rowsBelowDock = current.rowsBelowDock;
            dockOpacity = current.dockOpacity;
            clockFormat = current.clockFormat;
            animations = current.animations;
            advancedEffects = current.animations && current.advancedEffects;
            changed();
            refresh();
        });
        findViewById(R.id.defaultHomeChoice).setOnClickListener(v ->
                open(new Intent(this, HomeSettingsActivity.class)));
        findViewById(R.id.tvSettingsChoice).setOnClickListener(v ->
                open(SystemSettings.intent(this, Settings.ACTION_SETTINGS)));
        refresh();
        if (config.launcherSettingsButton) reorderChoice.requestFocus();
        else columnChoices[Math.max(0, Math.min(columns - 4, 3))].requestFocus();
    }

    private void reverseRow(TextView[] views) {
        LinearLayout row = (LinearLayout) views[0].getParent();
        row.removeAllViews();
        for (int i = views.length - 1; i >= 0; i--) row.addView(views[i]);
    }

    private void showWallpaperPicker() {
        File dir = Config.dir(this);
        List<File> images = new java.util.ArrayList<>(WallpaperRotation.images(
                dir == null ? null : new File(dir, "wallpapers")));
        // A theme with a single wallpaper.jpg offers that picture too (Config maps the choice back to it).
        File single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        if (single != null && single.isFile()) images.add(0, single);
        String[] labels = new String[images.size() + 1];
        for (int i = 0; i < images.size(); i++) labels[i] = images.get(i).getName();
        labels[images.size()] = getString(R.string.wallpaper_none);
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        int checked = "none".equals(current) ? images.size()
                : indexOf(images, current);
        new AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == images.size()) {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, "none").apply();
                    } else {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY,
                                images.get(which).getName()).apply();
                    }
                    changed();
                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNeutralButton(R.string.wallpaper_theme_default, (dialog, which) -> {
                    choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                    changed();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Off, then every app with a TV entry point by name. Saved at once; it is read on the next boot. */
    private void showOpenOnStartPicker() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        Intent tv = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(tv, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            boolean seen = false;
            for (String[] a : apps) seen |= a[1].equals(pkg);
            if (!seen) apps.add(new String[]{r.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        String[] labels = new String[apps.size() + 1];
        labels[0] = getString(R.string.off);
        String current = choices.getString(OpenOnStart.KEY, "");
        int checked = 0;
        for (int i = 0; i < apps.size(); i++) {
            labels[i + 1] = apps.get(i)[0];
            if (apps.get(i)[1].equals(current)) checked = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.open_on_start_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == 0) choices.edit().remove(OpenOnStart.KEY).apply();
                    else {
                        OpenOnStart.skipThisBoot(this);
                        choices.edit().putString(OpenOnStart.KEY, apps.get(which - 1)[1]).apply();
                    }
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** The picked app's name, its package when it is gone, or Off. */
    private String openOnStartLabel() {
        String pkg = choices.getString(OpenOnStart.KEY, "");
        if (pkg.isEmpty()) return getString(R.string.off);
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private static int indexOf(List<File> images, String name) {
        if (name == null) return -1;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getName().equals(name)) return i;
        }
        return -1;
    }

    /**
     * A choice was saved. Home rebuilds when it next resumes because the change count moved, whether these
     * settings are left with Back or with the remote's Home button (which cancels the activity result).
     */
    private void changed() {
        setResult(RESULT_OK);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY,
                choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    private void setAdvanced(boolean enabled) {
        advancedEffects = enabled;
        choices.edit().putBoolean("advanced_effects", enabled).apply();
        changed();
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < columnChoices.length; i++) {
            columnChoices[i].setSelected(columns == i + 4);
        }
        for (int i = 0; i < rowChoices.length; i++) {
            rowChoices[i].setSelected(rowsBelowDock == i);
        }
        for (int i = 0; i < dockChoices.length; i++) {
            dockChoices[i].setSelected(dockOpacity == DOCK_OPACITIES[i]);
        }
        for (int i = 0; i < clockChoices.length; i++) {
            clockChoices[i].setSelected(CLOCK_FORMATS[i].equals(clockFormat));
        }
        animationsChoice.setText(getString(R.string.animations_state,
                getString(animations ? R.string.on : R.string.off)));
        advancedChoice.setText(getString(R.string.advanced_effects_state,
                getString(advancedEffects ? R.string.on : R.string.off)));
        advancedChoice.setEnabled(animations);
        advancedChoice.setAlpha(animations ? 1f : 0.5f);
        String wallpaperCurrent = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        wallpaperChoice.setText(getString(R.string.wallpaper_state,
                "none".equals(wallpaperCurrent) ? getString(R.string.wallpaper_none)
                        : wallpaperCurrent != null ? wallpaperCurrent
                        : getString(R.string.wallpaper_theme_default)));
        openOnStartChoice.setText(getString(R.string.open_on_start_state, openOnStartLabel()));
        followThemeChoice.setSelected(!hasOnTvChoices());
    }

    private boolean hasOnTvChoices() {
        return choices.contains("columns") || choices.contains(Config.ROWS_BELOW_DOCK_KEY)
                || choices.contains("animations") || choices.contains("advanced_effects")
                || choices.contains(Config.WALLPAPER_CHOICE_KEY) || choices.contains(Config.DOCK_OPACITY_KEY)
                || choices.contains(Config.CLOCK_FORMAT_KEY) || choices.contains(OpenOnStart.KEY);
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }

    private static final int REQ_PICK_PHOTO = 9001;

    private void pickPhotoFromFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_PICK_PHOTO);
        } catch (ActivityNotFoundException e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            try {
                startActivityForResult(fallback, REQ_PICK_PHOTO);
            } catch (ActivityNotFoundException ex) {
                Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_PHOTO && resultCode == RESULT_OK && data != null && data.getData() != null) {
            android.net.Uri uri = data.getData();
            File themeDir = Config.dir(this);
            if (themeDir == null) {
                Toast.makeText(this, R.string.add_photo_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            File wpDir = new File(themeDir, "wallpapers");
            if (!wpDir.exists()) wpDir.mkdirs();
            String name = "custom_" + System.currentTimeMillis() + ".jpg";
            File out = new File(wpDir, name);
            try (java.io.InputStream in = getContentResolver().openInputStream(uri);
                 java.io.FileOutputStream fos = new java.io.FileOutputStream(out)) {
                if (in == null) throw new java.io.IOException("null stream");
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
                choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, name).apply();
                changed();
                refresh();
                Toast.makeText(this, R.string.add_photo_done, Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                if (out.exists()) out.delete();
                Toast.makeText(this, R.string.add_photo_failed, Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showThemeSwitcher() {
        String[] names = {"Midnight Glass (4-col)", "Minimal", "Onyx", "Aurora"};
        String[] jsons = {
                "{\"columns\":4,\"rows_below_dock\":1,\"background_color\":\"#0B0818\",\"wallpaper\":true,\"dock_glass\":true,\"dock_opacity\":70,\"ambient_glow\":true,\"app_glow\":true,\"glass_style\":\"glass\",\"show_greeting\":true,\"header_white\":true,\"clock_format\":\"12\",\"icon_only_buttons\":true,\"icon_only_inputs\":true,\"cinematic_home\":true,\"dock_apps\":[\"com.netflix.ninja\",\"com.google.android.youtube.tv\",\"com.amazon.amazonvideo.livingroom\",\"in.startv.hotstar\"]}",
                "{\"columns\":4,\"rows_below_dock\":1,\"background_color\":\"#000000\",\"wallpaper\":false,\"dock_glass\":false,\"dock_opacity\":100,\"ambient_glow\":false,\"app_glow\":false,\"glass_style\":\"glass\",\"show_greeting\":true,\"header_white\":true,\"clock_format\":\"12\",\"dock_apps\":[\"com.netflix.ninja\",\"com.google.android.youtube.tv\",\"com.amazon.amazonvideo.livingroom\",\"in.startv.hotstar\"]}",
                "{\"columns\":4,\"rows_below_dock\":1,\"background_color\":\"#0C0E12\",\"wallpaper\":false,\"dock_glass\":true,\"dock_opacity\":60,\"ambient_glow\":true,\"app_glow\":true,\"glass_style\":\"glass\",\"show_greeting\":true,\"header_white\":true,\"clock_format\":\"12\",\"dock_apps\":[\"com.netflix.ninja\",\"com.google.android.youtube.tv\",\"com.amazon.amazonvideo.livingroom\",\"in.startv.hotstar\"]}",
                "{\"columns\":4,\"rows_below_dock\":1,\"background_color\":\"#06141F\",\"wallpaper\":false,\"dock_glass\":true,\"dock_opacity\":65,\"ambient_glow\":true,\"app_glow\":true,\"glass_style\":\"glass\",\"show_greeting\":true,\"header_white\":true,\"clock_format\":\"12\",\"dock_apps\":[\"com.netflix.ninja\",\"com.google.android.youtube.tv\",\"com.amazon.amazonvideo.livingroom\",\"in.startv.hotstar\"]}"
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.switch_theme_label)
                .setItems(names, (d, which) -> {
                    File dir = Config.dir(this);
                    if (dir == null) return;
                    if (!dir.exists()) dir.mkdirs();
                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(new File(dir, "config.json"))) {
                        fos.write(jsons[which].getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        choices.edit().remove("columns").remove(Config.ROWS_BELOW_DOCK_KEY)
                                .remove(Config.DOCK_OPACITY_KEY).remove(Config.WALLPAPER_CHOICE_KEY).apply();
                        changed();
                        refresh();
                        Toast.makeText(this, getString(R.string.theme_switched, names[which]), Toast.LENGTH_SHORT).show();
                    } catch (Exception e) {
                        Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showRamManager() {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am == null) return;
        android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long availMb = mi.availMem / (1024L * 1024L);
        long totalMb = mi.totalMem / (1024L * 1024L);

        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> resolved = new ArrayList<>(pm.queryIntentActivities(main, 0));
        Intent fallbackMain = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(fallbackMain, 0)) {
            boolean exists = false;
            for (ResolveInfo ex : resolved) {
                if (ex.activityInfo.packageName.equals(ri.activityInfo.packageName)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) resolved.add(ri);
        }
        Collections.sort(resolved, (a, b) -> String.valueOf(a.loadLabel(pm))
                .compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        String[] labels = new String[resolved.size()];
        String[] pkgs = new String[resolved.size()];
        for (int i = 0; i < resolved.size(); i++) {
            labels[i] = resolved.get(i).loadLabel(pm) + "  (App info)";
            pkgs[i] = resolved.get(i).activityInfo.packageName;
        }
        String title = getString(R.string.ram_manager_label) + " \u2014 "
                + getString(R.string.ram_summary, String.valueOf(availMb), String.valueOf(totalMb));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(labels, (d, which) -> {
                    Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + pkgs[which]));
                    open(info);
                })
                .setPositiveButton(R.string.close_bg_apps, (d, which) -> {
                    try {
                        Intent tvMgr = new Intent()
                                .setClassName("com.xiaomi.mitv.tvmanager",
                                        "com.xiaomi.mitv.tvmanager.boost.ProcessManagerActivity")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(tvMgr);
                    } catch (Throwable ignored) {
                        RamCleaner.start(this, pkgs);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showTraktDialog() {
        if (TraktHelper.isConnected(this)) {
            List<String> items = TraktHelper.cachedItems(this);
            String title = getString(R.string.trakt_connected_label, items.size());
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setMessage(items.isEmpty() ? "No cached items yet. Tap Refresh now." : android.text.TextUtils.join("\n", items))
                    .setPositiveButton(R.string.trakt_refresh_now, (d, w) ->
                            TraktHelper.refreshItemsIfStale(this, true, list -> {
                                changed();
                                Toast.makeText(this, "Trakt updated (" + list.size() + " items)", Toast.LENGTH_SHORT).show();
                            }))
                    .setNeutralButton(R.string.trakt_disconnect, (d, w) -> {
                        TraktHelper.disconnect(this);
                        changed();
                        refresh();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        String existingCid = TraktHelper.clientId(this);
        if (!existingCid.isEmpty()) {
            startTraktDeviceFlow(existingCid);
            return;
        }
        android.widget.EditText input = new android.widget.EditText(this);
        input.setHint("Trakt Client ID");
        input.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle(R.string.trakt_connect_label)
                .setMessage(R.string.trakt_enter_client_id)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String cid = input.getText().toString().trim();
                    if (!cid.isEmpty()) startTraktDeviceFlow(cid);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void startTraktDeviceFlow(String cid) {
        Toast.makeText(this, "Requesting Trakt activation code\u2026", Toast.LENGTH_SHORT).show();
        TraktHelper.requestDeviceCode(this, cid, new TraktHelper.DeviceCodeCallback() {
            @Override
            public void onCode(String vUrl, String uCode, String dCode, int intervalSec, int expiresInSec) {
                LinearLayout box = new LinearLayout(LauncherSettingsActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(48, 36, 48, 24);
                TextView steps = new TextView(LauncherSettingsActivity.this);
                steps.setText("1. Visit https://auth.trakt.tv/activate on your phone or browser.\n2. Enter the activation code below:");
                steps.setTextColor(0xE6FFFFFF);
                steps.setTextSize(15f);
                box.addView(steps);
                TextView codeView = new TextView(LauncherSettingsActivity.this);
                codeView.setText(uCode);
                codeView.setTextColor(0xFFFFE066);
                codeView.setTextSize(34f);
                codeView.setLetterSpacing(0.22f);
                codeView.setGravity(android.view.Gravity.CENTER);
                codeView.setPadding(24, 28, 24, 28);
                android.graphics.drawable.GradientDrawable codeBg = new android.graphics.drawable.GradientDrawable();
                codeBg.setColor(0xFF141C33);
                codeBg.setCornerRadius(20f);
                codeBg.setStroke(2, 0x44FFFFFF);
                codeView.setBackground(codeBg);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                clp.topMargin = 28;
                clp.bottomMargin = 20;
                box.addView(codeView, clp);
                TextView status = new TextView(LauncherSettingsActivity.this);
                status.setText("Polling Trakt every " + intervalSec + "s for authorization\u2026");
                status.setTextColor(0xB3FFFFFF);
                status.setTextSize(13f);
                status.setGravity(android.view.Gravity.CENTER);
                box.addView(status);
                AlertDialog waitDialog = new AlertDialog.Builder(LauncherSettingsActivity.this)
                        .setTitle("Connect Trakt Account")
                        .setView(box)
                        .setNegativeButton("Close", null)
                        .create();
                waitDialog.show();
                TraktHelper.pollForToken(LauncherSettingsActivity.this, cid, dCode, intervalSec, expiresInSec,
                        new TraktHelper.PollCallback() {
                            @Override
                            public void onAuthorized() {
                                if (waitDialog.isShowing()) waitDialog.dismiss();
                                changed();
                                refresh();
                                Toast.makeText(LauncherSettingsActivity.this,
                                        R.string.trakt_connected_toast, Toast.LENGTH_SHORT).show();
                                TraktHelper.refreshItemsIfStale(LauncherSettingsActivity.this, true, list -> changed());
                            }

                            @Override
                            public void onError(String message) {
                                if (waitDialog.isShowing()) waitDialog.dismiss();
                                Toast.makeText(LauncherSettingsActivity.this,
                                        R.string.trakt_failed_toast, Toast.LENGTH_SHORT).show();
                            }
                        });
            }

            @Override
            public void onError(String message) {
                Toast.makeText(LauncherSettingsActivity.this,
                        R.string.trakt_failed_toast, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void addExtraControls(View anchor) {
        if (anchor == null || !(anchor.getParent() instanceof LinearLayout)) return;
        LinearLayout container = (LinearLayout) anchor.getParent();
        int insertAt = container.indexOfChild(anchor) + 1;

        TextView nextWp = makeControlRow(anchor, "Next wallpaper");
        nextWp.setOnClickListener(v -> {
            startActivity(new Intent(this, MainActivity.class)
                    .setAction(MainActivity.ACTION_NEXT_WALLPAPER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        });
        container.addView(nextWp, insertAt++);

        final TextView netSpeed = makeControlRow(anchor,
                "Network speed: " + (NetworkSpeedOverlay.isEnabled(this) ? "On" : "Off"));
        netSpeed.setOnClickListener(v -> {
            NetworkSpeedOverlay.toggle(this);
            netSpeed.setText("Network speed: " + (NetworkSpeedOverlay.isEnabled(this) ? "On" : "Off"));
        });
        container.addView(netSpeed, insertAt++);

        final TextView calm = makeControlRow(anchor,
                "Calm mode: " + (CalmSleepManager.isCalm(this) ? "On" : "Off"));
        calm.setOnClickListener(v -> {
            CalmSleepManager.toggleCalm(this);
            calm.setText("Calm mode: " + (CalmSleepManager.isCalm(this) ? "On" : "Off"));
        });
        container.addView(calm, insertAt++);

        final TextView sleep = makeControlRow(anchor,
                "Sleep timer: " + CalmSleepManager.sleepLabel());
        sleep.setOnClickListener(v -> {
            CalmSleepManager.cycleSleepTimer(this);
            sleep.setText("Sleep timer: " + CalmSleepManager.sleepLabel());
        });
        container.addView(sleep, insertAt++);

        TextView media = makeControlRow(anchor, "Play / Pause media");
        media.setOnClickListener(v -> {
            android.media.AudioManager am = getSystemService(android.media.AudioManager.class);
            if (am != null) {
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(
                        android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(
                        android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
            }
        });
        container.addView(media, insertAt);
    }

    private TextView makeControlRow(View styleRef, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setFocusable(true);
        tv.setClickable(true);
        if (styleRef instanceof TextView) {
            TextView ref = (TextView) styleRef;
            tv.setTextColor(ref.getTextColors());
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ref.getTextSize());
            tv.setTypeface(ref.getTypeface());
            tv.setGravity(ref.getGravity());
        } else {
            tv.setTextColor(0xFFFFFFFF);
            tv.setTextSize(15f);
        }
        tv.setPadding(styleRef.getPaddingLeft(), styleRef.getPaddingTop(),
                styleRef.getPaddingRight(), styleRef.getPaddingBottom());
        if (styleRef.getBackground() != null && styleRef.getBackground().getConstantState() != null) {
            tv.setBackground(styleRef.getBackground().getConstantState().newDrawable().mutate());
        }
        if (styleRef.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams rlp = (LinearLayout.LayoutParams) styleRef.getLayoutParams();
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(rlp.width, rlp.height);
            lp.setMargins(rlp.leftMargin, rlp.topMargin, rlp.rightMargin, rlp.bottomMargin);
            tv.setLayoutParams(lp);
        }
        return tv;
    }
}
