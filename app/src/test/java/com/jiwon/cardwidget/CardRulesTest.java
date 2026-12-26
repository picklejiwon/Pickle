package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * v1.4 카드 관리 규칙 단위 테스트 — {@link CardRules} (순수 자바).
 *
 * <p>기본 3장 · 이름/집계 키워드 정규화 · 검증 오류 코드 · 키 생성 · 위치 찾기.</p>
 */
public class CardRulesTest {

    private static CardItem card(String key, String name, String match, long goal, long spent) {
        return new CardItem(key, name, match, goal, spent);
    }

    private static List<CardItem> defaults() {
        return new ArrayList<>(CardRules.defaultCards());
    }

    // ---------------------------------------------------------------- 기본 목록

    @Test
    public void defaultCards_matchLegacyV132Values() {
        List<CardItem> cards = CardRules.defaultCards();
        assertEquals(3, cards.size());

        assertEquals("woori", cards.get(0).key);
        assertEquals("우리카드", cards.get(0).name);
        assertEquals("우리", cards.get(0).match);
        assertEquals(300000L, cards.get(0).goal);
        assertEquals(180000L, cards.get(0).spent);

        assertEquals("lotte", cards.get(1).key);
        assertEquals(400000L, cards.get(1).goal);
        assertEquals(400000L, cards.get(1).spent);

        assertEquals("hana", cards.get(2).key);
        assertEquals("하나", cards.get(2).match);
        assertEquals(500000L, cards.get(2).goal);
        assertEquals(220000L, cards.get(2).spent);

        assertNull(CardRules.validateCards(cards));
    }

    // ---------------------------------------------------------------- 정규화 · 자동 키워드

    @Test
    public void normalizeName_trimsAndCapsAt20() {
        assertEquals("우리카드", CardRules.normalizeName("  우리카드  "));
        assertEquals("", CardRules.normalizeName(null));
        assertEquals("", CardRules.normalizeName("   "));
        String longName = "아주아주아주아주아주아주아주아주아주아주 긴 카드 이름";
        assertEquals(20, CardRules.normalizeName(longName).length());
    }

    @Test
    public void matchFromName_stripsCardSuffix() {
        assertEquals("우리", CardRules.matchFromName("우리카드"));
        assertEquals("신한", CardRules.matchFromName("신한카드"));
        assertEquals("현대카드M", CardRules.matchFromName("현대카드M"));
        assertEquals("카드", CardRules.matchFromName("카드"));
        assertEquals("", CardRules.matchFromName("  "));
    }

    @Test
    public void normalizeMatch_trimsAndCapsAt20() {
        assertEquals("신한", CardRules.normalizeMatch("  신한 "));
        assertEquals("", CardRules.normalizeMatch(null));
        String longMatch = "가나다라마바사아자차카타파하가나다라마바사";
        assertEquals(20, CardRules.normalizeMatch(longMatch).length());
    }

    // ---------------------------------------------------------------- 검증

    @Test
    public void validateCards_acceptsOneToSixValidCards() {
        List<CardItem> one = Collections.singletonList(card("c1abc", "신한카드", "신한", 200000L, 0L));
        assertNull(CardRules.validateCards(one));

        List<CardItem> six = defaults();
        six.add(card("ca", "신한카드", "신한", 100000L, 0L));
        six.add(card("cb", "현대카드", "현대", 100000L, 0L));
        six.add(card("cc", "삼성카드", "삼성", 100000L, 0L));
        assertEquals(6, six.size());
        assertNull(CardRules.validateCards(six));

        six.add(card("cd", "KB카드", "KB", 100000L, 0L));
        assertEquals("too_many_cards", CardRules.validateCards(six));
    }

    @Test
    public void validateCards_rejectsEmptyAndNull() {
        assertEquals("cards_empty", CardRules.validateCards(null));
        assertEquals("cards_empty", CardRules.validateCards(new ArrayList<>()));
    }

    @Test
    public void validateCards_rejectsInvalidFieldsWithCodes() {
        assertEquals("invalid_card_key", CardRules.validateCards(List.of(card("BAD KEY", "우리카드", "우리", 300000L, 0L))));
        assertEquals("invalid_card_key", CardRules.validateCards(List.of(card("a", "우리카드", "우리", 300000L, 0L))));
        assertEquals("invalid_card_name", CardRules.validateCards(List.of(card("c1abc", "   ", "우리", 300000L, 0L))));
        assertEquals("invalid_card_name", CardRules.validateCards(List.of(card("c1abc", "가나다라마바사아자차카타파하가나다라마바사아자차", "가", 300000L, 0L))));
        assertEquals("invalid_goal", CardRules.validateCards(List.of(card("c1abc", "우리카드", "우리", 0L, 0L))));
        assertEquals("invalid_goal", CardRules.validateCards(List.of(card("c1abc", "우리카드", "우리", CardRules.MAX_GOAL + 1, 0L))));
        assertEquals("invalid_match", CardRules.validateCards(List.of(card("c1abc", "우리카드", "  ", 300000L, 0L))));
        assertEquals("invalid_match", CardRules.validateCards(List.of(card("c1abc", "우리*카드", "우리*", 300000L, 0L))));
        assertEquals("invalid_match", CardRules.validateCards(List.of(card("c1abc", "우리~카드", "우리~", 300000L, 0L))));
        assertEquals("invalid_match", CardRules.validateCards(List.of(card("c1abc", "우리?카드", "우리?", 300000L, 0L))));
        assertEquals("invalid_match", CardRules.validateCards(List.of(card("c1abc", "우리\"카드", "우리\"", 300000L, 0L))));
        assertEquals("match_not_in_name", CardRules.validateCards(List.of(card("c1abc", "우리카드", "신한", 300000L, 0L))));
    }

    @Test
    public void validateCards_rejectsDuplicateKeysAndMatches() {
        List<CardItem> dupKey = Arrays.asList(
                card("woori", "우리카드", "우리", 300000L, 0L),
                card("woori", "신한카드", "신한", 200000L, 0L));
        assertEquals("duplicate_key", CardRules.validateCards(dupKey));

        List<CardItem> dupMatch = Arrays.asList(
                card("a1", "우리카드", "우리", 300000L, 0L),
                card("a2", "우리카드2", "우리", 200000L, 0L));
        assertEquals("duplicate_match", CardRules.validateCards(dupMatch));

        // 대소문자만 다른 키워드도 중복으로 본다
        List<CardItem> dupMatchCase = Arrays.asList(
                card("a1", "KB카드", "KB", 300000L, 0L),
                card("a2", "kb카드", "kb", 200000L, 0L));
        assertEquals("duplicate_match", CardRules.validateCards(dupMatchCase));

        // 한쪽 키워드가 다른 키워드를 포함해도 SUMIF 합산이 겹치므로 거부한다
        List<CardItem> overlapMatch = Arrays.asList(
                card("a1", "우리카드", "우리", 300000L, 0L),
                card("a2", "우리카드골드", "우리카드", 200000L, 0L));
        assertEquals("duplicate_match", CardRules.validateCards(overlapMatch));
    }

    @Test
    public void matchInName_isCaseInsensitiveAndSubstring() {
        assertTrue(CardRules.matchInName("우리카드", "우리"));
        assertTrue(CardRules.matchInName("KB국민카드", "국민"));
        assertFalse(CardRules.matchInName("우리카드", "신한"));
        assertFalse(CardRules.matchInName("우리카드", ""));
        assertFalse(CardRules.matchInName(null, "우리"));
    }

    @Test
    public void isValidKey_followsPattern() {
        assertTrue(CardRules.isValidKey("woori"));
        assertTrue(CardRules.isValidKey("cmf3k2ab"));
        assertTrue(CardRules.isValidKey("card_2"));
        assertFalse(CardRules.isValidKey("Woori"));
        assertFalse(CardRules.isValidKey("1woori"));
        assertFalse(CardRules.isValidKey("a"));
        assertFalse(CardRules.isValidKey("우리"));
        assertFalse(CardRules.isValidKey(null));
    }

    // ---------------------------------------------------------------- 키 생성 · 위치

    @Test
    public void generateKey_prefixesCAndAvoidsCollisions() {
        String key = CardRules.generateKey(Collections.emptyList(), 1735200000000L);
        assertEquals("c", key.substring(0, 1));
        assertTrue(CardRules.isValidKey(key));
        assertFalse(key.contains("-"));

        // 같은 시드 충돌 시 _2, _3 …
        List<String> existing = new ArrayList<>();
        existing.add(key);
        String second = CardRules.generateKey(existing, 1735200000000L);
        assertEquals(key + "_2", second);
        existing.add(second);
        assertEquals(key + "_3", CardRules.generateKey(existing, 1735200000000L));

        // 대문자로 저장된 기존 키도 충돌로 본다
        assertEquals(key + "_2", CardRules.generateKey(Collections.singletonList(key.toUpperCase()), 1735200000000L));
    }

    @Test
    public void indexOfKey_findsByNormalizedKey() {
        List<CardItem> cards = defaults();
        assertEquals(0, CardRules.indexOfKey(cards, "woori"));
        assertEquals(1, CardRules.indexOfKey(cards, " LOTTE "));
        assertEquals(2, CardRules.indexOfKey(cards, "hana"));
        assertEquals(-1, CardRules.indexOfKey(cards, "unknown"));
        assertEquals(-1, CardRules.indexOfKey(cards, null));
        assertEquals(-1, CardRules.indexOfKey(null, "woori"));
    }
}
