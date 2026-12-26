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

import java.util.List;

/**
 * 홈화면 위젯(기본 4×2, 리사이즈 가능) — v1.2 시안 3 · 큰 히어로 강조형 + v1.3 컴팩트(2×2) 자동 전환
 * + v1.4 동적 카드(1~6장) 표시.
 *
 * <p>위에서 아래로:</p>
 * <ol>
 *   <li><b>히어로 섹션</b> — 좌상단 `지금 쿠팡 결제 카드`, 우상단 알약(`{N}순위 진행중` 파랑 /
 *       `전부 달성` 초록), 큰 카드명(첫 미달성 카드명, 전부 달성 시 전환 카드명),
 *       보조 문구(`{N}만 원 더 쓰면 달성` / `실적 전부 달성`), 굵은 진행률 바(파랑 / 전부 달성 초록)</li>
 *   <li><b>구분선</b> (은은한 반투명 1dp)</li>
 *   <li><b>전체 순서 목록</b> — `전체 순서 · 전환: {전환카드명}` + 카드별 줄
 *       (`1. 우리카드` | 게이지 바 | `18.0 / 30.0만` | `추천`/`달성`/`대기`)</li>
 * </ol>
 *
 * <p>v1.3 — <b>가로로 좁아지면 컴팩트(2×2) 모드로 자동 전환</b>:
 * 위젯 옵션 {@link AppWidgetManager#OPTION_APPWIDGET_MIN_WIDTH}가 230dp 미만이면
 * {@code widget_card_compact} 레이아웃을 쓴다. 130dp 미만이면 목록의 상태 글자만 숨긴다.</p>
 *
 * <p>v1.4 — <b>동적 카드(1~6장)</b>: 두 레이아웃 모두 카드 줄 6개 슬롯({@code w_row1}~{@code w_row6})을
 * 미리 두고, 카드 수와 위젯 높이({@link AppWidgetManager#OPTION_APPWIDGET_MIN_HEIGHT})로 고른 표시 칸 수만큼만
 * {@code VISIBLE}로 보여 준다. 카드가 표시 칸보다 많으면 추천 카드(첫 미달성)가 목록에서 빠지지 않도록
 * 보여 줄 구간을 옮기고({@link CardPlan#windowStart}), 소제목에 `N장 중 M장`(컴팩트 `외 N장`)을 붙인다.
 * 위젯을 세로로 길게 늘리면 더 많은 줄이 보인다.</p>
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

    // v1.4: 위젯 높이(dp)로 표시 가능한 카드 줄 수를 계산하는 추정치.
    // 4×2(약 170dp) → (170-113)/18 = 3줄, 2×2(약 140dp) → (140-87)/17 = 3줄,
    // 세로로 늘려 250dp → 6줄. 실제 기기에서 잘리면 이 값만 조정하면 된다.
    static final int WIDE_CHROME_HEIGHT_DP = 113;
    static final int WIDE_ROW_HEIGHT_DP = 18;
    static final int COMPACT_CHROME_HEIGHT_DP = 87;
    static final int COMPACT_ROW_HEIGHT_DP = 17;
    /** 높이 옵션을 읽지 못했을 때(0) 기본으로 보여 줄 줄 수 — v1.3까지의 3줄과 같다. */
    static final int DEFAULT_ROW_CAPACITY = 3;
    /** 줄 계산 여유 (dp) — 경계값에서 한 줄이 살짝 잘리는 것을 막는다. */
    static final int HEIGHT_SLACK_DP = 6;

    // ---------------------------------------------------------------- 게이지 바 상태

    private static final int STATE_BLUE = 0;   // 추천 (파랑)
    private static final int STATE_GREEN = 1;  // 달성 (초록)
    private static final int STATE_GREY = 2;   // 대기 (그레이)

    // ---------------------------------------------------------------- 뷰 id 묶음 (슬롯 0..5 = 카드 순서, 최대 6장)

    private static final int MAX_ROWS = CardRules.MAX_CARDS;

    private static final int[] ID_ROW_ROOT = {
            R.id.w_row1, R.id.w_row2, R.id.w_row3, R.id.w_row4, R.id.w_row5, R.id.w_row6
    };
    private static final int[] ID_ROW_NAME = {
            R.id.w_row1_name, R.id.w_row2_name, R.id.w_row3_name,
            R.id.w_row4_name, R.id.w_row5_name, R.id.w_row6_name
    };
    private static final int[] ID_ROW_AMOUNT = {
            R.id.w_row1_amount, R.id.w_row2_amount, R.id.w_row3_amount,
            R.id.w_row4_amount, R.id.w_row5_amount, R.id.w_row6_amount
    };
    private static final int[] ID_ROW_STATUS = {
            R.id.w_row1_status, R.id.w_row2_status, R.id.w_row3_status,
            R.id.w_row4_status, R.id.w_row5_status, R.id.w_row6_status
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
                    R.id.w_row3_bar_grey_dark, R.id.w_row3_bar_grey_light},
            {R.id.w_row4_bar_blue_dark, R.id.w_row4_bar_blue_light,
                    R.id.w_row4_bar_green_dark, R.id.w_row4_bar_green_light,
                    R.id.w_row4_bar_grey_dark, R.id.w_row4_bar_grey_light},
            {R.id.w_row5_bar_blue_dark, R.id.w_row5_bar_blue_light,
                    R.id.w_row5_bar_green_dark, R.id.w_row5_bar_green_light,
                    R.id.w_row5_bar_grey_dark, R.id.w_row5_bar_grey_light},
            {R.id.w_row6_bar_blue_dark, R.id.w_row6_bar_blue_light,
                    R.id.w_row6_bar_green_dark, R.id.w_row6_bar_green_light,
                    R.id.w_row6_bar_grey_dark, R.id.w_row6_bar_grey_light}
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
                Bundle options = readOptions(appWidgetManager, appWidgetId);
                appWidgetManager.updateAppWidget(appWidgetId,
                        buildWidgetViews(context, minWidthOf(options), minHeightOf(options)));
            }
        } else {
            updateAllWidgets(context);
        }
    }

    /**
     * v1.3: 위젯을 손가락으로 리사이즈하면(4×2 ↔ 2×2 등) 새 폭·높이로 즉시 다시 그린다.
     * 가로 폭이 230dp 미만이면 컴팩트 레이아웃, 아니면 기존 4×2 레이아웃.
     */
    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);
        if (appWidgetManager == null) return;
        if (newOptions == null) newOptions = new Bundle();
        appWidgetManager.updateAppWidget(appWidgetId,
                buildWidgetViews(context, minWidthOf(newOptions), minHeightOf(newOptions)));
    }

    /** 홈화면에 놓인 이 위젯 모두를 지금 데이터로 다시 그린다. (앱에서 저장할 때·탭으로 앱이 열릴 때 호출)
     *  위젯마다 현재 폭·높이가 달라 컴팩트/4×2·표시 줄 수를 각각 골라 그린다. */
    public static void updateAllWidgets(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, CardWidgetProvider.class));
        if (ids == null || ids.length == 0) return;
        for (int id : ids) {
            Bundle options = readOptions(manager, id);
            manager.updateAppWidget(id, buildWidgetViews(context, minWidthOf(options), minHeightOf(options)));
        }
    }

    /** 위젯 옵션(폭·높이)을 읽는다. 실패하면 빈 Bundle(0dp = 넓은 레이아웃·기본 3줄). */
    private static Bundle readOptions(AppWidgetManager manager, int appWidgetId) {
        try {
            Bundle options = manager.getAppWidgetOptions(appWidgetId);
            if (options != null) return options;
        } catch (Exception ignored) {
            // 옵션을 읽지 못하면 기본값으로 그린다.
        }
        return new Bundle();
    }

    private static int minWidthOf(Bundle options) {
        return options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
    }

    private static int minHeightOf(Bundle options) {
        return options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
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

    /**
     * 위젯 높이(dip)로 목록에 보여 줄 수 있는 카드 줄 수(1~6).
     * 높이 옵션을 모르면(0 이하) v1.3까지처럼 3줄. 170dp 넓은 위젯 → 3줄, 250dp → 6줄.
     */
    static int visibleRowCapacity(boolean compact, int minHeightDp) {
        if (minHeightDp <= 0) return DEFAULT_ROW_CAPACITY;
        int chrome = compact ? COMPACT_CHROME_HEIGHT_DP : WIDE_CHROME_HEIGHT_DP;
        int rowHeight = compact ? COMPACT_ROW_HEIGHT_DP : WIDE_ROW_HEIGHT_DP;
        int capacity = (minHeightDp - chrome + HEIGHT_SLACK_DP) / rowHeight;
        return Math.max(1, Math.min(MAX_ROWS, capacity));
    }

    static RemoteViews buildWidgetViews(Context context) {
        return buildWidgetViews(context, 0, 0);
    }

    /** 현재 저장된 동적 카드 목록·테마·투명도·전환 카드 이름과 위젯 폭·높이로 RemoteViews를 만든다. */
    static RemoteViews buildWidgetViews(Context context, int minWidthDp, int minHeightDp) {
        boolean compact = isCompactWidth(minWidthDp);
        boolean ultraNarrow = isUltraNarrowWidth(minWidthDp);
        boolean dark = !CardStore.THEME_LIGHT.equals(CardStore.getWidgetTheme(context));
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutForWidth(minWidthDp));

        // 1) 테마 — 배경 레이어·기본 글자색·구분선
        applyTheme(context, views, dark);

        // 2) 투명도 — 배경 레이어 ImageView의 이미지 알파 (0~100 → 0~255)
        int alpha = CardStore.getWidgetAlpha(context);
        views.setInt(R.id.widget_bg, "setImageAlpha", Math.round(alpha * 255f / 100f));

        // 3) 데이터 — 동적 카드 목록(순서 = 추천 순서) + 달성 후 전환 카드 이름
        List<CardItem> cards = CardStore.getCards(context);
        int count = cards.size();
        long[] spent = new long[count];
        long[] target = new long[count];
        String[] names = new String[count];
        for (int i = 0; i < count; i++) {
            CardItem card = cards.get(i);
            spent[i] = card.spent;
            target[i] = card.goal;
            names[i] = card.name;
        }
        String transition = CardStore.getTransitionCard(context);
        boolean allDone = CardPlan.isAllDone(spent, target);
        int firstUnmet = CardPlan.firstUnmetIndex(spent, target);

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

        // 5) 전체 순서 목록 — 카드 수가 표시 칸보다 많으면 추천 카드가 보이는 구간만 보여 준다.
        int capacity = visibleRowCapacity(compact, minHeightDp);
        int shown = Math.min(capacity, count);
        int start = CardPlan.windowStart(count, capacity, firstUnmet);
        shown = Math.min(shown, count - start);
        views.setTextViewText(R.id.w_order_title,
                compact ? CardPlan.orderTitleCompactWindow(transition, count, shown)
                        : CardPlan.orderTitleWindow(transition, count, shown));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, target);
        for (int slot = 0; slot < MAX_ROWS; slot++) {
            if (slot >= shown) {
                views.setViewVisibility(ID_ROW_ROOT[slot], View.GONE);
                continue;
            }
            int cardIndex = start + slot;
            views.setViewVisibility(ID_ROW_ROOT[slot], View.VISIBLE);
            // 컴팩트: "우리" / "18/30만" / 상태 글자(아주 좁으면 숨김 + 바·금액 색으로 구분)
            views.setTextViewText(ID_ROW_NAME[slot],
                    compact ? CardPlan.shortName(names[cardIndex]) : CardPlan.rowName(cardIndex, names[cardIndex]));
            views.setTextViewText(ID_ROW_AMOUNT[slot],
                    compact ? CardPlan.miniAmountText(spent[cardIndex], target[cardIndex])
                            : CardPlan.rowAmountText(spent[cardIndex], target[cardIndex]));
            views.setTextViewText(ID_ROW_STATUS[slot], CardPlan.statusLabel(statuses[cardIndex]));
            views.setTextColor(ID_ROW_STATUS[slot], statusColor(context, statuses[cardIndex], dark));
            if (compact) {
                views.setTextColor(ID_ROW_NAME[slot], statusColor(context, statuses[cardIndex], dark));
                views.setTextColor(ID_ROW_AMOUNT[slot], statusColor(context, statuses[cardIndex], dark));
                views.setViewVisibility(ID_ROW_STATUS[slot], ultraNarrow ? View.GONE : View.VISIBLE);
            }
            setRowBar(views, ID_ROW_BAR[slot], stateOf(statuses[cardIndex]),
                    CardPlan.barPercent(spent[cardIndex], target[cardIndex]), dark);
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
        for (int i = 0; i < MAX_ROWS; i++) {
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
