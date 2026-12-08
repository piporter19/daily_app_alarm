package com.pip.tracker;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The full-screen alarm, shown over the lock screen without opening the web app. */
public class AlarmActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private int id;
    private long shownAt;
    private TextView clock;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        show(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); show(i); }

    private void show(Intent intent) {
        h.removeCallbacksAndMessages(null);
        id = intent.getIntExtra("id", 0);
        shownAt = System.currentTimeMillis();
        JSONObject it = PipAlarm.resolve(this, id);
        if (it == null) { finish(); return; }
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (28 * d), (int) (64 * d), (int) (28 * d), (int) (32 * d));

        clock = text("", 64, "#f4b740", true);
        TextView emoji = text(it.optString("kind").equals("goals") ? "🎯" : "⏰", 44, "#ffffff", false);
        TextView title = text(it.optString("title"), 24, "#ecebf6", true);
        TextView body = text(it.optString("body"), 16, "#a2a7c9", false);
        if (it.optString("kind").equals("goals")) body.setGravity(Gravity.START);
        add(root, clock, 0, d); add(root, emoji, 8, d); add(root, title, 12, d); add(root, body, 14, d);

        boolean first = true;
        for (String[] a : PipAlarm.buttons(it)) {
            Button btn = new Button(this);
            btn.setText(a[1]);
            btn.setAllCaps(false);
            btn.setTextSize(17);
            if (first) { btn.setBackgroundColor(Color.parseColor("#f4b740")); btn.setTextColor(Color.parseColor("#12142a")); }
            final String act = a[0];
            btn.setOnClickListener(v -> press(act));
            add(root, btn, first ? 28 : 10, d);
            first = false;
        }

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.parseColor("#12142a"));
        sv.addView(root);
        setContentView(sv);
        tick();
    }

    private void add(LinearLayout root, View v, int topDp, float d) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            v instanceof Button ? LinearLayout.LayoutParams.MATCH_PARENT : LinearLayout.LayoutParams.WRAP_CONTENT,
            v instanceof Button ? (int) (56 * d) : LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, (int) (topDp * d), 0, 0);
        root.addView(v, lp);
    }

    private TextView text(String s, int sp, String color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(color));
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private void tick() {
        clock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        // rang out, or answered from the notification: close
        if (System.currentTimeMillis() - shownAt > 4000 && AlarmService.currentId != id) { finish(); return; }
        h.postDelayed(this::tick, 1000);
    }

    private void press(String act) {
        PipAlarm.act(this, id, act);
        if ("start".equals(act) || "open".equals(act) || "done".equals(act)) openApp();
        finish();
    }

    private void openApp() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && km != null && km.isKeyguardLocked()) km.requestDismissKeyguard(this, null);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    @Override public void onBackPressed() { /* choose a button; back does not silence the alarm */ }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy(); }
}
