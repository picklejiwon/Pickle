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
 * v1.5.2 메인 화면(순수 구글 시트 연동 현황판) 계산 모델 단위 테스트 — {@link MainScreenModel} (순수 자바).
 *
 * <p>검증 항목: 히어로(추천 배지·카드명·남은 금액·금액/진행률·전부 달성 전환 카드), 카드별 현황 목록
 * (카드명 · 사용액/목표액 · 남은 금액/달성완료 · 진행률), 달성 카드 투명도 상수(0.32f),
 * 하단 바(마지막 시트 동기화 시각 · 버전)와 컴팩트 업데이트 배너 문구.</p>
 */
public class MainScreenModelTest {

    private static List<CardItem> defaults() {
        return new ArrayList<>(CardRules.defaultCards());
    }

    private static CardItem card(String key, String name, long goal, long spent) {
        return new CardItem(key, name, CardRules.matchFromName(name), goal, spent);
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

    @Test
    public void hero_allDone_whenEveryCardReachesOrExceedsGoal() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("woori", "우리카드", 300000L, 350000L),
                card("lotte", "롯데카드", 400000L, 400000L)));

        MainScreenModel.Hero hero = MainScreenModel.hero(cards, "쿠팡와우카드");

        assertTrue(hero.allDone);
        assertEquals("전부 달성", hero.badge);
        assertEquals("쿠팡와우카드", hero.name);
        assertEquals(100, hero.percent);
        assertEquals("75.0만 / 70.0만", hero.amountText);
    }

    // ---------------------------------------------------------------- 카드별 현황 목록

    @Test
    public void cardRows_defaultCards_showsAmountRemainAndBar() {
        List<MainScreenModel.CardRow> rows = MainScreenModel.cardRows(defaults());

        assertEquals(3, rows.size());

        MainScreenModel.CardRow woori = rows.get(0);
        assertEquals("woori", woori.key);
        assertEquals("우리카드", woori.name);
        assertEquals("18.0만 / 30.0만", woori.amountText);
        assertEquals("12.0만 남음", woori.remainText);
        assertEquals(60, woori.percent);
        assertFalse(woori.achieved);
        assertTrue(woori.recommended);

        MainScreenModel.CardRow lotte = rows.get(1);
        assertEquals("lotte", lotte.key);
        assertEquals("롯데카드", lotte.name);
        assertEquals("40.0만 / 40.0만", lotte.amountText);
        assertEquals("달성완료", lotte.remainText);
        assertEquals(100, lotte.percent);
        assertTrue(lotte.achieved);
        assertFalse(lotte.recommended);

        MainScreenModel.CardRow hana = rows.get(2);
        assertEquals("hana", hana.key);
        assertEquals("하나카드", hana.name);
        assertEquals("22.0만 / 50.0만", hana.amountText);
        assertEquals("28.0만 남음", hana.remainText);
        assertEquals(44, hana.percent);
        assertFalse(hana.achieved);
        assertFalse(hana.recommended);
    }

    @Test
    public void cardRows_followCardOrderAndCapUnachievedBarAt99() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("lotte", "롯데카드", 400000L, 400000L),
                card("woori", "우리카드", 300000L, 299000L),
                card("cmf3k2ab", "신한카드", 200000L, 0L),
                card("cabc", "현대카드", 100000L, 100000L)));

        List<MainScreenModel.CardRow> rows = MainScreenModel.cardRows(cards);

        assertEquals(4, rows.size());
        // 순서 = 카드 목록 순서 그대로 (추천 판정은 첫 미달성인 우리카드)
        assertEquals("lotte", rows.get(0).key);
        assertTrue(rows.get(0).achieved);
        assertEquals("달성완료", rows.get(0).remainText);

        MainScreenModel.CardRow woori = rows.get(1);
        assertEquals("woori", woori.key);
        assertTrue(woori.recommended);
        assertEquals("1,000원 남음", woori.remainText);   // 1만 원 미만은 원 단위로 표시
        assertEquals(99, woori.percent);       // 299000 / 300000 → 100% 로 반올림되지만 99로 자른다

        MainScreenModel.CardRow shinhan = rows.get(2);
        assertEquals("cmf3k2ab", shinhan.key);
        assertEquals("신한카드", shinhan.name);
        assertEquals("0.0만 / 20.0만", shinhan.amountText);
        assertEquals("20.0만 남음", shinhan.remainText);
        assertEquals(0, shinhan.percent);
        assertFalse(shinhan.recommended);

        assertTrue(rows.get(3).achieved);
        assertEquals("현대카드", rows.get(3).name);
    }

    @Test
    public void cardRows_allDone_everyRowIsAchievedAndFaded() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                card("woori", "우리카드", 300000L, 300000L),
                card("hana", "하나카드", 500000L, 550000L)));

        List<MainScreenModel.CardRow> rows = MainScreenModel.cardRows(cards);

        assertEquals(2, rows.size());
        for (MainScreenModel.CardRow row : rows) {
            assertTrue(row.achieved);
            assertFalse(row.recommended);
            assertEquals("달성완료", row.remainText);
            assertEquals(100, row.percent);
        }
    }

    @Test
    public void cardRows_singleCardAndEmptyList() {
        List<CardItem> one = new ArrayList<>(Collections.singletonList(
                card("woori", "우리카드", 300000L, 300000L)));
        List<MainScreenModel.CardRow> oneRows = MainScreenModel.cardRows(one);
        assertEquals(1, oneRows.size());
        assertEquals("달성완료", oneRows.get(0).remainText);
        assertFalse(oneRows.get(0).recommended);

        assertTrue(MainScreenModel.cardRows(null).isEmpty());
        assertTrue(MainScreenModel.cardRows(new ArrayList<>()).isEmpty());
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

        List<MainScreenModel.CardRow> rows = MainScreenModel.cardRows(cards);
        assertTrue(rows.get(0).achieved);
        assertEquals("달성완료", rows.get(0).remainText);
        assertTrue(rows.get(1).recommended);
        assertEquals("신한카드", rows.get(1).name);
        assertEquals("15.0만 남음", rows.get(1).remainText);
        assertEquals("10.0만 / 40.0만", rows.get(2).amountText);
        assertEquals("30.0만 남음", rows.get(2).remainText);
        assertFalse(rows.get(2).recommended);
    }

    // ---------------------------------------------------------------- 남은 금액 · 투명도

    @Test
    public void remainText_doneWhenAchieved() {
        assertEquals("달성완료", MainScreenModel.remainText(300000L, 300000L));
        assertEquals("달성완료", MainScreenModel.remainText(350000L, 300000L));
        assertEquals("달성완료", MainScreenModel.remainText(1L, 1L));
    }

    @Test
    public void remainText_oneDecimalForManWonAndWonForUnderTenThousand() {
        assertEquals("12.0만 남음", MainScreenModel.remainText(180000L, 300000L));
        assertEquals("12.7만 남음", MainScreenModel.remainText(173000L, 300000L));
        assertEquals("30.0만 남음", MainScreenModel.remainText(0L, 300000L));
        assertEquals("1.0만 남음", MainScreenModel.remainText(290000L, 300000L));
        assertEquals("9,999원 남음", MainScreenModel.remainText(290001L, 300000L));
        assertEquals("5,000원 남음", MainScreenModel.remainText(295000L, 300000L));
        assertEquals("1원 남음", MainScreenModel.remainText(299999L, 300000L));
    }

    @Test
    public void achievedCardAlpha_is032f() {
        assertEquals(0.32f, MainScreenModel.ACHIEVED_ALPHA, 0.0001f);
    }

    @Test
    public void achievedBannerConstants_arePlainText() {
        assertEquals("달성완료", MainScreenModel.REMAIN_DONE);
        assertEquals("전부 달성", MainScreenModel.HERO_BADGE_ALL_DONE);
        assertEquals("추천", MainScreenModel.HERO_BADGE_RECOMMEND);
    }

    // ---------------------------------------------------------------- 하단 바 · 업데이트 배너 문구

    @Test
    public void sheetSyncLabel_showsSeoulTimeOrNever() {
        assertEquals("마지막 시트 동기화: 아직 없음", MainScreenModel.sheetSyncLabel(0L));
        assertEquals("마지막 시트 동기화: 아직 없음", MainScreenModel.sheetSyncLabel(-10L));
        // 2026-12-27 04:30:00 KST = 2026-12-26 19:30:00 UTC = 1798313400000 ms
        assertEquals("마지막 시트 동기화: 2026-12-27 04:30",
                MainScreenModel.sheetSyncLabel(1798313400000L));
    }

    @Test
    public void versionLabel_showsBuildVersionName() {
        assertEquals("v1.5.2", MainScreenModel.versionLabel("1.5.2"));
        assertEquals("v1.5.2", MainScreenModel.versionLabel(" 1.5.2 "));
        assertEquals("v", MainScreenModel.versionLabel(null));
    }

    @Test
    public void updateBannerTitle_formatsNewVersion() {
        assertEquals("새 버전 v1.5.3 출시됨", MainScreenModel.updateBannerTitle("1.5.3"));
        assertEquals("새 버전 v2.0.0 출시됨", MainScreenModel.updateBannerTitle(" 2.0.0 "));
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
