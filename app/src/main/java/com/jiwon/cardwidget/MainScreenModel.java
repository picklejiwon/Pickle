package com.jiwon.cardwidget;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * v1.5.0 메인 화면(시안 A · 초심플 빠른 입력형) 계산 모델 — 순수 자바(Android 의존 없음, 단위 테스트 대상).
 *
 * <p>메인 화면에는 설정 섹션이 모두 빠지고 <b>히어로</b>(지금 쓸 1순위 카드)와 <b>카드별 빠른 입력</b>
 * 목록만 남는다. 이 클래스는 두 영역에 표시할 문구·숫자를 한곳에서 계산해 위젯·앱·테스트가 같은 규칙을
 * 쓰도록 한다. 카드 순서·추천 판정·금액 서식은 기존 {@link CardPlan}·{@link CardItem}을 그대로 이용한다.</p>
 *
 * <ul>
 *   <li>금액 서식은 v1.3.2/v1.4.0과 같은 만 원 단위 소수 첫째 자리 고정 표시
 *       ({@link CardPlan#manNumber(long)}): {@code 18.0만}, {@code 17.3만}, {@code 0.0만}</li>
 *   <li>카드 줄 상태 배지: 1순위 추천 = {@code 진행중} · 목표 달성 = {@code 달성 완료} · 나머지 = {@code 대기}</li>
 *   <li>빠른 입력 버튼은 {@code +1만}(10,000원) · {@code +5만}(50,000원) 두 개뿐이다.</li>
 * </ul>
 */
public final class MainScreenModel {

    /** 빠른 입력 버튼 "+1만" 이 더하는 금액 (원) */
    public static final long QUICK_ADD_1MAN = 10000L;
    /** 빠른 입력 버튼 "+5만" 이 더하는 금액 (원) */
    public static final long QUICK_ADD_5MAN = 50000L;
    /** 메인 화면의 빠른 입력 버튼 금액 — 버튼 순서(+1만, +5만)와 같다 */
    public static final long[] QUICK_ADDS = {QUICK_ADD_1MAN, QUICK_ADD_5MAN};

    /** 히어로 우측 알약 — 지금 쓸 1순위(첫 미달성) 카드가 있을 때 */
    public static final String HERO_BADGE_RECOMMEND = "추천";
    /** 히어로 우측 알약 — 모든 카드를 달성했을 때 */
    public static final String HERO_BADGE_ALL_DONE = "전부 달성";

    /** 카드 줄 상태 배지 — 1순위 추천 카드 */
    public static final String QUICK_BADGE_PROGRESS = "진행중";
    /** 카드 줄 상태 배지 — 목표 달성 */
    public static final String QUICK_BADGE_DONE = "달성 완료";
    /** 카드 줄 상태 배지 — 아직 순서가 오지 않은 카드 */
    public static final String QUICK_BADGE_WAIT = "대기";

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
     * 모든 카드를 달성했으면 전환 카드 이름과 전체 합계를 쓴다.</p>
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

    // ---------------------------------------------------------------- 카드별 빠른 입력 목록

    /** 메인 화면 카드별 빠른 입력 한 줄에 표시할 값 묶음 */
    public static final class QuickItem {
        public final String key;
        public final String name;
        /** 상태 배지: "진행중" / "달성 완료" / "대기" */
        public final String badge;
        /** 사용액/목표액: "18.0만 / 30.0만" */
        public final String amountText;
        /** 진행률 바 값 (미달성 카드는 99를 넘지 않음) */
        public final int percent;
        public final boolean achieved;
        /** 지금 쓸 1순위 추천 카드인지 */
        public final boolean recommended;

        QuickItem(String key, String name, String badge, String amountText,
                  int percent, boolean achieved, boolean recommended) {
            this.key = key;
            this.name = name;
            this.badge = badge;
            this.amountText = amountText;
            this.percent = percent;
            this.achieved = achieved;
            this.recommended = recommended;
        }
    }

    /** 카드 목록 순서 그대로 빠른 입력 목록 표시 값을 계산한다. */
    public static List<QuickItem> quickItems(List<CardItem> cards) {
        List<QuickItem> result = new ArrayList<>();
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
            result.add(new QuickItem(
                    card.key,
                    card.name,
                    quickBadgeText(status),
                    manRangeText(card.spent, card.goal),
                    CardPlan.barPercent(card.spent, card.goal),
                    status == CardPlan.Status.DONE,
                    status == CardPlan.Status.RECOMMEND));
        }
        return result;
    }

    /** 카드 줄 상태 배지 문구: 추천→"진행중" · 달성→"달성 완료" · 대기→"대기" */
    public static String quickBadgeText(CardPlan.Status status) {
        if (status == CardPlan.Status.RECOMMEND) return QUICK_BADGE_PROGRESS;
        if (status == CardPlan.Status.DONE) return QUICK_BADGE_DONE;
        return QUICK_BADGE_WAIT;
    }

    // ---------------------------------------------------------------- 빠른 입력 동작

    /** 빠른 입력 버튼을 눌렀을 때의 새 사용액 (0 아래로 내려가지 않는다). */
    public static long afterQuickAdd(long spent, long delta) {
        return Math.max(0L, spent + delta);
    }

    /**
     * 직접 수정 입력칸의 금액 문자열을 원 단위 금액으로 바꾼다.
     * 숫자로 읽을 수 없거나 음수이면 -1을 돌려준다. (예: "230000" → 230000 · "230,000원" → 230000)
     *
     * <p>{@link CardStore#parseAmount(String)}와 같은 규칙(쉼표·공백·원·₩ 제거 후 반올림)이다.</p>
     */
    public static long parseDirectAmount(String raw) {
        if (raw == null) return -1L;
        String cleaned = raw.replace(",", "")
                .replace(" ", "")
                .replace("\u00A0", "")
                .replace("원", "")
                .replace("₩", "")
                .trim();
        if (cleaned.isEmpty()) return -1L;
        try {
            double value = Double.parseDouble(cleaned);
            if (Double.isNaN(value) || Double.isInfinite(value) || value < 0) return -1L;
            return Math.round(value);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /** 직접 수정 입력값이 올바른 금액인지 */
    public static boolean isValidDirectAmount(String raw) {
        return parseDirectAmount(raw) >= 0L;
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
