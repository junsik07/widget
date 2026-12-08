package com.timeflow.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 매 분 정각 무렵 위젯을 다시 그립니다.
 * 특수 권한이 필요 없는 비-wakeup 알람이라 화면이 꺼져 있을 땐 쉬고(배터리 절약),
 * 화면을 켜면 바로 최신 상태로 갱신됩니다.
 */
public class TickReceiver extends BroadcastReceiver {
    static final String ACTION_TICK = "com.timeflow.widget.TICK";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (Widgets.count(ctx) == 0) {
            cancel(ctx);
            return;
        }
        Widgets.updateAll(ctx);
        schedule(ctx);
    }

    private static PendingIntent pending(Context ctx) {
        Intent i = new Intent(ctx, TickReceiver.class).setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(ctx, 100, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long now = System.currentTimeMillis();
        long next = (now / 60_000L + 1) * 60_000L + 500; // 다음 분 + 0.5초
        am.setWindow(AlarmManager.RTC, next, 10_000L, pending(ctx));
    }

    static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(ctx));
    }
}
