package com.timeflow.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.media.ExifInterface;
import android.media.FaceDetector;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 올해 흐름 위젯의 사진 저장·분석.
 * 고른 사진을 앱 내부 저장소에 작게(최대 480px) 복사해 두므로 원본을 지워도 위젯은 유지됩니다.
 */
final class PhotoStore {
    private PhotoStore() {}

    private static final int STORE_MAX = 480;   // 저장 해상도
    private static final int ANALYZE_MAX = 96;  // 주요 영역 분석 해상도

    static File file(Context c) { return new File(c.getFilesDir(), "year_photo.png"); }

    static boolean has(Context c) { return Prefs.photoStamp(c) != 0 && file(c).exists(); }

    /** 사진을 가져와 저장하고 주된 영역을 분석합니다. (UI 스레드 밖에서 호출) */
    static void importPhoto(Context c, Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0) throw new IOException("이미지를 읽을 수 없어요");
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= STORE_MAX * 2) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new IOException("이미지를 읽을 수 없어요");

        // 사진 회전 정보(EXIF) 반영
        int deg = 0;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL);
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) deg = 90;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) deg = 180;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) deg = 270;
            }
        } catch (Exception ignored) { }
        if (deg != 0) {
            Matrix m = new Matrix();
            m.postRotate(deg);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }

        Bitmap store = scaleMax(b, STORE_MAX);
        try (FileOutputStream out = new FileOutputStream(file(c))) {
            store.compress(Bitmap.CompressFormat.PNG, 100, out);
        }

        // 주된 영역 분석
        Bitmap small = scaleMax(store, ANALYZE_MAX);
        int w = small.getWidth(), h = small.getHeight();
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        float[] box = PhotoMath.salientBox(px, w, h, findFaces(store));

        Prefs.setPhoto(c, box, System.currentTimeMillis());
        synchronized (PhotoStore.class) { srcStamp = -1; cache = null; }
    }

    static void clear(Context c) {
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
        Prefs.setPhoto(c, new float[]{0.1f, 0.1f, 0.9f, 0.9f}, 0L);
        synchronized (PhotoStore.class) { srcStamp = -1; cache = null; srcPx = null; }
    }

    /** 안드로이드 기본 얼굴 인식기로 얼굴 위치 찾기 (정규화 l,t,r,b) */
    private static float[][] findFaces(Bitmap src) {
        try {
            int w = Math.min(320, src.getWidth());
            int h = Math.round(src.getHeight() * (w / (float) src.getWidth()));
            if (w % 2 == 1) w--; // FaceDetector는 짝수 너비 필요
            if (w < 2 || h < 2) return null;
            Bitmap fb = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.RGB_565, false);
            FaceDetector fd = new FaceDetector(w, h, 4);
            FaceDetector.Face[] faces = new FaceDetector.Face[4];
            int n = fd.findFaces(fb, faces);
            List<float[]> out = new ArrayList<>();
            PointF mid = new PointF();
            for (int i = 0; i < n; i++) {
                if (faces[i] == null || faces[i].confidence() < 0.3f) continue;
                faces[i].getMidPoint(mid);
                float e = faces[i].eyesDistance();
                out.add(new float[]{(mid.x - e * 1.2f) / w, (mid.y - e * 1.3f) / h,
                        (mid.x + e * 1.2f) / w, (mid.y + e * 1.7f) / h});
            }
            return out.isEmpty() ? null : out.toArray(new float[0][]);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap scaleMax(Bitmap b, int max) {
        float k = Math.min(1f, max / (float) Math.max(b.getWidth(), b.getHeight()));
        if (k >= 1f) return b;
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)),
                Math.max(1, Math.round(b.getHeight() * k)), true);
    }

    // ---------------------------------------------------------------- 칸 색 캐시
    private static int[] srcPx;
    private static int srcW, srcH;
    private static long srcStamp = -1;
    private static int[] cache;
    private static int cacheC, cacheR;

    /** 위젯 크기에 맞는 cols×rows 칸의 사진 색 (매 분 다시 계산하지 않도록 캐시) */
    static synchronized int[] cells(Context c, int cols, int rows) {
        long stamp = Prefs.photoStamp(c);
        if (stamp == 0) return null;
        if (srcStamp != stamp || srcPx == null) {
            Bitmap b = BitmapFactory.decodeFile(file(c).getAbsolutePath());
            if (b == null) return null;
            srcW = b.getWidth();
            srcH = b.getHeight();
            srcPx = new int[srcW * srcH];
            b.getPixels(srcPx, 0, srcW, 0, 0, srcW, srcH);
            b.recycle();
            srcStamp = stamp;
            cache = null;
        }
        if (cache != null && cacheC == cols && cacheR == rows) return cache;
        float[] crop = PhotoMath.cropRect(Prefs.photoBox(c), srcW, srcH, cols / (float) rows);
        int[] cells = PhotoMath.cellColors(srcPx, srcW, srcH, crop, cols, rows);
        PhotoMath.enhance(cells, cells.length);
        cache = cells;
        cacheC = cols;
        cacheR = rows;
        return cells;
    }
}
