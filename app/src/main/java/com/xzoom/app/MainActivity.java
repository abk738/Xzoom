package com.xzoom.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final String CHAT_URL = "http://127.0.0.1:11434/api/chat";
    private static final String SYSTEM =
            "Your name is Xzoom. You are a helpful, concise assistant. Reply in English.";
    private static final String HELP =
            "Xzoom - type anything to chat. Commands:\n"
            + "/note TEXT - save a note\n"
            + "/notes - list notes\n"
            + "/del NUMBER - delete a note\n"
            + "/remind MINUTES TEXT - notify you later\n"
            + "/alarm 7:30 - set a clock alarm\n"
            + "/timer 10 minutes - start a timer\n"
            + "You can also type: set alarm for 7:30, timer for 5 minutes, "
            + "remind me in 10 minutes to call mum, open youtube.\n"
            + "/translate LANG TEXT - translate text\n"
            + "/write REQUEST - draft a message\n"
            + "/open APP - open an installed app\n"
            + "/model NAME - change the AI model\n"
            + "/new - forget this chat\n"
            + "The AI engine must be running in Termux (ollama serve).\n";

    private TextView chat;
    private ScrollView scroll;
    private EditText input;
    private Button sendBtn;
    private SharedPreferences prefs;
    private final List<String[]> history = new ArrayList<>();
    private boolean busy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("xzoom", MODE_PRIVATE);
        buildUi();
        say(HELP);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#111827"));
        root.setPadding(dp(8), dp(32), dp(8), dp(8));

        scroll = new ScrollView(this);
        chat = new TextView(this);
        chat.setTextColor(Color.WHITE);
        chat.setTextSize(16);
        chat.setTextIsSelectable(true);
        chat.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(chat);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[][] buttons = {
                {"Note", "/note ", ""}, {"Notes", "/notes", "run"},
                {"Remind", "/remind ", ""}, {"Translate", "/translate ", ""},
                {"Write", "/write ", ""}, {"Open", "/open ", ""},
                {"New chat", "/new", "run"}};
        for (final String[] b : buttons) {
            Button btn = new Button(this);
            btn.setText(b[0]);
            btn.setAllCaps(false);
            btn.setOnClickListener(v -> {
                if (b[2].equals("run")) {
                    handle(b[1]);
                } else {
                    input.setText(b[1]);
                    input.setSelection(b[1].length());
                    input.requestFocus();
                }
            });
            row.addView(btn);
        }
        hs.addView(row);
        root.addView(hs);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this);
        input.setHint("Message Xzoom");
        input.setHintTextColor(Color.GRAY);
        input.setTextColor(Color.WHITE);
        input.setSingleLine(false);
        input.setMaxLines(4);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        bottom.addView(input, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sendBtn = new Button(this);
        sendBtn.setText("Send");
        sendBtn.setOnClickListener(v -> submit());
        bottom.addView(sendBtn);
        root.addView(bottom);

        setContentView(root);
    }

    private void submit() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        input.setText("");
        say("\nYou: " + text);
        handle(text);
    }

    private void say(String s) {
        chat.append(s + "\n");
        toBottom();
    }

    private void append(String s) {
        chat.append(s);
        toBottom();
    }

    private void toBottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------- commands ----------

    private void handle(String line) {
        String cmd = line;
        String arg = "";
        int sp = line.indexOf(' ');
        if (sp > 0) {
            cmd = line.substring(0, sp);
            arg = line.substring(sp + 1).trim();
        }
        switch (cmd) {
            case "/help":
                say(HELP);
                break;
            case "/note":
                if (arg.isEmpty()) { say("Use: /note buy milk"); break; }
                List<String> n = loadNotes();
                n.add(new SimpleDateFormat("dd-MM HH:mm", Locale.getDefault())
                        .format(new Date()) + "  " + arg);
                saveNotes(n);
                say("Saved.");
                break;
            case "/notes":
                List<String> all = loadNotes();
                if (all.isEmpty()) { say("No notes."); break; }
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < all.size(); i++) {
                    sb.append(i + 1).append(". ").append(all.get(i)).append("\n");
                }
                say(sb.toString().trim());
                break;
            case "/del":
                List<String> d = loadNotes();
                try {
                    int idx = Integer.parseInt(arg);
                    if (idx < 1 || idx > d.size()) throw new NumberFormatException();
                    d.remove(idx - 1);
                    saveNotes(d);
                    say("Deleted.");
                } catch (NumberFormatException e) {
                    say("No such note.");
                }
                break;
            case "/remind":
                remind(arg);
                break;
            case "/alarm":
                if (!tryNatural("set alarm for " + arg)) say("Use: /alarm 7:30");
                break;
            case "/timer":
                if (!tryNatural("set timer for " + arg)) say("Use: /timer 10 minutes");
                break;
            case "/translate":
                int s2 = arg.indexOf(' ');
                if (s2 < 0) { say("Use: /translate Dutch good morning"); break; }
                ask("Translate into " + arg.substring(0, s2)
                        + ". Reply with the translation only:\n" + arg.substring(s2 + 1), false);
                break;
            case "/write":
                if (arg.isEmpty()) { say("Use: /write a thank you message"); break; }
                ask("Write this, ready to send: " + arg, false);
                break;
            case "/open":
                openApp(arg);
                break;
            case "/model":
                if (arg.isEmpty()) {
                    say("Current model: " + model());
                } else {
                    prefs.edit().putString("model", arg).apply();
                    say("Model set to " + arg);
                }
                break;
            case "/new":
                history.clear();
                say("New chat.");
                break;
            default:
                if (line.startsWith("/")) {
                    say("Unknown command. Type /help");
                } else if (!tryNatural(line)) {
                    ask(line, true);
                }
        }
    }

    private static Matcher match(String regex, String s) {
        return Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(s);
    }

    /** Handles plain-English phone actions. Returns true if the line was handled. */
    private boolean tryNatural(String line) {
        String s = line.trim();
        String low = s.toLowerCase(Locale.ROOT);
        Matcher m;

        m = match("^(?:please )?remind me (?:in )?(\\d+)\\s*(minutes?|mins?|hours?|hrs?)\\s*(?:to |that |about )?(.+)$", s);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (m.group(2).toLowerCase(Locale.ROOT).startsWith("h")) n *= 60;
            remind(n + " " + m.group(3).trim());
            return true;
        }

        if (low.matches("^(?:please )?(?:set|start|make|create|add)\\b.*\\btimer\\b.*")) {
            m = match("(\\d+)\\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)", s);
            if (!m.find()) { say("Tell me how long, e.g. timer for 10 minutes."); return true; }
            int secs = Integer.parseInt(m.group(1));
            String u = m.group(2).toLowerCase(Locale.ROOT);
            if (u.startsWith("m")) secs *= 60;
            else if (u.startsWith("h")) secs *= 3600;
            try {
                startActivity(new Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, secs)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
                say("Timer started for " + m.group(1) + " " + m.group(2) + ".");
            } catch (Exception e) {
                say("No clock app could start the timer.");
            }
            return true;
        }

        if (low.matches("^(?:please )?(?:(?:set|make|create|add)\\b.*\\balarm\\b|wake me\\b).*")) {
            m = match("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?", s);
            if (!m.find()) { say("Tell me the time, e.g. set alarm for 7:30."); return true; }
            int h = Integer.parseInt(m.group(1));
            int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            String ap = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
            if (ap.startsWith("p") && h < 12) h += 12;
            if (ap.startsWith("a") && h == 12) h = 0;
            if (h > 23 || min > 59) { say("That time is not valid."); return true; }
            try {
                startActivity(new Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, h)
                        .putExtra(AlarmClock.EXTRA_MINUTES, min)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
                say(String.format(Locale.US, "Alarm set for %02d:%02d.", h, min));
            } catch (Exception e) {
                say("No clock app could set the alarm.");
            }
            return true;
        }

        m = match("^(?:please )?(?:open|launch)\\s+(.+)$", s);
        if (m.find()) { openApp(m.group(1).trim()); return true; }

        m = match("^(?:take a note|add a note|note)[:,]?\\s+(.+)$", s);
        if (m.find()) { handle("/note " + m.group(1).trim()); return true; }

        return false;
    }

    private String model() {
        return prefs.getString("model", "qwen2.5:1.5b");
    }

    private List<String> loadNotes() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("notes", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) { }
        return out;
    }

    private void saveNotes(List<String> notes) {
        prefs.edit().putString("notes", new JSONArray(notes).toString()).apply();
    }

    private void remind(String arg) {
        int sp = arg.indexOf(' ');
        int mins;
        try {
            mins = Integer.parseInt(arg.substring(0, sp));
        } catch (Exception e) {
            say("Use: /remind 10 call mum");
            return;
        }
        String text = arg.substring(sp + 1).trim();
        if (mins < 1 || text.isEmpty()) {
            say("Use: /remind 10 call mum");
            return;
        }
        Intent i = new Intent(this, ReminderReceiver.class).putExtra("text", text);
        PendingIntent pi = PendingIntent.getBroadcast(this, (int) System.currentTimeMillis(), i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + mins * 60_000L, pi);
        say("Reminder set for " + mins + " min. It may arrive a few minutes late.");
    }

    private void openApp(String name) {
        if (name.isEmpty()) { say("Use: /open youtube"); return; }
        PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        String want = name.toLowerCase(Locale.ROOT);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String label = ri.loadLabel(pm).toString();
            if (label.toLowerCase(Locale.ROOT).contains(want)) {
                Intent launch = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                if (launch != null) {
                    say("Opening " + label);
                    startActivity(launch);
                    return;
                }
            }
        }
        say("No installed app matches \"" + name + "\".");
    }

    // ---------- AI ----------

    private void ask(final String userText, final boolean remember) {
        if (busy) { say("Xzoom is still answering..."); return; }
        busy = true;
        sendBtn.setEnabled(false);
        append("Xzoom: ");

        final List<String[]> msgs = new ArrayList<>();
        msgs.add(new String[]{"system", SYSTEM});
        if (remember) {
            int from = Math.max(0, history.size() - 10);
            msgs.addAll(history.subList(from, history.size()));
        }
        msgs.add(new String[]{"user", userText});
        final String modelName = model();

        new Thread(() -> {
            final StringBuilder reply = new StringBuilder();
            String error = null;
            try {
                JSONObject body = new JSONObject();
                body.put("model", modelName);
                body.put("stream", true);
                JSONArray arr = new JSONArray();
                for (String[] m : msgs) {
                    arr.put(new JSONObject().put("role", m[0]).put("content", m[1]));
                }
                body.put("messages", arr);

                HttpURLConnection c = (HttpURLConnection) new URL(CHAT_URL).openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(5000);
                c.setReadTimeout(600000);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body.toString().getBytes("UTF-8"));
                }
                int code = c.getResponseCode();
                if (code != 200) throw new IOException("HTTP " + code);
                BufferedReader r = new BufferedReader(
                        new InputStreamReader(c.getInputStream(), "UTF-8"));
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.isEmpty()) continue;
                    JSONObject j = new JSONObject(line);
                    if (j.has("error")) throw new IOException(j.getString("error"));
                    final String part = j.getJSONObject("message").optString("content", "");
                    reply.append(part);
                    runOnUiThread(() -> append(part));
                }
            } catch (Exception e) {
                error = String.valueOf(e.getMessage());
            }
            final String err = error;
            runOnUiThread(() -> {
                if (err == null) {
                    if (remember) {
                        history.add(new String[]{"user", userText});
                        history.add(new String[]{"assistant", reply.toString()});
                    }
                    append("\n");
                } else {
                    append("\nCannot reach the model (" + err + "). Open Termux and run: "
                            + "ollama serve > ~/ollama.log 2>&1 &  "
                            + "Also check that " + modelName + " is downloaded.\n");
                }
                busy = false;
                sendBtn.setEnabled(true);
            });
        }).start();
    }
}
