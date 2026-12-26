package com.jiwon.cardwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

/**
 * 홈화면 위젯(4×2) — 카드 3장과 합계의 이번 달 실적 현황을 보여 준다.
 *
 * <p>RemoteViews에서 확실히 지원되는 View(LinearLayout, FrameLayout, TextView, ProgressBar)만
 * 사용해 어떤 런처에서도 로드 실패가 없도록 했다. 위젯을 탭하면 MainActivity가 열린다.</p>
 */
public class CardWidgetProvider extends AppWidgetProvider {

    /** 카드별 리소스 id 묶음 (인덱스 0=우리, 1=롯데, 2=하나) */
    private static final int[] ID_NAME = {
            R.id.w_name1, R.id.w_name2, R.id.w_name3
    };
    private static final int[] ID_AMOUNT = {
            R.id.w_amount1, R.id.w_amount2, R.id.w_amount3
    };
    private static final int[] ID_BADGE_LEFT = {
            R.id.w_badge1_left, R.id.w_badge2_left, R.id.w_badge3_left
    };
    private static final int[] ID_BADGE_DONE = {
            R.id.w_badge1_done, R.id.w_badge2_done, R.id.w_badge3_done
    };
    private static final int[] ID_BAR_NORMAL = {
            R.id.w_bar1_n, R.id.w_bar2_n, R.id.w_bar3_n
    };
    private static final int[] ID_BAR_DONE = {
            R.id.w_bar1_d, R.id.w_bar2_d, R.id.w_bar3_d
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (appWidgetIds != null && appWidgetIds.length > 0) {
            RemoteViews views = buildWidgetViews(context);
            for (int appWidgetId : appWidgetIds) {
                appWidgetManager.updateAppWidget(appWidgetId, views);
            }
        } else {
            updateAllWidgets(context);
        }
    }

    /** 홈화면에 놓인 이 위젯 모두를 지금 데이터로 다시 그린다. (앱에서 저장할 때 호출) */
    public static void updateAllWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, CardWidgetProvider.class));
        if (ids == null || ids.length == 0) return;
        RemoteViews views = buildWidgetViews(context);
        for (int id : ids) {
            manager.updateAppWidget(id, views);
        }
    }

    /** 현재 저장된 데이터로 위젯 RemoteViews를 만든다. */
    static RemoteViews buildWidgetViews(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_card);

        // 헤더 — 제목/기준월·출처
        views.setTextViewText(R.id.w_title, context.getString(R.string.widget_title));
        views.setTextViewText(R.id.w_meta, CardStore.getMonth(context) + " · " + CardStore.sourceLabelShort(context));

        long totalSpent = 0L;
        long totalTarget = 0L;

        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            long spent = CardStore.getSpent(context, i);
            long target = CardStore.getTarget(context, i);
            long remain = Math.max(0L, target - spent);
            int percent = CardStore.percent(spent, target);
            boolean achieved = target > 0L && spent >= target;

            totalSpent += spent;
            totalTarget += target;

            views.setTextViewText(ID_NAME[i], CardStore.getName(i));
            views.setTextViewText(ID_AMOUNT[i],
                    CardStore.formatNumber(spent) + " / " + CardStore.formatNumber(target));

            views.setProgressBar(ID_BAR_NORMAL[i], 100, percent, false);
            views.setProgressBar(ID_BAR_DONE[i], 100, percent, false);

            if (achieved) {
                views.setTextViewText(ID_BADGE_DONE[i], "달성");
                views.setViewVisibility(ID_BADGE_DONE[i], View.VISIBLE);
                views.setViewVisibility(ID_BADGE_LEFT[i], View.GONE);
                views.setViewVisibility(ID_BAR_DONE[i], View.VISIBLE);
                views.setViewVisibility(ID_BAR_NORMAL[i], View.GONE);
            } else {
                views.setTextViewText(ID_BADGE_LEFT[i], CardStore.formatNumber(remain) + " 남음");
                views.setViewVisibility(ID_BADGE_LEFT[i], View.VISIBLE);
                views.setViewVisibility(ID_BADGE_DONE[i], View.GONE);
                views.setViewVisibility(ID_BAR_NORMAL[i], View.VISIBLE);
                views.setViewVisibility(ID_BAR_DONE[i], View.GONE);
            }
        }

        // 합계 행
        long totalRemain = Math.max(0L, totalTarget - totalSpent);
        int totalPercent = CardStore.percent(totalSpent, totalTarget);
        boolean totalAchieved = totalTarget > 0L && totalSpent >= totalTarget;

        views.setTextViewText(R.id.w_total_amount,
                CardStore.formatNumber(totalSpent) + " / " + CardStore.formatNumber(totalTarget));
        views.setProgressBar(R.id.w_total_bar_n, 100, totalPercent, false);
        views.setProgressBar(R.id.w_total_bar_d, 100, totalPercent, false);

        if (totalAchieved) {
            views.setTextViewText(R.id.w_total_badge_done, "달성");
            views.setViewVisibility(R.id.w_total_badge_done, View.VISIBLE);
            views.setViewVisibility(R.id.w_total_badge_left, View.GONE);
            views.setViewVisibility(R.id.w_total_bar_d, View.VISIBLE);
            views.setViewVisibility(R.id.w_total_bar_n, View.GONE);
        } else {
            views.setTextViewText(R.id.w_total_badge_left, CardStore.formatNumber(totalRemain) + " 남음");
            views.setViewVisibility(R.id.w_total_badge_left, View.VISIBLE);
            views.setViewVisibility(R.id.w_total_badge_done, View.GONE);
            views.setViewVisibility(R.id.w_total_bar_n, View.VISIBLE);
            views.setViewVisibility(R.id.w_total_bar_d, View.GONE);
        }

        // 위젯을 탭하면 메인 앱(MainActivity)을 연다.
        Intent intent = new Intent(context, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent, flags);
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent);

        return views;
    }
}
