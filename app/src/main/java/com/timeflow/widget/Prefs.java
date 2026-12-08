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

    static void setStart(Context c, int v) { sp(c).edit().putInt("start", v).apply(); }
    static void setEnd(Context c, int v) { sp(c).edit().putInt("end", v).apply(); }
    static void setShowLunch(Context c, boolean v) { sp(c).edit().putBoolean("lunch", v).apply(); }
    static void setWeekendOff(Context c, boolean v) { sp(c).edit().putBoolean("weekendOff", v).apply(); }
}
