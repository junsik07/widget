package com.timeflow.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.RemoteViews;

import java.util.Calendar;

/** 두 위젯을 그려서 홈 화면에 반영하는 공용 로직 */
final class Widgets {
    private Widgets() {}

    static void updateAll(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        for (int id : m.getAppWidgetIds(new ComponentName(ctx, DayWidgetProvider.class))) {
            render(ctx, m, id, false);
        }
        for (int id : m.getAppWidgetIds(new ComponentName(ctx, YearWidgetProvider.class))) {
            render(ctx, m, id, true);
        }
    }

    static int count(Context ctx) {
        AppWidgetManager m = AppWidgetManager.getInstance(ctx);
        return m.getAppWidgetIds(new ComponentName(ctx, DayWidgetProvider.class)).length
                + m.getAppWidgetIds(new ComponentName(ctx, YearWidgetProvider.class)).length;
    }

    static void render(Context ctx, AppWidgetManager m, int id, boolean year) {
        // 현재 위젯 크기(dp). 세로 화면: 너비=MIN_WIDTH, 높이=MAX_HEIGHT
        Bundle o = m.getAppWidgetOptions(id);
        boolean land = ctx.getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        int w = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                : AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        int h = o.getInt(land ? AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                : AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        if (w <= 0) w = 320;
        if (h <= 0) h = 160;

        Calendar now = Calendar.getInstance();
        Bitmap bmp = year ? Renderer.year(ctx, w, h, now) : Renderer.day(ctx, w, h, now);

        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_image);
        rv.setImageViewBitmap(R.id.img, bmp);
        rv.setContentDescription(R.id.img,
                year ? Renderer.yearSummary(now) : Renderer.daySummary(ctx, now));

        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(ctx, year ? 2 : 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        rv.setOnClickPendingIntent(R.id.root, pi);

        m.updateAppWidget(id, rv);
    }
}
