package com.timeflow.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

/**
 * 앱을 열지 않아도 매 분 위젯을 다시 그립니다.
 *
 * - 정확한 알람(setExact)을 써서 삼성 기기에서 알람이 몰아서 미뤄지거나 누락되는 것을 막습니다.
 *   (Android 13+는 USE_EXACT_ALARM 권한이 설치 시 자동 허용, 12는 SCHEDULE_EXACT_ALARM 기본 허용)
 * - 비-wakeup 알람이라 화면이 꺼져 있을 땐 쉬고, 화면을 켜는 즉시 밀린 갱신이 실행됩니다.
 * - 다음 알람을 "먼저" 예약한 뒤 그리기 때문에, 그리다가 오류가 나도 갱신 사슬이 끊기지 않습니다.
 * - 혹시 사슬이 끊겨도 위젯의 30분 주기 시스템 갱신(onUpdate)이 다시 이어 붙입니다.
 */
public class TickReceiver extends BroadcastReceiver {
    static final String ACTION_TICK = "com.timeflow.widget.TICK";
    private static final String TAG = "TimeFlow";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Widgets.count(ctx) == 0) {
            cancel(ctx);
            return;
        }
        schedule(ctx); // 먼저 다음 알람 예약
        try {
            Widgets.updateAll(ctx);
            Prefs.setLastAuto(ctx, System.currentTimeMillis());
        } catch (Throwable t) {
            Log.e(TAG, "widget update failed", t);
        }
    }

    private static PendingIntent pending(Context ctx) {
        Intent i = new Intent(ctx, TickReceiver.class).setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(ctx, 100, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static boolean canExact(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return false;
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms();
    }

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        long next = (now / 60_000L + 1) * 60_000L + 300; // 다음 분 정각 + 0.3초
        try {
            if (canExact(ctx)) {
                am.setExact(AlarmManager.RTC, next, pending(ctx));
            } else {
                am.setWindow(AlarmManager.RTC, next, 10_000L, pending(ctx));
            }
        } catch (SecurityException e) {
            am.setWindow(AlarmManager.RTC, next, 10_000L, pending(ctx));
        }
    }

    static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(ctx));
    }
}
