package com.deflight.browser;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/**
 * The Browser's own data (favorites, home page) in /data/nemesis/webbrowser/browser.properties, outside the
 * app's Android data, so it stays when NEMESIS updates the app (an update uninstalls the old version
 * first, which deletes the app's Android data). The package's postinstall script makes the folder and
 * gives it to the app. If the folder isn't there or can't be written, the app's own settings are used.
 */
final class Store {
    static final File DIR = new File("/data/nemesis/webbrowser");
    static final File FILE = new File(DIR, "browser.properties");

    final SharedPreferences prefs;
    final Properties props = new Properties();
    final boolean onDisk;

    Store(Context c) {
        prefs = c.getSharedPreferences("browser", Context.MODE_PRIVATE);
        boolean ok = DIR.isDirectory() && DIR.canWrite();
        if (ok && FILE.isFile()) {
            try { FileInputStream in = new FileInputStream(FILE); props.load(in); in.close(); } catch (Exception e) { }
        }
        onDisk = ok;
        // first run with the folder: bring over what the app's own settings had
        if (ok) for (String k : new String[]{"favorites", "home"}) {
            String v = prefs.getString(k, null);
            if (v != null && props.getProperty(k) == null) props.setProperty(k, v);
        }
        if (ok) save();
    }

    String get(String key, String def) {
        if (onDisk) return props.getProperty(key, def);
        return prefs.getString(key, def);
    }

    void put(String key, String value) {
        if (onDisk) { props.setProperty(key, value); save(); }
        else prefs.edit().putString(key, value).apply();
    }

    synchronized void save() {
        File tmp = new File(DIR, "browser.properties.tmp");
        try {
            FileOutputStream out = new FileOutputStream(tmp);
            props.store(out, "Gen5W Web Browser");
            out.getFD().sync();
            out.close();
            if (!tmp.renameTo(FILE)) { FILE.delete(); tmp.renameTo(FILE); }
        } catch (Exception e) { }
    }
}
