package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * v1.5.0 메인 화면(시안 A · 초심플 빠른 입력형) 계산 모델 단위 테스트 — {@link MainScreenModel} (순수 자바).
 *
 * <p>검증 항목: 빠른 입력 금액(+1만/+5만)·직접 수정 금액 파싱, 히어로(추천 배지·카드명·남은 금액·금액/진행률),
 * 카드별 빠른 입력 목록의 상태 배지·금액 서식·진행률, 전부 달성 시 전환 카드 표시.</p>
 */
public class MainScreenModelTest {

    private static List<CardItem> defaults() {
        return new ArrayList<>(CardRules.defaultCards());
    }

    private static CardItem card(String key, String name, long goal, long spent) {
        return new CardItem(key, name, CardRules.matchFromName(name), goal, spent);
    }

    // ---------------------------------------------------------------- 빠른 입력 (+1만 / +5만)

    @Test
    public void quickAdds_areOnlyOneManAndFiveMan() {
        assertEquals(10000L, MainScreenModel.QUICK_ADD_1MAN);
        assertEquals(50000L, MainScreenModel.QUICK_ADD_5MAN);
        assertEquals(2, MainScreenModel.QUICK_ADDS.length);
        assertEquals(10000L, MainScreenModel.QUICK_ADDS[0]);
        assertEquals(50000L, MainScreenModel.QUICK_ADDS[1]);
    }

    @Test
    public void afterQuickAdd_addsDeltaAndNeverGoesNegative() {
        assertEquals(190000L, MainScreenModel.afterQuickAdd(180000L, MainScreenModel.QUICK_ADD_1MAN));
        assertEquals(230000L, MainScreenModel.afterQuickAdd(180000L, MainScreenModel.QUICK_ADD_5MAN));
        assertEquals(10000L, MainScreenModel.afterQuickAdd(0L, MainScreenModel.QUICK_ADD_1MAN));
        assertEquals(0L, MainScreenModel.afterQuickAdd(0L, -50000L));
        assertEquals(0L, MainScreenModel.afterQuickAdd(-100L, -100L));
    }

    // ---------------------------------------------------------------- 직접 수정 금액 파싱

    @Test
    public void parseDirectAmount_acceptsPlainAndFormattedNumbers() {
        assertEquals(230000L, MainScreenModel.parseDirectAmount("230000"));
        assertEquals(230000L, MainScreenModel.parseDirectAmount("230,000"));
        assertEquals(230000L, MainScreenModel.parseDirectAmount(" 230000원 "));
        assertEquals(180000L, MainScreenModel.parseDirectAmount("₩180000"));
        assertEquals(0L, MainScreenModel.parseDirectAmount("0"));
        assertEquals(13L, MainScreenModel.parseDirectAmount("12.6"));
        assertTrue(MainScreenModel.isValidDirectAmount("230000"));
    }

    @Test
    public void parseDirectAmount_rejectsInvalidOrNegativeInput() {
        String[] invalid = {null, "", "   ", "abc", "-5", "-1000원", "12만", "1e309"};
        for (String raw : invalid) {
            assertEquals("should reject: " + raw, -1L, MainScreenModel.parseDirectAmount(raw));
            assertFalse("should be invalid: " + raw, MainScreenModel.isValidDirectAmount(raw));
        }
    }

    // ---------------------------------------------------------------- 히어로

    @Test
    public void hero_defaultCards_recommendsWooriWithOneDecimalAmounts() {
        MainScreenModel.Hero hero = MainScreenModel.hero(defaults(), CardPlan.DEFAULT_TRANSITION_NAME);

        assertFalse(hero.allDone);
        assertEquals("추천", hero.badge);
        assertEquals("우리카드", hero.name);
        assertEquals("12.0만 원 더 쓰면 달성", hero.sub);
        assertEquals(60, hero.percent);
        assertEquals("18.0만 / 30.0만", hero.amountText);
        assertEquals("60%", hero.percentText);
    }

    @Test
    public void hero_oneDecimalRounding_keepsV132Format() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("woori", "우리카드", 300000L, 173000L),
                card("lotte", "롯데카드", 400000L, 400000L)));

        MainScreenModel.Hero hero = MainScreenModel.hero(cards, "쿠팡와우카드");

        assertEquals("우리카드", hero.name);
        assertEquals("12.7만 원 더 쓰면 달성", hero.sub);
        assertEquals("17.3만 / 30.0만", hero.amountText);
        assertEquals(58, hero.percent);       // 173000 / 300000 = 57.67% → 58%
        assertEquals("58%", hero.percentText);
    }

    @Test
    public void hero_allDone_showsTransitionCardAndTotal() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("woori", "우리카드", 300000L, 300000L),
                card("lotte", "롯데카드", 400000L, 400000L),
                card("hana", "하나카드", 500000L, 500000L)));

        MainScreenModel.Hero hero = MainScreenModel.hero(cards, "신한카드");

        assertTrue(hero.allDone);
        assertEquals("전부 달성", hero.badge);
        assertEquals("신한카드", hero.name);
        assertEquals("실적 전부 달성", hero.sub);
        assertEquals(100, hero.percent);
        assertEquals("100%", hero.percentText);
        assertEquals("120.0만 / 120.0만", hero.amountText);
    }

    // ---------------------------------------------------------------- 카드별 빠른 입력 목록

    @Test
    public void quickItems_defaultCards_labelsAndAmounts() {
        List<MainScreenModel.QuickItem> items = MainScreenModel.quickItems(defaults());

        assertEquals(3, items.size());

        MainScreenModel.QuickItem woori = items.get(0);
        assertEquals("woori", woori.key);
        assertEquals("우리카드", woori.name);
        assertEquals("진행중", woori.badge);
        assertEquals("18.0만 / 30.0만", woori.amountText);
        assertEquals(60, woori.percent);
        assertFalse(woori.achieved);
        assertTrue(woori.recommended);

        MainScreenModel.QuickItem lotte = items.get(1);
        assertEquals("lotte", lotte.key);
        assertEquals("달성 완료", lotte.badge);
        assertEquals("40.0만 / 40.0만", lotte.amountText);
        assertEquals(100, lotte.percent);
        assertTrue(lotte.achieved);
        assertFalse(lotte.recommended);

        MainScreenModel.QuickItem hana = items.get(2);
        assertEquals("hana", hana.key);
        assertEquals("대기", hana.badge);
        assertEquals("22.0만 / 50.0만", hana.amountText);
        assertEquals(44, hana.percent);
        assertFalse(hana.achieved);
        assertFalse(hana.recommended);
    }

    @Test
    public void quickItems_followCardOrderAndCapUnachievedBarAt99() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("lotte", "롯데카드", 400000L, 400000L),
                card("woori", "우리카드", 300000L, 299000L),
                card("cmf3k2ab", "신한카드", 200000L, 0L),
                card("cabc", "현대카드", 100000L, 100000L)));

        List<MainScreenModel.QuickItem> items = MainScreenModel.quickItems(cards);

        assertEquals(4, items.size());
        // 순서 = 카드 목록 순서 그대로 (추천 판정은 첫 미달성인 우리카드)
        assertEquals("lotte", items.get(0).key);
        assertEquals("달성 완료", items.get(0).badge);

        MainScreenModel.QuickItem woori = items.get(1);
        assertEquals("woori", woori.key);
        assertEquals("진행중", woori.badge);
        assertTrue(woori.recommended);
        assertEquals(99, woori.percent);       // 299000 / 300000 → 100% 로 반올림되지만 99로 자른다

        MainScreenModel.QuickItem shinhan = items.get(2);
        assertEquals("cmf3k2ab", shinhan.key);
        assertEquals("신한카드", shinhan.name);
        assertEquals("대기", shinhan.badge);
        assertEquals("0.0만 / 20.0만", shinhan.amountText);
        assertEquals(0, shinhan.percent);

        MainScreenModel.QuickItem hyundai = items.get(3);
        assertEquals("현대카드", hyundai.name);
        assertEquals("달성 완료", hyundai.badge);
        assertTrue(hyundai.achieved);
    }

    @Test
    public void quickItems_singleCardAndEmptyList() {
        List<CardItem> one = new ArrayList<>(Collections.singletonList(
                card("woori", "우리카드", 300000L, 300000L)));
        List<MainScreenModel.QuickItem> oneItems = MainScreenModel.quickItems(one);
        assertEquals(1, oneItems.size());
        assertEquals("달성 완료", oneItems.get(0).badge);
        assertFalse(oneItems.get(0).recommended);

        assertTrue(MainScreenModel.quickItems(null).isEmpty());
        assertTrue(MainScreenModel.quickItems(new ArrayList<>()).isEmpty());
    }

    @Test
    public void settingsCardChange_isReflectedInMainModelImmediately() {
        // 설정 화면에서 카드 순서를 바꾸고 새 카드를 추가하면, 메인 onResume 이 이 목록을 그대로 다시 계산한다.
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("woori", "우리카드", 300000L, 300000L),    // 달성
                card("cmf3k2ab", "신한카드", 200000L, 50000L),  // 새 카드 → 첫 미달성 = 1순위
                card("lotte", "롯데카드", 400000L, 100000L)));

        MainScreenModel.Hero hero = MainScreenModel.hero(cards, "쿠팡와우카드");
        assertEquals("추천", hero.badge);
        assertEquals("신한카드", hero.name);
        assertEquals("15.0만 원 더 쓰면 달성", hero.sub);
        assertEquals("5.0만 / 20.0만", hero.amountText);
        assertEquals(25, hero.percent);
        assertEquals("25%", hero.percentText);

        List<MainScreenModel.QuickItem> items = MainScreenModel.quickItems(cards);
        assertEquals("달성 완료", items.get(0).badge);
        assertEquals("진행중", items.get(1).badge);
        assertEquals("신한카드", items.get(1).name);
        assertEquals("10.0만 / 40.0만", items.get(2).amountText);
        assertEquals("대기", items.get(2).badge);
    }

    @Test
    public void quickBadgeText_mapsStatuses() {
        assertEquals("진행중", MainScreenModel.quickBadgeText(CardPlan.Status.RECOMMEND));
        assertEquals("달성 완료", MainScreenModel.quickBadgeText(CardPlan.Status.DONE));
        assertEquals("대기", MainScreenModel.quickBadgeText(CardPlan.Status.WAIT));
    }

    // ---------------------------------------------------------------- 서식

    @Test
    public void manRangeText_alwaysOneDecimal() {
        assertEquals("18.0만 / 30.0만", MainScreenModel.manRangeText(180000L, 300000L));
        assertEquals("0.0만 / 30.0만", MainScreenModel.manRangeText(0L, 300000L));
        assertEquals("17.3만 / 30.0만", MainScreenModel.manRangeText(173000L, 300000L));
        assertEquals("0.5만 / 30.0만", MainScreenModel.manRangeText(5000L, 300000L));
    }

    @Test
    public void wonText_formatsWithCommas() {
        assertEquals("300,000원", MainScreenModel.wonText(300000L));
        assertEquals("0원", MainScreenModel.wonText(-10L));
    }
}
