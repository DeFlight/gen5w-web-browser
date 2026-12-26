package com.deflight.browser;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.MediaSession;
import org.mozilla.geckoview.ScreenLength;

import java.lang.reflect.Method;
import java.net.URLEncoder;
import java.util.ArrayList;

/**
 * Gen5W Web Browser: a full-screen browser on its own engine (GeckoView 118, Firefox's), since the
 * car's built-in WebView (Chromium 30) is too old for Google Search and many sites.
 * One keyboard only (the app's own; the car's is kept away), day or night colours from the car.
 */
public class Browser extends Activity {

    static final String HOME = "https://www.google.com/";   // until a page is set as Home
    static final String SEARCH = "https://www.google.com/search?q=";

    static final String ENTER_REG = "android.mobis.regulation.ACTION_ENTER_REGULATION";
    static final String EXIT_REG = "android.mobis.regulation.ACTION_EXIT_REGULATION";

    // colours: the car's day or night, as in Basic Seat Comfort / Button Mapper / Light Studio
    int BG, BG2, CARD, EDGE, TEXT, DIM, OFF, GONE, ACCENT, ON_ACCENT, GOLD, KEY, KEY2, PILL;

    boolean builtNight;

    void palette(boolean night) {
        builtNight = night;
        // pages that have a dark look (YouTube, Google...) follow the car too
        if (runtime != null) try {
            runtime.getSettings().setPreferredColorScheme(night ? GeckoRuntimeSettings.COLOR_SCHEME_DARK : GeckoRuntimeSettings.COLOR_SCHEME_LIGHT);
        } catch (Throwable t) { }
        if (night) {
            BG = 0xFF0E121A; BG2 = 0xFF06080C; CARD = 0xFF161C27; EDGE = 0xFF263042;
            TEXT = 0xFFF2F5F8; DIM = 0xFF9AA4B2; OFF = 0xFF677180; GONE = 0xFF3A4456;
            ACCENT = 0xFF35C9DC; ON_ACCENT = 0xFF061016; GOLD = 0xFFFFC24D;
            KEY = 0xFF161C27; KEY2 = 0xFF263042; PILL = 0xEB0E121A;
        } else {
            BG = 0xFFF1F4F8; BG2 = 0xFFE1E6ED; CARD = 0xFFFFFFFF; EDGE = 0xFFD2D9E2;
            TEXT = 0xFF121821; DIM = 0xFF4A5563; OFF = 0xFF66707E; GONE = 0xFFB8C0CC;
            ACCENT = 0xFF087D8F; ON_ACCENT = 0xFFFFFFFF; GOLD = 0xFFD9971A;
            KEY = 0xFFFFFFFF; KEY2 = 0xFFDCE2EA; PILL = 0xEBFFFFFF;
        }
    }

    boolean night() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    Store store;
    float dp;
    Handler h = new Handler();
    SharedPreferences prefs;

    Icon bBack, bFwd, bReload, bHome, bStar, bFav, bKb, bMouse, bClose;
    LinearLayout bar, addrBox;
    Icon lock;
    EditText addr;
    FrameLayout content;
    // one engine and one page per app process, kept while the screen is rebuilt or reopened
    static GeckoRuntime runtime;
    static GeckoSession session;
    static String url, title;
    static boolean canBack, canFwd;
    GeckoView gv;
    MediaSession media;
    InputConnection pageInput;
    Mouse mouse;
    View favSide, kbSide;
    LinearLayout favList, kbRows;
    LinearLayout cover;
    Icon coverIcon, coverNoNet;
    TextView coverTitle, coverText;
    boolean fullScreen;
    EditText kbField;      // where the app's keyboard types: the address bar, a favorite's field, or null = the page
    int editing = -1;      // the favorite being edited, or -1

    // kept across a day/night rebuild
    boolean ready, typedFocus, favOpen, kbOpen, mouseOn, upper, numbers, driving;
    static boolean modem; // the head unit's own mobile data is the active connection: the engine is cut off

    // ---------------------------------------------------------------- setup

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // full screen from the start, as ccNC's apps do (Theme.Holo.NoActionBar.Fullscreen + FLAG_FULLSCREEN):
        // the car's status bar stays away from a window that is full screen when it opens
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("browser", MODE_PRIVATE);
        boolean fresh = session == null;
        store = new Store(this);
        host = new Host(this);
        View under = new View(this);
        under.setBackgroundColor(Color.BLACK);
        setContentView(under);
        makeEngine();
        build();

        IntentFilter f = new IntentFilter();
        f.addAction(ENTER_REG);
        f.addAction(EXIT_REG);
        registerReceiver(regRx, f);
        registerReceiver(netRx, new IntentFilter(android.net.ConnectivityManager.CONNECTIVITY_ACTION));
        checkNetwork();

        L("start, fresh engine " + fresh);
        String start = getIntent() != null ? getIntent().getDataString() : null;
        if (start != null) load(start);
        else if (fresh) load(home());
    }

    /** the car switched day/night: rebuild around the same page */
    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // only a day/night switch needs a new screen; rebuilding for anything else (the car also reports
        // screen and keyboard changes) pulled the page out and back in, which flashes the screen
        L("config change, night " + night() + " (was " + builtNight + ")");
        if (night() == builtNight) return;
        String typed = addr != null && addr.hasFocus() ? addr.getText().toString() : null;
        typedFocus = typed != null;
        build();
        typedFocus = false;
        if (typed != null) { addr.setText(typed); addr.setSelection(typed.length()); }
    }

    // the engine's files: kept through updates when possible (see App)
    @Override public java.io.File getFilesDir() { return getApplicationContext().getFilesDir(); }

    // keep the engine's files on the head unit, not on the USB stick (see App)
    @Override public java.io.File getExternalFilesDir(String type) { return App.internal(getFilesDir(), type); }
    @Override public java.io.File getExternalCacheDir() { return App.internal(getCacheDir(), null); }

    int px(float v) { return Math.round(v * dp); }

    GradientDrawable round(int fill, float radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(radius));
        if (stroke != 0) g.setStroke(Math.max(1, px(1)), stroke);
        return g;
    }

    View line() {
        View v = new View(this);
        v.setBackgroundColor(EDGE);
        return v;
    }

    void build() {
        palette(night());
        getWindow().setBackgroundDrawable(new ColorDrawable(BG2));
        if (gv.getParent() != null) ((ViewGroup) gv.getParent()).removeView(gv);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG, BG2}));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        buildBar();
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        barLine = line();
        col.addView(barLine, new LinearLayout.LayoutParams(-1, Math.max(1, (int) dp)));
        progressBar = new View(this);
        progressBar.setBackgroundColor(ACCENT);
        progressBar.setVisibility(View.INVISIBLE);
        progressRow = new LinearLayout(this);
        progressRow.addView(progressBar, new LinearLayout.LayoutParams(0, -1, 0));
        col.addView(progressRow, new LinearLayout.LayoutParams(-1, px(3)));

        content = new FrameLayout(this);
        col.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        content.addView(gv, new FrameLayout.LayoutParams(-1, -1));
        mouse = new Mouse(this);
        content.addView(mouse, new FrameLayout.LayoutParams(-1, -1));
        buildFavorites();
        buildCover();
        content.addView(buildNotice());

        // the keyboard sits under the page, so the page shrinks instead of being covered
        kbSide = buildKeyboard();
        col.addView(kbSide, new LinearLayout.LayoutParams(-1, -2));

        // nothing focused at start, so the keyboard doesn't open by itself
        root.setFocusableInTouchMode(true);
        root.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        ready = false;
        host.removeAllViews();
        host.addView(root, new FrameLayout.LayoutParams(-1, -1));
        if (typedFocus) addr.requestFocus(); else root.requestFocus();
        h.post(new Runnable() { public void run() { ready = true; } });
        showAddress(url);
        sync();
    }

    Icon iconButton(int kind, View.OnClickListener l) {
        Icon i = new Icon(this, kind);
        i.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(56), px(56));
        p.leftMargin = px(3);
        p.rightMargin = px(3);
        bar.addView(i, p);
        return i;
    }

    void buildBar() {
        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(13), px(8), px(13), px(8));

        bBack = iconButton(Icon.BACK, new View.OnClickListener() { public void onClick(View v) { if (canBack) session.goBack(); } });
        bFwd = iconButton(Icon.FWD, new View.OnClickListener() { public void onClick(View v) { if (canFwd) session.goForward(); } });
        bReload = iconButton(Icon.RELOAD, new View.OnClickListener() { public void onClick(View v) { session.reload(); } });

        bHome = iconButton(Icon.HOME, new View.OnClickListener() { public void onClick(View v) { load(home()); } });

        addrBox = new LinearLayout(this);
        addrBox.setOrientation(LinearLayout.HORIZONTAL);
        addrBox.setGravity(Gravity.CENTER_VERTICAL);
        addrBox.setPadding(px(20), 0, px(20), 0);
        lock = new Icon(this, Icon.LOCK);
        lock.color = DIM;
        lock.setClickable(false);
        addrBox.addView(lock, new LinearLayout.LayoutParams(px(20), px(20)));
        addr = new EditText(this);
        addr.setBackground(null);
        addr.setTextColor(TEXT);
        addr.setHintTextColor(OFF);
        addr.setHint("Search or type a web address");
        addr.setTextSize(19);
        addr.setSingleLine(true);
        addr.setSelectAllOnFocus(true);
        addr.setPadding(px(12), 0, 0, 0);
        addr.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        noCarKeyboard(addr);
        // Enter from any keyboard (the app's, or the car's if it ever shows) opens the page
        addr.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) go();
                return true;
            }
        });
        addr.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int code, KeyEvent e) {
                if (code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_NUMPAD_ENTER) return false;
                if (e.getAction() == KeyEvent.ACTION_UP) go();
                return true;
            }
        });
        addr.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) {
                addrBox.setBackground(round(CARD, 26, has ? ACCENT : EDGE));
                hideCarKeyboard();
                if (has && ready) { kbField = addr; showKeyboard(true); }
                else showAddress(url);
            }
        });
        addr.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideCarKeyboard(); kbField = addr; showKeyboard(true); }
        });
        addrBox.setBackground(round(CARD, 26, EDGE));
        addrBox.addView(addr, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, px(52), 1);
        ap.leftMargin = px(8);
        ap.rightMargin = px(8);
        bar.addView(addrBox, ap);

        bStar = iconButton(Icon.STAR, new View.OnClickListener() { public void onClick(View v) { toggleFavorite(); } });
        bFav = iconButton(Icon.LIST, new View.OnClickListener() { public void onClick(View v) { showFavorites(!favOpen); } });
        bKb = iconButton(Icon.KEYBOARD, new View.OnClickListener() { public void onClick(View v) { showKeyboard(!kbOpen); } });
        bMouse = iconButton(Icon.POINTER, new View.OnClickListener() { public void onClick(View v) { showMouse(!mouseOn); } });
        bClose = iconButton(Icon.CLOSE, new View.OnClickListener() { public void onClick(View v) { finish(); } });
    }

    /** keep the car's own keyboard away from the address bar: the app's keyboard is the only one */
    void noCarKeyboard(EditText e) {
        try {
            Method m = android.widget.TextView.class.getMethod("setShowSoftInputOnFocus", boolean.class);
            m.invoke(e, false);
        } catch (Throwable t) {
            try {
                Method m = android.widget.TextView.class.getDeclaredMethod("setShowSoftInputOnFocus", boolean.class);
                m.setAccessible(true);
                m.invoke(e, false);
            } catch (Throwable t2) { /* hideCarKeyboard() on focus and tap still closes it */ }
        }
    }

    void hideCarKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null && getWindow() != null && getWindow().getDecorView() != null)
            im.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
    }

    // ---------------------------------------------------------------- engine

    /** The car's keyboard never comes up for the page: a text field opens the app's keyboard instead. */
    class Gecko extends GeckoView {
        Gecko(Context c) { super(c); }
        @Override public boolean onCheckIsTextEditor() { return false; }
    }

    void load(String u) {
        if (u == null) return;
        if (modem) { url = u; return; } // opens when Wi-Fi or the phone's connection is back
        if (!online()) say("No internet. Connect the head unit to Wi-Fi or to your phone.");
        session.loadUri(u);
    }

    // ---------------------------------------------------------------- log

    /*
     * What the app does (start, engine settings, audio, driving lock, screen pauses), no web addresses:
     * NEMESIS's log folder, /data/nemesis/logs/deflight.browser/browser.log (NEMESIS Manager -> Logs).
     */
    static final java.util.ArrayList<String> LOG = new java.util.ArrayList<String>();

    static void L(String what) {
        String line = new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date()) + " " + what;
        android.util.Log.i("Gen5WBrowser", what);
        synchronized (LOG) {
            LOG.add(line);
            if (LOG.size() > 3000) LOG.remove(0);
            // also NEMESIS's log folder (NEMESIS Manager -> Logs), made by the package's setup script
            try {
                java.io.File f = new java.io.File("/data/nemesis/logs/deflight.browser/browser.log");
                if (f.getParentFile().canWrite()) {
                    if (f.length() > 1024 * 1024) f.renameTo(new java.io.File(f.getParentFile(), "browser.log.1"));
                    java.io.FileWriter w = new java.io.FileWriter(f, true);
                    w.write(line + "\n");
                    w.close();
                }
            } catch (Throwable t) { }
        }
    }


    /*
     * Engine settings GeckoView has no setter for. The car's log showed "Error in eglSetDamageRegion:
     * 0x3008" on every frame (Mali GPU): the engine's partial present (redrawing only the changed part)
     * fails on this driver, which is the flicker and the half-drawn page. Mozilla's bugs 1575765 and
     * 1676474: gfx.webrender.max-partial-present-rects = 0 turns it off. GeckoView 118 skips its config
     * file below Android 5 (GeckoRuntime.create checks SDK_INT >= 21), so the pref goes in the way
     * GeckoView passes its own prefs to the engine at start: a RuntimeSettings.Pref, which registers
     * itself in the settings and is sent with them.
     */
    static Object enginePref(GeckoRuntimeSettings settings, String name, Object value) {
        try {
            Class<?> pref = Class.forName("org.mozilla.geckoview.RuntimeSettings$Pref");
            java.lang.reflect.Constructor<?> c = pref.getDeclaredConstructor(
                    Class.forName("org.mozilla.geckoview.RuntimeSettings"), String.class, Object.class);
            c.setAccessible(true);
            Object p = c.newInstance(settings, name, value);
            L("engine pref " + name + " = " + value);
            return p;
        } catch (Throwable t) {
            L("engine pref " + name + " failed: " + t);
            return null;
        }
    }

    /** a pref made by enginePref, changed while the engine runs (RuntimeSettings.Pref.commit) */
    static void commitPref(Object pref, Object value) {
        if (pref == null) return;
        try {
            Method m = pref.getClass().getDeclaredMethod("commit", Object.class);
            m.setAccessible(true);
            m.invoke(pref, value);
        } catch (Throwable t) {
            L("engine pref commit failed: " + t);
        }
    }

    // ---------------------------------------------------------------- the car's own mobile data

    /*
     * The head unit has its own modem (the car's connected services; interface rmnet). The browser never
     * uses it: only Wi-Fi or a connection from the phone. Android 4.4 can't tie one app to one network, so
     * while the modem is the active connection every request of the engine goes to a proxy that isn't there
     * (127.0.0.1:9, the discard port; host names are never looked up on the unit, the proxy would do that),
     * WebRTC is off, and the page is covered and paused.
     */
    static final Object[][] CUT = {
            // name, normal, cut off
            {"network.proxy.type", Integer.valueOf(5), Integer.valueOf(1)},
            {"network.proxy.http", "", "127.0.0.1"},
            {"network.proxy.http_port", Integer.valueOf(0), Integer.valueOf(9)},
            {"network.proxy.ssl", "", "127.0.0.1"},
            {"network.proxy.ssl_port", Integer.valueOf(0), Integer.valueOf(9)},
            {"network.proxy.socks", "", "127.0.0.1"},
            {"network.proxy.socks_port", Integer.valueOf(0), Integer.valueOf(9)},
            {"network.proxy.socks_remote_dns", Boolean.FALSE, Boolean.TRUE},
            {"media.peerconnection.enabled", Boolean.TRUE, Boolean.FALSE},
    };
    static final Object[] cutPrefs = new Object[CUT.length];

    /** the active connection is the head unit's own modem: a mobile type, or an rmnet interface */
    boolean onModem() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo n = cm.getActiveNetworkInfo();
            if (n == null || !n.isConnected()) { netLog("none", ""); return false; }
            String iface = "";
            try {
                Object lp = cm.getClass().getMethod("getActiveLinkProperties").invoke(cm);
                if (lp != null) iface = String.valueOf(lp.getClass().getMethod("getInterfaceName").invoke(lp));
            } catch (Throwable t) { }
            int type = n.getType();
            boolean mobile = type == android.net.ConnectivityManager.TYPE_MOBILE
                    || type == android.net.ConnectivityManager.TYPE_MOBILE_MMS
                    || type == android.net.ConnectivityManager.TYPE_MOBILE_SUPL
                    || type == android.net.ConnectivityManager.TYPE_MOBILE_DUN
                    || type == android.net.ConnectivityManager.TYPE_MOBILE_HIPRI
                    || iface.startsWith("rmnet");
            netLog(n.getTypeName() + " " + type, iface);
            return mobile;
        } catch (Throwable t) {
            L("network check failed: " + t);
            return false;
        }
    }

    static String lastNet;

    static void netLog(String what, String iface) {
        String s = what + " " + iface;
        if (!s.equals(lastNet)) L("network " + s);
        lastNet = s;
    }

    final BroadcastReceiver netRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { checkNetwork(); }
    };

    void checkNetwork() {
        boolean m = onModem();
        if (m == modem && cover != null) return;
        boolean was = modem;
        modem = m;
        for (int i = 0; i < CUT.length; i++) commitPref(cutPrefs[i], CUT[i][m ? 2 : 1]);
        if (m == was) return;
        L("modem " + m);
        if (m) {
            closeForCover();
            session.stop();
        } else if (session != null) {
            session.setActive(!driving);
            if (url != null) session.loadUri(url);
        }
        sync();
    }

    /** what the cover needs: panels shut, no full screen, the page paused */
    void closeForCover() {
        kbOpen = favOpen = mouseOn = false;
        if (fullScreen) session.exitFullScreen();
        fullScreen = false;
        hideCarKeyboard();
        if (addr.hasFocus()) gv.requestFocus();
        if (media != null) media.pause();
        session.setActive(false); // pauses the page and suspends its video and audio
    }

    boolean online() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo n = cm.getActiveNetworkInfo();
            return n != null && n.isConnected();
        } catch (Throwable t) { return true; }
    }

    View progressBar, barLine;
    LinearLayout progressRow;

    /** a thin line under the bar while a page loads */
    void progress(int p) {
        if (progressBar == null) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) progressBar.getLayoutParams();
        lp.weight = Math.max(2, Math.min(100, p));
        progressRow.setWeightSum(100);
        progressBar.setLayoutParams(lp);
        progressBar.setVisibility(p >= 100 ? View.INVISIBLE : View.VISIBLE);
    }

    static String loadErrorText(org.mozilla.geckoview.WebRequestError e) {
        if (e == null) return "Couldn't open the page.";
        switch (e.code) {
            case org.mozilla.geckoview.WebRequestError.ERROR_UNKNOWN_HOST:
            case org.mozilla.geckoview.WebRequestError.ERROR_OFFLINE:
                return "Can't reach the site: no internet, or the address doesn't exist.";
            case org.mozilla.geckoview.WebRequestError.ERROR_NET_TIMEOUT:
            case org.mozilla.geckoview.WebRequestError.ERROR_NET_INTERRUPT:
            case org.mozilla.geckoview.WebRequestError.ERROR_NET_RESET:
            case org.mozilla.geckoview.WebRequestError.ERROR_CONNECTION_REFUSED:
                return "The connection failed or timed out. Check the head unit's internet.";
            case org.mozilla.geckoview.WebRequestError.ERROR_SECURITY_SSL:
            case org.mozilla.geckoview.WebRequestError.ERROR_SECURITY_BAD_CERT:
            case org.mozilla.geckoview.WebRequestError.ERROR_BAD_HSTS_CERT:
                return "The site's security check failed. Is the head unit's date and time right?";
            case org.mozilla.geckoview.WebRequestError.ERROR_MALFORMED_URI:
            case org.mozilla.geckoview.WebRequestError.ERROR_UNKNOWN_PROTOCOL:
                return "That web address isn't valid.";
            default:
                return "Couldn't open the page (error " + e.code + ").";
        }
    }

    String errorPage(String why, String u) {
        String bg = night() ? "#0E121A" : "#F1F4F8", fg = night() ? "#F2F5F8" : "#121821", dim = night() ? "#9AA4B2" : "#4A5563";
        String html = "<html><head><meta name='viewport' content='width=device-width'></head>"
                + "<body style='margin:0;background:" + bg + ";color:" + fg + ";font-family:sans-serif;display:flex;"
                + "align-items:center;justify-content:center;height:100vh;text-align:center'><div>"
                + "<div style='font-size:28px;font-weight:300'>" + TextUtils.htmlEncode(why) + "</div>"
                + "<div style='font-size:16px;color:" + dim + ";margin-top:12px'>" + TextUtils.htmlEncode(u == null ? "" : u) + "</div>"
                + "</div></body></html>";
        try { return "data:text/html;charset=utf-8," + java.net.URLEncoder.encode(html, "UTF-8").replace("+", "%20"); }
        catch (Exception e) { return null; }
    }

    void makeEngine() {
        if (runtime == null) {
            GeckoRuntimeSettings settings = new GeckoRuntimeSettings.Builder()
                    .javaScriptEnabled(true)
                    .consoleOutput(false)
                    .remoteDebuggingEnabled(false)
                    .inputAutoZoomEnabled(false)
                    .doubleTapZoomingEnabled(true)
                    .loginAutofillEnabled(false)
                    .preferredColorScheme(night() ? GeckoRuntimeSettings.COLOR_SCHEME_DARK : GeckoRuntimeSettings.COLOR_SCHEME_LIGHT)
                    .build();
            enginePref(settings, "gfx.webrender.max-partial-present-rects", Integer.valueOf(0));
            enginePref(settings, "gfx.webrender.allow-partial-present-buffer-age", Boolean.FALSE);
            // nothing the engine does on its own may reach the network outside a page's requests
            enginePref(settings, "network.dns.disablePrefetch", Boolean.TRUE);
            enginePref(settings, "network.predictor.enabled", Boolean.FALSE);
            enginePref(settings, "network.connectivity-service.enabled", Boolean.FALSE);
            enginePref(settings, "network.captive-portal-service.enabled", Boolean.FALSE);
            enginePref(settings, "network.trr.mode", Integer.valueOf(5));
            modem = onModem();
            for (int i = 0; i < CUT.length; i++)
                cutPrefs[i] = enginePref(settings, (String) CUT[i][0], CUT[i][modem ? 2 : 1]);
            runtime = GeckoRuntime.create(getApplicationContext(), settings);
            // video keeps its own shape (assets/fit: one style rule, object-fit: contain)
            runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/fit/", "fit@deflight.browser");
        }
        if (session == null) {
            session = new GeckoSession(new GeckoSessionSettings.Builder()
                    .suspendMediaWhenInactive(true)
                    .useTrackingProtection(true)
                    .build());
            session.open(runtime);
        }
        gv = new Gecko(this);
        gv.setSession(session);
        gv.setAutofillEnabled(false);
        gv.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN && addr != null && addr.hasFocus()) gv.requestFocus();
                return false;
            }
        });

        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public void onLocationChange(GeckoSession s, String u, java.util.List<GeckoSession.PermissionDelegate.ContentPermission> perms) {
                url = u;
                showAddress(u);
                sync();
            }
            @Override public void onCanGoBack(GeckoSession s, boolean v) { canBack = v; sync(); }
            @Override public void onCanGoForward(GeckoSession s, boolean v) { canFwd = v; sync(); }
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, GeckoSession.NavigationDelegate.LoadRequest r) {
                String u = r.uri == null ? "" : r.uri.toLowerCase();
                boolean web = u.startsWith("http:") || u.startsWith("https:") || u.startsWith("about:")
                        || u.startsWith("data:") || u.startsWith("blob:") || u.startsWith("javascript:");
                return GeckoResult.fromValue(web ? AllowOrDeny.ALLOW : AllowOrDeny.DENY); // intent:, market:, tel: have nowhere to go
            }
            @Override public GeckoResult<String> onLoadError(GeckoSession s, String u, org.mozilla.geckoview.WebRequestError e) {
                String why = loadErrorText(e);
                say(why);
                return GeckoResult.fromValue(errorPage(why, u));
            }
            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession s, final String u) {
                h.post(new Runnable() { public void run() { load(u); } }); // new windows open in the same page
                return null;
            }
        });
        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStart(GeckoSession s, String u) {
                url = u; showAddress(u); sync(); }
            @Override public void onPageStop(GeckoSession s, boolean ok) { progress(100); sync(); }
            @Override public void onProgressChange(GeckoSession s, int p) { progress(p); }
        });
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onTitleChange(GeckoSession s, String t) { title = t; }
            @Override public void onFullScreen(GeckoSession s, boolean on) {
                L("onFullScreen " + on);
                fullScreen = on && !driving;
                sync();
            }
            @Override public void onExternalResponse(GeckoSession s, org.mozilla.geckoview.WebResponse r) { download(r); }
            @Override public void onCrash(GeckoSession s) { restartSession(); }
            @Override public void onKill(GeckoSession s) { restartSession(); }
        });
        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, ContentPermission p) {
                boolean autoplay = p.permission == PERMISSION_AUTOPLAY_AUDIBLE || p.permission == PERMISSION_AUTOPLAY_INAUDIBLE;
                return GeckoResult.fromValue(autoplay ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
            }
        });
        session.setMediaSessionDelegate(new MediaSession.Delegate() {
            @Override public void onActivated(GeckoSession s, MediaSession m) { media = m; if (driving) m.pause(); else takeCarAudio(); }
            @Override public void onDeactivated(GeckoSession s, MediaSession m) { if (media == m) media = null; }
            @Override public void onPause(GeckoSession s, MediaSession m) { L("media pause"); }
            @Override public void onPlay(GeckoSession s, MediaSession m) {
                L("media play"); media = m; if (driving) m.pause(); else takeCarAudio(); }
        });
        // the page's text fields: the app's keyboard, never the car's
        session.getTextInput().setDelegate(new GeckoSession.TextInputDelegate() {
            @Override public void restartInput(GeckoSession s, int reason) { pageInput = null; }
            @Override public void showSoftInput(GeckoSession s) {
                if (driving) return;
                if (focusedField() != null) return; // typing in the address bar or a favorite: the page doesn't take the keyboard
                kbField = null;
                showKeyboard(true);
            }
            @Override public void hideSoftInput(GeckoSession s) {
                if (kbField == null && kbOpen) showKeyboard(false);
            }
        });
    }

    /** the page's content process died: start a new page */
    void restartSession() {
        h.post(new Runnable() { public void run() {
            try { gv.releaseSession(); } catch (Throwable t) { }
            try { session.close(); } catch (Throwable t) { }
            session = null;
            String back = url;
            makeEngine();
            build();
            load(back != null ? back : home());
        } });
    }

    InputConnection pageInput() {
        if (pageInput == null) pageInput = session.getTextInput().onCreateInputConnection(new EditorInfo());
        return pageInput;
    }

    // ---------------------------------------------------------------- address

    void go() {
        String t = addr.getText().toString().trim();
        if (t.length() == 0) return;
        String url;
        if (t.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")) url = t;
        else if (!t.contains(" ") && t.contains(".")) url = "http://" + t;
        else {
            try { url = SEARCH + URLEncoder.encode(t, "UTF-8"); }
            catch (Exception e) { url = HOME; }
        }
        load(url);
        gv.requestFocus();
        showKeyboard(false);
    }

    void showAddress(String url) {
        if (addr == null) return;
        if (!addr.hasFocus()) addr.setText(url == null ? "" : url);
        lock.setVisibility(url != null && url.startsWith("https:") ? View.VISIBLE : View.INVISIBLE);
    }

    /** bar buttons, panels and the cover to match the state */
    void sync() {
        if (bar == null) return;
        boolean on = !driving && !modem;
        if (coverTitle != null) {
            coverIcon.setVisibility(driving ? View.VISIBLE : View.GONE);
            coverNoNet.setVisibility(driving ? View.GONE : View.VISIBLE);
            coverTitle.setText(driving ? "Not available while driving" : "No Wi-Fi or phone connection");
            coverText.setText(driving ? "Video and audio are paused. The page comes back when you stop."
                    : "The browser doesn't use the car's built-in mobile data. Connect the head unit to Wi-Fi or to your phone.");
        }
        bBack.color = !on ? GONE : canBack ? TEXT : OFF;
        bFwd.color = !on ? GONE : canFwd ? TEXT : OFF;
        bReload.color = bHome.color = on ? TEXT : GONE;
        boolean fav = isFavorite(url);
        bStar.filled = fav && on;
        bStar.color = !on ? GONE : fav ? GOLD : TEXT;
        for (Icon i : new Icon[]{bFav, bKb, bMouse}) i.color = on ? TEXT : GONE;
        bFav.active = favOpen && on;
        bKb.active = kbOpen && on;
        bMouse.active = mouseOn && on;
        bClose.color = DIM;
        for (Icon i : new Icon[]{bBack, bFwd, bReload, bHome, bStar, bFav, bKb, bMouse, bClose}) {
            i.setEnabled(on || i == bClose);
            i.invalidate();
        }
        addr.setEnabled(on);
        addr.setTextColor(on ? TEXT : OFF);
        favSide.setVisibility(favOpen && on ? View.VISIBLE : View.GONE);
        kbSide.setVisibility(kbOpen && on ? View.VISIBLE : View.GONE);
        mouse.setVisibility(mouseOn && on ? View.VISIBLE : View.GONE);
        cover.setVisibility(on ? View.GONE : View.VISIBLE);
        bar.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
        // full-screen video: the bar's edge line and the loading line go too, or they show as a strip on top
        barLine.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
        progressRow.setVisibility(fullScreen ? View.GONE : View.VISIBLE);
        if (fullScreen) kbSide.setVisibility(View.GONE);
    }

    // ---------------------------------------------------------------- favorites

    ArrayList<String[]> loadFavorites() {
        ArrayList<String[]> out = new ArrayList<String[]>();
        for (String line : store.get("favorites", "").split("\n")) {
            int t = line.indexOf('\t');
            if (t > 0) out.add(new String[]{line.substring(0, t), line.substring(t + 1)});
        }
        return out;
    }

    void saveFavorites(ArrayList<String[]> list) {
        StringBuilder b = new StringBuilder();
        for (String[] f : list) b.append(f[0].replace('\t', ' ').replace('\n', ' ')).append('\t').append(f[1]).append('\n');
        store.put("favorites", b.toString());
    }

    boolean isFavorite(String url) {
        if (url == null) return false;
        for (String[] f : loadFavorites()) if (f[1].equals(url)) return true;
        return false;
    }

    void toggleFavorite() {
        if (url == null) return;
        ArrayList<String[]> list = loadFavorites();
        boolean removed = false;
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i)[1].equals(url)) { list.remove(i); removed = true; }
        if (!removed) {
            list.add(new String[]{TextUtils.isEmpty(title) ? url : title, url});
        }
        saveFavorites(list);
        fillFavorites();
        sync();
    }

    void buildFavorites() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(BG);
        panel.setPadding(px(24), px(16), px(24), px(16));
        panel.setClickable(true);
        favHead = new LinearLayout(this);
        favHead.setOrientation(LinearLayout.HORIZONTAL);
        favHead.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(favHead, new LinearLayout.LayoutParams(-1, px(44)));
        ScrollView sv = new ScrollView(this);
        favList = new LinearLayout(this);
        favList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(favList, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 0, 1);
        sp.topMargin = px(10);
        panel.addView(sv, sp);

        FrameLayout side = new FrameLayout(this);
        side.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        side.addView(line(), new FrameLayout.LayoutParams(Math.max(1, (int) dp), -1, Gravity.LEFT));
        favSide = side;
        content.addView(side, new FrameLayout.LayoutParams(px(440), -1, Gravity.RIGHT));
        fillFavorites();
    }

    LinearLayout favHead;

    String home() { return store.get("home", HOME); }

    /** a small rounded text button, like the mockup's Off|On pills */
    TextView pill(String label, boolean primary, View.OnClickListener l) {
        TextView t = text(label, 16, primary ? ON_ACCENT : TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(18), 0, px(18), 0);
        t.setBackground(round(primary ? ACCENT : CARD, 20, primary ? 0 : EDGE));
        if (primary) t.setTypeface(null, Typeface.BOLD);
        t.setOnClickListener(l);
        return t;
    }

    void headButton(TextView t) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(40));
        p.leftMargin = px(8);
        favHead.addView(t, p);
    }

    void fillFavorites() {
        favHead.removeAllViews();
        favList.removeAllViews();
        final ArrayList<String[]> list = loadFavorites();
        if (editing >= 0 && editing < list.size()) { fillEdit(list); return; }
        editing = -1;
        favHead.addView(text("Favorites", 26, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        headButton(pill("Set as Home", false, new View.OnClickListener() {
            public void onClick(View v) {
                if (url == null || !(url.startsWith("http:") || url.startsWith("https:"))) return;
                store.put("home", url);
                say("Home page set: " + shortUrl(url));
            }
        }));
        if (list.isEmpty()) {
            favList.addView(text("No favorites yet. Tap the star to add the page you're on.", 17, DIM));
            return;
        }
        for (final String[] f : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(18), px(8), px(8), px(8));
            row.setBackground(round(CARD, 14, EDGE));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView a = text(f[0], 19, TEXT);
            a.setSingleLine(true);
            a.setEllipsize(TextUtils.TruncateAt.END);
            TextView b = text(shortUrl(f[1]), 15, DIM);
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(a);
            words.addView(b);
            words.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showFavorites(false); load(f[1]); }
            });
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            final int index = list.indexOf(f);
            Icon ed = new Icon(this, Icon.EDIT);
            ed.color = DIM;
            ed.scale = 0.8f;
            ed.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { editing = index; fillFavorites(); }
            });
            row.addView(ed, new LinearLayout.LayoutParams(px(44), px(44)));
            Icon x = new Icon(this, Icon.CLOSE);
            x.color = DIM;
            x.scale = 0.75f;
            x.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    ArrayList<String[]> l = loadFavorites();
                    for (int i = l.size() - 1; i >= 0; i--) if (l.get(i)[1].equals(f[1])) l.remove(i);
                    saveFavorites(l);
                    fillFavorites();
                    sync();
                }
            });
            row.addView(x, new LinearLayout.LayoutParams(px(44), px(44)));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.bottomMargin = px(10);
            favList.addView(row, rp);
        }
    }

    EditText editName, editUrl;

    /** edit a favorite's name and address, typed with the app's keyboard */
    void fillEdit(final ArrayList<String[]> list) {
        String[] f = list.get(editing);
        favHead.addView(text("Edit favorite", 22, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        headButton(pill("Cancel", false, new View.OnClickListener() {
            public void onClick(View v) { endEdit(); }
        }));
        headButton(pill("Save", true, new View.OnClickListener() {
            public void onClick(View v) { saveEdit(); }
        }));
        editName = field(f[0], "Name");
        editUrl = field(f[1], "Web address");
        editUrl.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        for (EditText e : new EditText[]{editName, editUrl}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, px(44));
            p.bottomMargin = px(8);
            favList.addView(e, p);
        }
    }

    EditText field(String value, String hint) {
        final EditText e = new EditText(this);
        e.setText(value);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(OFF);
        e.setTextSize(18);
        e.setSingleLine(true);
        e.setPadding(px(16), 0, px(16), 0);
        e.setBackground(round(CARD, 12, EDGE));
        noCarKeyboard(e);
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent k) {
                if (k == null || k.getAction() == KeyEvent.ACTION_DOWN) { kbField = e; editEnter(); }
                return true;
            }
        });
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) {
                e.setBackground(round(CARD, 12, has ? ACCENT : EDGE));
                hideCarKeyboard();
                if (has) { kbField = e; showKeyboard(true); }
            }
        });
        e.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { hideCarKeyboard(); kbField = e; showKeyboard(true); }
        });
        return e;
    }

    /** ↵ on the keyboard: Name -> Address -> Save */
    void editEnter() {
        if (kbField == editName && editUrl != null) { editUrl.requestFocus(); editUrl.setSelection(editUrl.length()); }
        else saveEdit();
    }

    void saveEdit() {
        String name = editName.getText().toString().trim(), u = editUrl.getText().toString().trim();
        if (u.length() == 0) { say("The web address can't be empty."); return; }
        if (!u.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")) u = "http://" + u;
        ArrayList<String[]> list = loadFavorites();
        if (editing >= 0 && editing < list.size()) list.set(editing, new String[]{name.length() == 0 ? shortUrl(u) : name, u});
        saveFavorites(list);
        endEdit();
    }

    void endEdit() {
        editing = -1;
        editName = editUrl = null;
        kbField = null;
        kbOpen = false;
        gv.requestFocus();
        hideCarKeyboard();
        fillFavorites();
        sync();
    }

    static String shortUrl(String u) {
        String s = u.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    void showFavorites(boolean show) {
        favOpen = show;
        editing = -1;
        if (kbField != addr) kbField = null;
        kbOpen = false;
        if (show) fillFavorites();
        sync();
    }

    // ---------------------------------------------------------------- keyboard

    static final String SHIFT = "\u0001shift", BKSP = "\u0001bksp", ENTER = "\u0001enter", HIDE = "\u0001hide",
            NUM = "\u0001num", SPACE = " ";

    String[][] layout() {
        if (numbers) return new String[][]{
                {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
                {"-", "_", ":", ";", "(", ")", "&", "?", "!", BKSP},
                {"$", "#", "%", "=", "+", "'", "\"", ",", ".", "/"},
                {NUM, "@", SPACE, ".com", ENTER, HIDE}};
        return new String[][]{
                {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
                {"a", "s", "d", "f", "g", "h", "j", "k", "l", BKSP},
                {SHIFT, "z", "x", "c", "v", "b", "n", "m", ".", "/"},
                {NUM, "@", SPACE, ".com", ENTER, HIDE}};
    }

    View buildKeyboard() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(BG);
        panel.setPadding(px(16), px(6), px(16), px(8));
        panel.setClickable(true);
        kbRows = panel;
        fillKeyboard();
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        wrap.addView(line(), new FrameLayout.LayoutParams(-1, Math.max(1, (int) dp), Gravity.TOP));
        return wrap;
    }

    void fillKeyboard() {
        kbRows.removeAllViews();
        for (String[] keys : layout()) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            for (final String k : keys) {
                int w = k.equals(SPACE) ? 300 : k.equals(".com") || k.equals(ENTER) || k.equals(HIDE) || k.equals(NUM) ? 100
                        : k.equals(BKSP) || k.equals(SHIFT) ? 90 : 68;
                Key key = new Key(this, k);
                key.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { press(k); } });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(w), px(40));
                p.leftMargin = px(3);
                p.rightMargin = px(3);
                row.addView(key, p);
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.topMargin = px(5);
            kbRows.addView(row, rp);
        }
    }

    void showKeyboard(boolean show) {
        kbOpen = show;
        if (show) { if (editing < 0) favOpen = false; hideCarKeyboard(); }
        else if (addr.hasFocus()) gv.requestFocus();
        sync();
    }

    /** the app's own text field that has focus (address bar, a favorite's name or address), or null */
    EditText focusedField() {
        if (addr != null && addr.hasFocus()) return addr;
        if (editName != null && editName.hasFocus()) return editName;
        if (editUrl != null && editUrl.hasFocus()) return editUrl;
        return null;
    }

    void press(String k) {
        EditText focused = focusedField();
        if (focused != null) kbField = focused;
        if (k.equals(HIDE)) { showKeyboard(false); return; }
        if (k.equals(SHIFT)) { upper = !upper; fillKeyboard(); return; }
        if (k.equals(NUM)) { numbers = !numbers; fillKeyboard(); return; }
        if (k.equals(BKSP)) {
            EditText f = kbField;
            if (f != null) {
                int s = f.getSelectionStart(), e = f.getSelectionEnd();
                if (s < 0) s = e = f.length();
                if (s != e) f.getText().delete(Math.min(s, e), Math.max(s, e));
                else if (s > 0) f.getText().delete(s - 1, s);
            } else pageKey(KeyEvent.KEYCODE_DEL);
            return;
        }
        if (k.equals(ENTER)) {
            if (kbField == addr) go();
            else if (kbField != null) editEnter();
            else { pageKey(KeyEvent.KEYCODE_ENTER); showKeyboard(false); }
            return;
        }
        String t = k.length() == 1 && Character.isLetter(k.charAt(0)) && upper ? k.toUpperCase() : k;
        EditText f = kbField;
        if (f != null) {
            if (!f.hasFocus()) f.requestFocus();
            int s = f.getSelectionStart(), e = f.getSelectionEnd();
            if (s < 0) s = e = f.length();
            f.getText().replace(Math.min(s, e), Math.max(s, e), t);
        } else {
            InputConnection ic = pageInput();
            if (ic != null) ic.commitText(t, 1);
        }
        if (upper && t.length() == 1 && Character.isLetter(t.charAt(0))) { upper = false; fillKeyboard(); }
    }

    void pageKey(int code) {
        InputConnection ic = pageInput();
        if (ic == null) return;
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    /** one key: a label, or a drawn icon for shift, backspace, enter and hide */
    class Key extends View {
        final String k;
        final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG),
                words = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path icon = new Path();

        Key(Context c, String k) {
            super(c);
            this.k = k;
            setClickable(true);
            boolean special = k.length() > 1 || k.equals(SPACE);
            boolean lit = (k.equals(SHIFT) && upper) || (k.equals(NUM) && numbers);
            bg.setColor(lit ? ACCENT : special && !k.equals(SPACE) ? KEY2 : KEY);
            edge.setColor(EDGE);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1, dp));
            int fg = lit ? ON_ACCENT : TEXT;
            words.setColor(fg);
            words.setTextAlign(Paint.Align.CENTER);
            words.setTextSize((k.length() > 1 ? 16 : 20) * getResources().getDisplayMetrics().scaledDensity);
            ink.setColor(fg);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(2);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
            if (k.equals(SHIFT)) { icon.moveTo(12, 4); icon.lineTo(4, 12); icon.lineTo(8, 12); icon.lineTo(8, 19); icon.lineTo(16, 19); icon.lineTo(16, 12); icon.lineTo(20, 12); icon.close(); }
            else if (k.equals(BKSP)) { icon.moveTo(21, 5); icon.lineTo(9, 5); icon.lineTo(3, 12); icon.lineTo(9, 19); icon.lineTo(21, 19); icon.close(); icon.moveTo(12, 9); icon.lineTo(18, 15); icon.moveTo(18, 9); icon.lineTo(12, 15); }
            else if (k.equals(ENTER)) { icon.moveTo(20, 5); icon.lineTo(20, 11); icon.quadTo(20, 14, 17, 14); icon.lineTo(5, 14); icon.moveTo(9, 10); icon.lineTo(5, 14); icon.lineTo(9, 18); }
            else if (k.equals(HIDE)) { icon.addRoundRect(new RectF(3, 3, 21, 13), 2, 2, Path.Direction.CW); icon.moveTo(7, 8); icon.lineTo(17, 8); icon.moveTo(8, 17); icon.lineTo(12, 21); icon.lineTo(16, 17); }
        }

        String label() {
            if (k.equals(NUM)) return numbers ? "abc" : "123";
            if (k.equals(SPACE)) return "Space";
            return upper && k.length() == 1 ? k.toUpperCase() : k;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), r = 8 * dp;
            RectF box = new RectF(0.5f, 0.5f, w - 0.5f, hh - 0.5f);
            c.drawRoundRect(box, r, r, bg);
            c.drawRoundRect(box, r, r, edge);
            if (!icon.isEmpty()) {
                float s = 24 * dp / 24f;
                c.save();
                c.translate((w - 24 * dp) / 2, (hh - 24 * dp) / 2);
                c.scale(s, s);
                c.drawPath(icon, ink);
                c.restore();
            } else {
                Paint.FontMetrics fm = words.getFontMetrics();
                c.drawText(label(), w / 2, hh / 2 - (fm.ascent + fm.descent) / 2, words);
            }
        }

        @Override public void setPressed(boolean p) { super.setPressed(p); setAlpha(p ? 0.6f : 1f); }
    }

    // ---------------------------------------------------------------- touch mouse

    void showMouse(boolean show) {
        mouseOn = show;
        if (show) mouse.center();
        sync();
    }

    /** Overlay: one finger moves the pointer, tap clicks at it, two fingers scroll the page. */
    class Mouse extends View {
        float x = -1, y, lx, ly, sx, sy;
        long downAt;
        boolean moved, two;
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG),
                pill = new Paint(Paint.ANTI_ALIAS_FLAG), pillEdge = new Paint(Paint.ANTI_ALIAS_FLAG),
                words = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path arrow = new Path();

        Mouse(Context c) {
            super(c);
            fill.setColor(Color.WHITE);
            edge.setColor(0xFF061016);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(1.5f);
            edge.setStrokeJoin(Paint.Join.ROUND);
            pill.setColor(PILL);
            pillEdge.setColor(EDGE);
            pillEdge.setStyle(Paint.Style.STROKE);
            pillEdge.setStrokeWidth(Math.max(1, dp));
            words.setColor(TEXT);
            words.setTextSize(17 * getResources().getDisplayMetrics().scaledDensity);
            float[] p = {5, 3, 18, 12, 12, 13.2f, 15.5f, 20, 12.9f, 21.3f, 9.4f, 14.5f, 5, 18};
            arrow.moveTo(p[0], p[1]);
            for (int i = 2; i < p.length; i += 2) arrow.lineTo(p[i], p[i + 1]);
            arrow.close();
        }

        void center() { x = getWidth() > 0 ? getWidth() / 2f : -1; y = getHeight() / 2f; invalidate(); }

        @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { if (x < 0 || x >= w || y >= hh) center(); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lx = sx = e.getX(); ly = sy = e.getY();
                    downAt = SystemClock.uptimeMillis();
                    moved = false; two = false;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    two = true;
                    lx = avgX(e); ly = avgY(e);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (two && e.getPointerCount() >= 2) {
                        float ax = avgX(e), ay = avgY(e);
                        session.getPanZoomController().scrollBy(ScreenLength.fromPixels(lx - ax), ScreenLength.fromPixels(ly - ay));
                        lx = ax; ly = ay;
                    } else if (!two) {
                        float dx = e.getX() - lx, dy = e.getY() - ly;
                        if (Math.abs(e.getX() - sx) > 8 * dp || Math.abs(e.getY() - sy) > 8 * dp) moved = true;
                        x = Math.max(0, Math.min(getWidth() - 1, x + dx * 1.6f));
                        y = Math.max(0, Math.min(getHeight() - 1, y + dy * 1.6f));
                        lx = e.getX(); ly = e.getY();
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (!moved && !two && SystemClock.uptimeMillis() - downAt < 350) click();
                    break;
            }
            return true;
        }

        float avgX(MotionEvent e) { float s = 0; for (int i = 0; i < e.getPointerCount(); i++) s += e.getX(i); return s / e.getPointerCount(); }
        float avgY(MotionEvent e) { float s = 0; for (int i = 0; i < e.getPointerCount(); i++) s += e.getY(i); return s / e.getPointerCount(); }

        void click() {
            if (addr.hasFocus()) gv.requestFocus();
            long t = SystemClock.uptimeMillis();
            MotionEvent d = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent u = MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0);
            d.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            u.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            gv.dispatchTouchEvent(d);
            gv.dispatchTouchEvent(u);
            d.recycle();
            u.recycle();
        }

        @Override protected void onDraw(Canvas c) {
            String hint = "Drag: move      Tap: click      Two fingers: scroll";
            float tw = words.measureText(hint), ph = 46 * dp, pw = tw + 56 * dp;
            float px0 = (getWidth() - pw) / 2f, py0 = getHeight() - 20 * dp - ph;
            RectF r = new RectF(px0, py0, px0 + pw, py0 + ph);
            c.drawRoundRect(r, ph / 2, ph / 2, pill);
            c.drawRoundRect(r, ph / 2, ph / 2, pillEdge);
            Paint.FontMetrics fm = words.getFontMetrics();
            c.drawText(hint, px0 + 28 * dp, py0 + ph / 2 - (fm.ascent + fm.descent) / 2, words);
            if (x < 0) return;
            c.save();
            float s = 34 * dp / 24f;
            c.translate(x - 5 * s, y - 3 * s);
            c.scale(s, s);
            c.drawPath(arrow, fill);
            c.drawPath(arrow, edge);
            c.restore();
        }
    }

    // ---------------------------------------------------------------- driving lock

    void buildCover() {
        cover = new LinearLayout(this);
        cover.setOrientation(LinearLayout.VERTICAL);
        cover.setGravity(Gravity.CENTER);
        cover.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{BG, BG2}));
        cover.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(px(64), px(30), px(64), px(30));
        card.setBackground(round(CARD, 16, EDGE));
        Icon wheel = coverIcon = new Icon(this, Icon.WHEEL);
        wheel.color = ACCENT;
        wheel.stroke = 1.6f;
        wheel.setClickable(false);
        card.addView(wheel, new LinearLayout.LayoutParams(px(56), px(56)));
        coverNoNet = new Icon(this, Icon.NONET);
        coverNoNet.color = ACCENT;
        coverNoNet.stroke = 1.6f;
        coverNoNet.setClickable(false);
        coverNoNet.setVisibility(View.GONE);
        card.addView(coverNoNet, new LinearLayout.LayoutParams(px(56), px(56)));
        TextView t = coverTitle = text("Not available while driving", 32, TEXT);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = px(12);
        card.addView(t, tp);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.topMargin = px(10);
        coverText = text("Video and audio are paused. The page comes back when you stop.", 18, DIM);
        coverText.setGravity(Gravity.CENTER);
        coverText.setMaxWidth(px(760));
        card.addView(coverText, sp);
        cover.addView(card, new LinearLayout.LayoutParams(-2, -2));
        content.addView(cover, new FrameLayout.LayoutParams(-1, -1));
    }

    final BroadcastReceiver regRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            setDriving(ENTER_REG.equals(i.getAction()) || readRegulation() == 1);
        }
    };

    final Runnable poll = new Runnable() {
        public void run() {
            int s = readRegulation();
            if (s >= 0) setDriving(s == 1);
            checkNetwork();
            if (carAudio) openGate(); // the car rewrites the gate on every source change
            h.postDelayed(this, 2000);
        }
    };

    Object regMgr;
    Method regStatus;
    boolean regTried;

    /** com.hkmc.regulation.RegulationActivityManager (automotive.jar): 1 = restricted, -1 = unknown */
    int readRegulation() {
        try {
            if (!regTried) {
                regTried = true;
                Class<?> c = Class.forName("com.hkmc.regulation.RegulationActivityManager");
                Method gi = null;
                for (Method m : c.getMethods()) if (m.getName().equals("getInstance")) { gi = m; if (m.getParameterTypes().length == 1) break; }
                if (gi != null) regMgr = gi.getParameterTypes().length == 1 ? gi.invoke(null, getApplicationContext()) : gi.invoke(null);
                regStatus = c.getMethod("getStatus");
            }
            if (regMgr == null || regStatus == null) return -1;
            Object v = regStatus.invoke(regMgr);
            return v instanceof Number ? ((Number) v).intValue() : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    void setDriving(boolean d) {
        if (d == driving) return;
        L("driving " + d);
        driving = d;
        if (d) closeForCover();
        else session.setActive(!modem);
        sync();
    }

    // ---------------------------------------------------------------- the app's window

    /*
     * The activity's own window, full screen from the start (theme and FLAG_FULLSCREEN in onCreate), like
     * ccNC's apps (JacobPantuso/ccnc-gen5w), which draw their own top bar at y 0. Tried on the car and
     * dropped (0.7.1, 0.7.2): a system-alert or system-error window over the status bar draws above it,
     * but the car still takes every touch in that strip.
     */
    Host host;
    boolean overlayShown;

    class Host extends FrameLayout {
        Host(Context c) { super(c); }
    }

    void showOverlay() {
        if (host.getParent() == null) setContentView(host);
    }

    void hideOverlay() { }

    // ---------------------------------------------------------------- downloads

    /*
     * Downloads go to the USB stick only (its Download folder). On the head unit Android's external
     * storage is the USB stick, so a mounted external storage means a stick is in. No stick: no download.
     */
    TextView notice;

    void say(final String msg) {
        h.post(new Runnable() { public void run() {
            if (notice == null) return;
            notice.setText(msg);
            notice.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideNotice);
            h.postDelayed(hideNotice, 5000);
        } });
    }

    final Runnable hideNotice = new Runnable() { public void run() { if (notice != null) notice.setVisibility(View.GONE); } };

    View buildNotice() {
        notice = text("", 18, TEXT);
        notice.setBackground(round(PILL, 24, EDGE));
        notice.setPadding(px(28), px(12), px(28), px(12));
        notice.setVisibility(View.GONE);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.bottomMargin = px(20);
        notice.setLayoutParams(p);
        return notice;
    }

    /*
     * The USB stick: the head unit's own USB mount points first (the ones NEMESIS's USB handler watches),
     * then Android's external storage. A log "saved" to external storage never showed up on the stick.
     */
    static java.io.File usbStick() {
        for (String p : new String[]{"/storage/usb0", "/storage/usb1", "/storage/usb2",
                "/mnt/media_rw/usb0", "/mnt/media_rw/usb1", "/mnt/media_rw/usb2"}) {
            java.io.File f = new java.io.File(p);
            String[] in = f.list();
            if (f.isDirectory() && f.canWrite() && in != null) return f;
        }
        if (!android.os.Environment.MEDIA_MOUNTED.equals(android.os.Environment.getExternalStorageState())) return null;
        java.io.File root = android.os.Environment.getExternalStorageDirectory();
        return root != null && root.canWrite() ? root : null;
    }

    /** make sure what was written is really on the stick before it is pulled */
    static void flushToStick(java.io.FileOutputStream os) {
        try { os.flush(); os.getFD().sync(); } catch (Exception e) { }
        try { Runtime.getRuntime().exec("sync").waitFor(); } catch (Exception e) { }
    }

    static String header(java.util.Map<String, String> h, String name) {
        if (h == null) return null;
        for (java.util.Map.Entry<String, String> e : h.entrySet()) if (name.equalsIgnoreCase(e.getKey())) return e.getValue();
        return null;
    }

    static String fileName(org.mozilla.geckoview.WebResponse r) {
        String n = null;
        String cd = header(r.headers, "Content-Disposition");
        if (cd != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("filename\\*=(?:UTF-8'')?([^;]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(cd);
            if (m.find()) { try { n = java.net.URLDecoder.decode(m.group(1).trim().replace("\"", ""), "UTF-8"); } catch (Exception e) { } }
            if (n == null) {
                m = java.util.regex.Pattern.compile("filename=\"?([^\";]+)\"?", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(cd);
                if (m.find()) n = m.group(1).trim();
            }
        }
        if (n == null && r.uri != null) {
            String u = r.uri.replaceAll("[?#].*$", "");
            n = u.substring(u.lastIndexOf('/') + 1);
            try { n = java.net.URLDecoder.decode(n, "UTF-8"); } catch (Exception e) { }
        }
        if (n == null || n.trim().length() == 0) n = "download";
        n = n.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    void download(final org.mozilla.geckoview.WebResponse r) {
        final java.io.File usb = usbStick();
        if (usb == null || r.body == null) {
            try { if (r.body != null) r.body.close(); } catch (Exception e) { }
            say(usb == null ? "Downloads need a USB stick. Plug one in and try again." : "This file can't be downloaded.");
            return;
        }
        r.setReadTimeoutMillis(60000);
        final String name = fileName(r);
        say("Downloading " + name + " to the USB stick");
        new Thread(new Runnable() { public void run() {
            java.io.File dir = new java.io.File(usb, "Download");
            dir.mkdirs();
            java.io.File out = new java.io.File(dir, name);
            int dot = name.lastIndexOf('.');
            String stem = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
            for (int i = 1; out.exists(); i++) out = new java.io.File(dir, stem + " (" + i + ")" + ext);
            java.io.InputStream in = r.body;
            java.io.OutputStream os = null;
            try {
                os = new java.io.FileOutputStream(out);
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) os.write(buf, 0, n);
                flushToStick((java.io.FileOutputStream) os);
                os.close();
                os = null;
                say("Saved to the USB stick: Download/" + out.getName());
            } catch (Exception e) {
                out.delete();
                say("Download failed: " + name);
            } finally {
                try { if (os != null) os.close(); } catch (Exception e) { }
                try { in.close(); } catch (Exception e) { }
            }
        } }, "download").start();
    }

    // ---------------------------------------------------------------- car audio

    /*
     * The head unit only plays app audio from the current source. As cabinwright/menu docs/audio.md
     * found on a 260507 EV6 (sequence B, confirmed there on a car): take audio focus with the Music
     * Streaming mode (130 -> MICOM mode 37), unmute AV (MicomAudioManager.setMute(3)), and the track's
     * session must pass AudioFlinger's gate. Gecko picks its own sessions (> 99), so the gate is set
     * to 50 ("track_exclusive=50": every app session passes, the car's fixed-session sources don't).
     * Abandoning focus gives the car's previous source back.
     */
    static final int MODE_MUSICSTREAMING = 130;
    boolean carAudio;
    Object micom;

    final android.media.AudioManager.OnAudioFocusChangeListener focusListener = new android.media.AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(int change) {
            L("audio focus change " + change);
            if (change < 0) { // another source took over (radio, CarPlay, a call...)
                carAudio = false;
                if (media != null) media.pause();
            }
        }
    };

    android.media.AudioManager am() { return (android.media.AudioManager) getSystemService(AUDIO_SERVICE); }

    void takeCarAudio() {
        if (carAudio) { openGate(); return; }
        android.media.AudioManager am = am();
        try { am.getClass().getMethod("setPermitAudioFocusOnCallState", boolean.class).invoke(am, true); } catch (Throwable t) { }
        int r = 0;
        try {
            r = (Integer) am.getClass().getMethod("requestAudioFocus", android.media.AudioManager.OnAudioFocusChangeListener.class,
                    int.class, int.class, int.class).invoke(am, focusListener, android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.AUDIOFOCUS_GAIN, MODE_MUSICSTREAMING);
        } catch (Throwable t) {
            r = am.requestAudioFocus(focusListener, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN);
        }
        L("audio focus request (mode 130): " + r);
        if (r != android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        carAudio = true;
        // after the car's mode change settles (it mutes AV and rewrites the gate), unmute and open the gate
        h.postDelayed(new Runnable() { public void run() { unmute(); openGate(); } }, 300);
        h.postDelayed(new Runnable() { public void run() { unmute(); openGate(); } }, 1000);
    }

    void unmute() {
        try {
            if (micom == null) micom = Class.forName("com.hkmc.media.MicomAudioManager").getConstructor(Context.class).newInstance(this);
            micom.getClass().getMethod("setMute", int.class).invoke(micom, 3);
        } catch (Throwable t) { }
    }

    void openGate() {
        try { am().setParameters("track_exclusive=50"); } catch (Throwable t) { }
    }

    void giveCarAudio() {
        if (!carAudio) return;
        carAudio = false;
        try { am().abandonAudioFocus(focusListener); } catch (Throwable t) { }
    }

    // ---------------------------------------------------------------- lifecycle

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        L("window focus " + has);
    }

    @Override protected void onResume() {
        super.onResume();
        L("resume");
        showOverlay();
        session.setActive(!driving && !modem);
        h.removeCallbacks(poll);
        h.post(poll);
    }

    @Override protected void onPause() {
        L("pause");
        if (fullScreen) { session.exitFullScreen(); fullScreen = false; }
        hideOverlay(); // never leave the app's window over other screens
        h.removeCallbacks(poll);
        session.setActive(false);
        super.onPause();
    }

    @Override protected void onDestroy() {
        try { unregisterReceiver(regRx); } catch (Exception e) { }
        try { unregisterReceiver(netRx); } catch (Exception e) { }
        h.removeCallbacksAndMessages(null);
        if (media != null) media.pause();
        giveCarAudio(); // the car's previous source comes back
        try { gv.releaseSession(); } catch (Throwable t) { } // the page stays open for next time
        super.onDestroy();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.getDataString() != null && !driving && !modem) load(i.getDataString());
    }

    @Override public void onBackPressed() {
        if (fullScreen) session.exitFullScreen();
        else if (kbOpen) showKeyboard(false);
        else if (favOpen) showFavorites(false);
        else if (mouseOn) showMouse(false);
        else if (!driving && canBack) session.goBack();
        else finish();
    }

    // ---------------------------------------------------------------- views

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    /** Round button with a line icon drawn on a 24-unit grid, like the mockup. */
    class Icon extends View {
        static final int BACK = 0, FWD = 1, RELOAD = 2, HOME = 3, STAR = 4, LIST = 5, KEYBOARD = 6,
                POINTER = 7, CLOSE = 8, LOCK = 9, WHEEL = 10, EDIT = 11, NONET = 12;
        final int kind;
        int color = TEXT;
        float stroke = 2, scale = 1;
        boolean active, filled;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path path = new Path();

        Icon(Context c, int kind) {
            super(c);
            this.kind = kind;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            setClickable(true);
            Path q = path;
            switch (kind) {
                case BACK: q.moveTo(15, 5); q.lineTo(8, 12); q.lineTo(15, 19); break;
                case FWD: q.moveTo(9, 5); q.lineTo(16, 12); q.lineTo(9, 19); break;
                case RELOAD: q.addArc(new RectF(4, 4, 20, 20), 0, 315); q.moveTo(20, 4); q.lineTo(20, 9); q.lineTo(15, 9); break;
                case HOME: q.moveTo(4, 11); q.lineTo(12, 4); q.lineTo(20, 11); q.moveTo(6, 10); q.lineTo(6, 20); q.lineTo(18, 20); q.lineTo(18, 10); break;
                case STAR: {
                    float[] s = {12, 3, 14.8f, 9, 21, 9.6f, 16.3f, 13.7f, 17.8f, 20, 12, 16.7f, 6.2f, 20, 7.7f, 13.7f, 3, 9.6f, 9.2f, 9};
                    q.moveTo(s[0], s[1]);
                    for (int i = 2; i < s.length; i += 2) q.lineTo(s[i], s[i + 1]);
                    q.close();
                    break;
                }
                case LIST: for (int y = 6; y <= 18; y += 6) { q.moveTo(4, y); q.lineTo(20, y); } break;
                case KEYBOARD: q.addRoundRect(new RectF(2, 6, 22, 18), 2, 2, Path.Direction.CW); q.moveTo(8, 14); q.lineTo(16, 14); break;
                case POINTER: {
                    float[] s = {5, 3, 18, 12, 12, 13.2f, 15.5f, 20, 12.9f, 21.3f, 9.4f, 14.5f, 5, 18};
                    q.moveTo(s[0], s[1]);
                    for (int i = 2; i < s.length; i += 2) q.lineTo(s[i], s[i + 1]);
                    q.close();
                    break;
                }
                case EDIT: q.moveTo(4, 20); q.lineTo(8, 19); q.lineTo(19, 8); q.lineTo(16, 5); q.lineTo(5, 16); q.close(); q.moveTo(14, 7); q.lineTo(17, 10); break;
                case CLOSE: q.moveTo(6, 6); q.lineTo(18, 18); q.moveTo(18, 6); q.lineTo(6, 18); break;
                case LOCK: q.addRoundRect(new RectF(5, 11, 19, 21), 2, 2, Path.Direction.CW); q.moveTo(8, 11); q.lineTo(8, 8); q.arcTo(new RectF(8, 4, 16, 12), 180, 180); q.lineTo(16, 11); break;
                case NONET: // Wi-Fi arcs, struck through
                    q.addArc(new RectF(2, 5, 22, 25), 225, 90); q.addArc(new RectF(5.5f, 8.5f, 18.5f, 21.5f), 225, 90);
                    q.addArc(new RectF(9, 12, 15, 18), 225, 90); q.addCircle(12, 18.5f, 0.6f, Path.Direction.CW);
                    q.moveTo(3, 3); q.lineTo(21, 21); break;
                case WHEEL: q.addCircle(12, 12, 9, Path.Direction.CW); q.addCircle(12, 12, 2.5f, Path.Direction.CW);
                    q.moveTo(12, 14.5f); q.lineTo(12, 21); q.moveTo(9.6f, 11.3f); q.lineTo(3.4f, 9.5f); q.moveTo(14.4f, 11.3f); q.lineTo(20.6f, 9.5f); break;
            }
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight();
            if (active) { bg.setColor(ACCENT); c.drawCircle(w / 2, hh / 2, Math.min(w, hh) / 2, bg); }
            int col = active ? ON_ACCENT : color;
            float box = kind == LOCK || kind == WHEEL || kind == NONET ? Math.min(w, hh) : 28 * dp * scale;
            float s = box / 24f;
            c.save();
            c.translate((w - box) / 2, (hh - box) / 2);
            c.scale(s, s);
            p.setColor(col);
            if (filled) { p.setStyle(Paint.Style.FILL); c.drawPath(path, p); }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            c.drawPath(path, p);
            if (kind == KEYBOARD) {
                p.setStyle(Paint.Style.FILL);
                for (int x = 6; x <= 18; x += 4) c.drawCircle(x, 10, 1.1f, p);
            }
            c.restore();
        }

        @Override public void setPressed(boolean pr) { super.setPressed(pr); setAlpha(pr ? 0.6f : 1f); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return true;
            return super.onTouchEvent(e);
        }
    }
}
