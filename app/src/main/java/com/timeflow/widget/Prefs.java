package com.timeflow.widget;

import android.content.Context;
import android.content.SharedPreferences;

/** 사용자 설정: 출근/퇴근 시각(분 단위), 점심시간 표시, 주말 휴무. */
final class Prefs {
    private Prefs() {}

    static final int DEFAULT_START = 9 * 60;   // 09:00
    static final int DEFAULT_END = 18 * 60;    // 18:00
    static final int LUNCH_START = 12 * 60;    // 12:00
    static final int LUNCH_END = 13 * 60;      // 13:00

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("timeflow", Context.MODE_PRIVATE);
    }

    static int start(Context c) { return sp(c).getInt("start", DEFAULT_START); }
    static int end(Context c) { return sp(c).getInt("end", DEFAULT_END); }
    static boolean showLunch(Context c) { return sp(c).getBoolean("lunch", true); }
    static boolean weekendOff(Context c) { return sp(c).getBoolean("weekendOff", true); }

    /** 근무 위젯 모양: Renderer.STYLE_* */
    static int dayStyle(Context c) { return sp(c).getInt("dayStyle", 0); }
    static void setDayStyle(Context c, int v) { sp(c).edit().putInt("dayStyle", v).apply(); }

    /** 1년 위젯: 0 = 점, 1 = 사진 */
    static int yearStyle(Context c) { return sp(c).getInt("yearStyle", 0); }
    static void setYearStyle(Context c, int v) { sp(c).edit().putInt("yearStyle", v).apply(); }

    static long photoStamp(Context c) { return sp(c).getLong("photoStamp", 0L); }
    static float[] photoBox(Context c) {
        String v = sp(c).getString("photoBox", null);
        if (v == null) return new float[]{0.1f, 0.1f, 0.9f, 0.9f};
        String[] a = v.split(",");
        return new float[]{Float.parseFloat(a[0]), Float.parseFloat(a[1]), Float.parseFloat(a[2]), Float.parseFloat(a[3])};
    }
    static void setPhoto(Context c, float[] box, long stamp) {
        sp(c).edit().putString("photoBox", box[0] + "," + box[1] + "," + box[2] + "," + box[3])
                .putLong("photoStamp", stamp).apply();
    }

    /** 앱을 열지 않은 상태에서 마지막으로 자동 갱신된 시각(ms) */
    static long lastAuto(Context c) { return sp(c).getLong("lastAuto", 0L); }
    static void setLastAuto(Context c, long v) { sp(c).edit().putLong("lastAuto", v).apply(); }

    static void setStart(Context c, int v) { sp(c).edit().putInt("start", v).apply(); }
    static void setEnd(Context c, int v) { sp(c).edit().putInt("end", v).apply(); }
    static void setShowLunch(Context c, boolean v) { sp(c).edit().putBoolean("lunch", v).apply(); }
    static void setWeekendOff(Context c, boolean v) { sp(c).edit().putBoolean("weekendOff", v).apply(); }
}
