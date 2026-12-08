package com.pip.tracker;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import org.json.JSONObject;

/** Rings on the alarm volume (so it works in silent mode), vibrates, and shows the alarm screen. */
public class AlarmService extends Service {
    static final int NID = 77001;
    static volatile int currentId = -1;

    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaPlayer mp;
    private Vibrator vib;
    private PowerManager.WakeLock wl;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        if (i == null) { stopSelf(); return START_NOT_STICKY; }
        final int id = i.getIntExtra("id", 0), rep = i.getIntExtra("rep", 0);
        JSONObject it = PipAlarm.resolve(this, id);
        if (it == null) { stopSelf(); return START_NOT_STICKY; }
        Notification n = PipAlarm.build(this, it, id, false);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NID, n);
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        stopRinging();
        h.removeCallbacksAndMessages(null);
        currentId = id;
        ring();
        // over other apps too, when "Display over other apps" is allowed (the full-screen intent only shows on a locked/off screen)
        if (Settings.canDrawOverlays(this)) {
            try { startActivity(new Intent(this, AlarmActivity.class).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
        final int ringSec = Math.max(10, it.optInt("ringSec", 60)), repeats = it.optInt("repeats", 0);
        h.postDelayed(() -> {
            if (rep < repeats) PipAlarm.later(this, id, System.currentTimeMillis() + 5 * 60000L, rep + 1);
            stopSelf();
        }, ringSec * 1000L);
        return START_NOT_STICKY;
    }

    private void ring() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) { wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pip:alarm"); wl.acquire(10 * 60000L); }
        } catch (Exception ignored) {}
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null && am.getStreamVolume(AudioManager.STREAM_ALARM) == 0)
                am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 2 / 3), 0);
        } catch (Exception ignored) {}
        Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            mp.setDataSource(this, u);
            mp.setLooping(true);
            mp.prepare();
            mp.start();
        } catch (Exception e) { if (mp != null) { try { mp.release(); } catch (Exception ignored) {} } mp = null; }
        try {
            vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            long[] pat = {0, 800, 700};
            if (vib != null) {
                if (Build.VERSION.SDK_INT >= 26) vib.vibrate(VibrationEffect.createWaveform(pat, 0));
                else vib.vibrate(pat, 0);
            }
        } catch (Exception ignored) {}
    }

    private void stopRinging() {
        if (mp != null) { try { mp.stop(); } catch (Exception ignored) {} try { mp.release(); } catch (Exception ignored) {} mp = null; }
        if (vib != null) { try { vib.cancel(); } catch (Exception ignored) {} vib = null; }
        if (wl != null) { try { if (wl.isHeld()) wl.release(); } catch (Exception ignored) {} wl = null; }
    }

    @Override
    public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        stopRinging();
        currentId = -1;
        super.onDestroy();
    }
}
