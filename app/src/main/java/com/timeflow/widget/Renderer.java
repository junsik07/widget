package com.timeflow.widget;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.Calendar;
import java.util.Locale;

/**
 * 위젯 화면을 비트맵으로 직접 그립니다.
 * RemoteViews 레이아웃의 제약 없이 타임라인·점 그리드를 자유롭게 표현하기 위해서입니다.
 */
final class Renderer {
    private Renderer() {}

    private static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    // ------------------------------------------------------------------ 색상
    static final class Pal {
        int bg, text, sub, track, a1, a2, lunch, done, today;
    }

    static boolean isNight(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static Pal pal(Context c, boolean year) {
        boolean n = isNight(c);
        Pal p = new Pal();
        p.bg = n ? 0xFF1E1F24 : 0xFFFFFFFF;
        p.text = n ? 0xFFF4F5F8 : 0xFF15171C;
        p.sub = n ? 0xFF9AA0AC : 0xFF7A808C;
        p.track = n ? 0xFF2E3038 : 0xFFECEEF3;
        p.today = n ? 0xFFFFFFFF : 0xFF15171C;
        if (year) {
            p.a1 = 0xFF7B61FF; // 보라
            p.a2 = 0xFFE36FD1; // 핑크
        } else {
            p.a1 = 0xFF2F6BFF; // 블루
            p.a2 = 0xFF35C2F0; // 스카이
        }
        p.lunch = 0xFFFFA928;
        p.done = 0xFF1DB57A;
        return p;
    }

    // ------------------------------------------------------------------ 공개 API
    static Bitmap day(Context ctx, int wDp, int hDp, Calendar now) {
        float s = scale(ctx, wDp, hDp);
        Bitmap bmp = Bitmap.createBitmap(px(wDp, s), px(hDp, s), Bitmap.Config.ARGB_8888);
        TimeState.Day d = TimeState.day(now, Prefs.start(ctx), Prefs.end(ctx), Prefs.weekendOff(ctx));
        drawDay(new Canvas(bmp), bmp.getWidth(), bmp.getHeight(), s, pal(ctx, false), d, Prefs.showLunch(ctx));
        return bmp;
    }

    static Bitmap year(Context ctx, int wDp, int hDp, Calendar now) {
        float s = scale(ctx, wDp, hDp);
        Bitmap bmp = Bitmap.createBitmap(px(wDp, s), px(hDp, s), Bitmap.Config.ARGB_8888);
        drawYear(new Canvas(bmp), bmp.getWidth(), bmp.getHeight(), s, pal(ctx, true), TimeState.year(now));
        return bmp;
    }

    /** 접근성(TalkBack)용 요약 문장 */
    static String daySummary(Context ctx, Calendar now) {
        TimeState.Day d = TimeState.day(now, Prefs.start(ctx), Prefs.end(ctx), Prefs.weekendOff(ctx));
        return "오늘 근무 " + Math.round(d.progress * 100) + "퍼센트. " + mainDayText(d);
    }

    static String yearSummary(Calendar now) {
        TimeState.Year y = TimeState.year(now);
        return y.year + "년 " + String.format(Locale.KOREA, "%.1f", y.progress * 100)
                + "퍼센트 지남. " + y.remainDays + "일 남음";
    }

    // ------------------------------------------------------------------ 하루 위젯
    private static String mainDayText(TimeState.Day d) {
        switch (d.state) {
            case TimeState.BEFORE: return "출근까지 " + TimeState.duration(d.remainMin);
            case TimeState.WORK: return "퇴근까지 " + TimeState.duration(d.remainMin);
            case TimeState.AFTER: return "퇴근! 오늘도 수고했어요";
            default: return "오늘은 쉬는 날이에요";
        }
    }

    static void drawDay(Canvas c, int W, int H, float s, Pal p, TimeState.Day d, boolean showLunch) {
        card(c, W, H, s, p);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = 16 * s;
        boolean compact = H < 125 * s;

        // ── 머리줄: "오늘 근무" + 상태 칩
        float yLabel = pad + 12 * s;
        String label = "오늘 근무";
        text(c, tp, label, pad, yLabel, 13 * s, p.sub, MEDIUM, Paint.Align.LEFT);
        float lw = tp.measureText(label);

        String chip;
        int chipColor;
        switch (d.state) {
            case TimeState.WORK: chip = "근무 중"; chipColor = p.a1; break;
            case TimeState.BEFORE: chip = "출근 전"; chipColor = p.sub; break;
            case TimeState.AFTER: chip = "퇴근"; chipColor = p.done; break;
            default: chip = "주말"; chipColor = p.lunch; break;
        }
        chip(c, tp, chip, pad + lw + 8 * s, yLabel, s, chipColor);

        // ── 큰 퍼센트 (오른쪽)
        float yMain = yLabel + (compact ? 25 * s : 31 * s);
        String pct = d.state == TimeState.WEEKEND ? "OFF" : Math.round(d.progress * 100) + "%";
        float pw = gradientText(c, pct, W - pad, yMain, compact ? 27 * s : 34 * s, p, d.state == TimeState.AFTER);

        // ── 핵심 문장
        fitText(c, tp, mainDayText(d), pad, yMain, compact ? 16 * s : 19 * s, 12 * s,
                W - 2 * pad - pw - 10 * s, p.text, BOLD);

        // ── 보조 문장
        if (!compact) {
            String sub = TimeState.hm(d.start) + " – " + TimeState.hm(d.end)
                    + "  ·  지금 " + TimeState.hm((int) d.nowMin);
            text(c, tp, sub, pad, yMain + 20 * s, 12 * s, p.sub, REGULAR, Paint.Align.LEFT);
        }

        // ── 시간 타임라인 바 (1시간 = 1칸)
        float labelH = 14 * s;
        float barBottom = H - pad - labelH;
        float free = barBottom - (yMain + 32 * s);   // 보조 문장 아래 남는 공간
        float barH = compact ? 11 * s : Math.min(26 * s, Math.max(16 * s, free * 0.55f));
        RectF bar = new RectF(pad, barBottom - barH, W - pad, barBottom);

        int[] bi = TimeState.hourBoundaries(d.start, d.end);
        float[] b = new float[bi.length];
        boolean[] lunch = new boolean[bi.length - 1];
        for (int i = 0; i < bi.length; i++) b[i] = bi[i];
        for (int i = 0; i < lunch.length; i++) {
            lunch[i] = showLunch && bi[i] >= Prefs.LUNCH_START && bi[i + 1] <= Prefs.LUNCH_END;
        }
        float now;
        switch (d.state) {
            case TimeState.AFTER: now = d.end + 1; break;
            case TimeState.WORK: now = d.nowMin; break;
            default: now = d.start - 1; break;
        }
        float[] xs = segBar(c, bar, s, b, now, p, lunch, p.lunch, d.state == TimeState.WORK);

        // 점심 칸 안의 작은 글씨
        if (!compact) {
            for (int i = 0; i < lunch.length; i++) {
                if (!lunch[i]) continue;
                float cx = (xs[i] + xs[i + 1]) / 2f;
                tp.setTextSize(9.5f * s);
                tp.setTypeface(BOLD);
                if (xs[i + 1] - xs[i] < tp.measureText("점심") + 4 * s) continue;
                boolean filled = now >= b[i + 1];
                text(c, tp, "점심", cx, bar.centerY() + 3.4f * s, 9.5f * s,
                        filled ? 0xFFFFFFFF : p.lunch, BOLD, Paint.Align.CENTER);
            }
        }

        // 시각 눈금 라벨
        tp.setTextSize(10.5f * s);
        tp.setTypeface(MEDIUM);
        int n = b.length - 1;
        float avg = bar.width() / n;
        int step = Math.max(1, (int) Math.ceil((tp.measureText("18") + 8 * s) / avg));
        float yTick = barBottom + labelH - 1 * s;
        for (int i = 0; i <= n; i++) {
            boolean show = i == 0 || i == n || (i % step == 0 && n - i >= step);
            if (!show) continue;
            String t = bi[i] % 60 == 0 ? String.valueOf(bi[i] / 60) : TimeState.hm(bi[i]);
            Paint.Align al = i == 0 ? Paint.Align.LEFT : (i == n ? Paint.Align.RIGHT : Paint.Align.CENTER);
            int col = b[i] <= now ? p.text : p.sub;
            text(c, tp, t, xs[i], yTick, 10.5f * s, col, MEDIUM, al);
        }
    }

    // ------------------------------------------------------------------ 1년 위젯
    static void drawYear(Canvas c, int W, int H, float s, Pal p, TimeState.Year y) {
        card(c, W, H, s, p);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = 16 * s;
        boolean compact = H < 135 * s;

        float yLabel = pad + 12 * s;
        String label = y.year + "년";
        text(c, tp, label, pad, yLabel, 13 * s, p.sub, MEDIUM, Paint.Align.LEFT);
        float lw = tp.measureText(label);
        chip(c, tp, y.remainDays == 0 ? "D-DAY" : "D-" + y.remainDays, pad + lw + 8 * s, yLabel, s, p.a1);

        float yMain = yLabel + (compact ? 25 * s : 31 * s);
        String pct = String.format(Locale.KOREA, "%.1f%%", y.progress * 100);
        float pw = gradientText(c, pct, W - pad, yMain, compact ? 27 * s : 34 * s, p, false);

        String main = y.remainDays == 0 ? "올해 마지막 날이에요" : "올해 " + y.remainDays + "일 남았어요";
        fitText(c, tp, main, pad, yMain, compact ? 16 * s : 19 * s, 12 * s,
                W - 2 * pad - pw - 10 * s, p.text, BOLD);

        float contentTop = yMain + 10 * s;
        if (!compact) {
            String sub = (y.dayIndex + 1) + "번째 날  ·  " + y.week + "주차  ·  " + (y.month + 1) + "월";
            text(c, tp, sub, pad, yMain + 20 * s, 12 * s, p.sub, REGULAR, Paint.Align.LEFT);
            contentTop = yMain + 30 * s;
        }

        // ── 365일 점 그리드 (한 열 = 한 주, 위→아래 = 일→토)
        float labelH = 12 * s;
        float gridBottom = H - pad - labelH;
        float gw = W - 2 * pad;
        float gh = gridBottom - contentTop;
        int cols = (y.jan1Offset + y.daysInYear + 6) / 7;
        float cell = Math.min(gw / cols, gh / 7f);

        if (cell < 4f * s) {
            drawMonthBars(c, tp, s, p, y, new RectF(pad, H - pad - labelH - 12 * s, W - pad, H - pad - labelH));
            return;
        }

        float left = pad + (gw - cell * cols) / 2f;
        float top = contentTop + (gh - cell * 7) / 2f;
        float dot = cell * 0.74f;
        float rr = dot * 0.32f;
        Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF r = new RectF();
        for (int day = 0; day < y.daysInYear; day++) {
            int pos = y.jan1Offset + day;
            int col = pos / 7, row = pos % 7;
            float x = left + col * cell + (cell - dot) / 2f;
            float yy = top + row * cell + (cell - dot) / 2f;
            r.set(x, yy, x + dot, yy + dot);
            if (day < y.dayIndex) {
                dp.setColor(lerp(p.a1, p.a2, cols > 1 ? col / (float) (cols - 1) : 0f));
            } else if (day == y.dayIndex) {
                float g = (cell - dot) / 2f * 0.9f;
                r.inset(-g, -g);
                dp.setColor(p.today);
            } else {
                dp.setColor(p.track);
            }
            c.drawRoundRect(r, rr, rr, dp);
        }

        // 월 라벨
        tp.setTypeface(MEDIUM);
        tp.setTextSize(9.5f * s);
        boolean full = tp.measureText("12월") + 3 * s <= cell * 4.3f;
        boolean every = full || tp.measureText("12") + 3 * s <= cell * 4.3f;
        float yl = top + cell * 7 + 11 * s;
        for (int m = 0; m < 12; m++) {
            if (!every && m % 2 == 1) continue;
            int col = (y.jan1Offset + y.monthStartDoy[m]) / 7;
            String t = full ? (m + 1) + "월" : String.valueOf(m + 1);
            boolean cur = m == y.month;
            text(c, tp, t, left + col * cell + (cell - dot) / 2f, yl, 9.5f * s,
                    cur ? p.text : p.sub, cur ? BOLD : MEDIUM, Paint.Align.LEFT);
        }
    }

    /** 위젯이 너무 납작할 때: 12개월 막대로 대체 */
    private static void drawMonthBars(Canvas c, Paint tp, float s, Pal p, TimeState.Year y, RectF bar) {
        float[] b = new float[13];
        for (int m = 0; m < 12; m++) b[m] = y.monthStartDoy[m];
        b[12] = y.daysInYear;
        float now = y.progress * y.daysInYear;
        float[] xs = segBar(c, bar, s, b, now, p, new boolean[12], 0, false);
        for (int m = 0; m < 12; m++) {
            boolean cur = m == y.month;
            text(c, tp, String.valueOf(m + 1), (xs[m] + xs[m + 1]) / 2f, bar.bottom + 11 * s, 9.5f * s,
                    cur ? p.text : p.sub, cur ? BOLD : MEDIUM, Paint.Align.CENTER);
        }
    }

    // ------------------------------------------------------------------ 공용 그리기
    /**
     * 경계값 b[0..n]으로 나눈 칸 막대. now 이전은 그라데이션으로 채움.
     * @return 각 경계의 x 좌표
     */
    private static float[] segBar(Canvas c, RectF area, float s, float[] b, float now, Pal p,
                                  boolean[] special, int specialColor, boolean knob) {
        int n = b.length - 1;
        float gap = Math.min(3 * s, area.width() / (n * 6f));
        float total = b[n] - b[0];
        float usable = area.width() - gap * (n - 1);
        float r = area.height() * 0.36f;

        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setShader(new LinearGradient(area.left, 0, area.right, 0, p.a1, p.a2, Shader.TileMode.CLAMP));
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(specialColor);

        float[] xs = new float[n + 1];
        float knobX = -1;
        float x = area.left;
        RectF seg = new RectF();
        for (int i = 0; i < n; i++) {
            float w = usable * (b[i + 1] - b[i]) / total;
            seg.set(x, area.top, x + w, area.bottom);
            xs[i] = i == 0 ? x : x - gap / 2f;

            track.setColor(special[i] ? withAlpha(specialColor, 0x40) : p.track);
            c.drawRoundRect(seg, r, r, track);

            float f = clamp((now - b[i]) / (b[i + 1] - b[i]));
            if (f > 0) {
                c.save();
                c.clipRect(x, area.top, x + w * f, area.bottom);
                c.drawRoundRect(seg, r, r, special[i] ? sp : fill);
                c.restore();
            }
            if (now >= b[i] && now < b[i + 1]) knobX = x + w * f;
            x += w + gap;
        }
        xs[n] = area.right;

        // 현재 위치 손잡이
        if (knob && knobX >= 0) {
            float cy = area.centerY();
            float R = Math.min(area.height() * 0.5f + 3 * s, 13 * s);
            Paint kp = new Paint(Paint.ANTI_ALIAS_FLAG);
            kp.setColor(0xFFFFFFFF);
            kp.setShadowLayer(3 * s, 0, 1 * s, 0x40000000);
            c.drawCircle(knobX, cy, R, kp);
            kp.clearShadowLayer();
            kp.setColor(p.a1);
            c.drawCircle(knobX, cy, R * 0.45f, kp);
        }
        return xs;
    }

    private static void card(Canvas c, int W, int H, float s, Pal p) {
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor(p.bg);
        float r = Math.min(24 * s, H / 2f);
        c.drawRoundRect(new RectF(0, 0, W, H), r, r, bg);
    }

    private static void chip(Canvas c, Paint tp, String t, float x, float baseline, float s, int color) {
        tp.setTypeface(BOLD);
        tp.setTextSize(10.5f * s);
        float tw = tp.measureText(t);
        float h = 18 * s;
        float top = baseline - 12.5f * s;
        RectF r = new RectF(x, top, x + tw + 14 * s, top + h);
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        bp.setColor(withAlpha(color, 0x26));
        c.drawRoundRect(r, h / 2f, h / 2f, bp);
        text(c, tp, t, r.centerX(), r.centerY() + 3.7f * s, 10.5f * s, color, BOLD, Paint.Align.CENTER);
    }

    /** 오른쪽 정렬 그라데이션 숫자. @return 너비 */
    private static float gradientText(Canvas c, String t, float right, float baseline, float size, Pal p, boolean done) {
        Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
        pp.setTypeface(BOLD);
        pp.setTextSize(size);
        pp.setTextAlign(Paint.Align.RIGHT);
        float w = pp.measureText(t);
        if (done) {
            pp.setColor(p.done);
        } else {
            pp.setShader(new LinearGradient(right - w, 0, right, 0, p.a1, p.a2, Shader.TileMode.CLAMP));
        }
        c.drawText(t, right, baseline, pp);
        return w;
    }

    private static void text(Canvas c, Paint tp, String t, float x, float y, float size, int color,
                             Typeface tf, Paint.Align al) {
        tp.setShader(null);
        tp.setTypeface(tf);
        tp.setTextSize(size);
        tp.setColor(color);
        tp.setTextAlign(al);
        c.drawText(t, x, y, tp);
    }

    /** 공간이 부족하면 글자 크기를 줄여서 한 줄에 맞춤 */
    private static void fitText(Canvas c, Paint tp, String t, float x, float y, float size, float min,
                                float maxW, int color, Typeface tf) {
        tp.setTypeface(tf);
        float sz = size;
        tp.setTextSize(sz);
        while (sz > min && tp.measureText(t) > maxW) {
            sz -= 0.5f;
            tp.setTextSize(sz);
        }
        text(c, tp, t, x, y, sz, color, tf, Paint.Align.LEFT);
    }

    // ------------------------------------------------------------------ 유틸
    private static float scale(Context ctx, int wDp, int hDp) {
        float s = ctx.getResources().getDisplayMetrics().density;
        double maxPx = 1_600_000d; // RemoteViews 비트맵 메모리 한도 여유
        if ((double) wDp * hDp * s * s > maxPx) s = (float) Math.sqrt(maxPx / ((double) wDp * hDp));
        return s;
    }

    private static int px(int dp, float s) { return Math.max(1, Math.round(dp * s)); }

    private static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    private static int withAlpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    private static int lerp(int c1, int c2, float t) {
        int a = (int) (((c1 >>> 24) & 0xFF) + (((c2 >>> 24) & 0xFF) - ((c1 >>> 24) & 0xFF)) * t);
        int r = (int) (((c1 >> 16) & 0xFF) + (((c2 >> 16) & 0xFF) - ((c1 >> 16) & 0xFF)) * t);
        int g = (int) (((c1 >> 8) & 0xFF) + (((c2 >> 8) & 0xFF) - ((c1 >> 8) & 0xFF)) * t);
        int b = (int) ((c1 & 0xFF) + ((c2 & 0xFF) - (c1 & 0xFF)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
