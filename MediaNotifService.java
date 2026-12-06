package com.hqcodex.hqplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.IBinder;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;

/** Foreground service: media notification card + MediaSession (lock screen, headset, Bluetooth). */
public class MediaNotifService extends Service {
    private static final String CH = "hq_media";
    private static final int ID = 4711;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    private MediaSessionCompat session;

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(CH, "HQ Player", NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
        session = new MediaSessionCompat(this, "HQPlayer");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { emit("play", 0); }
            @Override public void onPause() { emit("pause", 0); }
            @Override public void onSkipToNext() { emit("next", 0); }
            @Override public void onSkipToPrevious() { emit("prev", 0); }
            @Override public void onSeekTo(long p) { emit("seek", p / 1000.0); }
            @Override public void onStop() { emit("stop", 0); }
        });
        session.setActive(true);
    }

    private static void emit(String a, double pos) {
        MediaScanPlugin p = MediaScanPlugin.inst;
        if (p != null) p.emitAction(a, pos);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null || i.getAction() == null) return START_NOT_STICKY;
        String a = i.getAction();
        if ("hq.show".equals(a)) {
            show(i);
        } else if ("hq.hide".equals(a)) {
            stopForeground(true);
            stopSelf();
        } else if (a.startsWith("hq.do.")) {
            String act = a.substring(6);
            emit(act, 0);
            if ("stop".equals(act)) {
                stopForeground(true);
                stopSelf();
            }
        }
        return START_NOT_STICKY;
    }

    private PendingIntent pi(String act, int req) {
        Intent it = new Intent(this, MediaNotifService.class).setAction("hq.do." + act);
        return PendingIntent.getService(this, req, it, FLAGS);
    }

    private void show(Intent i) {
        String title = i.getStringExtra("title");
        String artist = i.getStringExtra("artist");
        String art = i.getStringExtra("art");
        boolean playing = i.getBooleanExtra("playing", false);
        boolean video = i.getBooleanExtra("video", false);
        long pos = (long) (i.getDoubleExtra("pos", 0) * 1000);
        long dur = (long) (i.getDoubleExtra("dur", 0) * 1000);

        Bitmap bm = null;
        if (art != null && !art.isEmpty()) {
            try { bm = BitmapFactory.decodeFile(art); } catch (Exception ignored) { }
        }
        MediaMetadataCompat.Builder mb = new MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, dur);
        if (bm != null) mb.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bm);
        session.setMetadata(mb.build());

        long acts = PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
            | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
            | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SEEK_TO
            | PlaybackStateCompat.ACTION_STOP;
        session.setPlaybackState(new PlaybackStateCompat.Builder()
            .setActions(acts)
            .setState(playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED, pos, playing ? 1f : 0f)
            .build());

        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent open = PendingIntent.getActivity(this, 0, launch, FLAGS);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(artist)
            .setLargeIcon(bm)
            .setContentIntent(open)
            .setDeleteIntent(pi("stop", 9))
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .addAction(video ? android.R.drawable.ic_media_rew : android.R.drawable.ic_media_previous,
                video ? "-10s" : "Previous", pi("prev", 1))
            .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", pi(playing ? "pause" : "play", 2))
            .addAction(video ? android.R.drawable.ic_media_ff : android.R.drawable.ic_media_next,
                video ? "+10s" : "Next", pi("next", 3))
            .setStyle(new MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2));
        Notification n = b.build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(ID, n);
        }
        // When paused, let the user swipe the card away.
        if (!playing && Build.VERSION.SDK_INT >= 24) {
            stopForeground(Service.STOP_FOREGROUND_DETACH);
        }
    }

    @Override
    public void onDestroy() {
        if (session != null) session.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
