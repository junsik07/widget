package com.timeflow.widget;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/** 앱 화면: 두 위젯 미리보기 + 홈 화면에 추가 버튼 + 근무시간 설정 */
public class MainActivity extends Activity {

    private static final int PREVIEW_W = 340, PREVIEW_H = 170;

    private ImageView dayPreview, yearPreview;
    private TextView startValue, endValue;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            refreshPreviews();
            handler.postDelayed(this, 15_000);
        }
    };

    private int cText, cSub, cCard, cAccent;
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        boolean night = Renderer.isNight(this);
        cText = night ? 0xFFF4F5F8 : 0xFF15171C;
        cSub = night ? 0xFF9AA0AC : 0xFF7A808C;
        cCard = night ? 0xFF1E1F24 : 0xFFFFFFFF;
        cAccent = 0xFF2F6BFF;

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = px(20);
        col.setPadding(p, px(28), p, px(32));

        // 제목 (One UI 스타일: 크고 여유 있게)
        TextView title = tv("시간흐름", 30, cText, true);
        title.setPadding(0, px(24), 0, px(4));
        col.addView(title);
        TextView desc = tv("하루와 1년이 얼마나 흘렀는지, 홈 화면에서 한눈에.", 14, cSub, false);
        desc.setPadding(0, 0, 0, px(20));
        col.addView(desc);

        // 위젯 1
        col.addView(section("오늘 근무 흐름"));
        dayPreview = preview();
        col.addView(dayPreview);
        col.addView(button("홈 화면에 추가", v -> pin(DayWidgetProvider.class)));

        // 위젯 2
        col.addView(section("올해 흐름"));
        yearPreview = preview();
        col.addView(yearPreview);
        col.addView(button("홈 화면에 추가", v -> pin(YearWidgetProvider.class)));

        // 설정
        col.addView(section("근무시간 설정"));
        LinearLayout settings = card();
        startValue = valueText();
        endValue = valueText();
        settings.addView(row("출근 시간", startValue, v -> pickTime(true)));
        settings.addView(divider());
        settings.addView(row("퇴근 시간", endValue, v -> pickTime(false)));
        settings.addView(divider());
        settings.addView(switchRow("점심시간(12–13시) 표시", Prefs.showLunch(this),
                checked -> { Prefs.setShowLunch(this, checked); onSettingsChanged(); }));
        settings.addView(divider());
        settings.addView(switchRow("주말은 쉬는 날로 표시", Prefs.weekendOff(this),
                checked -> { Prefs.setWeekendOff(this, checked); onSettingsChanged(); }));
        col.addView(settings);

        TextView tip = tv("· 위젯은 1분마다 갱신됩니다.\n"
                + "· 위젯을 길게 눌러 크기를 조절할 수 있어요.\n"
                + "· 갱신이 멈춘다면: 설정 > 애플리케이션 > 시간흐름 > 배터리 > '제한 없음'",
                12.5f, cSub, false);
        tip.setLineSpacing(px(4), 1f);
        tip.setPadding(px(4), px(16), px(4), 0);
        col.addView(tip);

        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        setContentView(sv);
        updateTimeLabels();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(ticker);
        Widgets.updateAll(this);
        if (Widgets.count(this) > 0) TickReceiver.schedule(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
    }

    // ---------------------------------------------------------------- 동작
    private void refreshPreviews() {
        Calendar now = Calendar.getInstance();
        dayPreview.setImageBitmap(Renderer.day(this, PREVIEW_W, PREVIEW_H, now));
        yearPreview.setImageBitmap(Renderer.year(this, PREVIEW_W, PREVIEW_H, now));
    }

    private void pin(Class<?> provider) {
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        if (m.isRequestPinAppWidgetSupported()) {
            m.requestPinAppWidget(new ComponentName(this, provider), null, null);
        } else {
            Toast.makeText(this, "홈 화면 빈 곳을 길게 누르고 > 위젯 > 시간흐름 에서 추가하세요",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void pickTime(boolean start) {
        int cur = start ? Prefs.start(this) : Prefs.end(this);
        new TimePickerDialog(this, (view, h, m) -> {
            int v = h * 60 + m;
            int other = start ? Prefs.end(this) : Prefs.start(this);
            if (start ? v >= other : v <= other) {
                Toast.makeText(this, "퇴근 시간은 출근 시간보다 늦어야 해요", Toast.LENGTH_SHORT).show();
                return;
            }
            if (start) Prefs.setStart(this, v); else Prefs.setEnd(this, v);
            onSettingsChanged();
        }, cur / 60, cur % 60, true).show();
    }

    private void onSettingsChanged() {
        updateTimeLabels();
        refreshPreviews();
        Widgets.updateAll(this);
    }

    private void updateTimeLabels() {
        startValue.setText(TimeState.hm(Prefs.start(this)));
        endValue.setText(TimeState.hm(Prefs.end(this)));
    }

    // ---------------------------------------------------------------- 뷰 빌더
    private int px(float v) { return Math.round(v * dp); }

    private TextView tv(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return v;
    }

    private TextView section(String t) {
        TextView v = tv(t, 15, cText, true);
        v.setPadding(px(4), px(18), 0, px(10));
        return v;
    }

    private ImageView preview() {
        ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return iv;
    }

    private TextView button(String t, View.OnClickListener l) {
        TextView b = tv(t, 15, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cAccent);
        bg.setCornerRadius(px(24));
        b.setBackground(bg);
        b.setPadding(0, px(13), 0, px(13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        b.setLayoutParams(lp);
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cCard);
        bg.setCornerRadius(px(24));
        c.setBackground(bg);
        c.setPadding(px(20), px(6), px(20), px(6));
        return c;
    }

    private TextView valueText() {
        return tv("", 16, cAccent, true);
    }

    private LinearLayout row(String label, TextView value, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(15), 0, px(15));
        TextView lt = tv(label, 16, cText, false);
        r.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(value);
        r.setClickable(true);
        r.setOnClickListener(l);
        return r;
    }

    interface OnChecked { void on(boolean checked); }

    private LinearLayout switchRow(String label, boolean checked, OnChecked cb) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(10), 0, px(10));
        TextView lt = tv(label, 16, cText, false);
        r.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((b, c) -> cb.on(c));
        r.addView(sw);
        return r;
    }

    private View divider() {
        View d = new View(this);
        d.setBackgroundColor(Renderer.isNight(this) ? 0xFF2E3038 : 0xFFEEF0F3);
        d.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(0.7f))));
        return d;
    }
}
