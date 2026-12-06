package com.hqcodex.hqplayer;

import android.Manifest;
import android.content.ContentUris;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.content.pm.ActivityInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.media.ThumbnailUtils;
import android.util.Size;
import java.io.File;
import java.io.FileOutputStream;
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
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media._ID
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
                    o.put("mid", c.getLong(5));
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

    /** Sets screen orientation: auto, portrait or landscape. */
    @PluginMethod
    public void orient(PluginCall call) {
        String m = call.getString("mode", "auto");
        int v = ActivityInfo.SCREEN_ORIENTATION_FULL_USER;
        if ("portrait".equals(m)) v = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
        else if ("landscape".equals(m)) v = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        final int fv = v;
        getActivity().runOnUiThread(() -> getActivity().setRequestedOrientation(fv));
        call.resolve();
    }

    /** Creates a cached JPEG thumbnail (video frame or embedded album art). */
    @PluginMethod
    public void thumb(PluginCall call) {
        JSObject r = new JSObject();
        try {
            String path = call.getString("path");
            boolean video = Boolean.TRUE.equals(call.getBoolean("video", false));
            if (path != null) {
                File out = new File(getContext().getCacheDir(), (video ? "v_" : "a_") + Integer.toHexString(path.hashCode()) + ".jpg");
                File none = new File(out.getPath() + ".n2");
                if (!out.exists() && !none.exists()) {
                    Bitmap b = null;
                    try {
                        if (video) {
                            if (Build.VERSION.SDK_INT >= 29) {
                                b = ThumbnailUtils.createVideoThumbnail(new File(path), new Size(480, 270), null);
                            } else {
                                b = ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
                            }
                        } else {
                            MediaMetadataRetriever mr = new MediaMetadataRetriever();
                            try {
                                mr.setDataSource(path);
                                byte[] p = mr.getEmbeddedPicture();
                                if (p != null) {
                                    BitmapFactory.Options o = new BitmapFactory.Options();
                                    o.inJustDecodeBounds = true;
                                    BitmapFactory.decodeByteArray(p, 0, p.length, o);
                                    int s = 1;
                                    while (o.outWidth / s > 600) s *= 2;
                                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                                    o2.inSampleSize = s;
                                    b = BitmapFactory.decodeByteArray(p, 0, p.length, o2);
                                }
                            } finally {
                                mr.release();
                            }
                        }
                    } catch (Exception ignored) {
                    }
                    if (b == null && !video) {
                        long mid = call.getLong("mid", 0L);
                        if (mid > 0 && Build.VERSION.SDK_INT >= 29) {
                            try {
                                Uri u = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mid);
                                b = getContext().getContentResolver().loadThumbnail(u, new Size(512, 512), null);
                            } catch (Exception ignored) {
                            }
                        }
                        if (b == null) {
                            File dir = new File(path).getParentFile();
                            String[] names = { "cover.jpg", "folder.jpg", "albumart.jpg", "front.jpg", "Cover.jpg", "Folder.jpg", "AlbumArt.jpg", "cover.png", "folder.png" };
                            if (dir != null) {
                                for (String nm : names) {
                                    File f = new File(dir, nm);
                                    if (f.exists()) {
                                        b = sampled(f.getPath());
                                        if (b != null) break;
                                    }
                                }
                            }
                        }
                    }
                    if (b != null) {
                        try (FileOutputStream fo = new FileOutputStream(out)) {
                            b.compress(Bitmap.CompressFormat.JPEG, 80, fo);
                        }
                    } else {
                        none.createNewFile();
                    }
                }
                if (out.exists()) r.put("path", out.getAbsolutePath());
            }
        } catch (Exception ignored) {
        }
        call.resolve(r);
    }

    public static MediaScanPlugin inst;

    @Override
    public void load() {
        inst = this;
    }

    void emitAction(String action, double pos) {
        JSObject o = new JSObject();
        o.put("action", action);
        o.put("pos", pos);
        notifyListeners("mediaAction", o);
    }

    /** Shows or updates the media notification card (title, artwork, controls). */
    @PluginMethod
    public void mediaShow(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(getContext(), "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(getActivity(), new String[] { "android.permission.POST_NOTIFICATIONS" }, 77);
        }
        Intent i = new Intent(getContext(), MediaNotifService.class).setAction("hq.show")
            .putExtra("title", call.getString("title", ""))
            .putExtra("artist", call.getString("artist", ""))
            .putExtra("art", call.getString("art", ""))
            .putExtra("playing", Boolean.TRUE.equals(call.getBoolean("playing", false)))
            .putExtra("video", Boolean.TRUE.equals(call.getBoolean("video", false)))
            .putExtra("pos", call.getDouble("pos", 0.0).doubleValue())
            .putExtra("dur", call.getDouble("dur", 0.0).doubleValue());
        try {
            ContextCompat.startForegroundService(getContext(), i);
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void mediaHide(PluginCall call) {
        try {
            getContext().startService(new Intent(getContext(), MediaNotifService.class).setAction("hq.hide"));
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    private Bitmap sampled(String path) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int s = 1;
            while (o.outWidth / s > 600) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            return BitmapFactory.decodeFile(path, o2);
        } catch (Exception e) {
            return null;
        }
    }
}
