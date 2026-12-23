package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads local Android TV Watch Next / Continue Watching entries (no API key, no network).
 * Gracefully returns an empty list if the firmware denies READ_EPG_DATA or no app publishes rows.
 */
final class WatchNextHelper {
    private static final Uri WATCH_NEXT_URI = Uri.parse("content://android.media.tv/watch_next_program");
    private static final String[] PROJECTION = {
            "title",
            "package_name",
            "intent_uri",
            "last_playback_position_millis",
            "duration_millis"
    };

    static final class Item {
        final String title;
        final String packageName;
        final String intentUri;
        final int progressPct;

        Item(String title, String packageName, String intentUri, int progressPct) {
            this.title = title;
            this.packageName = packageName;
            this.intentUri = intentUri;
            this.progressPct = progressPct;
        }
    }

    private WatchNextHelper() {
    }

    private static final Uri PREVIEW_URI = Uri.parse("content://android.media.tv/preview_program");
    private static final String YT_PKG = "com.google.android.youtube.tv";

    static List<Item> load(Context ctx, int limit) {
        List<Item> out = new ArrayList<>();
        queryUri(ctx, WATCH_NEXT_URI, null, null, out, limit);
        if (out.size() < limit) {
            queryUri(ctx, PREVIEW_URI, "package_name = ?", new String[]{YT_PKG}, out, limit);
        }
        return out;
    }

    private static void queryUri(Context ctx, Uri uriTarget, String selection, String[] args,
                                 List<Item> out, int limit) {
        try (Cursor c = ctx.getContentResolver().query(
                uriTarget, PROJECTION, selection, args, null)) {
            if (c == null) return;
            int idxTitle = c.getColumnIndex("title");
            int idxPkg = c.getColumnIndex("package_name");
            int idxIntent = c.getColumnIndex("intent_uri");
            int idxPos = c.getColumnIndex("last_playback_position_millis");
            int idxDur = c.getColumnIndex("duration_millis");
            while (c.moveToNext() && out.size() < limit) {
                String title = idxTitle >= 0 ? c.getString(idxTitle) : null;
                String pkg = idxPkg >= 0 ? c.getString(idxPkg) : null;
                String uri = idxIntent >= 0 ? c.getString(idxIntent) : null;
                if (title == null || title.trim().isEmpty()) continue;
                String cleanTitle = title.trim();
                boolean dup = false;
                for (Item existing : out) {
                    if (existing.title.equalsIgnoreCase(cleanTitle)) {
                        dup = true;
                        break;
                    }
                }
                if (dup) continue;
                int pct = 0;
                if (idxPos >= 0 && idxDur >= 0) {
                    long pos = c.getLong(idxPos);
                    long dur = c.getLong(idxDur);
                    if (dur > 0 && pos > 0) {
                        pct = (int) Math.min(100, Math.round((pos * 100.0) / dur));
                    }
                }
                out.add(new Item(cleanTitle, pkg == null ? "" : pkg, uri == null ? "" : uri, pct));
            }
        } catch (Throwable ignored) {
            // Firmware may restrict tv provider queries; skip silently.
        }
    }

    static void open(Context ctx, Item item) {
        if (!item.intentUri.isEmpty()) {
            try {
                Intent i = Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return;
            } catch (Throwable ignored) {
                // Fall back to launching the owning package.
            }
        }
        if (!item.packageName.isEmpty()) {
            Intent launch = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(item.packageName);
            if (launch == null) {
                launch = ctx.getPackageManager().getLaunchIntentForPackage(item.packageName);
            }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    ctx.startActivity(launch);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
