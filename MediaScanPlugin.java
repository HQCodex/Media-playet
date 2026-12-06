package com.hqcodex.hqplayer;

import android.Manifest;
import android.database.Cursor;
import android.os.Build;
import android.provider.MediaStore;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

/** Lists audio and video files from MediaStore (HQ Player auto-scan). */
@CapacitorPlugin(
    name = "MediaScan",
    permissions = {
        @Permission(alias = "storage", strings = { Manifest.permission.READ_EXTERNAL_STORAGE }),
        @Permission(alias = "audio", strings = { "android.permission.READ_MEDIA_AUDIO" }),
        @Permission(alias = "video", strings = { "android.permission.READ_MEDIA_VIDEO" })
    }
)
public class MediaScanPlugin extends Plugin {

    private String[] aliases() {
        return Build.VERSION.SDK_INT >= 33 ? new String[] { "audio", "video" } : new String[] { "storage" };
    }

    private boolean granted() {
        for (String a : aliases()) {
            if (getPermissionState(a) != PermissionState.GRANTED) return false;
        }
        return true;
    }

    @PluginMethod
    public void scan(PluginCall call) {
        if (granted()) {
            query(call);
        } else {
            requestPermissionForAliases(aliases(), call, "permCallback");
        }
    }

    @PermissionCallback
    private void permCallback(PluginCall call) {
        if (granted()) {
            query(call);
        } else {
            call.reject("denied");
        }
    }

    private void query(PluginCall call) {
        try {
            JSArray songs = new JSArray();
            String[] ap = {
                MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA
            };
            try (Cursor c = getContext().getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ap,
                MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")) {
                while (c != null && c.moveToNext()) {
                    String path = c.getString(4);
                    if (path == null) continue;
                    JSObject o = new JSObject();
                    o.put("title", c.getString(0));
                    o.put("artist", c.getString(1));
                    o.put("album", c.getString(2));
                    o.put("duration", c.getLong(3) / 1000.0);
                    o.put("path", path);
                    songs.put(o);
                }
            }

            JSArray videos = new JSArray();
            String[] vp = {
                MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATA,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME
            };
            try (Cursor c = getContext().getContentResolver().query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, vp, null, null,
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
                while (c != null && c.moveToNext()) {
                    String path = c.getString(3);
                    if (path == null) continue;
                    JSObject o = new JSObject();
                    o.put("name", c.getString(0));
                    o.put("duration", c.getLong(1) / 1000.0);
                    o.put("size", c.getLong(2));
                    o.put("path", path);
                    o.put("folder", c.getString(4));
                    videos.put(o);
                }
            }

            JSObject res = new JSObject();
            res.put("songs", songs);
            res.put("videos", videos);
            call.resolve(res);
        } catch (Exception e) {
            call.reject("scan failed: " + e.getMessage());
        }
    }
}
