package com.pip.tracker;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shown over a blocked app. To open it anyway you can be asked to say why (a few real words, never stored)
 * and to type the session password. Leaving the whole session early waits a while, and can need the password too.
 */
public class BlockActivity extends Activity {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView sub, left, blockedLine, words, msg;
    private EditText reason, pw;
    private Button unlockBtn, endBtn;
    private long openedAt;
    private int delay;
    private String pkg, label;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        openedAt = System.currentTimeMillis();
        delay = FocusPrefs.sp(this).getInt("exitDelay", 30);
        pkg = getIntent().getStringExtra("pkg");
        label = pkg == null ? "That app" : FocusLabels.of(this, pkg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(64, 96, 64, 64);

        TextView emoji = text("🌳", 56, "#ffffff", false);
        TextView title = text("Stay with it", 30, "#ecebf6", true);
        sub = text("", 16, "#a2a7c9", false);
        left = text("", 40, "#f4b740", true);
        blockedLine = text("", 13, "#6d7399", false);

        Button back = new Button(this);
        back.setText("Back to my session");
        back.setAllCaps(false);
        back.setOnClickListener(v -> goBack());

        add(root, emoji, 0); add(root, title, 12); add(root, sub, 12); add(root, left, 12); add(root, blockedLine, 6);
        add(root, back, 18);

        boolean gate = FocusPrefs.gate(this), hasPw = FocusPrefs.hasPw(this), needWords = FocusPrefs.minWords(this) > 0;
        if (gate) {
            TextView ask = text("Need it anyway?", 15, "#ecebf6", true);
            add(root, ask, 28);
            if (needWords) {
                reason = field("Why do you want to open this? Write at least " + FocusPrefs.minWords(this) + " words.");
                reason.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                reason.setMinLines(3);
                reason.addTextChangedListener(new Watcher());
                add(root, reason, 8);
                words = text("", 12, "#6d7399", false);
                add(root, words, 4);
            }
            if (hasPw) {
                pw = field("Session password");
                pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                pw.addTextChangedListener(new Watcher());
                add(root, pw, 10);
            }
            unlockBtn = new Button(this);
            unlockBtn.setAllCaps(false);
            unlockBtn.setOnClickListener(v -> tryUnlock());
            add(root, unlockBtn, 10);
            msg = text("", 13, "#ef6f7f", false);
            add(root, msg, 6);
        }

        endBtn = new Button(this);
        endBtn.setAllCaps(false);
        endBtn.setEnabled(false);
        endBtn.setOnClickListener(v -> tryEnd());
        add(root, endBtn, gate ? 26 : 18);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(Color.parseColor("#12142a"));
        sv.addView(root);
        setContentView(sv);
        refresh();
        tick();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        pkg = i.getStringExtra("pkg");
        label = pkg == null ? "That app" : FocusLabels.of(this, pkg);
        openedAt = System.currentTimeMillis();
        if (msg != null) msg.setText("");
        refresh();
    }

    private void add(LinearLayout root, View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            (v instanceof EditText || v instanceof Button) ? LinearLayout.LayoutParams.MATCH_PARENT : LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, (int) (topDp * getResources().getDisplayMetrics().density), 0, 0);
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

    private EditText field(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setTextColor(Color.parseColor("#ecebf6"));
        e.setHintTextColor(Color.parseColor("#6d7399"));
        e.setBackgroundColor(Color.parseColor("#1a1e3a"));
        int p = (int) (12 * getResources().getDisplayMetrics().density);
        e.setPadding(p, p, p, p);
        e.setTextSize(15);
        return e;
    }

    private class Watcher implements TextWatcher {
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
        public void onTextChanged(CharSequence s, int a, int b, int c) {}
        public void afterTextChanged(Editable e) { refresh(); }
    }

    /** Real words only, and not the same few words over and over. */
    private int wordCount(String s) {
        Matcher m = WORD.matcher(s == null ? "" : s);
        Set<String> distinct = new HashSet<>();
        int n = 0;
        while (m.find()) { n++; distinct.add(m.group().toLowerCase()); }
        int need = FocusPrefs.minWords(this);
        return distinct.size() < Math.ceil(need * 0.6) ? Math.min(n, distinct.size()) : n;
    }

    private boolean wordsOk() {
        int need = FocusPrefs.minWords(this);
        return need <= 0 || reason == null || wordCount(reason.getText().toString()) >= need;
    }

    private void refresh() {
        sub.setText(label + " isn't on your list for this session.");
        if (unlockBtn == null) return;
        int need = FocusPrefs.minWords(this), got = reason == null ? 0 : wordCount(reason.getText().toString());
        if (words != null) words.setText(got + " / " + need + " words" + (got < need ? "" : " ✓") + " (different words, please)");
        boolean pwFilled = pw == null || pw.getText().length() > 0;
        unlockBtn.setEnabled(wordsOk() && pwFilled && FocusPrefs.lockedSeconds(this) == 0);
        int m = FocusPrefs.sp(this).getInt("unlockMin", 5);
        unlockBtn.setText("Open " + label + (m <= 0 ? " until the session ends" : " for " + m + " min"));
    }

    private void tryUnlock() {
        if (pkg == null) return;
        int lock = FocusPrefs.lockedSeconds(this);
        if (lock > 0) { msg.setText("Too many tries. Wait " + lock + " s."); return; }
        if (!wordsOk()) { msg.setText("Say a bit more about why."); return; }
        String attempt = pw == null ? "" : pw.getText().toString();
        if (!FocusPrefs.checkPw(this, attempt)) {
            int l2 = FocusPrefs.lockedSeconds(this);
            msg.setText(l2 > 0 ? "Too many tries. Wait " + l2 + " s." : "That password isn't right.");
            if (pw != null) pw.setText("");
            return;
        }
        FocusPrefs.unlock(this, pkg);                        // the reason itself is never saved, only the count
        h.removeCallbacksAndMessages(null);
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private void tryEnd() {
        if (FocusPrefs.sp(this).getBoolean("endNeedsPw", false)) {
            int lock = FocusPrefs.lockedSeconds(this);
            if (lock > 0) { msg.setText("Too many tries. Wait " + lock + " s."); return; }
            if (pw == null || !FocusPrefs.checkPw(this, pw.getText().toString())) {
                if (msg != null) msg.setText(pw == null || pw.getText().length() == 0 ? "Type the session password above to end early." : "That password isn't right.");
                if (pw != null) pw.setText("");
                return;
            }
        }
        FocusPrefs.end(this, "early");
        goBack();
    }

    private void tick() {
        FocusPrefs.normalize(this);
        if (!FocusPrefs.active(this)) { goBack(); return; }
        long ms = FocusPrefs.sp(this).getLong("endAt", 0) - System.currentTimeMillis();
        long s = Math.max(0, ms / 1000);
        left.setText(String.format("%d:%02d", s / 60, s % 60));
        blockedLine.setText(FocusPrefs.blockedTotal(this) + " blocked so far this session");
        long wait = delay - (System.currentTimeMillis() - openedAt) / 1000;
        boolean needPw = FocusPrefs.sp(this).getBoolean("endNeedsPw", false);
        String base = needPw ? "End session early (needs password)" : "End session early";
        if (wait > 0) { endBtn.setText(base + " (" + wait + "s)"); endBtn.setEnabled(false); }
        else { endBtn.setText(base); endBtn.setEnabled(true); }
        refresh();
        h.postDelayed(this::tick, 1000);
    }

    private void goBack() {
        h.removeCallbacksAndMessages(null);
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        finish();
    }

    @Override public void onBackPressed() { goBack(); }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy(); }
}
