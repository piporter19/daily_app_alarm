package com.pip.tracker;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONObject;

/** An alarm went off: start the ringing service (exact alarms are allowed to start one from the background). */
public class AlarmReceiver extends BroadcastReceiver {
    @SuppressLint("MissingPermission")
    @Override
    public void onReceive(Context c, Intent i) {
        int id = i.getIntExtra("id", 0), rep = i.getIntExtra("rep", 0);
        JSONObject it = PipAlarm.resolve(c, id);
        if (it == null) return;
        if (!i.getBooleanExtra("noCond", false) && !PipAlarm.condOk(c, it)) return;
        Intent s = new Intent(c, AlarmService.class).putExtra("id", id).putExtra("rep", rep);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
        } catch (Exception e) {
            try { NotificationManagerCompat.from(c).notify(AlarmService.NID + 1, PipAlarm.build(c, it, id, true)); } catch (Exception ignored) {}
        }
    }
}
