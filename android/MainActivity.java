package de.schroeter.dinoload;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import kotlin.Unit;

/** Dino Load: Link einfuegen, Download druecken, fertig. Video oder MP3, direkt aufs Handy. */
public class MainActivity extends Activity {

    static final String REPO = "schroeterdino-jpg/Dino-Load";
    static final int BG = 0xFF0B0B12, KARTE = 0xFF171722, AKZENT = 0xFFFF8A1F, TEXT = 0xFFF2F2F7, GRAU = 0xFF9A9AB0, ROT = 0xFFFF6B6B;
    static final String KANAL_LAEUFT = "laeuft", KANAL_FERTIG = "fertig";

    // Der Zustand ist statisch: der Download laeuft weiter, auch wenn die App zu ist oder neu geoeffnet wird.
    static final Handler H = new Handler(Looper.getMainLooper());
    static final ExecutorService arbeit = Executors.newSingleThreadExecutor();
    static volatile MainActivity aktiv = null;
    static volatile Context app = null;
    static volatile boolean sichtbar = false, bereit = false, laeuft = false, abgebrochen = false, initGestartet = false;
    static volatile String procId = null;
    static volatile String letzterStatus = "Wird vorbereitet …";
    static volatile int letzterProzent = 0;
    static int letzteNotizProzent = -5;

    static final String[] Q_KEY = {"beste", "1080", "720", "480"};
    static final String[] Q_TEXT = {"Beste", "1080p", "720p", "480p"};

    private final ExecutorService netz = Executors.newCachedThreadPool();

    private EditText feld;
    private Button bVideo, bTon, bGo, bAbbruch, bPaste, bLeer, bUpd, bAppUpd;
    private final Button[] bQ = new Button[4];
    private LinearLayout qZeile;
    private Switch wlanSchalter;
    private ProgressBar balken;
    private TextView status, version, listenKopf, listenTipp;
    private Button tabV, tabM;
    private LinearLayout tabZeile;
    private boolean listeTon = false;
    static final LruCache<String, Bitmap> BILDER = new LruCache<>(40);
    static final ExecutorService bilderArbeit = Executors.newFixedThreadPool(2);
    private LinearLayout liste, wurzel;

    private boolean nurTon = false;
    private String quali = "1080";
    private String updUrl = null;
    private long downloadId = -1;
    private BroadcastReceiver downloadFertig;
    private SharedPreferences sp;

    // ---------- Aufbau ----------
    int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    GradientDrawable rund(int farbe, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(farbe); g.setCornerRadius(dp(radius));
        return g;
    }

    Button knopf(String text, int hinter, int vorne, int sz) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextColor(vorne); b.setTextSize(sz);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rund(hinter, 14));
        b.setStateListAnimator(null);
        // Text darf nie abgeschnitten werden: Rand klein, Schrift schrumpft bei Bedarf (auch bei grosser Handy-Schrift)
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMaxLines(1);
        b.setAutoSizeTextTypeUniformWithConfiguration(10, sz, 1, TypedValue.COMPLEX_UNIT_SP);
        return b;
    }

    LinearLayout.LayoutParams lp(int w, int hh, float gewicht, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hh, gewicht);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    TextView text(String s, int sz, int farbe, boolean fett) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sz); t.setTextColor(farbe);
        if (fett) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        aktiv = this;
        app = getApplicationContext();
        sp = getSharedPreferences("dinoload", MODE_PRIVATE);
        kanaeleAnlegen(app);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        wurzel = new LinearLayout(this);
        wurzel.setOrientation(LinearLayout.VERTICAL);
        wurzel.setPadding(dp(20), dp(36), dp(20), dp(28));
        sv.addView(wurzel, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(sv);

        wurzel.addView(text("Dino Load", 32, TEXT, true));
        wurzel.addView(text("Link einfügen, Download drücken, fertig.", 15, GRAU, false), lp(-2, -2, 0, 0, 2, 0, 18));

        feld = new EditText(this);
        feld.setHint("Link hier einfügen");
        feld.setHintTextColor(GRAU); feld.setTextColor(TEXT); feld.setTextSize(16);
        feld.setBackground(rund(KARTE, 14));
        feld.setPadding(dp(16), dp(14), dp(16), dp(14));
        feld.setMinLines(2);
        feld.setGravity(Gravity.TOP);
        feld.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        wurzel.addView(feld, lp(-1, -2, 0, 0, 0, 0, 10));

        LinearLayout z1 = new LinearLayout(this);
        bPaste = knopf("Einfügen", KARTE, TEXT, 16);
        bLeer = knopf("Leeren", KARTE, TEXT, 16);
        z1.addView(bPaste, lp(0, dp(52), 1, 0, 0, 6, 0));
        z1.addView(bLeer, lp(0, dp(52), 1, 6, 0, 0, 0));
        wurzel.addView(z1, lp(-1, -2, 0, 0, 0, 0, 14));

        LinearLayout z2 = new LinearLayout(this);
        bVideo = knopf("Video", AKZENT, BG, 17);
        bTon = knopf("MP3 (Ton)", KARTE, TEXT, 17);
        z2.addView(bVideo, lp(0, dp(56), 1, 0, 0, 6, 0));
        z2.addView(bTon, lp(0, dp(56), 1, 6, 0, 0, 0));
        wurzel.addView(z2, lp(-1, -2, 0, 0, 0, 0, 10));

        // Qualitaet (nur bei Video)
        qZeile = new LinearLayout(this);
        for (int i = 0; i < 4; i++) {
            final String key = Q_KEY[i];
            bQ[i] = knopf(Q_TEXT[i], KARTE, TEXT, 14);
            bQ[i].setOnClickListener(v -> qualitaet(key, true));
            qZeile.addView(bQ[i], lp(0, dp(44), 1, i == 0 ? 0 : 4, 0, i == 3 ? 0 : 4, 0));
        }
        wurzel.addView(qZeile, lp(-1, -2, 0, 0, 0, 0, 10));

        wlanSchalter = new Switch(this);
        wlanSchalter.setText("Nur im WLAN laden");
        wlanSchalter.setTextColor(TEXT); wlanSchalter.setTextSize(16);
        wlanSchalter.setChecked(sp.getBoolean("wlan", false));
        wlanSchalter.setOnCheckedChangeListener((v, an) -> sp.edit().putBoolean("wlan", an).apply());
        wurzel.addView(wlanSchalter, lp(-1, -2, 0, 4, 2, 4, 12));

        bGo = knopf("Download", AKZENT, BG, 22);
        wurzel.addView(bGo, lp(-1, dp(68), 0, 0, 0, 0, 10));

        balken = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        balken.setMax(1000);
        balken.setProgressTintList(ColorStateList.valueOf(AKZENT));
        balken.setProgressBackgroundTintList(ColorStateList.valueOf(KARTE));
        wurzel.addView(balken, lp(-1, dp(10), 0, 0, 4, 0, 6));

        status = text(letzterStatus, 15, GRAU, false);
        wurzel.addView(status, lp(-1, -2, 0, 0, 0, 0, 8));

        bAbbruch = knopf("Abbrechen", KARTE, ROT, 16);
        wurzel.addView(bAbbruch, lp(-1, dp(50), 0, 0, 0, 0, 6));
        bAbbruch.setVisibility(View.GONE);

        listenKopf = text("Fertig geladen", 18, TEXT, true);
        wurzel.addView(listenKopf, lp(-2, -2, 0, 0, 18, 0, 2));
        listenTipp = text("Antippen: öffnen. Lange drücken: teilen oder löschen.", 12, GRAU, false);
        wurzel.addView(listenTipp, lp(-2, -2, 0, 0, 0, 0, 8));
        tabZeile = new LinearLayout(this);
        tabV = knopf("Video", AKZENT, BG, 15);
        tabM = knopf("MP3", KARTE, TEXT, 15);
        tabZeile.addView(tabV, lp(0, dp(46), 1, 0, 0, 5, 0));
        tabZeile.addView(tabM, lp(0, dp(46), 1, 5, 0, 0, 0));
        wurzel.addView(tabZeile, lp(-1, -2, 0, 0, 0, 0, 10));
        tabV.setOnClickListener(v -> { listeTon = false; listeZeigen(); });
        tabM.setOnClickListener(v -> { listeTon = true; listeZeigen(); });
        liste = new LinearLayout(this);
        liste.setOrientation(LinearLayout.VERTICAL);
        wurzel.addView(liste, lp(-1, -2, 0, 0, 0, 0, 0));

        View fuell = new View(this);
        wurzel.addView(fuell, lp(-1, 0, 1, 0, 0, 0, 0));

        bUpd = knopf("Downloader aktualisieren", KARTE, TEXT, 15);
        wurzel.addView(bUpd, lp(-1, dp(48), 0, 0, 22, 0, 8));
        bAppUpd = knopf("Nach App-Update suchen", KARTE, TEXT, 15);
        wurzel.addView(bAppUpd, lp(-1, dp(48), 0, 0, 0, 0, 8));
        version = text("", 12, GRAU, false);
        version.setGravity(Gravity.CENTER);
        wurzel.addView(version, lp(-1, -2, 0, 0, 4, 0, 0));

        bPaste.setOnClickListener(v -> einfuegen(true));
        bLeer.setOnClickListener(v -> feld.setText(""));
        bVideo.setOnClickListener(v -> modus(false));
        bTon.setOnClickListener(v -> modus(true));
        bGo.setOnClickListener(v -> starten());
        bAbbruch.setOnClickListener(v -> abbrechen());
        bUpd.setOnClickListener(v -> downloaderAktualisieren());
        bAppUpd.setOnClickListener(v -> {
            if (updUrl != null) updateLaden(updUrl); else appUpdateSuchen(true);
        });

        qualitaet(sp.getString("quali", "1080"), false);
        modus(false);
        balken.setProgress(letzterProzent);
        knoepfe();
        listeZeigen();
        linkAusIntent(getIntent());

        try {
            String vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            version.setText("Dino Load " + vn);
        } catch (Throwable ignored) { }
        versionZeigen();

        if (!initGestartet) {
            initGestartet = true;
            arbeit.execute(() -> {
                try {
                    YoutubeDL.getInstance().init(app);
                    FFmpeg.getInstance().init(app);
                    bereit = true;
                    if (!laeuft) status("Bereit. Link einfügen und Download drücken.");
                    knoepfeNeu();
                    versionNeu();
                } catch (Throwable t) {
                    status("Start fehlgeschlagen: " + kurz(t));
                    return;
                }
                // Downloader alle paar Tage von selbst auffrischen (YouTube und Co. aendern oft etwas)
                SharedPreferences p = app.getSharedPreferences("dinoload", MODE_PRIVATE);
                long zuletzt = p.getLong("ytdlpUpdate", 0);
                if (System.currentTimeMillis() - zuletzt > 3L * 24 * 3600 * 1000) {
                    try {
                        YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.NIGHTLY.INSTANCE);
                        p.edit().putLong("ytdlpUpdate", System.currentTimeMillis()).apply();
                        versionNeu();
                    } catch (Throwable ignored) { }
                }
            });
        }
        appUpdateSuchen(false);
    }

    @Override
    protected void onStart() { super.onStart(); sichtbar = true; aktiv = this; }

    @Override
    protected void onStop() { super.onStop(); sichtbar = false; }

    @Override
    protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        linkAusIntent(in);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Liegt ein Link in der Zwischenablage und das Feld ist leer: gleich einfuegen
        if (hasFocus && feld != null && feld.getText().length() == 0 && !laeuft) einfuegen(false);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (aktiv == this) aktiv = null;
        if (downloadFertig != null) { try { unregisterReceiver(downloadFertig); } catch (Throwable ignored) { } }
    }

    // ---------- Anzeige aus dem Hintergrund (statisch, trifft immer die gerade offene App) ----------
    static void status(final String s) {
        letzterStatus = s;
        H.post(() -> { MainActivity a = aktiv; if (a != null) a.status.setText(s); });
    }

    static void prozent(final int p) {
        letzterProzent = p;
        H.post(() -> { MainActivity a = aktiv; if (a != null) a.balken.setProgress(p); });
    }

    static void knoepfeNeu() { H.post(() -> { MainActivity a = aktiv; if (a != null) a.knoepfe(); }); }

    static void versionNeu() { H.post(() -> { MainActivity a = aktiv; if (a != null) a.versionZeigen(); }); }

    static void listeNeu() { H.post(() -> { MainActivity a = aktiv; if (a != null) a.listeZeigen(); }); }

    // ---------- Benachrichtigungen ----------
    static void kanaeleAnlegen(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(KANAL_LAEUFT, "Download läuft", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel(KANAL_FERTIG, "Download fertig", NotificationManager.IMPORTANCE_DEFAULT));
    }

    static PendingIntent appOeffnen(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static Notification laeuftNotiz(Context c, String text, int p) {
        Notification.Builder b = new Notification.Builder(c, KANAL_LAEUFT)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Dino Load")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(appOeffnen(c));
        if (p >= 0) b.setProgress(1000, p, false); else b.setProgress(0, 0, true);
        return b.build();
    }

    static void laeuftNotizZeigen(String text, int p) {
        try {
            if (!laeuft || app == null) return;
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(DownloadService.NOTIZ_ID, laeuftNotiz(app, text, p));
        } catch (Throwable ignored) { }
    }

    static void fertigNotiz(String titel, String text) {
        try {
            if (sichtbar || app == null) return;
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification n = new Notification.Builder(app, KANAL_FERTIG)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(titel)
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(appOeffnen(app))
                    .build();
            nm.notify(2, n);
        } catch (Throwable ignored) { }
    }

    // ---------- kleine Helfer ----------
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    void versionZeigen() {
        try {
            if (!bereit) return;
            String v = YoutubeDL.getInstance().versionName(app);
            String alt = version.getText().toString();
            int i = alt.indexOf(" | ");
            if (i >= 0) alt = alt.substring(0, i);
            if (v != null) version.setText(alt + " | Downloader " + v);
        } catch (Throwable ignored) { }
    }

    void knoepfe() {
        boolean frei = bereit && !laeuft;
        bGo.setEnabled(frei); bGo.setAlpha(frei ? 1f : 0.45f);
        bUpd.setEnabled(frei); bUpd.setAlpha(frei ? 1f : 0.45f);
        bVideo.setEnabled(!laeuft); bTon.setEnabled(!laeuft);
        for (Button q : bQ) q.setEnabled(!laeuft);
        bAbbruch.setVisibility(laeuft ? View.VISIBLE : View.GONE);
        wurzel.setKeepScreenOn(laeuft);
    }

    void modus(boolean ton) {
        nurTon = ton;
        bVideo.setBackground(rund(ton ? KARTE : AKZENT, 14)); bVideo.setTextColor(ton ? TEXT : BG);
        bTon.setBackground(rund(ton ? AKZENT : KARTE, 14)); bTon.setTextColor(ton ? BG : TEXT);
        qZeile.setVisibility(ton ? View.GONE : View.VISIBLE);
    }

    void qualitaet(String key, boolean merken) {
        quali = key;
        if (merken) sp.edit().putString("quali", key).apply();
        for (int i = 0; i < 4; i++) {
            boolean an = Q_KEY[i].equals(key);
            bQ[i].setBackground(rund(an ? AKZENT : KARTE, 14));
            bQ[i].setTextColor(an ? BG : TEXT);
        }
    }

    static String linkAusText(String s) {
        if (s == null) return null;
        Matcher m = Pattern.compile("https?://[^\\s]+").matcher(s);
        if (!m.find()) return null;
        String u = m.group();
        while (u.length() > 0 && ".,;)]}\"'".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
        return u;
    }

    void einfuegen(boolean laut) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) { if (laut) toast("Zwischenablage ist leer"); return; }
            CharSequence t = cd.getItemAt(0).coerceToText(this);
            String link = linkAusText(t == null ? null : t.toString());
            if (link == null) { if (laut) toast("In der Zwischenablage ist kein Link"); return; }
            feld.setText(link);
        } catch (Throwable ignored) { }
    }

    void linkAusIntent(Intent in) {
        if (in == null || !Intent.ACTION_SEND.equals(in.getAction())) return;
        String link = linkAusText(in.getStringExtra(Intent.EXTRA_TEXT));
        if (link != null) { feld.setText(link); if (!laeuft) status("Link übernommen. Download drücken."); }
    }

    static String kurz(Throwable t) {
        String m = String.valueOf(t.getMessage());
        String best = null;
        for (String z : m.split("\n")) {
            String s = z.trim();
            if (s.startsWith("ERROR:")) { best = s; break; }
            if (s.length() > 0) best = s;
        }
        if (best == null) best = m;
        if (best.length() > 220) best = best.substring(0, 220) + " …";
        return best;
    }

    static boolean imWlan(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            return nc != null && (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
        } catch (Throwable t) {
            return true; // im Zweifel nicht blockieren
        }
    }

    // ---------- Download ----------
    void starten() {
        if (!bereit || laeuft) return;
        final String url = linkAusText(feld.getText().toString());
        if (url == null) { toast("Bitte erst einen Link einfügen"); return; }
        if (wlanSchalter.isChecked() && !imWlan(this)) {
            status("Gerade kein WLAN. Schalte \"Nur im WLAN laden\" aus, wenn du mobil laden willst.");
            return;
        }
        final boolean ton = nurTon;
        final String q = quali;
        final String pid = "dl" + System.currentTimeMillis();
        procId = pid; abgebrochen = false; laeuft = true; letzteNotizProzent = -5;
        knoepfe();
        balken.setProgress(0);
        letzterProzent = 0;
        status("Starte …");
        try { startForegroundService(new Intent(this, DownloadService.class)); } catch (Throwable ignored) { }
        arbeit.execute(() -> lade(url, ton, q, pid));
    }

    static String formatFuer(String q) {
        if ("beste".equals(q)) return "bv*[vcodec^=avc1]+ba[ext=m4a]/bv*+ba/b";
        String hh = "[height<=" + q + "]";
        return "bv*[vcodec^=avc1]" + hh + "+ba[ext=m4a]/bv*" + hh + "+ba/b" + hh + "/b";
    }

    static void lade(String url, boolean ton, String q, String pid) {
        File dir = new File(app.getCacheDir(), "dl/" + System.currentTimeMillis());
        dir.mkdirs();
        try {
            YoutubeDLRequest rq = new YoutubeDLRequest(url);
            rq.addOption("--no-playlist");
            rq.addOption("--no-mtime");
            rq.addOption("--windows-filenames");
            rq.addOption("--write-info-json");
            rq.addOption("-o", dir.getAbsolutePath() + "/%(title).100B.%(ext)s");
            if (ton) {
                rq.addOption("-f", "ba/b");
                rq.addOption("-x");
                rq.addOption("--audio-format", "mp3");
                rq.addOption("--audio-quality", "0");
            } else {
                rq.addOption("-f", formatFuer(q));
                rq.addOption("--merge-output-format", "mp4");
            }
            YoutubeDL.getInstance().execute(rq, pid, (p, eta, line) -> {
                fortschritt(p, eta, line);
                return Unit.INSTANCE;
            });
            File f = besteDatei(dir, ton);
            if (f == null) throw new Exception("Es kam keine Datei an");
            status("Wird gespeichert …");
            Eintrag e = speichern(f, bauName(dir));
            merken(e);
            prozent(1000);
            status("Fertig: " + e.titel);
            listeNeu();
            fertigNotiz("Fertig geladen", e.titel);
        } catch (Throwable t) {
            if (abgebrochen) {
                prozent(0);
                status("Abgebrochen");
            } else {
                String m = kurz(t);
                prozent(0);
                status("Das ging nicht: " + m + "\nTipp: unten \"Downloader aktualisieren\" drücken und noch einmal versuchen.");
                fertigNotiz("Download fehlgeschlagen", m);
            }
        } finally {
            loeschen(dir);
            laeuft = false;
            try { app.stopService(new Intent(app, DownloadService.class)); } catch (Throwable ignored) { }
            knoepfeNeu();
        }
    }

    static void fortschritt(float p, long eta, String line) {
        String l = line == null ? "" : line;
        if (l.contains("[Merger]") || l.contains("[ExtractAudio]") || l.contains("[VideoConvertor]") || l.contains("[Fixup")) {
            prozent(1000);
            status("Wird fertig gemacht …");
            laeuftNotizZeigen("Wird fertig gemacht …", 1000);
            return;
        }
        int pr = p < 0 ? 0 : (int) (p * 10);
        String s = p < 0 ? "Lade …" : String.format(Locale.GERMANY, "Lade … %.0f %%%s", p, eta > 0 ? "  (noch " + eta + " s)" : "");
        prozent(pr);
        status(s);
        if (Math.abs(pr - letzteNotizProzent) >= 20) {
            letzteNotizProzent = pr;
            laeuftNotizZeigen(s, p < 0 ? -1 : pr);
        }
    }

    void abbrechen() {
        if (!laeuft || procId == null) return;
        abgebrochen = true;
        final String pid = procId;
        new Thread(() -> { try { YoutubeDL.getInstance().destroyProcessById(pid); } catch (Throwable ignored) { } }).start();
        status("Wird abgebrochen …");
    }

    static File besteDatei(File dir, boolean ton) {
        File[] fs = dir.listFiles();
        if (fs == null) return null;
        String ok = ",mp4,mkv,webm,mov,m4v,3gp,m4a,mp3,opus,ogg,aac,flac,wav,";
        File best = null;
        for (File f : fs) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            int i = n.lastIndexOf('.');
            if (i < 0) continue;
            String ext = n.substring(i + 1);
            if (!ok.contains("," + ext + ",")) continue;
            if (ton && ext.equals("mp3")) return f;
            if (best == null || f.length() > best.length()) best = f;
        }
        return best;
    }

    static void loeschen(File f) {
        try {
            File[] k = f.listFiles();
            if (k != null) for (File x : k) loeschen(x);
            f.delete();
        } catch (Throwable ignored) { }
    }

    static String mimeFuer(String ext) {
        switch (ext) {
            case "mp3": return "audio/mpeg";
            case "m4a": return "audio/mp4";
            case "opus": case "ogg": return "audio/ogg";
            case "aac": return "audio/aac";
            case "flac": return "audio/flac";
            case "wav": return "audio/x-wav";
            case "webm": return "video/webm";
            case "mkv": return "video/x-matroska";
            case "mov": return "video/quicktime";
            case "3gp": return "video/3gpp";
            default: return "video/mp4";
        }
    }

    static class Eintrag { String titel, uri, mime; }

    static String feldDa(JSONObject o, String key) { return o.isNull(key) ? "" : o.optString(key, "").trim(); }

    /** Name aus Benutzername und Anfang der Beschreibung bzw. Titel, z. B. "dino_kanal: Lohnt sich der Weihnachtsmarkt". */
    static String bauName(File dir) {
        try {
            File[] fs = dir.listFiles();
            File j = null;
            if (fs != null) for (File x : fs) if (x.getName().endsWith(".info.json")) { j = x; break; }
            if (j == null) return null;
            JSONObject o = new JSONObject(new String(java.nio.file.Files.readAllBytes(j.toPath()), "UTF-8"));
            String up = feldDa(o, "uploader");
            if (up.isEmpty()) up = feldDa(o, "channel");
            if (up.isEmpty()) up = feldDa(o, "uploader_id");
            String text = feldDa(o, "title");
            // TikTok liefert oft nur "TikTok video #123456...": dann lieber die Beschreibung nehmen
            if (text.isEmpty() || text.matches("(?is).*\\bvideo\\s*#?\\d{6,}.*")) text = feldDa(o, "description");
            text = text.replaceAll("\\s+", " ").trim();
            if (text.length() > 60) {
                int i = text.lastIndexOf(' ', 60);
                text = text.substring(0, i > 25 ? i : 60).trim() + " …";
            }
            String name = up.isEmpty() ? text : (text.isEmpty() ? up : up + ": " + text);
            return name.trim().isEmpty() ? null : name.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Datei in die Galerie (Filme/Dino Load) oder zur Musik (Musik/Dino Load) kopieren. */
    static Eintrag speichern(File f, String label) throws Exception {
        String name = f.getName();
        int i = name.lastIndexOf('.');
        String ext = i >= 0 ? name.substring(i + 1).toLowerCase(Locale.ROOT) : "mp4";
        if (label != null) {
            String fn = label.replace(": ", " - ").replaceAll("[^\\p{L}\\p{N}\\p{Zs}#@._()\\-,!&]", "").replaceAll("\\s+", " ").trim();
            if (fn.length() > 100) fn = fn.substring(0, 100).trim();
            if (!fn.isEmpty()) name = fn + "." + ext;
            i = name.lastIndexOf('.');
        }
        String mime = mimeFuer(ext);
        boolean audio = mime.startsWith("audio/");
        android.content.ContentResolver cr = app.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, (audio ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_MOVIES) + "/Dino Load");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri sammlung = audio ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        Uri u = cr.insert(sammlung, v);
        if (u == null) throw new Exception("Speichern auf dem Handy ging nicht");
        try (InputStream in = new FileInputStream(f); OutputStream out = cr.openOutputStream(u)) {
            if (out == null) throw new Exception("Speichern auf dem Handy ging nicht");
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception e) {
            cr.delete(u, null, null);
            throw e;
        }
        ContentValues fertig = new ContentValues();
        fertig.put(MediaStore.MediaColumns.IS_PENDING, 0);
        cr.update(u, fertig, null, null);
        Eintrag e = new Eintrag();
        e.titel = label != null ? label : (i > 0 ? name.substring(0, i) : name);
        e.uri = u.toString();
        e.mime = mime;
        return e;
    }

    // ---------- Liste der fertigen Downloads ----------
    static void merken(Eintrag e) {
        try {
            SharedPreferences p = app.getSharedPreferences("dinoload", MODE_PRIVATE);
            JSONArray alt = new JSONArray(p.getString("liste", "[]"));
            JSONArray neu = new JSONArray();
            neu.put(new JSONObject().put("t", e.titel).put("u", e.uri).put("m", e.mime));
            for (int i = 0; i < alt.length() && neu.length() < 60; i++) neu.put(alt.get(i));
            p.edit().putString("liste", neu.toString()).apply();
        } catch (Throwable ignored) { }
    }

    void ausListeNehmen(String uri) {
        try {
            JSONArray alt = new JSONArray(sp.getString("liste", "[]"));
            JSONArray neu = new JSONArray();
            for (int i = 0; i < alt.length(); i++) if (!uri.equals(alt.getJSONObject(i).optString("u"))) neu.put(alt.get(i));
            sp.edit().putString("liste", neu.toString()).apply();
        } catch (Throwable ignored) { }
    }

    void listeZeigen() {
        liste.removeAllViews();
        try {
            JSONArray a = new JSONArray(sp.getString("liste", "[]"));
            List<JSONObject> videos = new ArrayList<>(), musik = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                if (o.optString("m").startsWith("audio/")) musik.add(o); else videos.add(o);
            }
            int sicht = a.length() > 0 ? View.VISIBLE : View.GONE;
            listenKopf.setVisibility(sicht); listenTipp.setVisibility(sicht); tabZeile.setVisibility(sicht);
            tabV.setText("Video (" + videos.size() + ")");
            tabM.setText("MP3 (" + musik.size() + ")");
            tabV.setBackground(rund(listeTon ? KARTE : AKZENT, 14)); tabV.setTextColor(listeTon ? TEXT : BG);
            tabM.setBackground(rund(listeTon ? AKZENT : KARTE, 14)); tabM.setTextColor(listeTon ? BG : TEXT);
            List<JSONObject> zeigen = listeTon ? musik : videos;
            if (zeigen.isEmpty() && a.length() > 0) liste.addView(text("Hier ist noch nichts.", 14, GRAU, false));
            int cw = (getResources().getDisplayMetrics().widthPixels - dp(40) - dp(10)) / 2;
            for (int i = 0; i < zeigen.size(); i += 2) {
                LinearLayout zeile = new LinearLayout(this);
                for (int k = 0; k < 2; k++) {
                    if (i + k < zeigen.size()) zeile.addView(karte(zeigen.get(i + k), cw), lp(cw, -2, 0, k == 0 ? 0 : 10, 0, 0, 10));
                    else zeile.addView(new View(this), lp(cw, 1, 0, 10, 0, 0, 0));
                }
                liste.addView(zeile, lp(-1, -2, 0, 0, 0, 0, 0));
            }
        } catch (Throwable ignored) { }
    }

    View karte(final JSONObject o, int cw) {
        final String uri = o.optString("u"), mime = o.optString("m"), titel = o.optString("t");
        final boolean ton = mime.startsWith("audio/");
        LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setBackground(rund(KARTE, 14));
        k.setClipToOutline(true);
        FrameLayout bild = new FrameLayout(this);
        bild.setBackgroundColor(0xFF22222E);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setTag(uri);
        bild.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final TextView sym = text(ton ? "♪" : "▶", ton ? 34 : 26, ton ? AKZENT : 0xCCFFFFFF, true);
        sym.setGravity(Gravity.CENTER);
        bild.addView(sym, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        k.addView(bild, new LinearLayout.LayoutParams(cw, cw * 9 / 16));
        TextView t = text(titel, 13, TEXT, false);
        t.setMaxLines(2); t.setMinLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(10), dp(8), dp(10), dp(10));
        k.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        k.setOnClickListener(v -> oeffnen(uri, mime));
        k.setOnLongClickListener(v -> { menue(titel, uri, mime); return true; });
        bildLaden(uri, iv, sym, ton);
        return k;
    }

    void bildLaden(final String uri, final ImageView iv, final TextView sym, final boolean ton) {
        Bitmap schon = BILDER.get(uri);
        if (schon != null) { iv.setImageBitmap(schon); if (ton) sym.setVisibility(View.GONE); return; }
        bilderArbeit.execute(() -> {
            try {
                final Bitmap bm = getContentResolver().loadThumbnail(Uri.parse(uri), new Size(480, 270), null);
                BILDER.put(uri, bm);
                H.post(() -> {
                    if (uri.equals(iv.getTag())) { iv.setImageBitmap(bm); if (ton) sym.setVisibility(View.GONE); }
                });
            } catch (Throwable ignored) { }
        });
    }

    void menue(final String titel, final String uri, final String mime) {
        new AlertDialog.Builder(this)
                .setTitle(titel)
                .setItems(new String[]{"Teilen", "Löschen"}, (d, was) -> {
                    if (was == 0) teilen(uri, mime); else loeschenFragen(titel, uri);
                })
                .show();
    }

    void teilen(String uri, String mime) {
        try {
            Intent s = new Intent(Intent.ACTION_SEND).setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, "Teilen mit"));
        } catch (Throwable t) {
            toast("Teilen ging nicht (Datei vielleicht gelöscht)");
        }
    }

    void loeschenFragen(String titel, final String uri) {
        new AlertDialog.Builder(this)
                .setTitle("Wirklich löschen?")
                .setMessage(titel)
                .setPositiveButton("Löschen", (d, w) -> {
                    try { getContentResolver().delete(Uri.parse(uri), null, null); } catch (Throwable t) {
                        toast("Die Datei lässt sich nicht löschen. Bitte in der Galerie löschen.");
                    }
                    ausListeNehmen(uri);
                    listeZeigen();
                })
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    void oeffnen(String uri, String mime) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Throwable t) {
            toast("Die Datei lässt sich nicht öffnen (vielleicht gelöscht)");
        }
    }

    // ---------- Downloader (yt-dlp) auffrischen ----------
    void downloaderAktualisieren() {
        if (!bereit || laeuft) return;
        laeuft = true; knoepfe();
        status("Downloader wird aktualisiert …");
        arbeit.execute(() -> {
            try {
                YoutubeDL.UpdateStatus s = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.NIGHTLY.INSTANCE);
                app.getSharedPreferences("dinoload", MODE_PRIVATE).edit().putLong("ytdlpUpdate", System.currentTimeMillis()).apply();
                status(s == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE ? "Der Downloader ist schon aktuell." : "Der Downloader ist jetzt aktuell.");
                versionNeu();
            } catch (Throwable t) {
                status("Aktualisieren ging nicht: " + kurz(t));
            } finally {
                laeuft = false;
                knoepfeNeu();
            }
        });
    }

    // ---------- App-Update (neue APK von GitHub) ----------
    void appUpdateSuchen(final boolean laut) {
        netz.execute(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
                c.setConnectTimeout(15000); c.setReadTimeout(20000);
                c.setRequestProperty("Accept", "application/vnd.github+json");
                if (c.getResponseCode() != 200) throw new Exception("Server " + c.getResponseCode());
                StringBuilder sb = new StringBuilder();
                try (InputStream in = c.getInputStream()) {
                    byte[] b = new byte[8192]; int n;
                    while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n, "UTF-8"));
                }
                JSONObject j = new JSONObject(sb.toString());
                final int neu = Integer.parseInt(j.getString("tag_name").replaceAll("\\D+", ""));
                final String url = j.getJSONArray("assets").getJSONObject(0).getString("browser_download_url");
                long mein = getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
                if (neu > mein) {
                    runOnUiThread(() -> { updUrl = url; bAppUpd.setText("Update installieren (Version " + neu + ")"); bAppUpd.setBackground(rund(AKZENT, 14)); bAppUpd.setTextColor(BG); });
                } else if (laut) {
                    runOnUiThread(() -> toast("Du hast die neueste Version"));
                }
            } catch (Throwable t) {
                if (laut) runOnUiThread(() -> toast("Update-Suche ging gerade nicht"));
            }
        });
    }

    void updateLaden(final String url) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                toast("Bitte \"Installieren erlauben\" einschalten und dann noch einmal drücken");
                return;
            }
            final DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url))
                    .setTitle("Dino Load Update")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                    .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "DinoLoad-" + System.currentTimeMillis() + ".apk");
            if (downloadFertig != null) { try { unregisterReceiver(downloadFertig); } catch (Throwable ignored) { } }
            downloadFertig = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent in) {
                    long id = in.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                    if (id != downloadId) return;
                    try { unregisterReceiver(this); } catch (Throwable ignored) { }
                    downloadFertig = null;
                    Uri u = dm.getUriForDownloadedFile(id);
                    if (u == null) { status("Update konnte nicht geladen werden"); return; }
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable t) { status("Update konnte nicht installiert werden"); }
                }
            };
            IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(downloadFertig, f, Context.RECEIVER_EXPORTED);
            else registerReceiver(downloadFertig, f);
            downloadId = dm.enqueue(r);
            status("Update wird geladen …");
        } catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Throwable ignored) { }
        }
    }
}
