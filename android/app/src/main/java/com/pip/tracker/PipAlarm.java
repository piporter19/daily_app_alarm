package com.pip.tracker;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Real alarms, like the Clock app: timetable blocks starting and the three daily goal reminders.
 * The page works out the next day and a half and hands over a list; this class sets them with
 * setAlarmClock (exact, ignores Doze), and AlarmService does the ringing.
 */
final class PipAlarm {
    private PipAlarm() {}

    static final String CH_SILENT = "pip_alarm_ring";
    static final String CH_LOUD = "pip_alarm_fallback";
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("alarm", Context.MODE_PRIVATE); }

    static JSONArray items(Context c) {
        try { return new JSONArray(sp(c).getString("items", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    /** Snoozes and re-rings: id -> {at, rep, item}. Kept across re-syncs. */
    static JSONObject late(Context c) {
        try { return new JSONObject(sp(c).getString("late", "{}")); } catch (Exception e) { return new JSONObject(); }
    }

    static JSONObject resolve(Context c, int id) {
        JSONArray a = items(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optInt("id") == id) return o;
        }
        JSONObject l = late(c).optJSONObject(String.valueOf(id));
        return l == null ? null : l.optJSONObject("item");
    }

    private static PendingIntent pi(Context c, int id, int rep, boolean noCond) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction("pip.alarm." + id)
            .putExtra("id", id).putExtra("rep", rep).putExtra("noCond", noCond);
        return PendingIntent.getBroadcast(c, 900000 + id, i, FLAGS);
    }

    static boolean canExact(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am != null && (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms());
    }

    static void arm(Context c, int id, long at, int rep, boolean noCond) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(c, id, rep, noCond);
        if (canExact(c)) {
            try {
                PendingIntent show = PendingIntent.getActivity(c, 950000 + id, new Intent(c, MainActivity.class), FLAGS);
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), p);
                return;
            } catch (SecurityException ignored) {}
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
    }

    static void cancel(Context c, int id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pi(c, id, 0, false));
    }

    static void cancelAll(Context c) {
        JSONArray a = items(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) cancel(c, o.optInt("id"));
        }
    }

    static void rebuild(Context c) {
        long now = System.currentTimeMillis();
        JSONArray a = items(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optLong("at") > now) arm(c, o.optInt("id"), o.optLong("at"), 0, false);
        }
        JSONObject l = late(c);
        Iterator<String> ks = l.keys();
        while (ks.hasNext()) {
            JSONObject e = l.optJSONObject(ks.next());
            JSONObject it = e == null ? null : e.optJSONObject("item");
            if (it != null && e.optLong("at") > now) arm(c, it.optInt("id"), e.optLong("at"), e.optInt("rep"), true);
        }
    }

    /** Ring this one again later (snooze, or a re-ring after nobody answered). */
    static void later(Context c, int id, long at, int rep) {
        try {
            JSONObject it = resolve(c, id);
            if (it == null) return;
            JSONObject l = late(c);
            long now = System.currentTimeMillis();
            List<String> dead = new ArrayList<>();
            Iterator<String> ks = l.keys();
            while (ks.hasNext()) { String k = ks.next(); JSONObject e = l.optJSONObject(k); if (e == null || e.optLong("at") < now - 3600000L) dead.add(k); }
            for (String k : dead) l.remove(k);
            l.put(String.valueOf(id), new JSONObject().put("at", at).put("rep", rep).put("item", it));
            sp(c).edit().putString("late", l.toString()).apply();
            arm(c, id, at, rep, true);
        } catch (Exception ignored) {}
    }

    static void forgetLate(Context c, int id) {
        JSONObject l = late(c);
        if (l.has(String.valueOf(id))) { l.remove(String.valueOf(id)); sp(c).edit().putString("late", l.toString()).apply(); }
    }

    /** Checked when it goes off: no point ringing "time for DSA" if a DSA timer is already running. */
    static boolean condOk(Context c, JSONObject it) {
        JSONObject cond = it.optJSONObject("cond");
        if (cond == null) return true;
        String rc = Nudge.snap(c).optString("runningCol", "");
        if (cond.has("skipIfRunning") && !rc.isEmpty() && rc.equals(cond.optString("skipIfRunning"))) return false;
        return true;
    }

    // ---------- the notification that goes with a ringing alarm ----------
    static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel s = new NotificationChannel(CH_SILENT, "Alarms", NotificationManager.IMPORTANCE_HIGH);
        s.setDescription("Timetable and goal alarms (the sound is played by the alarm itself)");
        s.setSound(null, null);
        s.enableVibration(false);
        s.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(s);
        NotificationChannel l = new NotificationChannel(CH_LOUD, "Alarms (backup)", NotificationManager.IMPORTANCE_HIGH);
        Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        l.setSound(u, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        l.enableVibration(true);
        nm.createNotificationChannel(l);
    }

    static PendingIntent screenPi(Context c, int id) {
        Intent full = new Intent(c, AlarmActivity.class).setAction("pip.alarmscreen." + id).putExtra("id", id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        return PendingIntent.getActivity(c, 960000 + id, full, FLAGS);
    }

    private static PendingIntent actPi(Context c, int id, String act) {
        Intent i = new Intent(c, AlarmActionReceiver.class).setAction("pip.alarmact." + id + "." + act).putExtra("id", id).putExtra("act", act);
        return PendingIntent.getBroadcast(c, 970000 + id, i, FLAGS);
    }

    static Notification build(Context c, JSONObject it, int id, boolean loud) {
        ensureChannels(c);
        String body = it.optString("body");
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, loud ? CH_LOUD : CH_SILENT)
            .setSmallIcon(R.drawable.ic_stat_pip)
            .setColor(0xFFF4B740)
            .setContentTitle(it.optString("title"))
            .setContentText(body)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(!loud)
            .setAutoCancel(loud)
            .setContentIntent(screenPi(c, id))
            .setFullScreenIntent(screenPi(c, id), true);
        for (String[] a : buttons(it)) b.addAction(0, a[1], actPi(c, id, a[0]));
        Notification n = b.build();
        if (loud) n.flags |= Notification.FLAG_INSISTENT;
        return n;
    }

    /** {action, label} pairs for this alarm, used by the notification and the alarm screen. */
    static List<String[]> buttons(JSONObject it) {
        List<String[]> out = new ArrayList<>();
        String kind = it.optString("kind"), col = it.optString("col", "");
        if (kind.equals("plan")) {
            out.add(col.isEmpty() ? new String[]{"done", "On it ✓"} : new String[]{"start", "Start " + col});
            out.add(new String[]{"snooze", "Snooze 5 min"});
            out.add(new String[]{"skip", "Skip this block"});
        } else if (kind.equals("goals")) {
            out.add(new String[]{"dismiss", "I'm on it 💪"});
            out.add(new String[]{"open", "Open my goals"});
        } else {
            out.add(new String[]{"dismiss", "Stop"});
            out.add(new String[]{"snooze", "Snooze 5 min"});
        }
        return out;
    }

    /** What a button does, from the notification or the alarm screen. */
    static void act(Context c, int id, String act) {
        JSONObject it = resolve(c, id);
        c.stopService(new Intent(c, AlarmService.class));
        NotificationManagerCompat.from(c).cancel(AlarmService.NID);
        NotificationManagerCompat.from(c).cancel(AlarmService.NID + 1);
        if (it == null) return;
        long now = System.currentTimeMillis();
        try {
            if ("snooze".equals(act)) { later(c, id, now + 5 * 60000L, 0); return; }
            forgetLate(c, id);
            cancel(c, id);
            if ("start".equals(act)) Nudge.addTap(c, new JSONObject().put("col", it.optString("col")).toString(), now);
            else if ("done".equals(act)) Nudge.addTap(c, new JSONObject().put("act", "planDone").put("id", it.optString("blockId")).toString(), now);
            else if ("skip".equals(act)) Nudge.addTap(c, new JSONObject().put("act", "planSkip").put("id", it.optString("blockId")).toString(), now);
        } catch (Exception ignored) {}
    }
}
