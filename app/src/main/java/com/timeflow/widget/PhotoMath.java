package com.timeflow.widget;

/**
 * 사진 → 365픽셀 모자이크 계산. 안드로이드 API를 쓰지 않는 순수 자바라 PC에서도 테스트할 수 있습니다.
 * 픽셀은 모두 0xAARRGGBB int 배열입니다.
 */
final class PhotoMath {
    private PhotoMath() {}

    /**
     * 사진에서 "주된 곳"의 영역을 찾습니다. (정규화 좌표 l,t,r,b 0..1)
     * 점수 = 평균색과의 차이(눈에 띄는 색) + 윤곽선 세기(디테일) + 채도, 여기에 가운데 가중치.
     * faces(정규화 l,t,r,b 배열)가 있으면 얼굴 주변 점수를 크게 올립니다.
     */
    static float[] salientBox(int[] px, int w, int h, float[][] faces) {
        int n = w * h;
        float[] r = new float[n], g = new float[n], b = new float[n], lum = new float[n];
        double mr = 0, mg = 0, mb = 0;
        for (int i = 0; i < n; i++) {
            int c = px[i];
            r[i] = (c >> 16) & 0xFF;
            g[i] = (c >> 8) & 0xFF;
            b[i] = c & 0xFF;
            lum[i] = 0.299f * r[i] + 0.587f * g[i] + 0.114f * b[i];
            mr += r[i]; mg += g[i]; mb += b[i];
        }
        mr /= n; mg /= n; mb /= n;

        float[] contrast = new float[n], edge = new float[n], sat = new float[n];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                double dr = r[i] - mr, dg = g[i] - mg, db = b[i] - mb;
                contrast[i] = (float) Math.sqrt(dr * dr + dg * dg + db * db);
                float mx = Math.max(r[i], Math.max(g[i], b[i]));
                float mn = Math.min(r[i], Math.min(g[i], b[i]));
                sat[i] = mx <= 0 ? 0 : (mx - mn) / mx;
                if (x > 0 && y > 0 && x < w - 1 && y < h - 1) {
                    float gx = -lum[i - w - 1] - 2 * lum[i - 1] - lum[i + w - 1]
                            + lum[i - w + 1] + 2 * lum[i + 1] + lum[i + w + 1];
                    float gy = -lum[i - w - 1] - 2 * lum[i - w] - lum[i - w + 1]
                            + lum[i + w - 1] + 2 * lum[i + w] + lum[i + w + 1];
                    edge[i] = (float) Math.sqrt(gx * gx + gy * gy);
                }
            }
        }
        // 윤곽선은 점 단위라 주변으로 퍼뜨려서 "영역" 점수로 만듦
        edge = blur(edge, w, h, Math.max(1, Math.min(w, h) / 24));
        normalize(contrast);
        normalize(edge);
        normalize(sat);

        float[] s = new float[n];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                float dx = (x + 0.5f) / w - 0.5f, dy = (y + 0.5f) / h - 0.5f;
                float center = 0.35f + 0.65f * (float) Math.exp(-(dx * dx + dy * dy) / (2 * 0.3f * 0.3f));
                s[i] = (0.45f * contrast[i] + 0.35f * edge[i] + 0.20f * sat[i]) * center;
            }
        }
        if (faces != null) {
            for (float[] f : faces) {
                // 얼굴 박스를 머리·어깨까지 넓혀서 가산
                float fw = f[2] - f[0], fh = f[3] - f[1];
                int x0 = clampI((int) ((f[0] - fw * 0.4f) * w), 0, w - 1);
                int x1 = clampI((int) ((f[2] + fw * 0.4f) * w), 0, w - 1);
                int y0 = clampI((int) ((f[1] - fh * 0.4f) * h), 0, h - 1);
                int y1 = clampI((int) ((f[3] + fh * 0.8f) * h), 0, h - 1);
                for (int y = y0; y <= y1; y++)
                    for (int x = x0; x <= x1; x++) s[y * w + x] += 1.5f;
            }
        }
        // 점수 상위 25%만 남겨 배경 잡음 제거
        float thr = percentile(s, 0.75f);
        for (int i = 0; i < n; i++) s[i] = Math.max(0, s[i] - thr);

        // 점수 질량의 8%~92% 구간 = 주된 영역
        float[] colSum = new float[w], rowSum = new float[h];
        float total = 0;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float v = s[y * w + x];
                colSum[x] += v; rowSum[y] += v; total += v;
            }
        if (total <= 0) return new float[]{0.15f, 0.15f, 0.85f, 0.85f};
        float l = massAt(colSum, total, 0.08f) / (float) w;
        float rr = (massAt(colSum, total, 0.92f) + 1) / (float) w;
        float t = massAt(rowSum, total, 0.08f) / (float) h;
        float bb = (massAt(rowSum, total, 0.92f) + 1) / (float) h;
        // 살짝 여유를 줌
        float padX = (rr - l) * 0.12f + 0.03f, padY = (bb - t) * 0.12f + 0.03f;
        return new float[]{clampF(l - padX), clampF(t - padY), clampF(rr + padX), clampF(bb + padY)};
    }

    /**
     * 영역(box, 정규화)을 감싸면서 가로:세로 = aspect 인 자르기 사각형 (원본 픽셀 좌표 l,t,r,b).
     */
    static float[] cropRect(float[] box, int imgW, int imgH, float aspect) {
        float bl = box[0] * imgW, bt = box[1] * imgH, br = box[2] * imgW, bb = box[3] * imgH;
        float cx = (bl + br) / 2f, cy = (bt + bb) / 2f;
        float w = br - bl, h = bb - bt;
        // 너무 좁게 자르면 픽셀이 뭉개지니 최소 크기 확보
        float minSide = Math.min(imgW, imgH) * 0.3f;
        w = Math.max(w, minSide);
        h = Math.max(h, minSide);
        if (w / h > aspect) h = w / aspect; else w = h * aspect;
        // 사진 밖으로 나가면 비율을 유지한 채 축소
        float k = Math.min(1f, Math.min(imgW / w, imgH / h));
        w *= k;
        h *= k;
        float l = Math.max(0, Math.min(imgW - w, cx - w / 2f));
        float t = Math.max(0, Math.min(imgH - h, cy - h / 2f));
        return new float[]{l, t, l + w, t + h};
    }

    /** 칸 수 n을 영역 W×H에 가장 큰 정사각 칸으로 배치하는 열·행 수 */
    static int[] grid(int n, float W, float H) {
        int bestC = 1, bestR = n;
        float bestCell = -1;
        int bestWaste = Integer.MAX_VALUE;
        for (int c = 1; c <= n; c++) {
            int r = (n + c - 1) / c;
            float cell = Math.min(W / c, H / r);
            int waste = c * r - n;
            if (cell > bestCell + 1e-3f || (Math.abs(cell - bestCell) <= 1e-3f && waste < bestWaste)) {
                bestCell = cell; bestC = c; bestR = r; bestWaste = waste;
            }
        }
        return new int[]{bestC, bestR};
    }

    /** 자르기 영역을 cols×rows 칸으로 나눠 각 칸의 평균색 (면적 평균이라 계단현상 없음) */
    static int[] cellColors(int[] px, int w, int h, float[] crop, int cols, int rows) {
        int[] out = new int[cols * rows];
        float cw = (crop[2] - crop[0]) / cols, ch = (crop[3] - crop[1]) / rows;
        for (int ry = 0; ry < rows; ry++) {
            int y0 = (int) (crop[1] + ry * ch), y1 = Math.max(y0 + 1, (int) (crop[1] + (ry + 1) * ch));
            for (int cx = 0; cx < cols; cx++) {
                int x0 = (int) (crop[0] + cx * cw), x1 = Math.max(x0 + 1, (int) (crop[0] + (cx + 1) * cw));
                long sr = 0, sg = 0, sb = 0, cnt = 0;
                for (int y = y0; y < y1 && y < h; y++)
                    for (int x = x0; x < x1 && x < w; x++) {
                        int c = px[y * w + x];
                        sr += (c >> 16) & 0xFF; sg += (c >> 8) & 0xFF; sb += c & 0xFF; cnt++;
                    }
                if (cnt == 0) cnt = 1;
                out[ry * cols + cx] = 0xFF000000 | ((int) (sr / cnt) << 16) | ((int) (sg / cnt) << 8) | (int) (sb / cnt);
            }
        }
        return out;
    }

    /** 픽셀아트가 또렷하게 보이도록 명암을 펴고 채도를 살짝 올림 */
    static void enhance(int[] cells, int count) {
        float[] l = new float[count];
        for (int i = 0; i < count; i++) {
            int c = cells[i];
            l[i] = 0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF);
        }
        float[] sorted = l.clone();
        java.util.Arrays.sort(sorted);
        float lo = sorted[(int) (count * 0.03f)], hi = sorted[Math.min(count - 1, (int) (count * 0.97f))];
        float range = Math.max(30f, hi - lo);
        for (int i = 0; i < count; i++) {
            int c = cells[i];
            float r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
            float y = l[i];
            float ny = 10 + (y - lo) / range * 235f;          // 명암 펴기
            float k = y > 1 ? ny / y : 1f;
            r *= k; g *= k; b *= k;
            float m = (r + g + b) / 3f;                       // 채도 +25%
            r = m + (r - m) * 1.25f; g = m + (g - m) * 1.25f; b = m + (b - m) * 1.25f;
            cells[i] = 0xFF000000 | (c255(r) << 16) | (c255(g) << 8) | c255(b);
        }
    }

    private static int c255(float v) { return v < 0 ? 0 : (v > 255 ? 255 : (int) v); }

    /**
     * 날짜 칸의 표시 색.
     * 지난 날 = 사진 색 그대로 / 앞으로 올 날 = 흐린 흑백, 단 오늘 바로 뒤 며칠은
     * 사진 색이 조금씩 비쳐 보여서 색이 "흘러 들어오는" 느낌을 줍니다.
     */
    static int dayColor(int photo, int day, int today, int track) {
        if (day <= today) return photo;
        int k = day - today;
        int pr = (photo >> 16) & 0xFF, pg = (photo >> 8) & 0xFF, pb = photo & 0xFF;
        int gray = (int) (0.299f * pr + 0.587f * pg + 0.114f * pb);
        int g = 0xFF000000 | (gray << 16) | (gray << 8) | gray;
        int dim = lerp(track, g, 0.38f);
        float flow = 0.75f * (float) Math.exp(-k / 6.0);
        return lerp(dim, photo, flow);
    }

    // ---------------------------------------------------------------- 내부 유틸
    static int lerp(int c1, int c2, float t) {
        int r = (int) (((c1 >> 16) & 0xFF) + (((c2 >> 16) & 0xFF) - ((c1 >> 16) & 0xFF)) * t);
        int g = (int) (((c1 >> 8) & 0xFF) + (((c2 >> 8) & 0xFF) - ((c1 >> 8) & 0xFF)) * t);
        int b = (int) ((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static float[] blur(float[] a, int w, int h, int rad) {
        float[] tmp = new float[a.length], out = new float[a.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float s = 0; int c = 0;
                for (int k = -rad; k <= rad; k++) {
                    int xx = x + k;
                    if (xx >= 0 && xx < w) { s += a[y * w + xx]; c++; }
                }
                tmp[y * w + x] = s / c;
            }
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float s = 0; int c = 0;
                for (int k = -rad; k <= rad; k++) {
                    int yy = y + k;
                    if (yy >= 0 && yy < h) { s += tmp[yy * w + x]; c++; }
                }
                out[y * w + x] = s / c;
            }
        return out;
    }

    private static void normalize(float[] a) {
        float mx = 0;
        for (float v : a) mx = Math.max(mx, v);
        if (mx > 0) for (int i = 0; i < a.length; i++) a[i] /= mx;
    }

    private static float percentile(float[] a, float p) {
        float[] c = a.clone();
        java.util.Arrays.sort(c);
        return c[Math.min(c.length - 1, (int) (p * c.length))];
    }

    private static int massAt(float[] sums, float total, float frac) {
        float acc = 0;
        for (int i = 0; i < sums.length; i++) {
            acc += sums[i];
            if (acc >= total * frac) return i;
        }
        return sums.length - 1;
    }

    private static int clampI(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

    private static float clampF(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
}
