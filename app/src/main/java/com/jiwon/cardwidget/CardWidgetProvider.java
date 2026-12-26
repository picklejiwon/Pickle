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
 * 홈화면 위젯(4×2) — 카드 3장과 합계의 이번 달 실적 현황을 보여 준다. (v1.1: 반투명 글래스 스타일)
 *
 * <p>RemoteViews에서 확실히 지원되는 View(FrameLayout, LinearLayout, ImageView, TextView,
 * ProgressBar, View)만 사용해 어떤 런처에서도 로드 실패가 없도록 했다.
 * 위젯을 탭하면 MainActivity가 열린다.</p>
 *
 * <p>배경은 루트 FrameLayout 맨 뒤의 ImageView(widget_bg) 한 장이다. 테마(다크/라이트)에 따라
 * 둥근 사각형 드로어블(bg_widget_dark / bg_widget_light)을 바꿔 넣고, 투명도(0~100)는
 * ImageView.setImageAlpha(0~255)로 조절한다. 벡터 도형이라 리사이즈해도 모서리가 깨지지 않는다.</p>
 */
public class CardWidgetProvider extends AppWidgetProvider {

    // ---------------------------------------------------------------- 테마 색상 (ARGB)

    private static final int DARK_PRIMARY = 0xFFFFFFFF;   // 선명한 화이트
    private static final int DARK_SUB = 0xB8FFFFFF;       // 서브 (72% 화이트)
    private static final int DARK_AMBER = 0xFFFBBF24;     // 남은 금액
    private static final int DARK_EMERALD = 0xFF34D399;   // 달성
    private static final int DARK_DIVIDER = 0x22FFFFFF;   // 구분선 (13% 화이트)

    private static final int LIGHT_PRIMARY = 0xFF111214;  // 다크
    private static final int LIGHT_SUB = 0x99111214;      // 서브 (60% 다크)
    private static final int LIGHT_AMBER = 0xFFB45309;    // 남은 금액 (앰버 700)
    private static final int LIGHT_EMERALD = 0xFF059669;  // 달성 (에메랄드 600)
    private static final int LIGHT_DIVIDER = 0x18000000;  // 구분선 (9% 블랙)

    // ---------------------------------------------------------------- 뷰 id 묶음 (인덱스 0=우리, 1=롯데, 2=하나)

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
    private static final int[] ID_BAR_N_DARK = {
            R.id.w_bar1_n_dark, R.id.w_bar2_n_dark, R.id.w_bar3_n_dark
    };
    private static final int[] ID_BAR_N_LIGHT = {
            R.id.w_bar1_n_light, R.id.w_bar2_n_light, R.id.w_bar3_n_light
    };
    private static final int[] ID_BAR_D_DARK = {
            R.id.w_bar1_d_dark, R.id.w_bar2_d_dark, R.id.w_bar3_d_dark
    };
    private static final int[] ID_BAR_D_LIGHT = {
            R.id.w_bar1_d_light, R.id.w_bar2_d_light, R.id.w_bar3_d_light
    };

    // 합계 행 바 id
    private static final int TOTAL_BAR_N_DARK = R.id.w_total_bar_n_dark;
    private static final int TOTAL_BAR_N_LIGHT = R.id.w_total_bar_n_light;
    private static final int TOTAL_BAR_D_DARK = R.id.w_total_bar_d_dark;
    private static final int TOTAL_BAR_D_LIGHT = R.id.w_total_bar_d_light;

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

    /** 현재 저장된 데이터·테마·투명도로 위젯 RemoteViews를 만든다. */
    static RemoteViews buildWidgetViews(Context context) {
        boolean dark = !CardStore.THEME_LIGHT.equals(CardStore.getWidgetTheme(context));
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_card);

        // 1) 테마 — 배경 레이어·글자색·뱃지 배경
        applyTheme(views, dark);

        // 2) 투명도 — 배경 레이어 ImageView의 이미지 알파 (0~100 → 0~255)
        int alpha = CardStore.getWidgetAlpha(context);
        views.setInt(R.id.widget_bg, "setImageAlpha", Math.round(alpha * 255f / 100f));

        // 3) 헤더 — 제목/기준월·출처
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

            setRowBar(views, ID_BAR_N_DARK[i], ID_BAR_N_LIGHT[i], ID_BAR_D_DARK[i], ID_BAR_D_LIGHT[i],
                    percent, achieved, dark);

            if (achieved) {
                views.setTextViewText(ID_BADGE_DONE[i], "달성");
                views.setViewVisibility(ID_BADGE_DONE[i], View.VISIBLE);
                views.setViewVisibility(ID_BADGE_LEFT[i], View.GONE);
            } else {
                views.setTextViewText(ID_BADGE_LEFT[i], CardStore.formatNumber(remain) + " 남음");
                views.setViewVisibility(ID_BADGE_LEFT[i], View.VISIBLE);
                views.setViewVisibility(ID_BADGE_DONE[i], View.GONE);
            }
        }

        // 합계 행
        long totalRemain = Math.max(0L, totalTarget - totalSpent);
        int totalPercent = CardStore.percent(totalSpent, totalTarget);
        boolean totalAchieved = totalTarget > 0L && totalSpent >= totalTarget;

        views.setTextViewText(R.id.w_total_amount,
                CardStore.formatNumber(totalSpent) + " / " + CardStore.formatNumber(totalTarget));
        setRowBar(views, TOTAL_BAR_N_DARK, TOTAL_BAR_N_LIGHT, TOTAL_BAR_D_DARK, TOTAL_BAR_D_LIGHT,
                totalPercent, totalAchieved, dark);

        if (totalAchieved) {
            views.setTextViewText(R.id.w_total_badge_done, "달성");
            views.setViewVisibility(R.id.w_total_badge_done, View.VISIBLE);
            views.setViewVisibility(R.id.w_total_badge_left, View.GONE);
        } else {
            views.setTextViewText(R.id.w_total_badge_left, CardStore.formatNumber(totalRemain) + " 남음");
            views.setViewVisibility(R.id.w_total_badge_left, View.VISIBLE);
            views.setViewVisibility(R.id.w_total_badge_done, View.GONE);
        }

        // 위젯을 탭하면 메인 앱(MainActivity)을 연다.
        Intent intent = new Intent(context, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent, flags);
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent);

        return views;
    }

    /** 테마에 맞춰 배경 레이어·글자색·뱃지 배경을 바꿔 끼운다. */
    private static void applyTheme(RemoteViews views, boolean dark) {
        int primary = dark ? DARK_PRIMARY : LIGHT_PRIMARY;
        int sub = dark ? DARK_SUB : LIGHT_SUB;
        int amber = dark ? DARK_AMBER : LIGHT_AMBER;
        int emerald = dark ? DARK_EMERALD : LIGHT_EMERALD;

        views.setImageViewResource(R.id.widget_bg,
                dark ? R.drawable.bg_widget_dark : R.drawable.bg_widget_light);

        views.setTextColor(R.id.w_title, primary);
        views.setTextColor(R.id.w_meta, sub);

        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            views.setTextColor(ID_NAME[i], primary);
            views.setTextColor(ID_AMOUNT[i], sub);
            views.setTextColor(ID_BADGE_LEFT[i], amber);
            views.setTextColor(ID_BADGE_DONE[i], emerald);
            views.setInt(ID_BADGE_LEFT[i], "setBackgroundResource",
                    dark ? R.drawable.bg_badge_left_dark : R.drawable.bg_badge_left_light);
            views.setInt(ID_BADGE_DONE[i], "setBackgroundResource",
                    dark ? R.drawable.bg_badge_done_dark : R.drawable.bg_badge_done_light);
        }

        views.setTextColor(R.id.w_total_name, primary);
        views.setTextColor(R.id.w_total_amount, primary);
        views.setTextColor(R.id.w_total_badge_left, amber);
        views.setTextColor(R.id.w_total_badge_done, emerald);
        views.setInt(R.id.w_total_badge_left, "setBackgroundResource",
                dark ? R.drawable.bg_badge_left_dark : R.drawable.bg_badge_left_light);
        views.setInt(R.id.w_total_badge_done, "setBackgroundResource",
                dark ? R.drawable.bg_badge_done_dark : R.drawable.bg_badge_done_light);

        views.setInt(R.id.w_divider, "setBackgroundColor", dark ? DARK_DIVIDER : LIGHT_DIVIDER);
    }

    /**
     * 한 줄(카드 1장 또는 합계)의 게이지 바 4개를 갱신한다.
     * 테마(다크/라이트) × 상태(진행 중/달성) 조합마다 드로어블이 달라서 ProgressBar 4개를
     * 겹쳐 두고 하나만 VISIBLE로 보여 준다. (RemoteViews에서 가장 안전한 방식)
     */
    private static void setRowBar(RemoteViews views,
                                  int nDark, int nLight, int dDark, int dLight,
                                  int percent, boolean achieved, boolean dark) {
        views.setProgressBar(nDark, 100, percent, false);
        views.setProgressBar(nLight, 100, percent, false);
        views.setProgressBar(dDark, 100, percent, false);
        views.setProgressBar(dLight, 100, percent, false);

        views.setViewVisibility(nDark, (!achieved && dark) ? View.VISIBLE : View.GONE);
        views.setViewVisibility(nLight, (!achieved && !dark) ? View.VISIBLE : View.GONE);
        views.setViewVisibility(dDark, (achieved && dark) ? View.VISIBLE : View.GONE);
        views.setViewVisibility(dLight, (achieved && !dark) ? View.VISIBLE : View.GONE);
    }
}
