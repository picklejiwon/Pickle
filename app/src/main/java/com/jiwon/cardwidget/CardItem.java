package com.jiwon.cardwidget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 카드 한 장 — 정의(키 · 이름 · 집계 키워드 · 목표 금액)와 이번 달 사용액을 함께 담는 불변 모델.
 * 순수 자바(Android 의존 없음)라 단위 테스트 대상이 된다. (v1.4)
 *
 * <p>목록 순서가 곧 쿠팡 결제 추천 순서(위 → 아래)다. v1.3.2까지 고정이던
 * {@code 우리카드 · 롯데카드 · 하나카드} 3장은 이 모델의 기본 목록(키 {@code woori · lotte · hana})으로
 * 마이그레이션되고, 앱에서 카드를 추가하면 새 키(예: {@code cmf3k2ab})가 붙는다.</p>
 *
 * <ul>
 *   <li>{@code key} — 서버(시트)와 주고받는 안정적인 식별자. 이름을 바꾸거나 순서를 바꿔도 그대로다.</li>
 *   <li>{@code name} — 앱·위젯에 보이는 카드 이름 (예: {@code 우리카드})</li>
 *   <li>{@code match} — 시트 '사용내역' 탭의 카드 칸에서 이 카드로 합산할 키워드 (예: {@code 우리}).
 *       카드 이름 안에 들어 있는 문자열이어야 한다. 비어 있으면 이름에서 자동으로 만든다.</li>
 *   <li>{@code goal} — 이번 달 목표 금액(원). 1원 이상.</li>
 *   <li>{@code spent} — 이번 달 사용액(원). 서버 동기화·직접 입력으로 바뀐다.</li>
 * </ul>
 */
public final class CardItem {

    public final String key;
    public final String name;
    public final String match;
    public final long goal;
    public final long spent;

    public CardItem(String key, String name, String match, long goal, long spent) {
        this.key = normalizeKey(key);
        this.name = name == null ? "" : name.trim();
        this.match = match == null ? "" : match.trim();
        this.goal = Math.max(0L, goal);
        this.spent = Math.max(0L, spent);
    }

    /** 기본 키는 소문자로 정규화한다. (서버 카드 key 와 대소문자 차이로 어긋나지 않게) */
    static String normalizeKey(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    public CardItem withName(String newName) {
        return new CardItem(key, newName, match, goal, spent);
    }

    public CardItem withMatch(String newMatch) {
        return new CardItem(key, name, newMatch, goal, spent);
    }

    public CardItem withGoal(long newGoal) {
        return new CardItem(key, name, match, newGoal, spent);
    }

    public CardItem withSpent(long newSpent) {
        return new CardItem(key, name, match, goal, newSpent);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CardItem)) return false;
        CardItem other = (CardItem) o;
        return goal == other.goal && spent == other.spent
                && key.equals(other.key) && name.equals(other.name) && match.equals(other.match);
    }

    @Override
    public int hashCode() {
        int result = key.hashCode();
        result = 31 * result + name.hashCode();
        result = 31 * result + match.hashCode();
        result = 31 * result + Long.hashCode(goal);
        result = 31 * result + Long.hashCode(spent);
        return result;
    }

    @Override
    public String toString() {
        return "CardItem{" + key + ", " + name + ", match=" + match + ", goal=" + goal + ", spent=" + spent + "}";
    }

    // ---------------------------------------------------------------- JSON 저장 (SharedPreferences용)

    /** 카드 목록을 JSON 배열 문자열로 바꾼다. {@code [{"key":"woori","name":"우리카드","match":"우리","goal":300000,"spent":180000}, ...]} */
    public static String toJsonList(List<CardItem> cards) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        if (cards != null) {
            boolean first = true;
            for (CardItem card : cards) {
                if (card == null) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append('{');
                sb.append("\"key\":").append(ServerSync.jsonString(card.key)).append(',');
                sb.append("\"name\":").append(ServerSync.jsonString(card.name)).append(',');
                sb.append("\"match\":").append(ServerSync.jsonString(card.match)).append(',');
                sb.append("\"goal\":").append(card.goal).append(',');
                sb.append("\"spent\":").append(card.spent);
                sb.append('}');
            }
        }
        sb.append(']');
        return sb.toString();
    }

    /**
     * JSON 배열 문자열을 카드 목록으로 읽는다. 비어 있거나 형식이 깨졌으면 빈 목록을 돌려준다.
     * (호출한 쪽에서 레거시 키 마이그레이션이나 기본값으로 이어 간다.)
     */
    public static List<CardItem> parseList(String json) {
        if (json == null) return Collections.emptyList();
        String trimmed = json.trim();
        if (trimmed.isEmpty()) return Collections.emptyList();
        Object root;
        try {
            root = ServerSync.parseJson(trimmed);
        } catch (IllegalArgumentException e) {
            return Collections.emptyList();
        }
        if (!(root instanceof List)) return Collections.emptyList();
        List<CardItem> result = new ArrayList<>();
        for (Object item : (List<?>) root) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> map = (Map<?, ?>) item;
            String key = normalizeKey(asString(map.get("key")));
            if (key.isEmpty()) continue;
            String name = asString(map.get("name")).trim();
            String match = asString(map.get("match")).trim();
            long goal = asLong(map.get("goal"), 0L);
            long spent = asLong(map.get("spent"), 0L);
            if (name.isEmpty()) name = key;
            if (match.isEmpty()) match = CardRules.matchFromName(name);
            result.add(new CardItem(key, name, match, goal, spent));
        }
        return result;
    }

    private static String asString(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static long asLong(Object value, long fallback) {
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return fallback;
            return Math.round(d);
        }
        if (value instanceof String) {
            String s = ((String) value).trim().replace(",", "");
            if (s.isEmpty()) return fallback;
            try {
                return Math.round(Double.parseDouble(s));
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
        return fallback;
    }
}
