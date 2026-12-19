package com.poulx.tools;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.os.IBinder;
import android.view.*;
import java.util.HashSet;

public class OverlayService extends Service {
    static OverlayService instance;
    static final HashSet<String> DOWN = new HashSet<>();
    static final boolean[] MOUSE = new boolean[3]; // 0=kiri,1=kanan,2=tengah — diisi sentuhan layar ATAU Shizuku
    private static final String[][] ROWS = {{"ESC","1","2","3","4","5"},{"TAB","Q","W","E","R","T"},
            {"CAPS","A","S","D","F","G"},{"SHIFT","Z","X","C","V","B"},{"CTRL","ALT","SPACE"}};
    private WindowManager wm;
    private Board board;
    private WindowManager.LayoutParams lp;
    private int lastSize = 34, lastX = 2, lastY = 94, lastOp = 90;
    private boolean lastLock = false;

    static void press(String key, boolean down) {
        if (down) DOWN.add(key); else DOWN.remove(key);
        if (instance != null && instance.board != null) instance.board.invalidate();
    }

    static void mouse(int idx, boolean down) {
        if (idx < 0 || idx >= MOUSE.length) return;
        MOUSE[idx] = down;
        if (instance != null && instance.board != null) instance.board.invalidate();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("ov", "Overlay", NotificationManager.IMPORTANCE_LOW));
        startForeground(1, new Notification.Builder(this, "ov")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("PoulXTools overlay aktif").build());
    }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        if (in == null) { stopSelf(); return START_NOT_STICKY; }
        lastSize = in.getIntExtra("size", 34); lastX = in.getIntExtra("x", 2); lastY = in.getIntExtra("y", 94);
        lastOp = in.getIntExtra("op", 90); lastLock = in.getBooleanExtra("lock", false);
        int size = lastSize, x = lastX, y = lastY, op = lastOp;
        boolean lock = lastLock;
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        int w = Math.round(611 * size / 100f * m.density), h = w * 294 / 611;
        // Saat HP masih tegak, anggap layar game landscape
        int sw = Math.max(m.widthPixels, m.heightPixels), sh = Math.min(m.widthPixels, m.heightPixels);
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        if (lock) f |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        lp = new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, f, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = (sw - w) * x / 100;
        lp.y = (sh - h) * y / 100;
        // Android 12+: overlay tembus sentuh harus maksimal 80% agar game tetap menerima sentuhan
        lp.alpha = Math.min(op / 100f, lock ? 0.8f : 1f);
        if (board != null) wm.removeView(board);
        board = new Board();
        wm.addView(board, lp);
        return START_NOT_STICKY;
    }

    /** Resolusi atau orientasi HP berubah: susun ulang ukuran & posisi overlay mengikuti layar yang baru. */
    @Override public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        if (board == null) return;
        board.postDelayed(this::relayout, 150); // tunggu sebentar sampai layar baru stabil
    }

    private void relayout() {
        if (board == null || wm == null) return;
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(m);
        int w = Math.round(611 * lastSize / 100f * m.density), h = w * 294 / 611;
        int sw = Math.max(m.widthPixels, m.heightPixels), sh = Math.min(m.widthPixels, m.heightPixels);
        lp.width = w; lp.height = h;
        lp.x = (sw - w) * lastX / 100;
        lp.y = (sh - h) * lastY / 100;
        try { wm.updateViewLayout(board, lp); } catch (Exception e) { }
    }

    @Override public void onDestroy() {
        if (board != null) wm.removeView(board);
        board = null;
        instance = null;
        super.onDestroy();
    }

    class Board extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final java.util.List<float[]> keyBoxes = new java.util.ArrayList<>(); // x,y,w,h per tombol (koordinat 611x294)
        private final java.util.List<String> keyNames = new java.util.ArrayList<>();
        private String touchedKey;
        private int touchedSide = -1; // 0=kiri,1=kanan sisi mouse yang sedang disentuh, -1 = tidak ada
        Board() {
            super(OverlayService.this);
            setOnTouchListener(this::onTap);
        }

        /** Sentuhan di tombol/mouse: menyalakan hijau. Sentuhan di area kosong: menggeser overlay (saat tidak dikunci). */
        private float[] dragFrom;
        private boolean onTap(View v, MotionEvent e) {
            final float kx = 611f / getWidth(), ky = 294f / getHeight();
            final float lx = e.getX() * kx, ly = e.getY() * ky; // ke koordinat logis 611x294
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    String hit = hitKey(lx, ly);
                    if (hit != null) { touchedKey = hit; press(hit, true); return true; }
                    if (lx >= 463 && lx <= 591 && ly >= 37 && ly <= 257) {
                        touchedSide = lx < 527 ? 0 : 1;
                        mouse(touchedSide, true);
                        return true;
                    }
                    if (!lastLock) dragFrom = new float[]{e.getRawX(), e.getRawY(), lp.x, lp.y};
                    return true;
                }
                case MotionEvent.ACTION_MOVE:
                    if (dragFrom != null) {
                        lp.x = (int) (dragFrom[2] + (e.getRawX() - dragFrom[0]));
                        lp.y = (int) (dragFrom[3] + (e.getRawY() - dragFrom[1]));
                        try { wm.updateViewLayout(this, lp); } catch (Exception ex) { }
                    }
                    return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if (touchedKey != null) { press(touchedKey, false); touchedKey = null; }
                    if (touchedSide != -1) { mouse(touchedSide, false); touchedSide = -1; }
                    dragFrom = null; invalidate();
                    return true;
            }
            return false;
        }

        private String hitKey(float x, float y) {
            for (int i = 0; i < keyBoxes.size(); i++) {
                float[] b = keyBoxes.get(i);
                if (x >= b[0] && x <= b[0] + b[2] && y >= b[1] && y <= b[1] + b[3]) return keyNames.get(i);
            }
            return null;
        }

        private void box(Canvas c, float x, float y, float w, float h, float r, boolean on) {
            RectF b = new RectF(x, y, x + w, y + h);
            p.setStyle(Paint.Style.FILL); p.setColor(on ? 0xFF22C55E : 0xE6151A1B); c.drawRoundRect(b, r, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f); p.setColor(on ? 0xFF86EFAC : 0xFFD5DBDD); c.drawRoundRect(b, r, r, p);
        }

        @Override protected void onDraw(Canvas c) {
            c.scale(getWidth() / 611f, getHeight() / 294f);
            keyBoxes.clear(); keyNames.clear();
            float y = 10;
            for (String[] row : ROWS) {
                float x = 10;
                for (String k : row) {
                    float w = k.equals("TAB") ? 76 : k.equals("CAPS") ? 90 : k.equals("SHIFT") ? 118
                            : k.equals("CTRL") ? 62 : k.equals("ALT") ? 68 : k.equals("SPACE") ? 262 : 50;
                    keyBoxes.add(new float[]{x, y, w, 50}); keyNames.add(k); // disentuh atau keyboard fisik, dua-duanya menyalakan tombol ini
                    box(c, x, y, w, 50, 10, DOWN.contains(k));
                    p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE); p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(15); p.setFakeBoldText(true);
                    c.drawText(k, x + w / 2, y + 31, p);
                    x += w + 6;
                }
                y += 56;
            }
            box(c, 463, 37, 128, 220, 62, false);
            if (MOUSE[0]) halfGlow(c, 463, 37, 64, 220, true);
            if (MOUSE[1]) halfGlow(c, 527, 37, 64, 220, false);
            p.setStyle(Paint.Style.STROKE); p.setColor(0xFFD5DBDD);
            c.drawLine(463, 110, 591, 110, p); c.drawLine(527, 37, 527, 110, p);
            c.drawRoundRect(new RectF(520, 56, 534, 88), 7, 7, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFB9C0C2); c.drawCircle(527, 185, 11, p);
            if (MOUSE[2]) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0xFF22C55E); c.drawCircle(527, 185, 16, p); }

        }

        /** Separuh atas mouse (kiri/kanan) menyala hijau saat disentuh, meniru gambar mouse di dalam aplikasi. */
        private void halfGlow(Canvas c, float x, float y, float w, float h, boolean left) {
            RectF b = new RectF(x, y, x + w, y + h);
            Path clip = new Path(); clip.addRoundRect(new RectF(463, 37, 591, 257), 62, 62, Path.Direction.CW);
            c.save(); c.clipPath(clip);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF22C55E);
            c.drawRect(b, p);
            c.restore();
        }
    }
}
