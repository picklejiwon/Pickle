package com.jiwon.cardwidget;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Google Apps Script 웹앱 실시간 연동 — 순수 자바(Android 의존 없음, 단위 테스트 대상).
 *
 * <p>서버 API 규격 ({@code Code.gs} v1.4, v1.0 응답과 하위 호환):</p>
 * <pre>
 * GET  {webAppUrl}?token={token}
 *   → {"ok":true,"apiVersion":2,"maxCards":6,"month":"2026-12","updatedAt":"...",
 *      "transitionCard":"쿠팡와우카드",
 *      "cards":[{"key":"woori","name":"우리카드","match":"우리","used":180000,"goal":300000}, ...]}
 * POST {webAppUrl}  (Content-Type: application/json, 302 리다이렉트는 CardStore가 따라감)
 *   → {"token":"...","action":"add","cardKey":"woori","amount":10000,"note":"위젯 앱 입력"}
 *   → {"token":"...","action":"set","cardKey":"woori","amount":250000,"note":"위젯 앱 입력"}
 *   → {"token":"...","action":"save_config","transitionCard":"쿠팡와우카드",
 *      "cards":[{"key":"woori","name":"우리카드","match":"우리","goal":300000}, ...]}
 *   응답은 GET과 동일한 최신 상태 JSON.
 * </pre>
 *
 * <p>v1.4: 카드 키 매핑({@code woori·lotte·hana})을 없앴다. 카드마다 {@link CardItem#key}가 있고
 * add·set·save_config 모두 그 키를 그대로 쓴다. 카드 구성 저장은 {@link #buildSaveConfigJson}이 만든다.</p>
 *
 * <p>이 클래스는 URL 만들기, 요청 JSON 만들기, 응답 JSON 해석(작은 순수 자바 JSON 파서 포함)을
 * 담당한다. 네트워크 통신과 SharedPreferences 저장은 {@link CardStore}, 화면은 {@code MainActivity}가 맡는다.</p>
 */
public final class ServerSync {

    /** 금액 추가 요청 (기존 사용액에 amount를 더한다) */
    public static final String ACTION_ADD = "add";
    /** 금액 정정 요청 (사용액을 amount로 맞춘다) */
    public static final String ACTION_SET = "set";
    /** 카드 구성 저장 요청 (v1.4) — 카드 목록(순서·이름·집계 키워드·목표)과 전환 카드 이름을 통째로 보낸다 */
    public static final String ACTION_SAVE_CONFIG = "save_config";
    /** 앱이 보내는 기본 메모 — 시트 '사용내역' 탭의 항목 칸에 남는다 */
    public static final String DEFAULT_NOTE = "위젯 앱 입력";

    /** 서버가 동적 카드 목록(save_config)을 지원하는 응답 apiVersion */
    public static final int API_VERSION_DYNAMIC = 2;

    private ServerSync() {
    }

    // ---------------------------------------------------------------- 요청 만들기

    /** 웹앱 URL은 https 주소만 받는다. (공백·따옴표·꺾쇠가 있으면 거부) */
    public static boolean isValidServerUrl(String url) {
        if (url == null) return false;
        String trimmed = url.trim();
        if (!trimmed.startsWith("https://")) return false;
        String rest = trimmed.substring("https://".length());
        if (rest.isEmpty()) return false;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isWhitespace(c) || c == '"' || c == '<' || c == '>') return false;
        }
        return true;
    }

    /**
     * GET 주소 {@code {webAppUrl}?token={token}}를 만든다.
     * 웹앱 URL에 이미 쿼리(?)가 있으면 &amp;로 이어 붙인다.
     */
    public static String buildGetUrl(String webAppUrl, String token) {
        String base = webAppUrl == null ? "" : webAppUrl.trim();
        String separator = base.contains("?") ? "&" : "?";
        return base + separator + "token=" + encodeQuery(token == null ? "" : token.trim());
    }

    static String encodeQuery(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    /**
     * 카드 구성 저장(save_config) POST 본문 JSON을 만든다. (v1.4)
     *
     * <p>{@code {"token":"...","action":"save_config","transitionCard":"쿠팡와우카드",
     * "cards":[{"key":"woori","name":"우리카드","match":"우리","goal":300000}, ...]}}</p>
     *
     * <p>cards 배열의 순서가 곧 카드 순서(설정 탭의 order 1,2,3…)다. 사용액(used/spent)은 보내지 않는다 —
     * 시트의 사용내역 기록은 그대로 두고 카드 정의만 바꾼다.</p>
     */
    public static String buildSaveConfigJson(String token, String transitionCard, List<CardItem> cards) {
        StringBuilder sb = new StringBuilder(256);
        sb.append('{');
        sb.append("\"token\":").append(jsonString(token == null ? "" : token)).append(',');
        sb.append("\"action\":").append(jsonString(ACTION_SAVE_CONFIG)).append(',');
        sb.append("\"transitionCard\":").append(jsonString(CardPlan.normalizeTransitionName(transitionCard))).append(',');
        sb.append("\"cards\":[");
        if (cards != null) {
            boolean first = true;
            for (CardItem card : cards) {
                if (card == null) continue;
                if (!first) sb.append(',');
                first = false;
                sb.append('{');
                sb.append("\"key\":").append(jsonString(card.key)).append(',');
                sb.append("\"name\":").append(jsonString(card.name)).append(',');
                sb.append("\"match\":").append(jsonString(card.match)).append(',');
                sb.append("\"goal\":").append(card.goal);
                sb.append('}');
            }
        }
        sb.append("]}");
        return sb.toString();
    }

    /**
     * POST 본문 JSON을 만든다.
     * {@code {"token":"...","action":"add|set","cardKey":"woori","amount":10000,"note":"위젯 앱 입력"}}
     */
    public static String buildActionJson(String token, String action, String cardKey, long amount, String note) {
        String cleanNote = (note == null || note.trim().isEmpty()) ? DEFAULT_NOTE : note;
        StringBuilder sb = new StringBuilder(128);
        sb.append('{');
        sb.append("\"token\":").append(jsonString(token == null ? "" : token)).append(',');
        sb.append("\"action\":").append(jsonString(action == null ? "" : action)).append(',');
        sb.append("\"cardKey\":").append(jsonString(cardKey == null ? "" : cardKey)).append(',');
        sb.append("\"amount\":").append(amount).append(',');
        sb.append("\"note\":").append(jsonString(cleanNote));
        sb.append('}');
        return sb.toString();
    }

    /** 문자열 하나를 JSON 문자열 토큰으로 바꾼다. (따옴표·역슬래시·제어문자 이스케이프) */
    static String jsonString(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    // ---------------------------------------------------------------- 응답 모델

    /** 서버가 오류를 돌려주었거나 응답을 해석할 수 없을 때 */
    public static final class SyncException extends Exception {
        public SyncException(String message) {
            super(message);
        }
    }

    /** 서버 카드 한 장의 상태 */
    public static final class CardState {
        public final String key;
        public final String name;
        /** 시트 '사용내역' 집계 키워드 (v1.4 서버 응답에만 있고, v1.0 응답에는 없어 빈 문자열) */
        public final String match;
        public final long used;
        public final long goal;

        CardState(String key, String name, String match, long used, long goal) {
            this.key = key == null ? "" : key.trim().toLowerCase(Locale.ROOT);
            this.name = name == null ? "" : name.trim();
            this.match = match == null ? "" : match.trim();
            this.used = Math.max(0L, used);
            this.goal = Math.max(0L, goal);
        }
    }

    /** GET/POST 응답으로 받은 최신 상태 전체 */
    public static final class ServerState {
        public final int apiVersion;
        public final int maxCards;
        public final String month;
        public final String updatedAt;
        public final String transitionCard;
        public final List<CardState> cards;

        ServerState(int apiVersion, int maxCards, String month, String updatedAt,
                    String transitionCard, List<CardState> cards) {
            this.apiVersion = apiVersion;
            this.maxCards = maxCards;
            this.month = month == null ? "" : month.trim();
            this.updatedAt = updatedAt == null ? "" : updatedAt.trim();
            this.transitionCard = transitionCard == null ? "" : transitionCard.trim();
            this.cards = Collections.unmodifiableList(cards);
        }

        /** 서버가 save_config(동적 카드 목록)를 지원하는지 — v1.0 서버는 apiVersion 이 없어 false */
        public boolean supportsDynamicCards() {
            return apiVersion >= API_VERSION_DYNAMIC;
        }

        /** 서버 key("woori" 등)로 카드 찾기. 없으면 null */
        public CardState card(String key) {
            if (key == null) return null;
            String wanted = key.trim().toLowerCase(Locale.ROOT);
            for (CardState card : cards) {
                if (card.key.equals(wanted)) return card;
            }
            return null;
        }

        /** 목록 순서(0부터 = 카드 순서)로 카드 찾기. 범위 밖이면 null */
        public CardState cardForIndex(int index) {
            if (index < 0 || index >= cards.size()) return null;
            return cards.get(index);
        }
    }

    /** 서버 오류 코드를 사람이 읽는 문구로 바꾼다. */
    public static String explainError(String code) {
        if (code == null) return "서버가 요청을 거부했어요";
        String c = code.trim();
        if (c.isEmpty()) return "서버가 요청을 거부했어요";
        if ("unauthorized".equals(c)) return "토큰이 올바르지 않아요";
        if ("sheet_not_found".equals(c)) return "시트에서 '사용내역' 탭을 찾지 못했어요";
        if ("invalid_card".equals(c)) return "카드 정보를 알 수 없어요";
        if ("invalid_action".equals(c)) return "요청 형식이 올바르지 않아요";
        if ("zero_amount".equals(c)) return "금액이 0이에요";
        // v1.4 save_config 검증 오류
        if ("cards_empty".equals(c)) return "카드가 적어도 1장은 있어야 해요";
        if ("too_many_cards".equals(c)) return "카드는 최대 " + CardRules.MAX_CARDS + "장까지 넣을 수 있어요";
        if ("invalid_card_key".equals(c)) return "카드 키가 올바르지 않아요";
        if ("invalid_card_name".equals(c)) return "카드 이름이 올바르지 않아요";
        if ("invalid_match".equals(c)) return "집계 키워드가 올바르지 않아요";
        if ("match_not_in_name".equals(c)) return "집계 키워드는 카드 이름 안에 들어 있어야 해요";
        if ("duplicate_key".equals(c)) return "카드 키가 중복돼요";
        if ("duplicate_match".equals(c)) return "집계 키워드가 다른 카드와 겹쳐요";
        if ("invalid_goal".equals(c)) return "목표 금액이 올바르지 않아요";
        if ("invalid_config".equals(c)) return "카드 구성이 올바르지 않아요";
        if ("config_not_supported".equals(c)) return "시트 Apps Script가 구버전이에요. v1.4용 Code.gs로 바꿔 주세요";
        return c;
    }

    /**
     * 서버 상태 JSON을 해석한다.
     * {@code ok:false}면 서버 오류 코드를 문구로 바꿔 {@link SyncException}을 던진다.
     */
    public static ServerState parseState(String json) throws SyncException {
        if (json == null) throw new SyncException("서버 응답이 비어 있어요");
        String trimmed = json.trim();
        if (trimmed.isEmpty()) throw new SyncException("서버 응답이 비어 있어요");
        if (trimmed.startsWith("<")) {
            throw new SyncException("서버가 JSON 대신 웹페이지를 돌려줬어요. 웹앱 배포 설정을 확인해 주세요");
        }

        Object root;
        try {
            root = parseJson(trimmed);
        } catch (IllegalArgumentException e) {
            throw new SyncException("서버 응답을 해석하지 못했어요 (" + e.getMessage() + ")");
        }
        if (!(root instanceof Map)) throw new SyncException("서버 응답 형식이 올바르지 않아요");
        Map<?, ?> map = (Map<?, ?>) root;

        Object okValue = map.get("ok");
        boolean ok = (okValue instanceof Boolean)
                ? (Boolean) okValue
                : "true".equalsIgnoreCase(String.valueOf(okValue));
        if (!ok) {
            throw new SyncException(explainError(asString(map.get("error"))));
        }

        // v1.4 서버는 apiVersion 2·maxCards·카드별 match 를 더 보낸다. v1.0 서버는 없으므로 기본값(apiVersion 1)으로 읽는다.
        Object apiValue = map.containsKey("apiVersion") ? map.get("apiVersion") : map.get("version");
        int apiVersion = (int) Math.max(0L, asLong(apiValue, 1L));
        int maxCards = (int) Math.max(0L, asLong(map.get("maxCards"), 0L));
        String month = trimmedString(asString(map.get("month")));
        String updatedAt = trimmedString(asString(map.get("updatedAt")));
        String transitionCard = trimmedString(asString(map.get("transitionCard")));

        List<CardState> cards = new ArrayList<>();
        Object cardsValue = map.get("cards");
        if (cardsValue instanceof List) {
            for (Object item : (List<?>) cardsValue) {
                if (!(item instanceof Map)) continue;
                Map<?, ?> cardMap = (Map<?, ?>) item;
                String key = trimmedString(asString(cardMap.get("key")));
                if (key.isEmpty()) continue;
                String name = trimmedString(asString(cardMap.get("name")));
                String match = trimmedString(asString(cardMap.get("match")));
                long used = asLong(cardMap.get("used"), 0L);
                long goal = asLong(cardMap.get("goal"), 0L);
                cards.add(new CardState(key, name, match, used, goal));
            }
        }
        if (cards.isEmpty()) throw new SyncException("서버 응답에 카드 정보가 없어요");
        return new ServerState(apiVersion, maxCards, month, updatedAt, transitionCard, cards);
    }

    private static String asString(Object value) {
        if (value == null) return null;
        if (value instanceof String) return (String) value;
        return String.valueOf(value);
    }

    private static String trimmedString(String value) {
        return value == null ? "" : value.trim();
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

    // ---------------------------------------------------------------- 작은 JSON 파서 (순수 자바)

    /** JSON 텍스트를 Map/List/String/Long/Double/Boolean/null 로 바꾼다. 형식이 틀리면 IllegalArgumentException */
    static Object parseJson(String text) {
        Parser parser = new Parser(text);
        Object value = parser.readValue();
        parser.skipWhitespace();
        if (!parser.isEnd()) throw new IllegalArgumentException("JSON 끝에 불필요한 내용이 있어요");
        return value;
    }

    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        boolean isEnd() {
            return pos >= text.length();
        }

        void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\uFEFF') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        Object readValue() {
            skipWhitespace();
            if (isEnd()) throw new IllegalArgumentException("JSON이 너무 일찍 끝났어요");
            char c = text.charAt(pos);
            if (c == '{') return readObject();
            if (c == '[') return readArray();
            if (c == '"') return readString();
            if (c == 't') {
                expectWord("true");
                return Boolean.TRUE;
            }
            if (c == 'f') {
                expectWord("false");
                return Boolean.FALSE;
            }
            if (c == 'n') {
                expectWord("null");
                return null;
            }
            if (c == '-' || (c >= '0' && c <= '9')) return readNumber();
            throw new IllegalArgumentException("알 수 없는 문자: " + c);
        }

        private void expectWord(String word) {
            if (!text.startsWith(word, pos)) throw new IllegalArgumentException("잘못된 값");
            pos += word.length();
        }

        private Map<String, Object> readObject() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (!isEnd() && text.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                if (isEnd() || text.charAt(pos) != '"') throw new IllegalArgumentException("객체 키가 필요해요");
                String key = readString();
                skipWhitespace();
                if (isEnd() || text.charAt(pos) != ':') throw new IllegalArgumentException("':'가 필요해요");
                pos++;
                Object value = readValue();
                map.put(key, value);
                skipWhitespace();
                if (isEnd()) throw new IllegalArgumentException("객체가 닫히지 않았어요");
                char c = text.charAt(pos);
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == '}') {
                    pos++;
                    return map;
                }
                throw new IllegalArgumentException("객체 구분자가 잘못됐어요");
            }
        }

        private List<Object> readArray() {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (!isEnd() && text.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                list.add(readValue());
                skipWhitespace();
                if (isEnd()) throw new IllegalArgumentException("배열이 닫히지 않았어요");
                char c = text.charAt(pos);
                if (c == ',') {
                    pos++;
                    continue;
                }
                if (c == ']') {
                    pos++;
                    return list;
                }
                throw new IllegalArgumentException("배열 구분자가 잘못됐어요");
            }
        }

        private String readString() {
            StringBuilder sb = new StringBuilder();
            pos++; // opening quote
            while (true) {
                if (isEnd()) throw new IllegalArgumentException("문자열이 닫히지 않았어요");
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (isEnd()) throw new IllegalArgumentException("이스케이프가 잘렸어요");
                char e = text.charAt(pos++);
                switch (e) {
                    case '"':
                        sb.append('"');
                        break;
                    case '\\':
                        sb.append('\\');
                        break;
                    case '/':
                        sb.append('/');
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u': {
                        if (pos + 4 > text.length()) {
                            throw new IllegalArgumentException("유니코드 이스케이프가 잘렸어요");
                        }
                        String hex = text.substring(pos, pos + 4);
                        try {
                            sb.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException ex) {
                            throw new IllegalArgumentException("유니코드 이스케이프가 잘못됐어요");
                        }
                        pos += 4;
                        break;
                    }
                    default:
                        throw new IllegalArgumentException("알 수 없는 이스케이프");
                }
            }
        }

        private Object readNumber() {
            int start = pos;
            if (text.charAt(pos) == '-') pos++;
            boolean fraction = false;
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c >= '0' && c <= '9') {
                    pos++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    fraction = true;
                    pos++;
                } else {
                    break;
                }
            }
            String token = text.substring(start, pos);
            try {
                if (!fraction) return Long.parseLong(token);
                return Double.parseDouble(token);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("숫자 형식이 잘못됐어요");
            }
        }
    }
}
