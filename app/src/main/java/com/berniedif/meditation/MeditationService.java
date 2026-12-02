package com.berniedif.meditation;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.Locale;

/**
 * 前台播放服务：背景音乐循环 + 语音引导一次。
 * 用户设定时间结束时，音乐（及仍在播放的语音）在 15 秒内渐弱淡出。
 */
public class MeditationService extends Service {

    public static final String ACTION_START = "com.berniedif.meditation.START";
    public static final String ACTION_STOP = "com.berniedif.meditation.STOP";
    public static final String ACTION_TICK = "com.berniedif.meditation.TICK";
    public static final String ACTION_DONE = "com.berniedif.meditation.DONE";
    public static final String EXTRA_MINUTES = "minutes";
    public static final String EXTRA_REMAINING = "remaining";
    public static final String EXTRA_VOICE_REMAINING = "voiceRemaining";

    private static final int NOTIF_ID = 1;
    private static final String CHANNEL = "meditation";
    private static final long FADE_MS = 15000;
    private static final float MUSIC_VOL = 0.55f;

    public static volatile boolean running = false;

    private MediaPlayer music;
    private MediaPlayer voice;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private AudioFocusRequest focusReq;
    private long endAtMs;
    private Runnable endRunnable;
    private Runnable voiceStartRunnable;
    private Runnable tickRunnable;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        NotificationChannel ch = new NotificationChannel(
                CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            if (running) fadeOutAndStop(2000);
            else stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(intent.getAction())) {
            if (running) stopNow(); // 重新开始
            int minutes = intent.getIntExtra(EXTRA_MINUTES, 15);
            begin(minutes);
        }
        return START_NOT_STICKY;
    }

    private void begin(int minutes) {
        running = true;
        startForeground(NOTIF_ID, buildNotification(getString(R.string.notif_preparing)));
        requestFocus();

        music = MediaPlayer.create(this, R.raw.music);
        music.setLooping(true);
        music.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        music.setVolume(0f, 0f);
        music.start();
        fadeIn(music, MUSIC_VOL, 5000);

        voiceStartRunnable = () -> {
            if (!running) return;
            voice = MediaPlayer.create(this, R.raw.voice);
            voice.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            voice.start();
        };
        handler.postDelayed(voiceStartRunnable, 3000);

        long total = minutes * 60000L;
        endAtMs = SystemClock.elapsedRealtime() + total;
        endRunnable = () -> fadeOutAndStop(FADE_MS);
        handler.postDelayed(endRunnable, total);
        startTick();
    }

    private void startTick() {
        tickRunnable = new Runnable() {
            @Override
            public void run() {
                if (!running) return;
                long rem = Math.max(0, endAtMs - SystemClock.elapsedRealtime());
                Intent i = new Intent(ACTION_TICK).setPackage(getPackageName());
                i.putExtra(EXTRA_REMAINING, rem);
                if (voice != null && voice.isPlaying()) {
                    i.putExtra(EXTRA_VOICE_REMAINING,
                            Math.max(0, voice.getDuration() - voice.getCurrentPosition()));
                }
                sendBroadcast(i);
                notifyUser(fmt(rem));
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(tickRunnable);
    }

    private void fadeIn(final MediaPlayer p, final float target, long durMs) {
        final int n = (int) Math.max(1, durMs / 100);
        fadeStep(p, 0f, target, n, 0);
    }

    private void fadeStep(final MediaPlayer p, final float from, final float to, final int n, final int i) {
        if (p == null) return;
        float f = (float) i / n;
        float v = from + (to - from) * f;
        try {
            p.setVolume(v, v);
        } catch (IllegalStateException ignored) {
            return;
        }
        if (i < n) {
            handler.postDelayed(() -> fadeStep(p, from, to, n, i + 1), 100);
        }
    }

    /** 渐弱淡出并结束。durMs：淡出时长。 */
    private void fadeOutAndStop(long durMs) {
        if (endRunnable != null) handler.removeCallbacks(endRunnable);
        if (voiceStartRunnable != null) handler.removeCallbacks(voiceStartRunnable);
        final MediaPlayer m = music;
        final MediaPlayer v = voice;
        final int n = (int) Math.max(1, durMs / 100);
        Runnable r = new Runnable() {
            int i = 0;
            @Override
            public void run() {
                i++;
                float f = 1f - (float) i / n;
                if (f < 0f) f = 0f;
                try { if (m != null) m.setVolume(MUSIC_VOL * f, MUSIC_VOL * f); } catch (Exception ignored) {}
                try { if (v != null) v.setVolume(f, f); } catch (Exception ignored) {}
                if (i < n) handler.postDelayed(this, 100);
                else stopNow();
            }
        };
        handler.post(r);
    }

    private void stopNow() {
        running = false;
        if (endRunnable != null) handler.removeCallbacks(endRunnable);
        if (voiceStartRunnable != null) handler.removeCallbacks(voiceStartRunnable);
        if (tickRunnable != null) handler.removeCallbacks(tickRunnable);
        releasePlayer(music);
        music = null;
        releasePlayer(voice);
        voice = null;
        abandonFocus();
        stopForeground(STOP_FOREGROUND_REMOVE);
        sendBroadcast(new Intent(ACTION_DONE).setPackage(getPackageName()));
        stopSelf();
    }

    private void releasePlayer(MediaPlayer p) {
        if (p == null) return;
        try {
            if (p.isPlaying()) p.stop();
        } catch (Exception ignored) {}
        try {
            p.release();
        } catch (Exception ignored) {}
    }

    private void requestFocus() {
        focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS
                            || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        pauseSafely();
                    } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                        resumeSafely();
                    }
                })
                .build();
        audio.requestAudioFocus(focusReq);
    }

    private void abandonFocus() {
        if (focusReq != null) {
            audio.abandonAudioFocusRequest(focusReq);
            focusReq = null;
        }
    }

    private void pauseSafely() {
        try { if (music != null && music.isPlaying()) music.pause(); } catch (Exception ignored) {}
        try { if (voice != null && voice.isPlaying()) voice.pause(); } catch (Exception ignored) {}
    }

    private void resumeSafely() {
        try { if (music != null && !music.isPlaying()) music.start(); } catch (Exception ignored) {}
        try { if (voice != null && !voice.isPlaying() && voiceStartRunnable != null) voice.start(); } catch (Exception ignored) {}
    }

    private Notification buildNotification(String state) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, MeditationService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_meditation)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(state)
                .setContentIntent(pi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null,
                        getString(R.string.notif_stop), stopPi).build())
                .build();
    }

    private void notifyUser(String remaining) {
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                .notify(NOTIF_ID, buildNotification(
                        getString(R.string.notif_playing, remaining)));
    }

    private static String fmt(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }

    @Override
    public void onDestroy() {
        if (running) stopNow();
        super.onDestroy();
    }
}
