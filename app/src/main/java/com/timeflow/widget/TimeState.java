package com.timeflow.widget;

import java.util.Calendar;
import java.util.Locale;

/** 하루(근무시간)와 1년의 진행 상태 계산. 그리기 코드와 분리해 둡니다. */
final class TimeState {
    private TimeState() {}

    // ---------- 하루 ----------
    static final int BEFORE = 0, WORK = 1, AFTER = 2, WEEKEND = 3;

    static final class Day {
        int state;
        float nowMin;      // 자정부터 지난 분 (소수 포함)
        int start, end;    // 분
        float progress;    // 0..1
        int remainMin;     // 상태에 따라 출근까지 / 퇴근까지 남은 분
    }

    static Day day(Calendar now, int start, int end, boolean weekendOff) {
        Day d = new Day();
        d.start = start;
        d.end = end;
        d.nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                + now.get(Calendar.SECOND) / 60f;
        int dow = now.get(Calendar.DAY_OF_WEEK);
        boolean weekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;

        if (weekendOff && weekend) {
            d.state = WEEKEND;
            d.progress = 0f;
        } else if (d.nowMin < start) {
            d.state = BEFORE;
            d.progress = 0f;
            d.remainMin = (int) Math.ceil(start - d.nowMin);
        } else if (d.nowMin >= end) {
            d.state = AFTER;
            d.progress = 1f;
        } else {
            d.state = WORK;
            d.progress = (d.nowMin - start) / (float) (end - start);
            d.remainMin = (int) Math.ceil(end - d.nowMin);
        }
        return d;
    }

    /** 정시 기준으로 나눈 구간 경계(분). 예: 9:00~18:00 → 9,10,...,18 */
    static int[] hourBoundaries(int start, int end) {
        int first = (start / 60 + 1) * 60;
        int n = 2;
        for (int t = first; t < end; t += 60) n++;
        int[] b = new int[n];
        b[0] = start;
        int i = 1;
        for (int t = first; t < end; t += 60) b[i++] = t;
        b[n - 1] = end;
        return b;
    }

    // ---------- 1년 ----------
    static final class Year {
        int year;
        int daysInYear;
        int dayIndex;          // 0부터 (1월 1일 = 0)
        float progress;        // 0..1 (오늘 지난 시간까지 반영)
        int remainDays;        // 오늘 제외 남은 날
        int week;
        int month;             // 0..11
        int jan1Offset;        // 1월 1일 요일 (일=0)
        int[] monthStartDoy = new int[12]; // 각 달 1일의 dayIndex
        int[] monthDays = new int[12];
    }

    static Year year(Calendar now) {
        Year y = new Year();
        y.year = now.get(Calendar.YEAR);
        y.daysInYear = now.getActualMaximum(Calendar.DAY_OF_YEAR);
        y.dayIndex = now.get(Calendar.DAY_OF_YEAR) - 1;
        float dayFrac = (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)) / 1440f;
        y.progress = (y.dayIndex + dayFrac) / y.daysInYear;
        y.remainDays = y.daysInYear - y.dayIndex - 1;
        y.month = now.get(Calendar.MONTH);

        Calendar c = (Calendar) now.clone();
        c.set(y.year, Calendar.JANUARY, 1, 0, 0, 0);
        y.jan1Offset = c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY;
        // 그리드의 열 번호와 같은 기준(일요일 시작)으로 주차 계산 → 12월 말에 "1주차"가 되는 문제 방지
        y.week = (y.jan1Offset + y.dayIndex) / 7 + 1;
        for (int m = 0; m < 12; m++) {
            c.set(y.year, m, 1, 0, 0, 0);
            y.monthStartDoy[m] = c.get(Calendar.DAY_OF_YEAR) - 1;
            y.monthDays[m] = c.getActualMaximum(Calendar.DAY_OF_MONTH);
        }
        return y;
    }

    // ---------- 표시용 문자열 ----------
    static String hm(int min) {
        return String.format(Locale.KOREA, "%02d:%02d", (min / 60) % 24, min % 60);
    }

    static String duration(int min) {
        int h = min / 60, m = min % 60;
        if (h == 0) return m + "분";
        if (m == 0) return h + "시간";
        return h + "시간 " + m + "분";
    }
}
