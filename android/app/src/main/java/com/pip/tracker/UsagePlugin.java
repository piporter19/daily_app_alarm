package com.pip.tracker;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads how long each app was on screen, from Android's own usage history. Read-only, stays on the phone until the page saves a summary. */
@CapacitorPlugin(name = "Usage")
public class UsagePlugin extends Plugin {

    private boolean granted() {
        Context c = getContext();
        AppOpsManager ao = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        if (ao == null) return false;
        int mode = Build.VERSION.SDK_INT >= 29
            ? ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
            : ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    @PluginMethod
    public void getStatus(PluginCall call) {
        JSObject r = new JSObject();
        r.put("granted", granted());
        call.resolve(r);
    }

    @PluginMethod
    public void openSettings(PluginCall call) {
        Context c = getContext();
        Intent i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); }
        catch (Exception e) {
            try { c.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
        call.resolve();
    }

    private static final class Sess { String pkg; long s, e; Sess(String p, long s, long e) { pkg = p; this.s = s; this.e = e; } }

    /**
     * days: [{date, from, to}] (epoch ms, local-midnight to midnight or now); pkgs: apps whose exact on-screen periods are wanted.
     * Returns per day the minutes for every app plus the periods for the wanted apps.
     */
    @PluginMethod
    public void getUsage(PluginCall call) {
        if (!granted()) { call.reject("not_granted"); return; }
        try {
            Context c = getContext();
            PackageManager pm = c.getPackageManager();
            JSArray days = call.getArray("days");
            JSArray want = call.getArray("pkgs");
            if (days == null || days.length() == 0) { call.reject("no_days"); return; }
            Set<String> wanted = new HashSet<>();
            if (want != null) for (int i = 0; i < want.length(); i++) wanted.add(want.getString(i));

            // only real, launchable apps count (not the keyboard, system UI or the launcher), and not Pip itself
            Set<String> launchable = new HashSet<>();
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) launchable.add(ri.activityInfo.packageName);
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) launchable.remove(ri.activityInfo.packageName);
            launchable.remove(c.getPackageName());
            launchable.addAll(wanted);

            long lo = Long.MAX_VALUE, hi = 0;
            for (int i = 0; i < days.length(); i++) {
                JSONObject d = days.getJSONObject(i);
                lo = Math.min(lo, d.getLong("from")); hi = Math.max(hi, d.getLong("to"));
            }
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            UsageEvents ev = um.queryEvents(lo - 6 * 3600000L, hi);
            UsageEvents.Event e = new UsageEvents.Event();
            List<Sess> all = new ArrayList<>();
            String cur = null; long start = 0; Set<String> open = new HashSet<>();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int t = e.getEventType(); long ts = e.getTimeStamp(); String p = e.getPackageName(), cls = e.getClassName() == null ? "" : e.getClassName();
                if (t == 1) {                                   // an activity came to the front
                    if (cur != null && !cur.equals(p)) { all.add(new Sess(cur, start, ts)); cur = null; open.clear(); }
                    if (cur == null) { cur = p; start = ts; }
                    open.add(cls);
                } else if (t == 2) {                            // an activity went to the back
                    if (p.equals(cur)) { open.remove(cls); if (open.isEmpty()) { all.add(new Sess(cur, start, ts)); cur = null; } }
                } else if (t == 16 || t == 17) {                // screen off / lock screen
                    if (cur != null) { all.add(new Sess(cur, start, ts)); cur = null; open.clear(); }
                }
            }
            if (cur != null) all.add(new Sess(cur, start, Math.min(hi, System.currentTimeMillis())));

            JSArray outDays = new JSArray();
            Map<String, String> labels = new HashMap<>();
            for (int i = 0; i < days.length(); i++) {
                JSONObject d = days.getJSONObject(i);
                long from = d.getLong("from"), to = d.getLong("to");
                Map<String, Long> tot = new HashMap<>();
                Map<String, JSONArray> per = new HashMap<>();
                for (Sess s : all) {
                    if (!launchable.contains(s.pkg)) continue;
                    long a = Math.max(from, s.s), b = Math.min(to, s.e);
                    if (b - a < 1000) continue;
                    tot.put(s.pkg, (tot.containsKey(s.pkg) ? tot.get(s.pkg) : 0L) + (b - a));
                    if (wanted.contains(s.pkg)) {
                        JSONArray arr = per.get(s.pkg);
                        if (arr == null) { arr = new JSONArray(); per.put(s.pkg, arr); }
                        arr.put(new JSONArray().put(a).put(b));
                    }
                }
                JSArray apps = new JSArray();
                for (Map.Entry<String, Long> en : tot.entrySet()) {
                    if (en.getValue() < 30000L) continue;
                    apps.put(new JSObject().put("pkg", en.getKey()).put("ms", en.getValue()));
                    if (!labels.containsKey(en.getKey())) {
                        String lb = en.getKey();
                        try { lb = pm.getApplicationLabel(pm.getApplicationInfo(en.getKey(), 0)).toString(); } catch (Exception ignored) {}
                        labels.put(en.getKey(), lb);
                    }
                }
                JSObject sess = new JSObject();
                for (Map.Entry<String, JSONArray> en : per.entrySet()) sess.put(en.getKey(), en.getValue());
                outDays.put(new JSObject().put("date", d.getString("date")).put("apps", apps).put("sessions", sess));
            }
            JSObject lab = new JSObject();
            for (Map.Entry<String, String> en : labels.entrySet()) lab.put(en.getKey(), en.getValue());
            JSObject r = new JSObject();
            r.put("days", outDays);
            r.put("labels", lab);
            call.resolve(r);
        } catch (Exception ex) {
            call.reject("usage_failed: " + ex.getMessage());
        }
    }
}
