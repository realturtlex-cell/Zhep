package com.poulx.tools;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

/**
 * Membaca keyboard & mouse FISIK langsung dari kernel Android (lewat "getevent"),
 * memakai izin shell (ADB) yang diberikan Shizuku. Ini hanya MEMBACA/mengintip,
 * bukan mencegat: event aslinya tetap diteruskan utuh ke game, sehingga mouse dan
 * keyboard tetap berfungsi normal untuk bermain, overlay hanya ikut menyala.
 *
 * Catatan: tanpa Shizuku, fitur ini tidak aktif (overlay tetap bisa dipakai lewat
 * sentuhan layar, dan keyboard fisik tetap menyala lewat Aksesibilitas seperti biasa).
 */
public class ShizukuInput {
    private static final int REQ_CODE = 7310;
    private static volatile boolean running = false;
    private static Process proc;
    private static Thread thread;

    private static final Pattern LINE = Pattern.compile("(KEY_[A-Z0-9]+|BTN_[A-Z]+)\\s+(DOWN|UP|REPEAT)\\s*$");
    private static final Map<String, String> KEY_MAP = new HashMap<>();
    static {
        for (char c = 'A'; c <= 'Z'; c++) KEY_MAP.put("KEY_" + c, String.valueOf(c));
        for (int n = 1; n <= 5; n++) KEY_MAP.put("KEY_" + n, String.valueOf(n));
        KEY_MAP.put("KEY_ESC", "ESC"); KEY_MAP.put("KEY_TAB", "TAB"); KEY_MAP.put("KEY_CAPSLOCK", "CAPS");
        KEY_MAP.put("KEY_LEFTSHIFT", "SHIFT"); KEY_MAP.put("KEY_RIGHTSHIFT", "SHIFT");
        KEY_MAP.put("KEY_LEFTCTRL", "CTRL"); KEY_MAP.put("KEY_RIGHTCTRL", "CTRL");
        KEY_MAP.put("KEY_LEFTALT", "ALT"); KEY_MAP.put("KEY_RIGHTALT", "ALT");
        KEY_MAP.put("KEY_SPACE", "SPACE");
    }

    public static boolean isInstalled() { return Shizuku.pingBinder(); }

    public static boolean hasPermission() {
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED; }
        catch (Throwable t) { return false; }
    }

    /** Dipanggil sekali saat MainActivity dibuat, supaya tahu hasil izin saat pengguna menekan "Izinkan". */
    public static void listen(Shizuku.OnRequestPermissionResultListener onResult) {
        try { Shizuku.addRequestPermissionResultListener(onResult); } catch (Throwable ignored) { }
    }

    public static void unlisten(Shizuku.OnRequestPermissionResultListener onResult) {
        try { Shizuku.removeRequestPermissionResultListener(onResult); } catch (Throwable ignored) { }
    }

    public static void requestPermission() {
        try { if (Shizuku.pingBinder() && !Shizuku.isPreV11()) Shizuku.requestPermission(REQ_CODE); }
        catch (Throwable ignored) { }
    }

    /** Mulai membaca keyboard & mouse fisik (idempotent: aman dipanggil berkali-kali). */
    public static synchronized void start() {
        if (running || !hasPermission()) return;
        running = true;
        thread = new Thread(ShizukuInput::loop, "poulx-input-reader");
        thread.setDaemon(true);
        thread.start();
    }

    public static synchronized void stop() {
        running = false;
        try { if (proc != null) proc.destroy(); } catch (Throwable ignored) { }
        proc = null;
    }

    private static void loop() {
        try {
            // "-l" membuat getevent menulis nama tombol dalam teks (KEY_W, BTN_LEFT, dst), bukan kode angka mentah.
            proc = Shizuku.newProcess(new String[]{"sh", "-c", "getevent -l"}, null, null);
            BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()));
            String line;
            while (running && (line = r.readLine()) != null) {
                Matcher m = LINE.matcher(line.trim());
                if (!m.find()) continue;
                String code = m.group(1), state = m.group(2);
                if (state.equals("REPEAT")) continue;
                boolean down = state.equals("DOWN");
                if (code.startsWith("BTN_")) {
                    int idx = code.equals("BTN_RIGHT") ? 1 : code.equals("BTN_MIDDLE") ? 2 : 0;
                    OverlayService.mouse(idx, down);
                } else {
                    String k = KEY_MAP.get(code);
                    if (k != null) OverlayService.press(k, down);
                }
            }
        } catch (Throwable ignored) {
            // Shizuku berhenti, HP tidak mengizinkan membaca /dev/input, atau proses dimatikan sistem.
        } finally {
            running = false;
        }
    }
}
