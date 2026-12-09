package com.timeflow.widget;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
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
    private TextView startValue, endValue, statusText, batteryBtn, photoBtn;
    private LinearLayout yearSeg;
    private static final int REQ_PHOTO = 7;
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
        col.addView(label("흐름 모양"));
        col.addView(segmented(Renderer.STYLE_NAMES, Prefs.dayStyle(this), i -> {
            Prefs.setDayStyle(this, i);
            onSettingsChanged();
        }));
        col.addView(button("홈 화면에 추가", v -> pin(DayWidgetProvider.class)));

        // 위젯 2
        col.addView(section("올해 흐름"));
        yearPreview = preview();
        col.addView(yearPreview);
        col.addView(label("표시 방식"));
        yearSeg = segmented(new String[]{"점", "사진"}, Prefs.yearStyle(this), i -> {
            if (i == 1 && !PhotoStore.has(this)) {
                pickPhoto();            // 사진이 없으면 먼저 고르기 (고른 뒤 사진 모드로 전환)
                selectSeg(yearSeg, 0);
                return;
            }
            Prefs.setYearStyle(this, i);
            onSettingsChanged();
        });
        col.addView(yearSeg);
        photoBtn = button("사진 고르기", v -> pickPhoto());
        col.addView(photoBtn);
        TextView photoHint = tv("사진에서 얼굴이나 눈에 띄는 주인공 부분을 찾아 365개 픽셀로 만들어요. "
                + "하루가 지날 때마다 한 칸씩 색이 채워져요.", 12.5f, cSub, false);
        photoHint.setPadding(px(4), px(8), px(4), 0);
        col.addView(photoHint);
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

        // 자동 갱신 상태
        col.addView(section("자동 갱신 상태"));
        LinearLayout st = card();
        statusText = tv("", 14, cText, false);
        statusText.setLineSpacing(px(3), 1f);
        statusText.setPadding(0, px(12), 0, px(4));
        st.addView(statusText);
        batteryBtn = button("배터리 제한 해제하기", v -> askBatteryExemption());
        ((LinearLayout.LayoutParams) batteryBtn.getLayoutParams()).bottomMargin = px(12);
        st.addView(batteryBtn);
        col.addView(st);

        TextView tip = tv("· 위젯은 앱을 열지 않아도 1분마다 갱신됩니다.\n"
                + "· 위젯을 길게 눌러 크기를 조절할 수 있어요.\n"
                + "· 앱을 닫고 몇 분 뒤 다시 열어 '마지막 자동 갱신' 시각이 최근이면 정상이에요.",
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
        TickReceiver.schedule(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
    }

    // ---------------------------------------------------------------- 동작
    private boolean batteryExempt() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void askBatteryExemption() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private void refreshStatus() {
        long last = Prefs.lastAuto(this);
        String lastStr;
        if (last == 0) {
            lastStr = "아직 없음 (앱을 닫고 1~2분 기다려 보세요)";
        } else {
            long ago = (System.currentTimeMillis() - last) / 60_000L;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(last);
            lastStr = TimeState.hm(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE))
                    + (ago <= 0 ? " (방금)" : " (" + ago + "분 전)");
        }
        boolean ok = batteryExempt();
        statusText.setText("마지막 자동 갱신: " + lastStr
                + "\n배터리 제한: " + (ok ? "해제됨 ✓" : "켜져 있음 — 위젯이 멈출 수 있어요")
                + "\n정확한 알람: " + (TickReceiver.canExact(this) ? "사용 가능 ✓" : "사용 불가 (근사치로 갱신)"));
        batteryBtn.setVisibility(ok ? View.GONE : View.VISIBLE);
    }

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            startActivityForResult(i, REQ_PHOTO);
        } catch (Exception e) {
            startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), REQ_PHOTO);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        Toast.makeText(this, "사진에서 주인공을 찾는 중…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String msg;
            try {
                PhotoStore.importPhoto(getApplicationContext(), uri);
                Prefs.setYearStyle(this, 1);
                msg = "사진을 적용했어요";
            } catch (Exception e) {
                msg = "사진을 불러오지 못했어요";
            }
            final String m = msg;
            runOnUiThread(() -> {
                Toast.makeText(this, m, Toast.LENGTH_SHORT).show();
                selectSeg(yearSeg, Prefs.yearStyle(this));
                onSettingsChanged();
            });
        }).start();
    }

    private void refreshPreviews() {
        Calendar now = Calendar.getInstance();
        dayPreview.setImageBitmap(Renderer.day(this, PREVIEW_W, PREVIEW_H, now));
        yearPreview.setImageBitmap(Renderer.year(this, PREVIEW_W, PREVIEW_H, now));
        refreshStatus();
        photoBtn.setVisibility(Prefs.yearStyle(this) == 1 ? View.VISIBLE : View.GONE);
        photoBtn.setText(PhotoStore.has(this) ? "다른 사진 고르기" : "사진 고르기");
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

    private TextView label(String t) {
        TextView v = tv(t, 13, cSub, false);
        v.setPadding(px(4), px(14), 0, px(6));
        return v;
    }

    interface OnPick { void on(int index); }

    /** One UI 느낌의 분할 선택 버튼 */
    private LinearLayout segmented(String[] names, int selected, OnPick cb) {
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Renderer.isNight(this) ? 0xFF2A2B31 : 0xFFE6E8EE);
        bg.setCornerRadius(px(22));
        seg.setBackground(bg);
        seg.setPadding(px(4), px(4), px(4), px(4));
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView t = tv(names[i], 14, cText, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, px(9), 0, px(9));
            t.setOnClickListener(v -> {
                selectSeg(seg, idx);
                cb.on(idx);
            });
            seg.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        selectSeg(seg, selected);
        return seg;
    }

    private void selectSeg(LinearLayout seg, int sel) {
        for (int i = 0; i < seg.getChildCount(); i++) {
            TextView t = (TextView) seg.getChildAt(i);
            if (i == sel) {
                GradientDrawable on = new GradientDrawable();
                on.setColor(cCard);
                on.setCornerRadius(px(18));
                t.setBackground(on);
                t.setTextColor(cAccent);
            } else {
                t.setBackground(null);
                t.setTextColor(cSub);
            }
        }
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
