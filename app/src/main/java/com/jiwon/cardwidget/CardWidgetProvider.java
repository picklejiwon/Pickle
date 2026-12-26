package com.jiwon.cardwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

/**
 * 홈화면 위젯(기본 4×2, 리사이즈 가능) — v1.2 시안 3 · 큰 히어로 강조형 + v1.3 컴팩트(2×2) 자동 전환.
 *
 * <p>위에서 아래로:</p>
 * <ol>
 *   <li><b>히어로 섹션</b> — 좌상단 `지금 쿠팡 결제 카드`, 우상단 알약(`{N}순위 진행중` 파랑 /
 *       `전부 달성` 초록), 큰 카드명(첫 미달성 카드명, 전부 달성 시 전환 카드명),
 *       보조 문구(`{N}만 원 더 쓰면 달성` / `실적 전부 달성`), 굵은 진행률 바(파랑 / 전부 달성 초록)</li>
 *   <li><b>구분선</b> (은은한 반투명 1dp)</li>
 *   <li><b>전체 순서 목록</b> — `전체 순서 · 전환: {전환카드명}` + 3줄
 *       (`1. 우리카드` | 게이지 바 | `18 / 30만` | `추천`/`달성`/`대기`)</li>
 * </ol>
 *
 * <p>3장 전부 달성 상태에서는 히어로 패널에 은은한 초록 틴트 + 초록 테두리(w_hero_tint)가 켜지고
 * 라벨·카드명·보조 문구·히어로 바·알약이 초록 계열로 바뀐다.</p>
 *
 * <p>v1.3 — <b>가로로 좁아지면 컴팩트(2×2) 모드로 자동 전환</b>:
 * 위젯 옵션 {@link AppWidgetManager#OPTION_APPWIDGET_MIN_WIDTH}가 230dp 미만이면(손가락으로 2칸까지
 * 줄였을 때 등) {@code widget_card_compact} 레이아웃을 쓴다. 디자인 톤(글래스 배경·히어로·구분선·3줄 목록)은
 * 그대로 두고 글자·여백만 줄이며, 라벨 `지금 쿠팡` · 알약 `1순위`/`완료` · 보조 `12만 남음` ·
 * 소제목 `전환: {전환카드명}` · 목록 `우리` | 바 | `18/30만` | `추천`/`달성`/`대기`로 바꾼다.
 * 130dp 미만으로 더 좁아지면 목록의 상태 글자만 숨기고 바·금액 색으로 구분한다.
 * 리사이즈는 {@link #onAppWidgetOptionsChanged}로 즉시 다시 그린다.</p>
 *
 * <p>RemoteViews에서 확실히 지원되는 View(FrameLayout, LinearLayout, ImageView, TextView,
 * ProgressBar)만 사용한다. 텍스트 색·바 색은 테마(다크/라이트)에 맞춰 colors.xml의 리소스에서
 * 골라 넣고, 게이지 바는 색×테마 조합마다 ProgressBar를 겹쳐 두고 하나만 VISIBLE로 보여 준다.
 * 위젯을 탭하면 MainActivity가 열린다.</p>
 */
public class CardWidgetProvider extends AppWidgetProvider {

    /** 가로 폭이 이 값(dip) 미만이면 컴팩트(2×2) 레이아웃으로 자동 전환한다. */
    static final int COMPACT_WIDTH_THRESHOLD_DP = 230;
    /** 이보다 더 좁으면(110~129dp) 목록의 상태 글자를 숨기고 바·금액 색으로만 구분한다. */
    static final int ULTRA_NARROW_THRESHOLD_DP = 130;

    // ---------------------------------------------------------------- 게이지 바 상태

    private static final int STATE_BLUE = 0;   // 추천 (파랑)
    private static final int STATE_GREEN = 1;  // 달성 (초록)
    private static final int STATE_GREY = 2;   // 대기 (그레이)

    // ---------------------------------------------------------------- 뷰 id 묶음 (인덱스 0=우리, 1=롯데, 2=하나)

    private static final int[] ID_ROW_NAME = {
            R.id.w_row1_name, R.id.w_row2_name, R.id.w_row3_name
    };
    private static final int[] ID_ROW_AMOUNT = {
            R.id.w_row1_amount, R.id.w_row2_amount, R.id.w_row3_amount
    };
    private static final int[] ID_ROW_STATUS = {
            R.id.w_row1_status, R.id.w_row2_status, R.id.w_row3_status
    };
    /** 각 행의 게이지 바 6개: [blue_dark, blue_light, green_dark, green_light, grey_dark, grey_light] */
    private static final int[][] ID_ROW_BAR = {
            {R.id.w_row1_bar_blue_dark, R.id.w_row1_bar_blue_light,
                    R.id.w_row1_bar_green_dark, R.id.w_row1_bar_green_light,
                    R.id.w_row1_bar_grey_dark, R.id.w_row1_bar_grey_light},
            {R.id.w_row2_bar_blue_dark, R.id.w_row2_bar_blue_light,
                    R.id.w_row2_bar_green_dark, R.id.w_row2_bar_green_light,
                    R.id.w_row2_bar_grey_dark, R.id.w_row2_bar_grey_light},
            {R.id.w_row3_bar_blue_dark, R.id.w_row3_bar_blue_light,
                    R.id.w_row3_bar_green_dark, R.id.w_row3_bar_green_light,
                    R.id.w_row3_bar_grey_dark, R.id.w_row3_bar_grey_light}
    };
    /** 히어로 바 4개: [blue_dark, blue_light, green_dark, green_light] */
    private static final int[] ID_HERO_BAR = {
            R.id.w_hero_bar_blue_dark, R.id.w_hero_bar_blue_light,
            R.id.w_hero_bar_green_dark, R.id.w_hero_bar_green_light
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (appWidgetManager == null) return;
        if (appWidgetIds != null && appWidgetIds.length > 0) {
            for (int appWidgetId : appWidgetIds) {
                appWidgetManager.updateAppWidget(appWidgetId,
                        buildWidgetViews(context, readMinWidth(appWidgetManager, appWidgetId)));
            }
        } else {
            updateAllWidgets(context);
        }
    }

    /**
     * v1.3: 위젯을 손가락으로 리사이즈하면(4×2 ↔ 2×2 등) 새 폭으로 즉시 다시 그린다.
     * 가로 폭이 230dp 미만이면 컴팩트 레이아웃, 아니면 기존 4×2 레이아웃.
     */
    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);
        if (appWidgetManager == null) return;
        int minWidth = newOptions == null
                ? 0
                : newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        appWidgetManager.updateAppWidget(appWidgetId, buildWidgetViews(context, minWidth));
    }

    /** 홈화면에 놓인 이 위젯 모두를 지금 데이터로 다시 그린다. (앱에서 저장할 때·탭으로 앱이 열릴 때 호출)
     *  위젯마다 현재 폭이 달라 컴팩트/4×2를 각각 골라 그린다. */
    public static void updateAllWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, CardWidgetProvider.class));
        if (ids == null || ids.length == 0) return;
        for (int id : ids) {
            manager.updateAppWidget(id, buildWidgetViews(context, readMinWidth(manager, id)));
        }
    }

    /** 위젯 옵션의 최소 가로 폭(dip)을 읽는다. 옵션이 없으면 0(넓은 모드로 간주). */
    private static int readMinWidth(AppWidgetManager manager, int appWidgetId) {
        try {
            Bundle options = manager.getAppWidgetOptions(appWidgetId);
            if (options != null) {
                return options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
            }
        } catch (Exception ignored) {
            // 옵션을 읽지 못하면 기본(넓은) 레이아웃으로 그린다.
        }
        return 0;
    }

    /** 가로 폭(dip)이 230dp 미만이면 컴팩트(2×2) 레이아웃 */
    static boolean isCompactWidth(int minWidthDp) {
        return minWidthDp > 0 && minWidthDp < COMPACT_WIDTH_THRESHOLD_DP;
    }

    /** 컴팩트 중에서도 130dp 미만이면 상태 글자를 숨긴다 */
    static boolean isUltraNarrowWidth(int minWidthDp) {
        return minWidthDp > 0 && minWidthDp < ULTRA_NARROW_THRESHOLD_DP;
    }

    /** 폭(dip)에 맞는 레이아웃 리소스: 좁으면 컴팩트, 넓거나 미확인이면 기존 4×2 */
    static int layoutForWidth(int minWidthDp) {
        return isCompactWidth(minWidthDp) ? R.layout.widget_card_compact : R.layout.widget_card;
    }

    static RemoteViews buildWidgetViews(Context context) {
        return buildWidgetViews(context, 0);
    }

    /** 현재 저장된 데이터·테마·투명도·전환 카드 이름과 위젯 폭으로 RemoteViews를 만든다. */
    static RemoteViews buildWidgetViews(Context context, int minWidthDp) {
        boolean compact = isCompactWidth(minWidthDp);
        boolean ultraNarrow = isUltraNarrowWidth(minWidthDp);
        boolean dark = !CardStore.THEME_LIGHT.equals(CardStore.getWidgetTheme(context));
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutForWidth(minWidthDp));

        // 1) 테마 — 배경 레이어·기본 글자색·구분선
        applyTheme(context, views, dark);

        // 2) 투명도 — 배경 레이어 ImageView의 이미지 알파 (0~100 → 0~255)
        int alpha = CardStore.getWidgetAlpha(context);
        views.setInt(R.id.widget_bg, "setImageAlpha", Math.round(alpha * 255f / 100f));

        // 3) 데이터 — 카드 3장 + 달성 후 전환 카드 이름
        long[] spent = new long[CardStore.CARD_COUNT];
        long[] target = new long[CardStore.CARD_COUNT];
        String[] names = new String[CardStore.CARD_COUNT];
        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            spent[i] = CardStore.getSpent(context, i);
            target[i] = CardStore.getTarget(context, i);
            names[i] = CardStore.getName(i);
        }
        String transition = CardStore.getTransitionCard(context);
        boolean allDone = CardPlan.isAllDone(spent, target);

        // 4) 히어로 섹션 — "지금 쿠팡 결제 카드" (컴팩트: "지금 쿠팡")
        views.setTextViewText(R.id.w_hero_label,
                context.getString(compact ? R.string.widget_hero_label_compact : R.string.widget_hero_label));
        views.setTextColor(R.id.w_hero_label, heroLabelColor(context, dark, allDone));

        // 우측 알약: "{N}순위 진행중" (파랑) / "전부 달성" (초록) — 컴팩트: "1순위" / "완료"
        views.setTextViewText(R.id.w_hero_pill,
                compact ? CardPlan.miniPillText(spent, target) : CardPlan.badgeText(spent, target));
        views.setTextColor(R.id.w_hero_pill, context.getColor(R.color.on_hero));
        views.setInt(R.id.w_hero_pill, "setBackgroundResource",
                allDone ? R.drawable.bg_pill_green : R.drawable.bg_pill_blue);

        // 큰 카드명 + 보조 문구 (컴팩트: "12만 남음" / "전부 달성")
        views.setTextViewText(R.id.w_hero_name, CardPlan.heroName(spent, target, names, transition));
        views.setTextColor(R.id.w_hero_name, heroNameColor(context, dark, allDone));
        views.setTextViewText(R.id.w_hero_sub,
                compact ? CardPlan.miniRemainText(spent, target) : CardPlan.heroSubText(spent, target));
        views.setTextColor(R.id.w_hero_sub, heroSubColor(context, dark, allDone));

        // 전부 달성 강조: 은은한 초록 틴트 + 초록 테두리 패널
        if (allDone) {
            views.setViewVisibility(R.id.w_hero_tint, View.VISIBLE);
            views.setImageViewResource(R.id.w_hero_tint,
                    dark ? R.drawable.bg_hero_done_dark : R.drawable.bg_hero_done_light);
        } else {
            views.setViewVisibility(R.id.w_hero_tint, View.GONE);
        }

        // 굵은 히어로 진행률 바 (미달성: 파랑 / 전부 달성: 초록 100%)
        setHeroBar(views, CardPlan.heroPercent(spent, target),
                allDone ? STATE_GREEN : STATE_BLUE, dark);

        // 5) 전체 순서 목록 — "전체 순서 · 전환: {전환카드명}" (컴팩트: "전체 순서 · {전환카드명}")
        views.setTextViewText(R.id.w_order_title,
                compact ? CardPlan.orderTitleCompact(transition) : CardPlan.orderTitle(transition));
        CardPlan.Status[] statuses = CardPlan.statuses(spent, target);
        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            // 컴팩트: "우리" / "18/30만" / 상태 글자(아주 좁으면 숨김 + 바·금액 색으로 구분)
            views.setTextViewText(ID_ROW_NAME[i],
                    compact ? CardPlan.shortName(names[i]) : CardPlan.rowName(i, names[i]));
            views.setTextViewText(ID_ROW_AMOUNT[i],
                    compact ? CardPlan.miniAmountText(spent[i], target[i])
                            : CardPlan.rowAmountText(spent[i], target[i]));
            views.setTextViewText(ID_ROW_STATUS[i], CardPlan.statusLabel(statuses[i]));
            views.setTextColor(ID_ROW_STATUS[i], statusColor(context, statuses[i], dark));
            if (compact) {
                views.setTextColor(ID_ROW_NAME[i], statusColor(context, statuses[i], dark));
                views.setTextColor(ID_ROW_AMOUNT[i], statusColor(context, statuses[i], dark));
                views.setViewVisibility(ID_ROW_STATUS[i], ultraNarrow ? View.GONE : View.VISIBLE);
            }
            setRowBar(views, ID_ROW_BAR[i], stateOf(statuses[i]),
                    CardPlan.barPercent(spent[i], target[i]), dark);
        }

        // 6) 위젯을 탭하면 메인 앱(MainActivity)을 연다. (열리면서 새로고침 + 위젯 즉시 갱신 + v1.3 서버 동기화)
        Intent intent = new Intent(context, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, intent, flags);
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent);

        return views;
    }

    /** 테마에 맞춰 배경 레이어·기본 글자색·구분선을 바꿔 끼운다. (히어로·상태 색은 buildWidgetViews에서 지정) */
    private static void applyTheme(Context context, RemoteViews views, boolean dark) {
        views.setImageViewResource(R.id.widget_bg,
                dark ? R.drawable.bg_widget_dark : R.drawable.bg_widget_light);
        views.setTextColor(R.id.w_order_title,
                context.getColor(dark ? R.color.w_dark_order : R.color.w_light_order));
        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            views.setTextColor(ID_ROW_NAME[i],
                    context.getColor(dark ? R.color.w_dark_row_name : R.color.w_light_row_name));
            views.setTextColor(ID_ROW_AMOUNT[i],
                    context.getColor(dark ? R.color.w_dark_row_amount : R.color.w_light_row_amount));
        }
        views.setInt(R.id.w_divider, "setBackgroundColor",
                context.getColor(dark ? R.color.w_dark_divider : R.color.w_light_divider));
    }

    private static int heroLabelColor(Context context, boolean dark, boolean allDone) {
        if (allDone) {
            return context.getColor(dark ? R.color.w_dark_hero_label_done : R.color.w_light_hero_label_done);
        }
        return context.getColor(dark ? R.color.w_dark_hero_label : R.color.w_light_hero_label);
    }

    private static int heroNameColor(Context context, boolean dark, boolean allDone) {
        if (allDone) {
            return context.getColor(dark ? R.color.w_dark_hero_name_done : R.color.w_light_hero_name_done);
        }
        return context.getColor(dark ? R.color.w_dark_primary : R.color.w_light_primary);
    }

    private static int heroSubColor(Context context, boolean dark, boolean allDone) {
        if (allDone) {
            return context.getColor(dark ? R.color.w_dark_hero_sub_done : R.color.w_light_hero_sub_done);
        }
        return context.getColor(dark ? R.color.w_dark_hero_sub : R.color.w_light_hero_sub);
    }

    private static int statusColor(Context context, CardPlan.Status status, boolean dark) {
        if (status == CardPlan.Status.RECOMMEND) {
            return context.getColor(dark ? R.color.w_dark_status_recommend : R.color.w_light_status_recommend);
        }
        if (status == CardPlan.Status.DONE) {
            return context.getColor(dark ? R.color.w_dark_status_done : R.color.w_light_status_done);
        }
        return context.getColor(dark ? R.color.w_dark_status_wait : R.color.w_light_status_wait);
    }

    private static int stateOf(CardPlan.Status status) {
        if (status == CardPlan.Status.RECOMMEND) return STATE_BLUE;
        if (status == CardPlan.Status.DONE) return STATE_GREEN;
        return STATE_GREY;
    }

    /** 히어로 진행률 바: 4개(파랑·초록 × 다크·라이트)를 모두 갱신하고 상태에 맞는 하나만 보여 준다. */
    private static void setHeroBar(RemoteViews views, int percent, int state, boolean dark) {
        for (int id : ID_HERO_BAR) {
            views.setProgressBar(id, 100, percent, false);
        }
        boolean blue = state == STATE_BLUE;
        views.setViewVisibility(ID_HERO_BAR[0], (blue && dark) ? View.VISIBLE : View.GONE);
        views.setViewVisibility(ID_HERO_BAR[1], (blue && !dark) ? View.VISIBLE : View.GONE);
        views.setViewVisibility(ID_HERO_BAR[2], (!blue && dark) ? View.VISIBLE : View.GONE);
        views.setViewVisibility(ID_HERO_BAR[3], (!blue && !dark) ? View.VISIBLE : View.GONE);
    }

    /**
     * 한 줄(카드 1장)의 게이지 바 6개를 갱신한다.
     * ids[0..5] = blue_dark, blue_light, green_dark, green_light, grey_dark, grey_light.
     * 상태(추천/달성/대기) × 테마(다크/라이트) 조합에 맞는 ProgressBar 하나만 VISIBLE로 보여 준다.
     */
    private static void setRowBar(RemoteViews views, int[] ids, int state, int percent, boolean dark) {
        for (int id : ids) {
            views.setProgressBar(id, 100, percent, false);
        }
        for (int s = 0; s < 3; s++) {
            views.setViewVisibility(ids[s * 2], (s == state && dark) ? View.VISIBLE : View.GONE);
            views.setViewVisibility(ids[s * 2 + 1], (s == state && !dark) ? View.VISIBLE : View.GONE);
        }
    }
}
