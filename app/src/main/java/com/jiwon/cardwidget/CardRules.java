package com.jiwon.cardwidget;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 카드 구성(추가·삭제·이름·목표·순서·집계 키워드) 규칙 — 순수 자바(Android 의존 없음, 단위 테스트 대상). (v1.4)
 *
 * <p>앱의 카드 관리 화면과 서버({@code Code.gs save_config})가 같은 규칙을 쓴다. 검증 결과는
 * 오류 코드 문자열로 돌려주고, 사용자 문구는 {@link ServerSync#explainError(String)}로 바꾼다.</p>
 *
 * <ul>
 *   <li>카드 수: 최소 1장 ~ 최대 6장</li>
 *   <li>카드 이름: 앞뒤 공백 제거 후 1~20자</li>
 *   <li>집계 키워드(match): 1~20자, 카드 이름 안에 들어 있는 문자열, {@code * ? ~ "} 금지(시트 SUMIF 와일드카드·수식 안전), 카드끼리 서로 겹치지 않아야 함</li>
 *   <li>목표 금액: 1원 ~ 9,999,999,999원, 정수</li>
 *   <li>키: 소문자로 시작하는 소문자·숫자·밑줄 2~24자 ({@code ^[a-z][a-z0-9_]{1,23}$}) — 기본 3장은 woori·lotte·hana</li>
 * </ul>
 */
public final class CardRules {

    public static final int MIN_CARDS = 1;
    public static final int MAX_CARDS = 6;
    public static final int MAX_NAME_LENGTH = 20;
    public static final int MAX_MATCH_LENGTH = 20;
    public static final long MIN_GOAL = 1L;
    public static final long MAX_GOAL = 9_999_999_999L;

    /** v1.3.2의 기본 카드 3장 (마이그레이션·초기화에 쓴다) */
    public static final String[] DEFAULT_KEYS = {"woori", "lotte", "hana"};
    public static final String[] DEFAULT_NAMES = {"우리카드", "롯데카드", "하나카드"};
    public static final String[] DEFAULT_MATCHES = {"우리", "롯데", "하나"};
    public static final long[] DEFAULT_GOALS = {300000L, 400000L, 500000L};
    public static final long[] DEFAULT_SPENTS = {180000L, 400000L, 220000L};
    public static final String DEFAULT_MONTH = "2026-12";

    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,23}$");
    private static final String FORBIDDEN_MATCH_CHARS = "*?~\"";

    private CardRules() {
    }

    // ---------------------------------------------------------------- 기본 목록

    /** 처음 실행·임시 데이터 초기화 때 쓰는 카드 3장 (기본 사용액·목표 그대로 — v1.3.2와 같은 값) */
    public static List<CardItem> defaultCards() {
        List<CardItem> cards = new ArrayList<>();
        for (int i = 0; i < DEFAULT_KEYS.length; i++) {
            cards.add(new CardItem(DEFAULT_KEYS[i], DEFAULT_NAMES[i], DEFAULT_MATCHES[i],
                    DEFAULT_GOALS[i], DEFAULT_SPENTS[i]));
        }
        return cards;
    }

    // ---------------------------------------------------------------- 정규화

    /** 앞뒤 공백 제거 후 이름 최대 길이(20자)로 자른다. 비어 있으면 빈 문자열. */
    public static String normalizeName(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            trimmed = trimmed.substring(0, MAX_NAME_LENGTH).trim();
        }
        return trimmed;
    }

    /** 앞뒤 공백 제거 후 키워드 최대 길이(20자)로 자른다. 비어 있으면 빈 문자열. */
    public static String normalizeMatch(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_MATCH_LENGTH) {
            trimmed = trimmed.substring(0, MAX_MATCH_LENGTH).trim();
        }
        return trimmed;
    }

    /**
     * 카드 이름에서 집계 키워드를 자동으로 만든다. 끝의 {@code 카드}를 떼고 남는 게 있으면 그걸 쓴다.
     * {@code 우리카드 → 우리}, {@code 신한카드 → 신한}, {@code 현대카드M → 현대카드M}, {@code 카드 → 카드}
     */
    public static String matchFromName(String name) {
        String normalized = normalizeName(name);
        if (normalized.isEmpty()) return "";
        String shortName = CardPlan.shortName(normalized);
        if (shortName.isEmpty()) shortName = normalized;
        return normalizeMatch(shortName);
    }

    // ---------------------------------------------------------------- 검증

    public static boolean isValidKey(String key) {
        if (key == null) return false;
        return KEY_PATTERN.matcher(key.trim()).matches();
    }

    public static boolean isValidName(String name) {
        if (name == null) return false;
        String trimmed = name.trim();
        return !trimmed.isEmpty() && trimmed.length() <= MAX_NAME_LENGTH;
    }

    /** 집계 키워드: 1~20자이고 시트 SUMIF 와일드카드 문자(* ? ~)와 따옴표(")가 없어야 한다. */
    public static boolean isValidMatch(String match) {
        if (match == null) return false;
        String trimmed = match.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_MATCH_LENGTH) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            if (FORBIDDEN_MATCH_CHARS.indexOf(trimmed.charAt(i)) >= 0) return false;
        }
        return true;
    }

    /** 집계 키워드가 카드 이름 안에 들어 있는지 (대소문자 무시) */
    public static boolean matchInName(String name, String match) {
        if (name == null || match == null) return false;
        String n = name.trim().toLowerCase(Locale.ROOT);
        String m = match.trim().toLowerCase(Locale.ROOT);
        return !m.isEmpty() && n.contains(m);
    }

    public static boolean isValidGoal(long goal) {
        return goal >= MIN_GOAL && goal <= MAX_GOAL;
    }

    /**
     * 카드 목록 전체를 검증한다. 문제가 없으면 {@code null}, 있으면 오류 코드
     * ({@code cards_empty}, {@code too_many_cards}, {@code invalid_card_key}, {@code invalid_card_name},
     * {@code invalid_match}, {@code match_not_in_name}, {@code duplicate_key}, {@code duplicate_match},
     * {@code invalid_goal})를 돌려준다.
     */
    public static String validateCards(List<CardItem> cards) {
        if (cards == null || cards.isEmpty()) return "cards_empty";
        if (cards.size() > MAX_CARDS) return "too_many_cards";
        Set<String> keys = new HashSet<>();
        List<String> matches = new ArrayList<>();
        for (CardItem card : cards) {
            if (card == null) return "invalid_card_key";
            if (!isValidKey(card.key)) return "invalid_card_key";
            if (!keys.add(card.key)) return "duplicate_key";
            if (!isValidName(card.name)) return "invalid_card_name";
            if (!isValidGoal(card.goal)) return "invalid_goal";
            if (!isValidMatch(card.match)) return "invalid_match";
            if (!matchInName(card.name, card.match)) return "match_not_in_name";
            String lower = card.match.toLowerCase(Locale.ROOT);
            for (String seen : matches) {
                // 같은 키워드이거나 한쪽이 다른 쪽을 포함하면 시트 SUMIF 합산이 겹치므로 거부한다.
                if (seen.contains(lower) || lower.contains(seen)) return "duplicate_match";
            }
            matches.add(lower);
        }
        return null;
    }

    // ---------------------------------------------------------------- 키 만들기

    /**
     * 새 카드 키를 만든다. {@code c} + 36진수 시드(시간)로 짧고 URL·JSON에 안전한 소문자 키를 만들고,
     * 이미 있으면 뒤에 {@code _2, _3 …}을 붙인다. 예) {@code cmf3k2ab}
     */
    public static String generateKey(Collection<String> existingKeys, long seed) {
        Set<String> existing = new HashSet<>();
        if (existingKeys != null) {
            for (String key : existingKeys) {
                if (key != null) existing.add(key.trim().toLowerCase(Locale.ROOT));
            }
        }
        String base = "c" + Long.toString(Math.max(0L, seed), 36);
        String candidate = base;
        int suffix = 2;
        while (existing.contains(candidate) || !isValidKey(candidate)) {
            candidate = base + "_" + suffix;
            suffix++;
            if (suffix > 9999) break;
        }
        return candidate;
    }

    /** 카드 목록에서 key 위치를 찾는다. 없으면 -1 */
    public static int indexOfKey(List<CardItem> cards, String key) {
        if (cards == null || key == null) return -1;
        String wanted = key.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < cards.size(); i++) {
            CardItem card = cards.get(i);
            if (card != null && card.key.equals(wanted)) return i;
        }
        return -1;
    }
}
