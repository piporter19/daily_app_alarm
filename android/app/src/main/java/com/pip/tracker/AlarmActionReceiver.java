package com.pip.tracker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** A button on the alarm notification. "Open" also brings the app up. */
public class AlarmActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String act = i.getStringExtra("act");
        PipAlarm.act(c, i.getIntExtra("id", 0), act);
        if ("open".equals(act)) {
            try { c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)); } catch (Exception ignored) {}
        }
    }
}
