package com.jiwon.cardwidget;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 쿠팡 추천 순서(전환 로직) 단위 테스트 — 순수 자바 {@link CardPlan} 검증.
 *
 * <p>기준 목표: 우리 30만 · 롯데 40만 · 하나 50만 / 전환 카드 기본값 "쿠팡와우카드".</p>
 */
public class CardPlanTest {

    private static final long[] TARGETS = {300000L, 400000L, 500000L};
    private static final String[] NAMES = {"우리카드", "롯데카드", "하나카드"};
    private static final String TRANSITION = CardPlan.DEFAULT_TRANSITION_NAME; // "쿠팡와우카드"

    // ---------------------------------------------------------------- 월초 0원

    @Test
    public void monthStart_zeroSpent_heroShowsWooriAndZeroBar() {
        long[] spent = {0L, 0L, 0L};

        assertEquals(0, CardPlan.firstUnmetIndex(spent, TARGETS));
        assertFalse(CardPlan.isAllDone(spent, TARGETS));
        assertEquals(1, CardPlan.rank(spent, TARGETS));
        assertEquals("우리카드", CardPlan.heroName(spent, TARGETS, NAMES, TRANSITION));
        assertEquals("1순위 진행중", CardPlan.badgeText(spent, TARGETS));
        assertEquals("30.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals(300000L, CardPlan.heroRemain(spent, TARGETS));
        assertEquals(0, CardPlan.heroPercent(spent, TARGETS));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, TARGETS);
        assertArrayEquals(new CardPlan.Status[]{
                CardPlan.Status.RECOMMEND, CardPlan.Status.WAIT, CardPlan.Status.WAIT}, statuses);
        assertEquals("추천", CardPlan.statusLabel(statuses[0]));
        assertEquals("대기", CardPlan.statusLabel(statuses[1]));
        assertEquals("대기", CardPlan.statusLabel(statuses[2]));

        assertEquals("0.0 / 30.0만", CardPlan.rowAmountText(spent[0], TARGETS[0]));
        assertEquals("0.0 / 40.0만", CardPlan.rowAmountText(spent[1], TARGETS[1]));
        assertEquals("0.0 / 50.0만", CardPlan.rowAmountText(spent[2], TARGETS[2]));
        assertEquals(0, CardPlan.barPercent(spent[0], TARGETS[0]));
    }

    // ---------------------------------------------------------------- 일부 달성

    @Test
    public void inProgress_recommendsFirstUnmetCard() {
        long[] spent = {180000L, 400000L, 220000L}; // 기본 임시 데이터

        assertEquals(0, CardPlan.firstUnmetIndex(spent, TARGETS));
        assertEquals("우리카드", CardPlan.heroName(spent, TARGETS, NAMES, TRANSITION));
        assertEquals("1순위 진행중", CardPlan.badgeText(spent, TARGETS));
        assertEquals("12.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals(120000L, CardPlan.heroRemain(spent, TARGETS));
        assertEquals(60, CardPlan.heroPercent(spent, TARGETS));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, TARGETS);
        assertArrayEquals(new CardPlan.Status[]{
                CardPlan.Status.RECOMMEND, CardPlan.Status.DONE, CardPlan.Status.WAIT}, statuses);
        assertEquals("추천", CardPlan.statusLabel(statuses[0]));
        assertEquals("달성", CardPlan.statusLabel(statuses[1]));
        assertEquals("대기", CardPlan.statusLabel(statuses[2]));

        assertEquals("1. 우리카드", CardPlan.rowName(0, NAMES[0]));
        assertEquals("2. 롯데카드", CardPlan.rowName(1, NAMES[1]));
        assertEquals("3. 하나카드", CardPlan.rowName(2, NAMES[2]));
        assertEquals("18.0 / 30.0만", CardPlan.rowAmountText(spent[0], TARGETS[0]));
        assertEquals("40.0 / 40.0만", CardPlan.rowAmountText(spent[1], TARGETS[1]));
        assertEquals("22.0 / 50.0만", CardPlan.rowAmountText(spent[2], TARGETS[2]));
        assertEquals(60, CardPlan.barPercent(spent[0], TARGETS[0]));
        assertEquals(100, CardPlan.barPercent(spent[1], TARGETS[1]));
        assertEquals(44, CardPlan.barPercent(spent[2], TARGETS[2]));
    }

    // ---------------------------------------------------------------- 순서대로 달성

    @Test
    public void wooriDone_movesToLotte() {
        long[] spent = {300000L, 100000L, 0L};

        assertEquals(1, CardPlan.firstUnmetIndex(spent, TARGETS));
        assertEquals("롯데카드", CardPlan.heroName(spent, TARGETS, NAMES, TRANSITION));
        assertEquals("2순위 진행중", CardPlan.badgeText(spent, TARGETS));
        assertEquals("30.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals(25, CardPlan.heroPercent(spent, TARGETS));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, TARGETS);
        assertArrayEquals(new CardPlan.Status[]{
                CardPlan.Status.DONE, CardPlan.Status.RECOMMEND, CardPlan.Status.WAIT}, statuses);
    }

    @Test
    public void wooriAndLotteDone_movesToHana() {
        long[] spent = {350000L, 400000L, 450000L};

        assertEquals(2, CardPlan.firstUnmetIndex(spent, TARGETS));
        assertEquals("하나카드", CardPlan.heroName(spent, TARGETS, NAMES, TRANSITION));
        assertEquals("3순위 진행중", CardPlan.badgeText(spent, TARGETS));
        assertEquals("5.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals(90, CardPlan.heroPercent(spent, TARGETS));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, TARGETS);
        assertArrayEquals(new CardPlan.Status[]{
                CardPlan.Status.DONE, CardPlan.Status.DONE, CardPlan.Status.RECOMMEND}, statuses);
    }

    // ---------------------------------------------------------------- 전부 달성 → 전환 카드

    @Test
    public void allDone_returnsTransitionCard() {
        long[] spent = {300000L, 400000L, 500000L};

        assertEquals(CardPlan.NO_RECOMMENDATION, CardPlan.firstUnmetIndex(spent, TARGETS));
        assertTrue(CardPlan.isAllDone(spent, TARGETS));
        assertEquals(0, CardPlan.rank(spent, TARGETS));
        assertEquals("쿠팡와우카드", CardPlan.heroName(spent, TARGETS, NAMES, TRANSITION));
        assertEquals("전부 달성", CardPlan.badgeText(spent, TARGETS));
        assertEquals("실적 전부 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals(0L, CardPlan.heroRemain(spent, TARGETS));
        assertEquals(100, CardPlan.heroPercent(spent, TARGETS));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, TARGETS);
        assertArrayEquals(new CardPlan.Status[]{
                CardPlan.Status.DONE, CardPlan.Status.DONE, CardPlan.Status.DONE}, statuses);
        for (CardPlan.Status status : statuses) {
            assertEquals("달성", CardPlan.statusLabel(status));
        }
    }

    @Test
    public void allDone_usesCustomTransitionName() {
        long[] spent = {300000L, 400000L, 520000L}; // 목표 초과 달성도 달성으로 본다

        assertEquals("KB 쿠팡와우카드",
                CardPlan.heroName(spent, TARGETS, NAMES, "KB 쿠팡와우카드"));
        assertEquals("전체 순서 · 전환: KB 쿠팡와우카드",
                CardPlan.orderTitle("KB 쿠팡와우카드"));
        assertEquals("우리카드 → 롯데카드 → 하나카드 → KB 쿠팡와우카드",
                CardPlan.orderRule(NAMES, "KB 쿠팡와우카드"));
        assertEquals(100, CardPlan.barPercent(520000L, TARGETS[2]));
    }

    @Test
    public void transitionName_blankOrNull_fallsBackToDefault() {
        assertEquals("쿠팡와우카드", CardPlan.normalizeTransitionName(null));
        assertEquals("쿠팡와우카드", CardPlan.normalizeTransitionName(""));
        assertEquals("쿠팡와우카드", CardPlan.normalizeTransitionName("   "));
        assertEquals("쿠팡와우카드", CardPlan.normalizeTransitionName("  쿠팡와우카드  "));

        long[] spent = {300000L, 400000L, 500000L};
        assertEquals("쿠팡와우카드", CardPlan.heroName(spent, TARGETS, NAMES, "   "));
    }

    @Test
    public void transitionName_tooLong_isTruncatedToMaxLength() {
        String longName = "아주아주아주아주아주아주아주아주아주아주 긴 전환 카드 이름";
        String normalized = CardPlan.normalizeTransitionName(longName);
        assertEquals(CardPlan.MAX_TRANSITION_NAME_LENGTH, normalized.length());
        assertEquals(longName.substring(0, CardPlan.MAX_TRANSITION_NAME_LENGTH).trim(), normalized);
    }

    // ---------------------------------------------------------------- 숫자 서식 · 문구

    @Test
    public void manNumber_formatsManWonWithOneDecimal() {
        assertEquals("0.0", CardPlan.manNumber(0L));
        assertEquals("18.0", CardPlan.manNumber(180000L));
        assertEquals("30.0", CardPlan.manNumber(300000L));
        assertEquals("12.5", CardPlan.manNumber(125000L));
        assertEquals("6.5", CardPlan.manNumber(65000L));
        assertEquals("1.0", CardPlan.manNumber(10000L));
        assertEquals("0.5", CardPlan.manNumber(5000L));
        assertEquals("12.3", CardPlan.manNumber(123456L)); // 만 원 미만 반올림 (12.3456만 → 12.3)
        assertEquals("0.0", CardPlan.manNumber(-100L));        // 음수는 0.0으로 처리
    }

    // v1.3.1 — 만 원 단위 소수 첫째 자리 반올림 (17.3만) · v1.3.2 — 항상 소수점 첫째 자리까지 표시 (18.0만)

    @Test
    public void manNumber_v132_alwaysShowsOneDecimal() {
        assertEquals("17.3", CardPlan.manNumber(173000L));
        assertEquals("18.0", CardPlan.manNumber(180000L));    // 정확히 1만 원 배수도 .0 표시 (v1.3.2)
        assertEquals("12.7", CardPlan.manNumber(127000L));
        assertEquals("18.6", CardPlan.manNumber(185500L));  // 18.55만 → 반올림 18.6
        assertEquals("17.4", CardPlan.manNumber(173500L));  // 17.35만 → 반올림 17.4
        assertEquals("17.3", CardPlan.manNumber(172500L));  // 17.25만 → 반올림 17.3
        assertEquals("18.0", CardPlan.manNumber(179600L));    // 17.96만 → 반올림 18.0
        assertEquals("0.5", CardPlan.manNumber(5000L));
        assertEquals("0.0", CardPlan.manNumber(0L));
        assertEquals("0.0", CardPlan.manNumber(400L));        // 0.04만 → 0.0
        assertEquals("30.0", CardPlan.manNumber(300000L));
        assertEquals("40.0", CardPlan.manNumber(400000L));
        assertEquals("12.0", CardPlan.manNumber(120000L));
        assertEquals("0.0", CardPlan.manNumber(-100L));
    }

    @Test
    public void v131_phrases_useRoundedManWon() {
        long[] spent = {173000L, 400000L, 220000L};

        assertEquals("12.7만 원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals("12.7만 남음", CardPlan.miniRemainText(spent, TARGETS));
        assertEquals("17.3/30.0만", CardPlan.miniAmountText(173000L, 300000L));
        assertEquals("17.3 / 30.0만", CardPlan.rowAmountText(173000L, 300000L));
        assertEquals("12.7만 원 더 쓰면 달성", CardPlan.remainPhrase(127000L));
    }

    @Test
    public void v131_underTenThousandRemainStaysWonUnit() {
        long[] spent = {295000L, 400000L, 220000L}; // 남은 금액 5,000원 (< 1만 원)

        assertEquals("5,000원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals("5,000원 남음", CardPlan.miniRemainText(spent, TARGETS));
        assertEquals("29.5/30.0만", CardPlan.miniAmountText(295000L, 300000L)); // 목록 사용액은 소수 첫째 자리 표시
    }

    @Test
    public void remainPhrase_underTenThousandUsesWon() {
        assertEquals("12.0만 원 더 쓰면 달성", CardPlan.remainPhrase(120000L));
        assertEquals("30.0만 원 더 쓰면 달성", CardPlan.remainPhrase(300000L));
        assertEquals("5,000원 더 쓰면 달성", CardPlan.remainPhrase(5000L));
    }

    @Test
    public void barPercent_neverShowsFullWhenNotAchieved() {
        assertEquals(99, CardPlan.barPercent(299600L, 300000L)); // 99.87% → 99
        assertEquals(100, CardPlan.barPercent(300000L, 300000L));
        assertEquals(0, CardPlan.barPercent(1000L, 0L));
        assertFalse(CardPlan.isAchieved(299600L, 300000L));
        assertTrue(CardPlan.isAchieved(300000L, 300000L));
    }

    @Test
    public void allDone_heroPercentIs100() {
        long[] spent = {300000L, 400000L, 500000L};
        assertEquals(100, CardPlan.heroPercent(spent, TARGETS));
        assertEquals("실적 전부 달성", CardPlan.heroSubText(spent, TARGETS));
    }

    // ---------------------------------------------------------------- 2×2 미니 위젯 문구 (v1.3)

    @Test
    public void miniPillText_rankOrDone() {
        assertEquals("1순위", CardPlan.miniPillText(new long[]{0L, 0L, 0L}, TARGETS));
        assertEquals("1순위", CardPlan.miniPillText(new long[]{180000L, 400000L, 220000L}, TARGETS));
        assertEquals("완료", CardPlan.miniPillText(new long[]{300000L, 400000L, 500000L}, TARGETS));
    }

    @Test
    public void miniRemainText_manWonAndWon() {
        assertEquals("30.0만 남음", CardPlan.miniRemainText(new long[]{0L, 0L, 0L}, TARGETS));
        assertEquals("12.0만 남음", CardPlan.miniRemainText(new long[]{180000L, 400000L, 220000L}, TARGETS));
        assertEquals("5,000원 남음", CardPlan.miniRemainText(new long[]{295000L, 400000L, 500000L}, TARGETS));
        assertEquals("전부 달성", CardPlan.miniRemainText(new long[]{300000L, 400000L, 500000L}, TARGETS));
    }

    @Test
    public void miniAmountText_compactUsedSlashTarget() {
        assertEquals("0.0/30.0만", CardPlan.miniAmountText(0L, 300000L));
        assertEquals("18.0/30.0만", CardPlan.miniAmountText(180000L, 300000L));
        assertEquals("30.0/30.0만", CardPlan.miniAmountText(300000L, 300000L));
        assertEquals("12.5/30.0만", CardPlan.miniAmountText(125000L, 300000L));
    }

    @Test
    public void v132_phrases_alwaysShowOneDecimal() {
        long[] spent = {180000L, 400000L, 220000L};

        assertEquals("12.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, TARGETS));
        assertEquals("12.0만 남음", CardPlan.miniRemainText(spent, TARGETS));
        assertEquals("18.0/30.0만", CardPlan.miniAmountText(180000L, 300000L));
        assertEquals("18.0 / 30.0만", CardPlan.rowAmountText(180000L, 300000L));
        assertEquals("12.0만 원 더 쓰면 달성", CardPlan.remainPhrase(120000L));
        assertEquals("17.3/30.0만", CardPlan.miniAmountText(173000L, 300000L));
        assertEquals("0.0/30.0만", CardPlan.miniAmountText(0L, 300000L));
        assertEquals("40.0 / 40.0만", CardPlan.rowAmountText(400000L, 400000L));
        assertEquals("30.0만 남음", CardPlan.miniRemainText(new long[]{0L, 0L, 0L}, TARGETS));
    }

    @Test
    public void shortName_stripsCardSuffix() {
        assertEquals("우리", CardPlan.shortName("우리카드"));
        assertEquals("롯데", CardPlan.shortName("롯데카드"));
        assertEquals("하나", CardPlan.shortName("하나카드"));
        assertEquals("우리", CardPlan.shortName("  우리카드  "));
        assertEquals("카드", CardPlan.shortName("카드"));
        assertEquals("", CardPlan.shortName(null));
    }

    @Test
    public void orderTitleCompact_omitsPrefixForNarrowWidth() {
        assertEquals("전환: 쿠팡와우카드", CardPlan.orderTitleCompact("쿠팡와우카드"));
        assertEquals("전환: 쿠팡와우카드", CardPlan.orderTitleCompact("   "));
        assertEquals("전체 순서 · 전환: 쿠팡와우카드", CardPlan.orderTitle("쿠팡와우카드"));
    }

    // ---------------------------------------------------------------- 동적 카드 수 · 위젯 표시 구간 (v1.4)

    @Test
    public void fiveCards_recommendsAcrossDynamicLength() {
        long[] spent = {300000L, 400000L, 500000L, 100000L, 0L};
        long[] target = {300000L, 400000L, 500000L, 200000L, 150000L};
        String[] names = {"우리카드", "롯데카드", "하나카드", "신한카드", "현대카드"};

        assertEquals(3, CardPlan.firstUnmetIndex(spent, target));
        assertEquals("신한카드", CardPlan.heroName(spent, target, names, TRANSITION));
        assertEquals("4순위 진행중", CardPlan.badgeText(spent, target));
        assertEquals("10.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, target));
        assertEquals(50, CardPlan.heroPercent(spent, target));
        assertEquals("우리카드 → 롯데카드 → 하나카드 → 신한카드 → 현대카드 → 쿠팡와우카드",
                CardPlan.orderRule(names, TRANSITION));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, target);
        assertEquals(5, statuses.length);
        assertEquals(CardPlan.Status.DONE, statuses[2]);
        assertEquals(CardPlan.Status.RECOMMEND, statuses[3]);
        assertEquals(CardPlan.Status.WAIT, statuses[4]);
        assertEquals("5. 현대카드", CardPlan.rowName(4, names[4]));
    }

    @Test
    public void oneCard_worksLikeAnyOtherCount() {
        long[] spent = {120000L};
        long[] target = {200000L};
        String[] names = {"신한카드"};

        assertEquals(0, CardPlan.firstUnmetIndex(spent, target));
        assertFalse(CardPlan.isAllDone(spent, target));
        assertEquals("신한카드", CardPlan.heroName(spent, target, names, TRANSITION));
        assertEquals("1순위 진행중", CardPlan.badgeText(spent, target));
        assertEquals("8.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, target));
        assertEquals("신한카드 → 쿠팡와우카드", CardPlan.orderRule(names, TRANSITION));
        assertEquals(CardPlan.Status.RECOMMEND, CardPlan.statuses(spent, target)[0]);

        assertTrue(CardPlan.isAllDone(new long[]{200000L}, target));
        assertEquals(100, CardPlan.heroPercent(new long[]{200000L}, target));
    }

    @Test
    public void windowStart_keepsRecommendedCardInView() {
        // 카드 6장 · 3줄 표시
        assertEquals(0, CardPlan.windowStart(6, 3, 0));   // 추천이 맨 위 → 처음부터
        assertEquals(0, CardPlan.windowStart(6, 3, 2));   // 추천이 표시 범위 안 → 처음부터
        assertEquals(3, CardPlan.windowStart(6, 3, 4));   // 추천이 5번째 → 마지막 3장(3,4,5)
        assertEquals(3, CardPlan.windowStart(6, 3, 5));
        assertEquals(0, CardPlan.windowStart(6, 3, -1));  // 전부 달성 → 처음부터

        // 다 보여 줄 수 있으면 항상 0
        assertEquals(0, CardPlan.windowStart(3, 3, 2));
        assertEquals(0, CardPlan.windowStart(2, 6, 1));
        assertEquals(0, CardPlan.windowStart(6, 6, 5));
        assertEquals(0, CardPlan.windowStart(0, 3, 0));
        assertEquals(0, CardPlan.windowStart(6, 0, 3));
        assertEquals(2, CardPlan.windowStart(5, 3, 4));
    }

    @Test
    public void orderTitleWindow_showsTruncationOnlyWhenCut() {
        assertEquals("전체 순서 · 전환: 쿠팡와우카드",
                CardPlan.orderTitleWindow("쿠팡와우카드", 3, 3));
        assertEquals("전체 순서(6장 중 3장) · 전환: 쿠팡와우카드",
                CardPlan.orderTitleWindow("쿠팡와우카드", 6, 3));
        assertEquals("전체 순서(4장 중 3장) · 전환: KB 쿠팡와우카드",
                CardPlan.orderTitleWindow("KB 쿠팡와우카드", 4, 3));

        assertEquals("전환: 쿠팡와우카드",
                CardPlan.orderTitleCompactWindow("쿠팡와우카드", 3, 3));
        assertEquals("전환: 쿠팡와우카드 · 외 3장",
                CardPlan.orderTitleCompactWindow("쿠팡와우카드", 6, 3));
        assertEquals("전환: 쿠팡와우카드 · 외 2장",
                CardPlan.orderTitleCompactWindow("쿠팡와우카드", 4, 2));
    }
}
