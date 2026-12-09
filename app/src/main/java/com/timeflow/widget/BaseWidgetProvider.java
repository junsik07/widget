package com.timeflow.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

abstract class BaseWidgetProvider extends AppWidgetProvider {
    abstract boolean isYear();

    @Override
    public void onUpdate(Context ctx, AppWidgetManager m, int[] ids) {
        TickReceiver.schedule(ctx); // 끊긴 갱신 사슬도 여기서 다시 이어짐 (최소 30분마다 호출)
        for (int id : ids) {
            try {
                Widgets.render(ctx, m, id, isYear());
            } catch (Throwable t) {
                android.util.Log.e("TimeFlow", "render failed", t);
            }
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context ctx, AppWidgetManager m, int id, Bundle opts) {
        // 위젯 크기를 바꾸면 그 크기에 맞춰 다시 그림
        Widgets.render(ctx, m, id, isYear());
    }

    @Override
    public void onEnabled(Context ctx) {
        TickReceiver.schedule(ctx);
    }

    @Override
    public void onDisabled(Context ctx) {
        if (Widgets.count(ctx) == 0) TickReceiver.cancel(ctx);
    }
}
