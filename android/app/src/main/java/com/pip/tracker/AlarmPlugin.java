package com.pip.tracker;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import androidx.core.app.NotificationManagerCompat;
import org.json.JSONObject;

@CapacitorPlugin(name = "PipAlarm")
public class AlarmPlugin extends Plugin {

    /** Replace every scheduled alarm with this list: [{id, at, kind, title, body, col?, blockId?, ringSec, repeats, cond?}]. */
    @PluginMethod
    public void sync(PluginCall call) {
        Context c = getContext();
        PipAlarm.cancelAll(c);
        JSArray items = call.getArray("items");
        PipAlarm.sp(c).edit().putString("items", items == null ? "[]" : items.toString()).apply();
        PipAlarm.rebuild(c);
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        Context c = getContext();
        JSObject r = new JSObject();
        r.put("notifications", NotificationManagerCompat.from(c).areNotificationsEnabled());
        r.put("exact", PipAlarm.canExact(c));
        boolean fs = true;
        if (Build.VERSION.SDK_INT >= 34) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            fs = nm != null && nm.canUseFullScreenIntent();
        }
        r.put("fullScreen", fs);
        r.put("overlay", Settings.canDrawOverlays(c));
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        r.put("battery", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        call.resolve(r);
    }

    @PluginMethod
    public void openSettings(PluginCall call) {
        Context c = getContext();
        String which = call.getString("which", "notifications");
        Uri pkg = Uri.parse("package:" + c.getPackageName());
        Intent i;
        if ("alarms".equals(which) && Build.VERSION.SDK_INT >= 31) i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
        else if ("fullScreen".equals(which) && Build.VERSION.SDK_INT >= 34) i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg);
        else if ("overlay".equals(which)) i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg);
        else if ("battery".equals(which)) i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg);
        else if ("app".equals(which)) i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
        else i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); }
        catch (Exception e) {
            try { c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
        call.resolve();
    }

    /** Rings a test alarm a few seconds from now, so you can lock the phone and see it. */
    @PluginMethod
    public void test(PluginCall call) {
        Context c = getContext();
        try {
            int id = 399999;
            JSONObject it = new JSONObject().put("id", id).put("kind", "test")
                .put("title", call.getString("title", "Pip alarm test ⏰"))
                .put("body", call.getString("body", "This is how your timetable and goal alarms will ring."))
                .put("ringSec", 20).put("repeats", 0);
            JSONObject l = PipAlarm.late(c);
            l.put(String.valueOf(id), new JSONObject().put("at", System.currentTimeMillis() + 8000L).put("rep", 0).put("item", it));
            PipAlarm.sp(c).edit().putString("late", l.toString()).apply();
            PipAlarm.arm(c, id, System.currentTimeMillis() + call.getInt("inSec", 8) * 1000L, 0, true);
            call.resolve();
        } catch (Exception e) { call.reject("failed"); }
    }
}
