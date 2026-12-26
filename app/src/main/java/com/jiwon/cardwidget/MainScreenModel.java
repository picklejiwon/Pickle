package com.jiwon.cardwidget;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * v1.5.2 메인 화면(순수 구글 시트 연동 현황판) 계산 모델 — 순수 자바(Android 의존 없음, 단위 테스트 대상).
 *
 * <p>v1.5.0의 빠른 입력(+1만/+5만/직접 수정) 버튼은 v1.5.2에서 모두 빠지고, 메인은 구글 시트에서
 * 동기화된 사용액을 <b>읽기 전용 현황판</b>으로 보여 준다. 이 클래스는 화면 곳곳에 표시할 문구·숫자를
 * 한곳에서 계산해 앱·테스트가 같은 규칙을 쓰도록 한다. 카드 순서·추천 판정·금액 서식은 기존
 * {@link CardPlan}·{@link CardItem}을 그대로 이용한다.</p>
 *
 * <ul>
 *   <li>금액 서식은 v1.3.2/v1.4.0과 같은 만 원 단위 소수 첫째 자리 고정 표시
 *       ({@link CardPlan#manNumber(long)}): {@code 18.0만}, {@code 17.3만}, {@code 0.0만}</li>
 *   <li>카드 줄: 카드명 · {사용액 / 목표액} · 남은 금액(달성 시 {@code 달성완료}) · 진행률 바</li>
 *   <li>목표 달성 카드는 {@link #ACHIEVED_ALPHA}(0.32f)로 흐릿하게 표시한다.</li>
 *   <li>하단 바: 왼쪽 마지막 시트 동기화 시각({@link #sheetSyncLabel(long)}) · 오른쪽 버전({@link #versionLabel(String)})</li>
 * </ul>
 */
public final class MainScreenModel {

    /** 목표 달성(achieved) 카드에 적용하는 투명도 — 회색 톤 + 흐릿하게 (v1.5.2) */
    public static final float ACHIEVED_ALPHA = 0.32f;

    /** 카드 줄 오른쪽 문구 — 목표 달성 시 */
    public static final String REMAIN_DONE = "달성완료";

    /** 하단 바 — 시트 동기화 기록이 아직 없을 때 */
    public static final String SYNC_NEVER = "아직 없음";

    /** 히어로 우측 알약 — 지금 쓸 1순위(첫 미달성) 카드가 있을 때 */
    public static final String HERO_BADGE_RECOMMEND = "추천";
    /** 히어로 우측 알약 — 모든 카드를 달성했을 때 */
    public static final String HERO_BADGE_ALL_DONE = "전부 달성";

    private MainScreenModel() {
    }

    // ---------------------------------------------------------------- 히어로 (지금 쓸 1순위 카드)

    /** 메인 화면 히어로에 표시할 문구·숫자 묶음 */
    public static final class Hero {
        /** 모든 카드를 달성했는지 (true면 히어로가 전환 카드 + 초록 강조) */
        public final boolean allDone;
        /** 우측 알약 문구: "추천" / "전부 달성" */
        public final String badge;
        /** 큰 카드명: 첫 미달성 카드명, 전부 달성 시 전환 카드명 */
        public final String name;
        /** 보조 문구: "12.0만 원 더 쓰면 달성" / "실적 전부 달성" */
        public final String sub;
        /** 진행률 바 값 (0~100) */
        public final int percent;
        /** 히어로 카드 금액 "18.0만 / 30.0만" (전부 달성 시 전체 합계) */
        public final String amountText;
        /** 진행률 문구 "60%" (전부 달성 시 "100%") */
        public final String percentText;

        Hero(boolean allDone, String badge, String name, String sub, int percent,
                String amountText, String percentText) {
            this.allDone = allDone;
            this.badge = badge;
            this.name = name;
            this.sub = sub;
            this.percent = percent;
            this.amountText = amountText;
            this.percentText = percentText;
        }
    }

    /**
     * 카드 목록으로 히어로(지금 쓸 1순위 카드)의 표시 값을 계산한다.
     *
     * <p>첫 미달성 카드가 있으면 그 카드의 이름·남은 금액·진행률·금액을,
     * 모든 카드를 달성했으면 전환 카드 이름과 전체 합계(100%)를 쓴다.</p>
     */
    public static Hero hero(List<CardItem> cards, String transitionName) {
        int n = cards == null ? 0 : cards.size();
        long[] spent = new long[n];
        long[] target = new long[n];
        String[] names = new String[n];
        long totalSpent = 0L;
        long totalTarget = 0L;
        for (int i = 0; i < n; i++) {
            CardItem card = cards.get(i);
            spent[i] = card.spent;
            target[i] = card.goal;
            names[i] = card.name;
            totalSpent += card.spent;
            totalTarget += card.goal;
        }

        String transition = CardPlan.normalizeTransitionName(transitionName);
        boolean allDone = CardPlan.isAllDone(spent, target);
        int percent = CardPlan.heroPercent(spent, target);
        String badge = allDone ? HERO_BADGE_ALL_DONE : HERO_BADGE_RECOMMEND;
        String name = CardPlan.heroName(spent, target, names, transition);
        String sub = CardPlan.heroSubText(spent, target);

        String amountText;
        if (allDone || n == 0) {
            amountText = manRangeText(totalSpent, totalTarget);
        } else {
            int index = CardPlan.firstUnmetIndex(spent, target);
            amountText = manRangeText(spent[index], target[index]);
        }
        String percentText = percent + "%";
        return new Hero(allDone, badge, name, sub, percent, amountText, percentText);
    }

    // ---------------------------------------------------------------- 카드별 현황 목록

    /** 메인 화면 카드 한 장(현황판 한 줄)에 표시할 값 묶음 */
    public static final class CardRow {
        public final String key;
        public final String name;
        /** 사용액 / 목표액: "18.0만 / 30.0만" */
        public final String amountText;
        /** 남은 금액: "12.0만 남음" · "5,000원 남음" · 달성 시 "달성완료" */
        public final String remainText;
        /** 진행률 바 값 (미달성 카드는 99를 넘지 않음) */
        public final int percent;
        /** 목표 달성 — 회색 톤 + alpha 0.32f로 흐릿하게 그린다 */
        public final boolean achieved;
        /** 지금 쓸 1순위 추천 카드인지 (첫 미달성) */
        public final boolean recommended;

        CardRow(String key, String name, String amountText, String remainText,
                int percent, boolean achieved, boolean recommended) {
            this.key = key;
            this.name = name;
            this.amountText = amountText;
            this.remainText = remainText;
            this.percent = percent;
            this.achieved = achieved;
            this.recommended = recommended;
        }
    }

    /** 카드 목록 순서 그대로 현황판 줄 표시 값을 계산한다. */
    public static List<CardRow> cardRows(List<CardItem> cards) {
        List<CardRow> result = new ArrayList<>();
        if (cards == null || cards.isEmpty()) return result;
        int n = cards.size();
        long[] spent = new long[n];
        long[] target = new long[n];
        for (int i = 0; i < n; i++) {
            spent[i] = cards.get(i).spent;
            target[i] = cards.get(i).goal;
        }
        CardPlan.Status[] statuses = CardPlan.statuses(spent, target);
        for (int i = 0; i < n; i++) {
            CardItem card = cards.get(i);
            CardPlan.Status status = statuses[i];
            result.add(new CardRow(
                    card.key,
                    card.name,
                    manRangeText(card.spent, card.goal),
                    remainText(card.spent, card.goal),
                    CardPlan.barPercent(card.spent, card.goal),
                    status == CardPlan.Status.DONE,
                    status == CardPlan.Status.RECOMMEND));
        }
        return result;
    }

    /**
     * 카드 한 장의 남은 금액 문구.
     * 목표 달성 → "달성완료" · 1만 원 이상 → "12.0만 남음"(만 원 단위 소수 첫째 자리) · 1만 원 미만 → "5,000원 남음"
     */
    public static String remainText(long spent, long goal) {
        if (CardPlan.isAchieved(spent, goal)) return REMAIN_DONE;
        long remain = Math.max(0L, goal - spent);
        if (remain < 10000L) {
            return String.format(Locale.KOREA, "%,d원 남음", remain);
        }
        return CardPlan.manNumber(remain) + "만 남음";
    }

    // ---------------------------------------------------------------- 하단 바 · 배너 문구

    /**
     * 하단 바 왼쪽 문구: "마지막 시트 동기화: 2026-12-27 04:30" (Asia/Seoul 기준).
     * 동기화 기록이 없으면(0 이하) "마지막 시트 동기화: 아직 없음".
     */
    public static String sheetSyncLabel(long lastSyncMillis) {
        String prefix = "마지막 시트 동기화: ";
        if (lastSyncMillis <= 0L) return prefix + SYNC_NEVER;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA);
        format.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        return prefix + format.format(new Date(lastSyncMillis));
    }

    /** 하단 바 오른쪽 문구: "v1.5.2" (BuildConfig.VERSION_NAME) */
    public static String versionLabel(String versionName) {
        String value = versionName == null ? "" : versionName.trim();
        return "v" + value;
    }

    /** 컴팩트 업데이트 배너 제목: "새 버전 v1.5.3 출시됨" */
    public static String updateBannerTitle(String versionName) {
        String value = versionName == null ? "" : versionName.trim();
        return "새 버전 v" + value + " 출시됨";
    }

    // ---------------------------------------------------------------- 숫자 서식

    /** "18.0만 / 30.0만" — 만 원 단위 소수 첫째 자리 고정 (v1.3.2 포맷 유지) */
    public static String manRangeText(long spent, long target) {
        return CardPlan.manNumber(spent) + "만 / " + CardPlan.manNumber(target) + "만";
    }

    /** 원 단위 쉼표 금액 (테스트·문구용): 300000 → "300,000원" */
    public static String wonText(long won) {
        return String.format(Locale.KOREA, "%,d원", Math.max(0L, won));
    }
}
