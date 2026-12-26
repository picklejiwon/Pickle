package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * v1.4 카드 모델·JSON 저장 단위 테스트 — {@link CardItem} (순수 자바).
 */
public class CardItemTest {

    @Test
    public void constructor_normalizesKeyAndTrimsFields() {
        CardItem card = new CardItem("  WOORI ", "  우리카드 ", " 우리 ", 300000L, 180000L);
        assertEquals("woori", card.key);
        assertEquals("우리카드", card.name);
        assertEquals("우리", card.match);
        assertEquals(300000L, card.goal);
        assertEquals(180000L, card.spent);

        CardItem negative = new CardItem("c1", "신한", "신한", -5L, -100L);
        assertEquals(0L, negative.goal);
        assertEquals(0L, negative.spent);
    }

    @Test
    public void withers_keepOtherFields() {
        CardItem base = new CardItem("woori", "우리카드", "우리", 300000L, 180000L);

        CardItem renamed = base.withName("롯데카드");
        assertEquals("woori", renamed.key);
        assertEquals("롯데카드", renamed.name);
        assertEquals("우리", renamed.match);
        assertEquals(300000L, renamed.goal);
        assertEquals(180000L, renamed.spent);

        assertEquals(400000L, base.withGoal(400000L).goal);
        assertEquals(0L, base.withSpent(0L).spent);
        assertEquals("신한", base.withMatch("신한").match);
        assertEquals(180000L, base.withMatch("신한").spent);
    }

    @Test
    public void jsonList_roundTripsAndPreservesOrder() {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                new CardItem("woori", "우리카드", "우리", 300000L, 180000L),
                new CardItem("cmf3k2ab", "신한 \"카드\"", "신한", 200000L, 0L),
                new CardItem("lotte", "롯데카드", "롯데", 400000L, 400000L)));

        String json = CardItem.toJsonList(cards);
        assertEquals("[{\"key\":\"woori\",\"name\":\"우리카드\",\"match\":\"우리\",\"goal\":300000,\"spent\":180000},"
                + "{\"key\":\"cmf3k2ab\",\"name\":\"신한 \\\"카드\\\"\",\"match\":\"신한\",\"goal\":200000,\"spent\":0},"
                + "{\"key\":\"lotte\",\"name\":\"롯데카드\",\"match\":\"롯데\",\"goal\":400000,\"spent\":400000}]", json);

        List<CardItem> parsed = CardItem.parseList(json);
        assertEquals(cards, parsed);
        assertEquals("woori", parsed.get(0).key);
        assertEquals("cmf3k2ab", parsed.get(1).key);
        assertEquals("신한 \"카드\"", parsed.get(1).name);
        assertEquals("lotte", parsed.get(2).key);
    }

    @Test
    public void parseList_missingMatchDerivesFromName_andMissingFieldsFallback() {
        String json = "[{\"key\":\"c1abc\",\"name\":\"신한카드\",\"goal\":\"200,000\",\"spent\":1500.4}]";
        List<CardItem> parsed = CardItem.parseList(json);
        assertEquals(1, parsed.size());
        assertEquals("신한카드", parsed.get(0).name);
        assertEquals("신한", parsed.get(0).match);
        assertEquals(200000L, parsed.get(0).goal);
        assertEquals(1500L, parsed.get(0).spent);

        List<CardItem> noName = CardItem.parseList("[{\"key\":\"c1abc\",\"goal\":1000}]");
        assertEquals(1, noName.size());
        assertEquals("c1abc", noName.get(0).name);
        assertEquals(1000L, noName.get(0).goal);
    }

    @Test
    public void parseList_badInput_returnsEmptyList() {
        assertTrue(CardItem.parseList(null).isEmpty());
        assertTrue(CardItem.parseList("").isEmpty());
        assertTrue(CardItem.parseList("   ").isEmpty());
        assertTrue(CardItem.parseList("{broken").isEmpty());
        assertTrue(CardItem.parseList("{\"key\":\"woori\"}").isEmpty());
        assertTrue(CardItem.parseList("[]").isEmpty());
        assertTrue(CardItem.parseList("[1, 2, \"x\", {\"name\":\"no key\"}]").isEmpty());
    }

    @Test
    public void toJsonList_emptyOrNull_isEmptyArray() {
        assertEquals("[]", CardItem.toJsonList(Collections.emptyList()));
        assertEquals("[]", CardItem.toJsonList(null));
    }

    @Test
    public void equalsAndHashCode_compareAllFields() {
        CardItem a = new CardItem("woori", "우리카드", "우리", 300000L, 180000L);
        CardItem b = new CardItem("woori", "우리카드", "우리", 300000L, 180000L);
        CardItem c = new CardItem("woori", "우리카드", "우리", 300000L, 170000L);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }
}
