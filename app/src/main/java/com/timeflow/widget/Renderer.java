package com.timeflow.widget;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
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

    /** 근무 위젯 모양 */
    static final int STYLE_BLOCKS = 0, STYLE_BAR = 1, STYLE_RING = 2, STYLE_SUN = 3;
    static final String[] STYLE_NAMES = {"블록", "막대", "링", "해"};

    /** 1년 위젯: 사진 모자이크 색 공급자 (cols×rows 칸의 평균색) */
    interface CellSource { int[] cells(int cols, int rows); }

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
        drawDay(new Canvas(bmp), bmp.getWidth(), bmp.getHeight(), s, pal(ctx, false), d,
                Prefs.showLunch(ctx), Prefs.dayStyle(ctx));
        return bmp;
    }

    static Bitmap year(Context ctx, int wDp, int hDp, Calendar now) {
        float s = scale(ctx, wDp, hDp);
        Bitmap bmp = Bitmap.createBitmap(px(wDp, s), px(hDp, s), Bitmap.Config.ARGB_8888);
        CellSource src = null;
        if (Prefs.yearStyle(ctx) == 1 && PhotoStore.has(ctx)) {
            final Context app = ctx.getApplicationContext();
            src = (cols, rows) -> PhotoStore.cells(app, cols, rows);
        }
        drawYear(new Canvas(bmp), bmp.getWidth(), bmp.getHeight(), s, pal(ctx, true), TimeState.year(now), src);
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

    static void drawDay(Canvas c, int W, int H, float s, Pal p, TimeState.Day d, boolean showLunch, int style) {
        if (style == STYLE_RING) {
            drawDayRing(c, W, H, s, p, d, showLunch);
            return;
        }
        card(c, W, H, s, p);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = 16 * s;
        boolean compact = H < 125 * s;
        if (style == STYLE_SUN && compact) style = STYLE_BAR; // 납작하면 해 궤적 대신 막대

        // ── 머리줄: "오늘 근무" + 상태 칩
        float yLabel = pad + 12 * s;
        String label = "오늘 근무";
        text(c, tp, label, pad, yLabel, 13 * s, p.sub, MEDIUM, Paint.Align.LEFT);
        float lw = tp.measureText(label);

        dayChip(c, tp, d, pad + lw + 8 * s, yLabel, s, p);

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
        float now = nowFor(d);
        if (style == STYLE_BAR) {
            float bh = compact ? 11 * s : Math.min(20 * s, Math.max(12 * s, free * 0.4f));
            RectF r = new RectF(pad, barBottom - bh, W - pad, barBottom);
            drawContinuousBar(c, tp, r, s, p, d, bi, showLunch, now, labelH);
            return;
        }
        if (style == STYLE_SUN) {
            drawSunPath(c, tp, new RectF(pad, yMain + 30 * s, W - pad, H - pad - labelH), s, p, d, bi, showLunch, now);
            return;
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

    private static float nowFor(TimeState.Day d) {
        switch (d.state) {
            case TimeState.AFTER: return d.end + 1;
            case TimeState.WORK: return d.nowMin;
            default: return d.start - 1;
        }
    }

    private static void dayChip(Canvas c, Paint tp, TimeState.Day d, float x, float yLabel, float s, Pal p) {
        String chip;
        int chipColor;
        switch (d.state) {
            case TimeState.WORK: chip = "근무 중"; chipColor = p.a1; break;
            case TimeState.BEFORE: chip = "출근 전"; chipColor = p.sub; break;
            case TimeState.AFTER: chip = "퇴근"; chipColor = p.done; break;
            default: chip = "주말"; chipColor = p.lunch; break;
        }
        chip(c, tp, chip, x, yLabel, s, chipColor);
    }

    private static float tAt(TimeState.Day d, float min) {
        return clamp((min - d.start) / (float) (d.end - d.start));
    }

    /** 모양 2: 하나로 이어진 막대 + 시간 눈금 */
    private static void drawContinuousBar(Canvas c, Paint tp, RectF r, float s, Pal p, TimeState.Day d,
                                          int[] bi, boolean showLunch, float now, float labelH) {
        float rad = r.height() / 2f;
        Path clip = new Path();
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(p.track);
        c.drawRoundRect(r, rad, rad, pt);

        c.save();
        c.clipPath(clip);
        float fx = r.left + r.width() * tAt(d, now);
        if (fx > r.left) {
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setShader(new LinearGradient(r.left, 0, r.right, 0, p.a1, p.a2, Shader.TileMode.CLAMP));
            c.drawRect(r.left, r.top, fx, r.bottom, fill);
        }
        if (showLunch && d.start < Prefs.LUNCH_END && d.end > Prefs.LUNCH_START) {
            // 점심: 지난 부분은 진한 주황, 남은 부분은 옅은 주황
            float lx0 = r.left + r.width() * tAt(d, Prefs.LUNCH_START);
            float lx1 = r.left + r.width() * tAt(d, Prefs.LUNCH_END);
            float mid = Math.max(lx0, Math.min(lx1, fx));
            pt.setColor(p.lunch);
            if (mid > lx0) c.drawRect(lx0, r.top, mid, r.bottom, pt);
            pt.setColor(withAlpha(p.lunch, 0x55));
            if (lx1 > mid) c.drawRect(mid, r.top, lx1, r.bottom, pt);
        }
        // 1시간 구분선
        pt.setColor(withAlpha(p.bg, 0x99));
        for (int i = 1; i < bi.length - 1; i++) {
            float x = r.left + r.width() * tAt(d, bi[i]);
            c.drawRect(x - 0.6f * s, r.top, x + 0.6f * s, r.bottom, pt);
        }
        c.restore();

        if (d.state == TimeState.WORK) knob(c, fx, r.centerY(), Math.min(r.height() * 0.5f + 3 * s, 12 * s), s, p);

        tp.setTextSize(10.5f * s);
        tp.setTypeface(MEDIUM);
        int n = bi.length - 1;
        int step = Math.max(1, (int) Math.ceil((tp.measureText("18") + 8 * s) / (r.width() / n)));
        for (int i = 0; i <= n; i++) {
            if (!(i == 0 || i == n || (i % step == 0 && n - i >= step))) continue;
            float x = r.left + r.width() * tAt(d, bi[i]);
            String t = bi[i] % 60 == 0 ? String.valueOf(bi[i] / 60) : TimeState.hm(bi[i]);
            Paint.Align al = i == 0 ? Paint.Align.LEFT : (i == n ? Paint.Align.RIGHT : Paint.Align.CENTER);
            text(c, tp, t, x, r.bottom + labelH - 1 * s, 10.5f * s, bi[i] <= now ? p.text : p.sub, MEDIUM, al);
        }
    }

    /** 모양 4: 해가 뜨고 지는 궤적 */
    private static void drawSunPath(Canvas c, Paint tp, RectF area, float s, Pal p, TimeState.Day d,
                                    int[] bi, boolean showLunch, float now) {
        float sunR = Math.min(9 * s, area.height() * 0.18f);
        float horizon = area.bottom - 2 * s;
        float cx = area.centerX();
        float rx = area.width() / 2f - sunR - 2 * s;
        float ry = Math.max(8 * s, horizon - area.top - sunR);

        // 지평선
        Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
        lp.setColor(p.track);
        lp.setStrokeWidth(1.5f * s);
        c.drawLine(area.left, horizon, area.right, horizon, lp);

        // 남은 길(점선)
        Path full = sunArc(cx, horizon, rx, ry, 0f, 1f);
        Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeCap(Paint.Cap.ROUND);
        dash.setStrokeWidth(2.5f * s);
        dash.setColor(p.sub);
        dash.setAlpha(0x88);
        dash.setPathEffect(new DashPathEffect(new float[]{0.1f, 6 * s}, 0));
        c.drawPath(full, dash);

        // 지나온 길
        float t = tAt(d, now);
        if (t > 0) {
            Paint done = new Paint(Paint.ANTI_ALIAS_FLAG);
            done.setStyle(Paint.Style.STROKE);
            done.setStrokeCap(Paint.Cap.ROUND);
            done.setStrokeWidth(3.5f * s);
            done.setShader(new LinearGradient(cx - rx, 0, cx + rx, 0, p.a1, p.a2, Shader.TileMode.CLAMP));
            c.drawPath(sunArc(cx, horizon, rx, ry, 0f, t), done);
        }

        // 점심 구간: 지난 부분 진한 주황, 남은 부분 옅은 주황
        if (showLunch && d.start < Prefs.LUNCH_END && d.end > Prefs.LUNCH_START) {
            float l0 = tAt(d, Prefs.LUNCH_START), l1 = tAt(d, Prefs.LUNCH_END);
            float mid = Math.max(l0, Math.min(l1, t));
            Paint lu = new Paint(Paint.ANTI_ALIAS_FLAG);
            lu.setStyle(Paint.Style.STROKE);
            lu.setStrokeCap(Paint.Cap.ROUND);
            lu.setStrokeWidth(4.5f * s);
            if (l1 > mid) {
                lu.setColor(withAlpha(p.lunch, 0x66));
                c.drawPath(sunArc(cx, horizon, rx, ry, mid, l1), lu);
            }
            if (mid > l0) {
                lu.setColor(p.lunch);
                c.drawPath(sunArc(cx, horizon, rx, ry, l0, mid), lu);
            }
        }

        // 정시 눈금 점
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 1; i < bi.length - 1; i++) {
            float tt = tAt(d, bi[i]);
            float[] pt = sunPoint(cx, horizon, rx, ry, tt);
            dot.setColor(tt <= t ? p.bg : p.sub);
            c.drawCircle(pt[0], pt[1], 1.6f * s, dot);
        }

        // 해
        if (d.state != TimeState.WEEKEND) {
            float[] sp = sunPoint(cx, horizon, rx, ry, t);
            int sun = d.state == TimeState.AFTER ? 0xFFFF7A45 : 0xFFFFB238;
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setShader(new RadialGradient(sp[0], sp[1], sunR * 2.6f,
                    withAlpha(sun, 0x66), withAlpha(sun, 0x00), Shader.TileMode.CLAMP));
            c.drawCircle(sp[0], sp[1], sunR * 2.6f, glow);
            Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
            body.setColor(0xFFFFFFFF);
            c.drawCircle(sp[0], sp[1], sunR + 1.5f * s, body);
            body.setColor(sun);
            c.drawCircle(sp[0], sp[1], sunR, body);
        }

        // 출근·퇴근 시각
        float yl = horizon + 12 * s;
        text(c, tp, TimeState.hm(d.start), area.left, yl, 10.5f * s, p.sub, MEDIUM, Paint.Align.LEFT);
        text(c, tp, TimeState.hm(d.end), area.right, yl, 10.5f * s, p.sub, MEDIUM, Paint.Align.RIGHT);
    }

    private static float[] sunPoint(float cx, float horizon, float rx, float ry, float t) {
        double th = Math.PI * (1 - t);
        return new float[]{cx + rx * (float) Math.cos(th), horizon - ry * (float) Math.sin(th)};
    }

    private static Path sunArc(float cx, float horizon, float rx, float ry, float t0, float t1) {
        Path path = new Path();
        int steps = Math.max(2, (int) (60 * (t1 - t0)) + 2);
        for (int i = 0; i <= steps; i++) {
            float[] pt = sunPoint(cx, horizon, rx, ry, t0 + (t1 - t0) * i / steps);
            if (i == 0) path.moveTo(pt[0], pt[1]); else path.lineTo(pt[0], pt[1]);
        }
        return path;
    }

    /** 모양 3: 원형 링 (오른쪽) + 글 (왼쪽) */
    static void drawDayRing(Canvas c, int W, int H, float s, Pal p, TimeState.Day d, boolean showLunch) {
        card(c, W, H, s, p);
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = 16 * s;
        float D = Math.min(H - 2 * pad, W * 0.42f);
        float cx = W - pad - D / 2f, cy = H / 2f;
        float sw = D * 0.12f;
        RectF oval = new RectF(cx - D / 2f + sw / 2f, cy - D / 2f + sw / 2f, cx + D / 2f - sw / 2f, cy + D / 2f - sw / 2f);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(sw);
        ring.setColor(p.track);
        c.drawArc(oval, 0, 360, false, ring);

        float now = nowFor(d);
        float t = tAt(d, now);
        float la0 = tAt(d, Prefs.LUNCH_START) * 360f, la1 = tAt(d, Prefs.LUNCH_END) * 360f;
        boolean lunchOn = showLunch && d.start < Prefs.LUNCH_END && d.end > Prefs.LUNCH_START;
        if (lunchOn) {
            ring.setColor(withAlpha(p.lunch, 0x55));
            c.drawArc(oval, -90 + la0, la1 - la0, false, ring);
        }
        if (t > 0) {
            // 둥근 시작 끝(cap)이 그라데이션 끝색을 집지 않도록 cap 만큼 회전
            float capDeg = (float) Math.toDegrees((sw / 2f) / (oval.width() / 2f));
            float span = Math.min(1f, (t * 360f + 2 * capDeg) / 360f);
            SweepGradient sg = new SweepGradient(cx, cy, new int[]{p.a1, p.a1, p.a2, p.a2},
                    new float[]{0f, Math.min(span, 2 * capDeg / 360f), span, 1f});
            Matrix m = new Matrix();
            m.setRotate(-90 - capDeg, cx, cy);
            sg.setLocalMatrix(m);
            Paint prog = new Paint(Paint.ANTI_ALIAS_FLAG);
            prog.setStyle(Paint.Style.STROKE);
            prog.setStrokeWidth(sw);
            prog.setStrokeCap(t < 1 ? Paint.Cap.ROUND : Paint.Cap.BUTT);
            prog.setShader(sg);
            c.drawArc(oval, -90, Math.max(1f, t * 360f), false, prog);
        }
        if (lunchOn && t * 360f > la0) {
            ring.setColor(p.lunch);
            c.drawArc(oval, -90 + la0, Math.min(t * 360f, la1) - la0, false, ring);
        }
        // 정시 구분선
        int[] bi = TimeState.hourBoundaries(d.start, d.end);
        Paint sep = new Paint(Paint.ANTI_ALIAS_FLAG);
        sep.setColor(p.bg);
        sep.setStrokeWidth(1.6f * s);
        float r0 = oval.width() / 2f - sw / 2f - 0.5f, r1 = oval.width() / 2f + sw / 2f + 0.5f;
        for (int i = 1; i < bi.length - 1; i++) {
            double th = Math.toRadians(-90 + tAt(d, bi[i]) * 360f);
            c.drawLine(cx + r0 * (float) Math.cos(th), cy + r0 * (float) Math.sin(th),
                    cx + r1 * (float) Math.cos(th), cy + r1 * (float) Math.sin(th), sep);
        }
        if (d.state == TimeState.WORK) {
            double th = Math.toRadians(-90 + t * 360f);
            float rr = oval.width() / 2f;
            knob(c, cx + rr * (float) Math.cos(th), cy + rr * (float) Math.sin(th), sw * 0.62f, s, p);
        }
        // 가운데 퍼센트
        String pct = d.state == TimeState.WEEKEND ? "OFF" : Math.round(d.progress * 100) + "%";
        gradientTextAt(c, pct, cx, cy + D * 0.09f, D * 0.25f, p, d.state == TimeState.AFTER, Paint.Align.CENTER);

        // 왼쪽 글
        float leftW = W - 2 * pad - D - 14 * s;
        boolean compact = H < 125 * s;
        float yLabel = pad + 12 * s;
        text(c, tp, "오늘 근무", pad, yLabel, 13 * s, p.sub, MEDIUM, Paint.Align.LEFT);
        dayChip(c, tp, d, pad + tp.measureText("오늘 근무") + 8 * s, yLabel, s, p);
        float yMain = yLabel + (compact ? 26 * s : 34 * s);
        fitText(c, tp, mainDayText(d), pad, yMain, compact ? 16 * s : 19 * s, 11 * s, leftW, p.text, BOLD);
        if (!compact) {
            text(c, tp, TimeState.hm(d.start) + " – " + TimeState.hm(d.end), pad, yMain + 22 * s, 12 * s, p.sub, REGULAR, Paint.Align.LEFT);
            text(c, tp, "지금 " + TimeState.hm((int) d.nowMin), pad, yMain + 40 * s, 12 * s, p.sub, REGULAR, Paint.Align.LEFT);
        }
    }

    private static void knob(Canvas c, float x, float y, float R, float s, Pal p) {
        Paint kp = new Paint(Paint.ANTI_ALIAS_FLAG);
        kp.setColor(0xFFFFFFFF);
        kp.setShadowLayer(3 * s, 0, 1 * s, 0x40000000);
        c.drawCircle(x, y, R, kp);
        kp.clearShadowLayer();
        kp.setColor(p.a1);
        c.drawCircle(x, y, R * 0.45f, kp);
    }

    // ------------------------------------------------------------------ 1년 위젯
    static void drawYear(Canvas c, int W, int H, float s, Pal p, TimeState.Year y, CellSource src) {
        if (src != null && drawYearPhoto(c, W, H, s, p, y, src)) return;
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

    /**
     * 사진 모드: 사진의 주된 부분을 365(366)개 픽셀로 바꿔, 지난 날만큼 색이 채워집니다.
     * 왼쪽→오른쪽, 위→아래 순서로 하루씩 흘러갑니다.
     * @return 그렸으면 true (사진을 못 읽으면 false → 점 모드로 대체)
     */
    private static boolean drawYearPhoto(Canvas c, int W, int H, float s, Pal p, TimeState.Year y, CellSource src) {
        float pad = 16 * s;
        boolean side = W / (float) H > 1.45f;     // 가로로 넓으면 글 왼쪽, 모자이크 오른쪽
        RectF area;
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        String pct = String.format(Locale.KOREA, "%.1f%%", y.progress * 100);
        String label = y.year + "년";
        String dchip = y.remainDays == 0 ? "D-DAY" : "D-" + y.remainDays;

        if (side) {
            float leftW = Math.max(118 * s, Math.min(W * 0.40f, 170 * s));
            area = new RectF(pad + leftW + 10 * s, pad, W - pad, H - pad);
            if (!fitsGrid(y.daysInYear, area, s)) return false;
            card(c, W, H, s, p);
            float yLabel = pad + 12 * s;
            text(c, tp, label, pad, yLabel, 13 * s, p.sub, MEDIUM, Paint.Align.LEFT);
            chip(c, tp, dchip, pad + tp.measureText(label) + 8 * s, yLabel, s, p.a1);
            Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
            pp.setTypeface(BOLD);
            float ps = 34 * s;
            pp.setTextSize(ps);
            while (ps > 18 * s && pp.measureText(pct) > leftW) { ps -= s; pp.setTextSize(ps); }
            boolean compact = H < 125 * s;
            float yPct = yLabel + ps + (compact ? 4 * s : 10 * s);
            gradientTextAt(c, pct, pad, yPct, ps, p, false, Paint.Align.LEFT);
            String main = y.remainDays == 0 ? "마지막 날" : y.remainDays + "일 남음";
            fitText(c, tp, main, pad, yPct + 24 * s, 17 * s, 11 * s, leftW, p.text, BOLD);
            if (!compact) {
                text(c, tp, (y.dayIndex + 1) + "번째 날 · " + y.week + "주차", pad, yPct + 44 * s,
                        12 * s, p.sub, REGULAR, Paint.Align.LEFT);
            }
        } else {
            boolean compact = H < 135 * s;
            float yLabel = pad + 12 * s;
            float yMain = yLabel + (compact ? 25 * s : 31 * s);
            area = new RectF(pad, yMain + 12 * s, W - pad, H - pad);
            if (!fitsGrid(y.daysInYear, area, s)) return false;
            card(c, W, H, s, p);
            text(c, tp, label, pad, yLabel, 13 * s, p.sub, MEDIUM, Paint.Align.LEFT);
            chip(c, tp, dchip, pad + tp.measureText(label) + 8 * s, yLabel, s, p.a1);
            float pw = gradientText(c, pct, W - pad, yMain, compact ? 27 * s : 34 * s, p, false);
            String main = y.remainDays == 0 ? "올해 마지막 날이에요" : "올해 " + y.remainDays + "일 남았어요";
            fitText(c, tp, main, pad, yMain, compact ? 16 * s : 19 * s, 12 * s, W - 2 * pad - pw - 10 * s, p.text, BOLD);
        }

        int[] g = PhotoMath.grid(y.daysInYear, area.width(), area.height());
        int cols = g[0], rows = g[1];
        int[] cells = src.cells(cols, rows);
        if (cells == null) return false;

        float cell = Math.min(area.width() / cols, area.height() / rows);
        float left = area.left + (area.width() - cell * cols) / 2f;
        float top = area.top + (area.height() - cell * rows) / 2f;
        float dot = cell * 0.88f, rr = dot * 0.22f, off = (cell - dot) / 2f;
        Paint dp = new Paint(Paint.ANTI_ALIAS_FLAG);
        RectF r = new RectF();
        for (int day = 0; day < y.daysInYear; day++) {
            int col = day % cols, row = day / cols;
            float x = left + col * cell + off, yy = top + row * cell + off;
            r.set(x, yy, x + dot, yy + dot);
            dp.setColor(PhotoMath.dayColor(cells[day], day, y.dayIndex, p.track));
            if (day == y.dayIndex) {
                r.inset(-off, -off);
                c.drawRoundRect(r, rr, rr, dp);
                Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
                ring.setStyle(Paint.Style.STROKE);
                ring.setStrokeWidth(Math.max(1.2f * s, cell * 0.14f));
                ring.setColor(p.today);
                c.drawRoundRect(r, rr, rr, ring);
            } else {
                c.drawRoundRect(r, rr, rr, dp);
            }
        }
        return true;
    }

    private static boolean fitsGrid(int n, RectF area, float s) {
        if (area.width() <= 0 || area.height() <= 0) return false;
        int[] g = PhotoMath.grid(n, area.width(), area.height());
        return Math.min(area.width() / g[0], area.height() / g[1]) >= 2.5f * s;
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
            knob(c, knobX, area.centerY(), Math.min(area.height() * 0.5f + 3 * s, 13 * s), s, p);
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
        return gradientTextAt(c, t, right, baseline, size, p, done, Paint.Align.RIGHT);
    }

    private static float gradientTextAt(Canvas c, String t, float x, float baseline, float size, Pal p,
                                        boolean done, Paint.Align al) {
        Paint pp = new Paint(Paint.ANTI_ALIAS_FLAG);
        pp.setTypeface(BOLD);
        pp.setTextSize(size);
        pp.setTextAlign(al);
        float w = pp.measureText(t);
        float x0 = al == Paint.Align.RIGHT ? x - w : (al == Paint.Align.CENTER ? x - w / 2f : x);
        if (done) {
            pp.setColor(p.done);
        } else {
            pp.setShader(new LinearGradient(x0, 0, x0 + w, 0, p.a1, p.a2, Shader.TileMode.CLAMP));
        }
        c.drawText(t, x, baseline, pp);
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
