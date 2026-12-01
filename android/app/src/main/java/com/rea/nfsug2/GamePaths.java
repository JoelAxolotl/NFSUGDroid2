package com.rea.nfsug2;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Owns the on-device layout of game and user data.
 *
 * <pre>
 *   /sdcard/Android/data/com.rea.nfsug2/files/game/   the user's NFSU2 install (SPEED2.EXE, GLOBAL, TRACKS, ...)
 *   /sdcard/Android/data/com.rea.nfsug2/files/user/   settings registry, logs
 *   /sdcard/Games/NFS Underground 2/                  save profiles, laid out like the PC's
 *                                                     %LOCALAPPDATA%\NFS Underground 2
 * </pre>
 *
 * The game folder is app-specific external storage, so it needs no storage
 * permission and can be filled with {@code adb push}. The save folder is shared
 * storage, so saves can be copied to and from the PC with any file manager; it
 * needs "All files access" (Android 11+) or the storage permission (Android 10).
 * Without it, saves stay in the user folder.
 */
public final class GamePaths {
    private static final String TAG = "nfsug2";
    private static final String PREF_SAVES_MIGRATED = "saves_migrated";

    public final File root;
    public final File game;
    public final File user;
    /** Shared save folder: Internal storage/Games/NFS Underground 2. */
    public final File saves;
    /** Where saves lived before the shared folder (and still do without storage access). */
    public final File legacySaves;

    public GamePaths(Context ctx) {
        File ext = ctx.getExternalFilesDir(null);
        root = ext != null ? ext : ctx.getFilesDir();
        game = new File(root, "game");
        user = new File(root, "user");
        saves = new File(new File(Environment.getExternalStorageDirectory(), "Games"), "NFS Underground 2");
        legacySaves = new File(user, "profile/AppData/Local/NFS Underground 2");
    }

    public void ensureDirs() {
        //noinspection ResultOfMethodCallIgnored
        game.mkdirs();
        //noinspection ResultOfMethodCallIgnored
        user.mkdirs();
    }

    /** True if the app may use the shared save folder. */
    public static boolean hasStorageAccess(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return Environment.isExternalStorageManager();
        return ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Creates Games/NFS Underground 2 if needed and, the first time, copies the
     * profiles from the old app-private location (never overwriting a profile that
     * already exists there). Returns the folder, or null if it cannot be used.
     */
    public File prepareSaves(Context ctx) {
        if (!hasStorageAccess(ctx)) return null;
        if (!saves.isDirectory() && !saves.mkdirs()) {
            Log.w(TAG, "cannot create " + saves);
            return null;
        }
        SharedPreferences prefs = ctx.getSharedPreferences(LauncherActivity.PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(PREF_SAVES_MIGRATED, false)) {
            File[] old = legacySaves.listFiles();
            boolean ok = true;
            if (old != null) {
                for (File f : old) {
                    if (existsIgnoreCase(saves, f.getName())) continue;
                    try {
                        copy(f, new File(saves, f.getName()));
                        Log.i(TAG, "moved save " + f.getName() + " to " + saves);
                    } catch (IOException e) {
                        Log.w(TAG, "copying save " + f + " failed", e);
                        ok = false;
                    }
                }
            }
            if (ok) prefs.edit().putBoolean(PREF_SAVES_MIGRATED, true).apply();
        }
        return saves;
    }

    private static boolean existsIgnoreCase(File dir, String name) {
        String[] names = dir.list();
        if (names == null) return false;
        for (String n : names) if (n.equalsIgnoreCase(name)) return true;
        return false;
    }

    private static void copy(File src, File dst) throws IOException {
        if (src.isDirectory()) {
            if (!dst.isDirectory() && !dst.mkdirs()) throw new IOException("mkdir " + dst);
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) copy(k, new File(dst, k.getName()));
            return;
        }
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }

    /** Finds SPEED2.EXE regardless of the case the files were copied with. */
    public File findExecutable() {
        File[] files = game.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().equalsIgnoreCase("SPEED2.EXE")) return f;
        }
        return null;
    }
}
