package com.pip.tracker;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

/** Focus session state, shared by the plugin, the accessibility service and the block screen. */
final class FocusPrefs {
    private FocusPrefs() {}

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("focus", Context.MODE_PRIVATE); }

    /** True while a session is running and its time has not run out. */
    static boolean active(Context c) {
        SharedPreferences p = sp(c);
        return p.getBoolean("active", false) && System.currentTimeMillis() < p.getLong("endAt", 0);
    }

    /** If the timer ran out while nobody was looking, close the session as completed. */
    static void normalize(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("active", false) && System.currentTimeMillis() >= p.getLong("endAt", 0)) end(c, "completed");
    }

    static Set<String> allowed(Context c) { return new HashSet<>(sp(c).getStringSet("allowed", new HashSet<String>())); }

    static void start(Context c, long endAt, Set<String> allowed, String habit, int exitDelaySec,
                      String password, int minWords, int unlockMin, boolean endNeedsPw) {
        String salt = "", hash = "";
        if (password != null && !password.isEmpty()) { salt = newSalt(); hash = hash(salt, password); }
        sp(c).edit().putBoolean("active", true).putLong("startedAt", System.currentTimeMillis()).putLong("endAt", endAt)
            .putStringSet("allowed", allowed).putString("habit", habit == null ? "" : habit)
            .putInt("exitDelay", exitDelaySec).putString("blocked", "{}").remove("lastEndReason")
            .putString("pwSalt", salt).putString("pwHash", hash).putInt("minWords", Math.max(0, minWords))
            .putInt("unlockMin", Math.max(0, unlockMin)).putBoolean("endNeedsPw", endNeedsPw && !hash.isEmpty())
            .putString("unlocks", "{}").putString("unlocked", "{}").putInt("fails", 0).putLong("lockUntil", 0).apply();
    }

    // ---------- the "why do you want this?" + password gate ----------
    static boolean hasPw(Context c) { return !sp(c).getString("pwHash", "").isEmpty(); }
    static int minWords(Context c) { return sp(c).getInt("minWords", 0); }
    static boolean gate(Context c) { return hasPw(c) || minWords(c) > 0; }

    private static String newSalt() {
        byte[] b = new byte[16]; new java.security.SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    private static String hash(String salt, String pw) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest((salt + ":" + pw).getBytes("UTF-8"));
            StringBuilder s = new StringBuilder(); for (byte x : d) s.append(String.format("%02x", x));
            return s.toString();
        } catch (Exception e) { return ""; }
    }

    /** Seconds the password box is locked after too many wrong tries (0 = open). */
    static int lockedSeconds(Context c) {
        long left = sp(c).getLong("lockUntil", 0) - System.currentTimeMillis();
        return left > 0 ? (int) ((left + 999) / 1000) : 0;
    }

    /** True if right. Three wrong tries in a row lock the box for a minute. */
    static boolean checkPw(Context c, String attempt) {
        if (!hasPw(c)) return true;
        SharedPreferences p = sp(c);
        if (lockedSeconds(c) > 0) return false;
        boolean ok = hash(p.getString("pwSalt", ""), attempt == null ? "" : attempt).equals(p.getString("pwHash", ""));
        if (ok) { p.edit().putInt("fails", 0).apply(); return true; }
        int f = p.getInt("fails", 0) + 1;
        if (f >= 3) p.edit().putInt("fails", 0).putLong("lockUntil", System.currentTimeMillis() + 60000L).apply();
        else p.edit().putInt("fails", f).apply();
        return false;
    }

    static boolean isUnlocked(Context c, String pkg) {
        try { return new JSONObject(sp(c).getString("unlocks", "{}")).optLong(pkg, 0) > System.currentTimeMillis(); }
        catch (Exception e) { return false; }
    }

    /** Soonest time (ms) at which a temporary unlock runs out, or 0 if none is pending. */
    static long nextUnlockExpiry(Context c) {
        long best = 0, now = System.currentTimeMillis();
        try {
            JSONObject o = new JSONObject(sp(c).getString("unlocks", "{}"));
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) { long u = o.optLong(it.next(), 0); if (u > now && (best == 0 || u < best)) best = u; }
        } catch (Exception ignored) {}
        return best;
    }

    static void unlock(Context c, String pkg) {
        try {
            SharedPreferences p = sp(c);
            long end = p.getLong("endAt", 0), mins = p.getInt("unlockMin", 5);
            long until = mins <= 0 ? end : Math.min(end, System.currentTimeMillis() + mins * 60000L);
            JSONObject o = new JSONObject(p.getString("unlocks", "{}")); o.put(pkg, until);
            JSONObject u = new JSONObject(p.getString("unlocked", "{}")); u.put(pkg, u.optInt(pkg, 0) + 1);
            p.edit().putString("unlocks", o.toString()).putString("unlocked", u.toString()).apply();
        } catch (Exception ignored) {}
    }

    static int unlockedTotal(Context c) {
        try {
            JSONObject o = new JSONObject(sp(c).getString("unlocked", "{}"));
            int n = 0; java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) n += o.optInt(it.next(), 0);
            return n;
        } catch (Exception e) { return 0; }
    }

    static void end(Context c, String reason) {
        SharedPreferences p = sp(c);
        p.edit().putBoolean("active", false).putString("lastEndReason", reason).putLong("lastEndAt", System.currentTimeMillis())
            .putLong("lastStartedAt", p.getLong("startedAt", 0)).putString("lastHabit", p.getString("habit", "")).apply();
    }

    static void ackEnd(Context c) { sp(c).edit().remove("lastEndReason").apply(); }

    static void addBlocked(Context c, String pkg) {
        try {
            SharedPreferences p = sp(c);
            JSONObject o = new JSONObject(p.getString("blocked", "{}"));
            o.put(pkg, o.optInt(pkg, 0) + 1);
            p.edit().putString("blocked", o.toString()).apply();
        } catch (Exception ignored) {}
    }

    static int blockedTotal(Context c) {
        try {
            JSONObject o = new JSONObject(sp(c).getString("blocked", "{}"));
            int n = 0; java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) n += o.optInt(it.next(), 0);
            return n;
        } catch (Exception e) { return 0; }
    }
}
