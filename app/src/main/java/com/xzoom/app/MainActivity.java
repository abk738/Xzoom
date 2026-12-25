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
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.ExifInterface;
import android.net.Uri;
import android.provider.MediaStore;
import android.speech.RecognizerIntent;
import android.util.Base64;
import android.widget.ImageView;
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
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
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
            + "/photo - pick a photo to edit or describe\n"
            + "/visionmodel NAME - model that describes photos (default moondream)\n"
            + "Mic button: speak, then press Send. Also try: call Mom, "
            + "torch on, add event dentist tomorrow at 15:00, navigate to Utrecht, "
            + "search for weather, what time is it.\n"
            + "/alarm 7:30 - set a clock alarm\n"
            + "/sms Mom at 18:30 happy birthday - send an SMS later\n"
            + "/whatsapp +31612345678 at 8:00 good morning - WhatsApp reminder to send\n"
            + "/scheduled and /cancel NUMBER - see or cancel scheduled messages\n"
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

        imagePanel = new LinearLayout(this);
        imagePanel.setOrientation(LinearLayout.VERTICAL);
        imagePanel.setVisibility(View.GONE);
        imageView = new ImageView(this);
        imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        imagePanel.addView(imageView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(220)));
        HorizontalScrollView ihs = new HorizontalScrollView(this);
        LinearLayout irow = new LinearLayout(this);
        String[][] ops = {{"Rotate", "rotate"}, {"Flip", "flip"}, {"B&W", "gray"},
                {"Brighter", "bright"}, {"Darker", "dark"}, {"Square", "square"},
                {"Half size", "half"}, {"Undo", "undo"}, {"Save", "save"},
                {"Describe", "describe"}, {"Close", "close"}};
        for (final String[] op : ops) {
            Button ibtn = new Button(this);
            ibtn.setText(op[0]);
            ibtn.setAllCaps(false);
            ibtn.setOnClickListener(v -> edit(op[1]));
            irow.addView(ibtn);
        }
        ihs.addView(irow);
        imagePanel.addView(ihs);
        root.addView(imagePanel);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[][] buttons = {
                {"Note", "/note ", ""}, {"Notes", "/notes", "run"},
                {"Remind", "/remind ", ""}, {"Translate", "/translate ", ""},
                {"Write", "/write ", ""}, {"Open", "/open ", ""},
                {"Photo", "/photo", "run"}, {"New chat", "/new", "run"}};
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
        Button micBtn = new Button(this);
        micBtn.setText("Mic");
        micBtn.setAllCaps(false);
        micBtn.setOnClickListener(v -> startVoice());
        bottom.addView(micBtn);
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
            case "/photo":
                pickImage();
                break;
            case "/visionmodel":
                if (arg.isEmpty()) {
                    say("Current photo model: " + prefs.getString("visionmodel", "moondream"));
                } else {
                    prefs.edit().putString("visionmodel", arg).apply();
                    say("Photo model set to " + arg + ". Download it in Termux with: ollama pull " + arg);
                }
                break;
            case "/sms":
                if (!tryNatural("send sms to " + arg)) say("Use: /sms Mom at 18:30 happy birthday");
                break;
            case "/whatsapp":
                if (!tryNatural("send whatsapp to " + arg)) say("Use: /whatsapp +31612345678 at 18:30 hello");
                break;
            case "/scheduled":
                listJobs();
                break;
            case "/cancel":
                cancelJob(arg);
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

        if (tryScheduleMessage(s)) return true;
        if (tryPhoneActions(s)) return true;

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

    // ---------- scheduled messages ----------

    private String pendingLine;

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 2 && pendingLine != null) {
            String l = pendingLine;
            pendingLine = null;
            boolean ok = results.length > 0;
            for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
            if (ok) handle(l); else say("Permission denied, so I can't do that.");
        }
    }

    private boolean ensurePerms(List<String> wanted, String line) {
        List<String> missing = new ArrayList<>();
        for (String p : wanted) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        }
        if (missing.isEmpty()) return true;
        pendingLine = line;
        requestPermissions(missing.toArray(new String[0]), 2);
        return false;
    }

    private long computeWhen(String spec) {
        long now = System.currentTimeMillis();
        Matcher m = match("^in\\s+(\\d+)\\s*(minutes?|mins?|hours?|hrs?)$", spec);
        if (m.find()) {
            long n = Long.parseLong(m.group(1));
            if (n < 1) return -1;
            boolean hours = m.group(2).toLowerCase(Locale.ROOT).startsWith("h");
            return now + n * (hours ? 3600_000L : 60_000L);
        }
        m = match("^(tomorrow\\s+)?at\\s+(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?$", spec);
        if (!m.find()) return -1;
        int h = Integer.parseInt(m.group(2));
        int min = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        String ap = m.group(4) == null ? "" : m.group(4).toLowerCase(Locale.ROOT);
        if (ap.startsWith("p") && h < 12) h += 12;
        if (ap.startsWith("a") && h == 12) h = 0;
        if (h > 23 || min > 59) return -1;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, h);
        c.set(java.util.Calendar.MINUTE, min);
        c.set(java.util.Calendar.SECOND, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        if (m.group(1) != null || c.getTimeInMillis() <= now) c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    private String findNumber(String name) {
        return findNumber(name, false);
    }

    private String findNumber(String name, boolean quiet) {
        lookupNoMatch = false;
        java.util.LinkedHashMap<String, String> found = new java.util.LinkedHashMap<>();
        try (android.database.Cursor c = getContentResolver().query(
                android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + name + "%"}, null)) {
            while (c != null && c.moveToNext()) {
                if (!found.containsKey(c.getString(0))) found.put(c.getString(0), c.getString(1));
            }
        } catch (Exception e) {
            say("Could not read contacts.");
            return null;
        }
        if (found.isEmpty()) {
            lookupNoMatch = true;
            if (!quiet) say("No contact matches \"" + name + "\".");
            return null;
        }
        if (found.size() > 1) {
            say("Several contacts match: " + found.keySet() + ". Be more specific.");
            return null;
        }
        return found.values().iterator().next().replaceAll("[\\s\\-()]", "");
    }

    private boolean tryScheduleMessage(String s) {
        Matcher m = match("^(?:please )?(?:send|schedule)\\s+(?:an?\\s+)?(sms|text|whatsapp)"
                + "(?:\\s+message)?\\s+to\\s+(.+?)\\s+"
                + "((?:tomorrow\\s+)?at\\s+\\d{1,2}(?:[:.]\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)?"
                + "|in\\s+\\d+\\s*(?:minutes?|mins?|hours?|hrs?))"
                + "\\s*(?:saying|that says|:|-)?\\s*(.+)$", s);
        if (!m.find()) return false;
        String kind = m.group(1).equalsIgnoreCase("whatsapp") ? "whatsapp" : "sms";
        String who = m.group(2).trim();
        String spec = m.group(3).trim();
        String text = m.group(4).trim();
        long when = computeWhen(spec);
        if (when < 0) { say("That time is not valid."); return true; }

        boolean isNumber = who.matches("^\\+?[\\d\\s\\-()]{6,}$");
        List<String> need = new ArrayList<>();
        if (kind.equals("sms")) need.add(Manifest.permission.SEND_SMS);
        if (!isNumber) need.add(Manifest.permission.READ_CONTACTS);
        if (!ensurePerms(need, s)) return true;

        String number = isNumber ? who.replaceAll("[\\s\\-()]", "") : findNumber(who);
        if (number == null) return true;
        if (kind.equals("whatsapp") && !number.startsWith("+")) {
            say("WhatsApp needs the number with country code, like +31612345678.");
            return true;
        }
        schedule(kind, number, isNumber ? number : who, text, when);
        return true;
    }

    private void schedule(String kind, String number, String label, String text, long when) {
        int id = (int) (System.currentTimeMillis() & 0x7fffffff);
        Intent i = new Intent(this, SendReceiver.class)
                .putExtra("kind", kind).putExtra("to", number).putExtra("label", label)
                .putExtra("text", text).putExtra("id", id);
        PendingIntent pi = PendingIntent.getBroadcast(this, id, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        ((AlarmManager) getSystemService(Context.ALARM_SERVICE))
                .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        try {
            JSONArray jobs = new JSONArray(prefs.getString("jobs", "[]"));
            jobs.put(new JSONObject().put("id", id).put("when", when).put("kind", kind)
                    .put("label", label).put("text", text));
            prefs.edit().putString("jobs", jobs.toString()).apply();
        } catch (Exception ignored) { }
        String t = new SimpleDateFormat("EEE dd-MM HH:mm", Locale.getDefault()).format(new Date(when));
        say(kind.equals("sms")
                ? "Scheduled SMS to " + label + " for " + t + ". It may be a few minutes late."
                : "Scheduled for " + t + ". You will get a notification; tap it to send the WhatsApp to "
                + label + ".");
    }

    private List<JSONObject> activeJobs() {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray jobs = new JSONArray(prefs.getString("jobs", "[]"));
            JSONArray keep = new JSONArray();
            long now = System.currentTimeMillis();
            for (int i = 0; i < jobs.length(); i++) {
                JSONObject o = jobs.getJSONObject(i);
                if (o.getLong("when") > now - 600_000L) { keep.put(o); out.add(o); }
            }
            prefs.edit().putString("jobs", keep.toString()).apply();
        } catch (Exception ignored) { }
        return out;
    }

    private void listJobs() {
        List<JSONObject> jobs = activeJobs();
        if (jobs.isEmpty()) { say("Nothing scheduled."); return; }
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat f = new SimpleDateFormat("EEE dd-MM HH:mm", Locale.getDefault());
        for (int i = 0; i < jobs.size(); i++) {
            JSONObject o = jobs.get(i);
            sb.append(i + 1).append(". ").append(o.optString("kind").toUpperCase(Locale.ROOT))
                    .append(" to ").append(o.optString("label")).append(" at ")
                    .append(f.format(new Date(o.optLong("when")))).append(": ")
                    .append(o.optString("text")).append("\n");
        }
        say(sb.toString().trim());
    }

    private void cancelJob(String arg) {
        List<JSONObject> jobs = activeJobs();
        try {
            int n = Integer.parseInt(arg.trim());
            if (n < 1 || n > jobs.size()) throw new NumberFormatException();
            int id = jobs.get(n - 1).getInt("id");
            PendingIntent pi = PendingIntent.getBroadcast(this, id,
                    new Intent(this, SendReceiver.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
            if (pi != null) {
                ((AlarmManager) getSystemService(Context.ALARM_SERVICE)).cancel(pi);
                pi.cancel();
            }
            JSONArray keep = new JSONArray();
            for (JSONObject o : jobs) if (o.getInt("id") != id) keep.put(o);
            prefs.edit().putString("jobs", keep.toString()).apply();
            say("Cancelled.");
        } catch (Exception e) {
            say("Use: /cancel 1 (see /scheduled for numbers).");
        }
    }

    // ---------- voice, photos, phone actions ----------

    private ImageView imageView;
    private LinearLayout imagePanel;
    private Bitmap bmp;
    private final ArrayDeque<Bitmap> undo = new ArrayDeque<>();
    private boolean lookupNoMatch = false;

    private void startVoice() {
        try {
            startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Xzoom"), 11);
        } catch (Exception e) {
            say("No speech recognition found. Turn on Google voice typing in Android settings.");
        }
    }

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*");
        startActivityForResult(Intent.createChooser(i, "Choose a photo"), 10);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == 11) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) {
                input.setText(r.get(0));
                input.setSelection(input.getText().length());
                input.requestFocus();
            }
        } else if (req == 10 && data.getData() != null) {
            loadImage(data.getData());
        }
    }

    private void loadImage(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > 2048) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap b;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                b = BitmapFactory.decodeStream(in, null, o2);
            }
            if (b == null) throw new IOException("unreadable");
            int rot = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                int ori = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
            } catch (Exception ignored) { }
            if (rot != 0) {
                Matrix mx = new Matrix();
                mx.postRotate(rot);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), mx, true);
            }
            undo.clear();
            setBitmap(b);
            imagePanel.setVisibility(View.VISIBLE);
            say("Photo loaded. Use the buttons above the message box.");
        } catch (Exception | OutOfMemoryError e) {
            say("Could not open that image.");
        }
    }

    private void setBitmap(Bitmap b) {
        bmp = b;
        imageView.setImageBitmap(b);
    }

    private Bitmap filtered(Bitmap src, ColorMatrix cm) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        new Canvas(out).drawBitmap(src, 0, 0, p);
        return out;
    }

    private void edit(String op) {
        if (op.equals("close")) {
            imagePanel.setVisibility(View.GONE);
            bmp = null;
            undo.clear();
            imageView.setImageDrawable(null);
            return;
        }
        if (bmp == null) return;
        if (op.equals("save")) { saveImage(); return; }
        if (op.equals("describe")) { describeImage(); return; }
        if (op.equals("undo")) {
            if (undo.isEmpty()) say("Nothing to undo."); else setBitmap(undo.pop());
            return;
        }
        Bitmap src = bmp;
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap out = null;
        Matrix mx = new Matrix();
        try {
            switch (op) {
                case "rotate":
                    mx.postRotate(90);
                    out = Bitmap.createBitmap(src, 0, 0, w, h, mx, true);
                    break;
                case "flip":
                    mx.postScale(-1, 1);
                    out = Bitmap.createBitmap(src, 0, 0, w, h, mx, true);
                    break;
                case "gray": {
                    ColorMatrix cm = new ColorMatrix();
                    cm.setSaturation(0);
                    out = filtered(src, cm);
                    break;
                }
                case "bright":
                case "dark": {
                    float f = op.equals("bright") ? 1.2f : 0.8f;
                    out = filtered(src, new ColorMatrix(new float[]{
                            f, 0, 0, 0, 0, 0, f, 0, 0, 0, 0, 0, f, 0, 0, 0, 0, 0, 1, 0}));
                    break;
                }
                case "square": {
                    int side = Math.min(w, h);
                    out = Bitmap.createBitmap(src, (w - side) / 2, (h - side) / 2, side, side);
                    break;
                }
                case "half":
                    out = Bitmap.createScaledBitmap(src, Math.max(1, w / 2), Math.max(1, h / 2), true);
                    break;
                default:
                    return;
            }
        } catch (OutOfMemoryError e) {
            say("Not enough memory for that edit.");
            return;
        }
        undo.push(src);
        while (undo.size() > 5) undo.removeLast();
        setBitmap(out);
    }

    private void saveImage() {
        if (Build.VERSION.SDK_INT < 29) { say("Saving needs Android 10 or newer."); return; }
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "Xzoom_" + System.currentTimeMillis() + ".jpg");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Xzoom");
            Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try (OutputStream o = getContentResolver().openOutputStream(u)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, o);
            }
            say("Saved to Pictures/Xzoom in your gallery.");
        } catch (Exception e) {
            say("Could not save the image.");
        }
    }

    private void describeImage() {
        try {
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            float k = Math.min(1f, 1024f / Math.max(w, h));
            Bitmap small = Bitmap.createScaledBitmap(bmp, Math.max(1, (int) (w * k)),
                    Math.max(1, (int) (h * k)), true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 85, bos);
            String b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
            say("\nDescribing the photo with " + prefs.getString("visionmodel", "moondream")
                    + " (this can be slow)...");
            ask("Describe this image in a few sentences.", false, b64);
        } catch (Exception | OutOfMemoryError e) {
            say("Could not prepare the photo.");
        }
    }

    private void torch(boolean on) {
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean f = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(f)) {
                    cm.setTorchMode(id, on);
                    say("Torch " + (on ? "on" : "off") + ".");
                    return;
                }
            }
            say("No flashlight found.");
        } catch (Exception e) {
            say("Could not use the flashlight.");
        }
    }

    private boolean tryPhoneActions(String s) {
        Matcher m;

        m = match("^what(?:'s| is) the (time|date)\\b.*$", s);
        if (m.find() || match("^what time is it\\??$", s).find()) {
            boolean date = s.toLowerCase(Locale.ROOT).contains("date");
            say(date ? new SimpleDateFormat("EEEE d MMMM yyyy", Locale.getDefault()).format(new Date())
                    : new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
            return true;
        }

        m = match("^(?:please )?(?:turn |switch )?(?:(on|off) )?(?:the )?(?:torch|flashlight)(?: (on|off))?$", s);
        if (m.find()) {
            String st = m.group(1) != null ? m.group(1) : m.group(2);
            torch(st == null || st.equalsIgnoreCase("on"));
            return true;
        }

        m = match("^(?:please )?(?:call|dial)\\s+(?!me\\b)(\\+?[\\w'.\\-() ]{1,30})$", s);
        if (m.find() && m.group(1).trim().split("\\s+").length <= 3) {
            return callTo(m.group(1).trim(), s);
        }

        m = match("^(?:please )?(?:add|create|schedule|put)\\s+(?:an?\\s+)?(?:event|appointment|meeting)\\s+(.+?)\\s+"
                + "((?:tomorrow\\s+)?at\\s+\\d{1,2}(?:[:.]\\d{2})?\\s*(?:a\\.?m\\.?|p\\.?m\\.?)?"
                + "|in\\s+\\d+\\s*(?:minutes?|mins?|hours?|hrs?))$", s);
        if (m.find()) {
            long when = computeWhen(m.group(2).trim());
            if (when < 0) { say("That time is not valid."); return true; }
            try {
                startActivity(new Intent(Intent.ACTION_INSERT)
                        .setData(android.provider.CalendarContract.Events.CONTENT_URI)
                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, when)
                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, when + 3600_000L)
                        .putExtra(android.provider.CalendarContract.Events.TITLE, m.group(1).trim()));
                say("Opening your calendar. Tap Save to add \"" + m.group(1).trim() + "\".");
            } catch (Exception e) {
                say("No calendar app found.");
            }
            return true;
        }

        m = match("^(?:please )?(?:navigate to|directions to|take me to|map of)\\s+(.+)$", s);
        if (m.find()) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("geo:0,0?q=" + Uri.encode(m.group(1).trim()))));
                say("Opening maps for " + m.group(1).trim() + ".");
            } catch (Exception e) {
                say("No maps app found.");
            }
            return true;
        }

        m = match("^(?:please )?(?:search(?: the web)? for|google)\\s+(.+)$", s);
        if (m.find()) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                        "https://www.google.com/search?q=" + Uri.encode(m.group(1).trim()))));
                say("Searching for " + m.group(1).trim() + ". This needs internet.");
            } catch (Exception e) {
                say("No browser found.");
            }
            return true;
        }
        return false;
    }

    private boolean callTo(String who, String line) {
        boolean isNumber = who.matches("^\\+?[\\d\\s\\-()]{3,}$");
        String number;
        if (isNumber) {
            number = who.replaceAll("[\\s\\-()]", "");
        } else {
            List<String> need = new ArrayList<>();
            need.add(Manifest.permission.READ_CONTACTS);
            if (!ensurePerms(need, line)) return true;
            number = findNumber(who, true);
            if (number == null) return lookupNoMatch ? false : true;
        }
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))));
            say("Opening the dialer for " + who + ". Tap the call button.");
        } catch (Exception e) {
            say("No phone app found.");
        }
        return true;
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
        ask(userText, remember, null);
    }

    private void ask(final String userText, final boolean remember, final String imageB64) {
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
        final String modelName = imageB64 != null
                ? prefs.getString("visionmodel", "moondream") : model();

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
                if (imageB64 != null) {
                    arr.getJSONObject(arr.length() - 1)
                            .put("images", new JSONArray().put(imageB64));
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
