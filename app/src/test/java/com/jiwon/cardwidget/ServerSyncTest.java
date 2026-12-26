package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Apps Script 실시간 연동(v1.3 → v1.4) 순수 자바 로직 단위 테스트 — {@link ServerSync}.
 *
 * <p>검증 항목: 상태 JSON 해석(v1.0 3장 고정 응답 · v1.4 동적 카드·apiVersion·match),
 * ok:false 오류 문구 변환(신규 save_config 오류 코드 포함), 요청 JSON 조립(add·set · save_config),
 * GET 주소 조립, URL 검증, 그리고 해석한 동적 상태를 {@link CardPlan}에 넘겼을 때의 추천 결과.</p>
 */
public class ServerSyncTest {

    /** v1.0 Code.gs buildState() 응답 그대로 (apiVersion·match 없음) */
    private static final String STATE_JSON_V10 = "{"
            + "\"ok\":true,"
            + "\"month\":\"2026-12\","
            + "\"updatedAt\":\"2026-12-26 17:05:11\","
            + "\"transitionCard\":\"쿠팡와우카드\","
            + "\"cards\":["
            + "{\"key\":\"woori\",\"name\":\"우리카드\",\"used\":250000,\"goal\":300000},"
            + "{\"key\":\"lotte\",\"name\":\"롯데카드\",\"used\":400000,\"goal\":400000},"
            + "{\"key\":\"hana\",\"name\":\"하나카드\",\"used\":220000,\"goal\":500000}"
            + "]}";

    /** v1.4 Code.gs buildState() 응답 — 카드 4장(추가 카드 포함), apiVersion 2, match 포함 */
    private static final String STATE_JSON_V14 = "{"
            + "\"ok\":true,\"apiVersion\":2,\"maxCards\":6,"
            + "\"month\":\"2026-12\",\"updatedAt\":\"2026-12-26 19:55:00\","
            + "\"transitionCard\":\"KB 쿠팡와우카드\","
            + "\"cards\":["
            + "{\"key\":\"woori\",\"name\":\"우리카드\",\"match\":\"우리\",\"used\":300000,\"goal\":300000},"
            + "{\"key\":\"lotte\",\"name\":\"롯데카드\",\"match\":\"롯데\",\"used\":400000,\"goal\":400000},"
            + "{\"key\":\"hana\",\"name\":\"하나카드\",\"match\":\"하나\",\"used\":500000,\"goal\":500000},"
            + "{\"key\":\"cmf3k2ab\",\"name\":\"신한카드\",\"match\":\"신한\",\"used\":100000,\"goal\":200000}"
            + "]}";

    private static long[] spentOf(ServerSync.ServerState state) {
        long[] spent = new long[state.cards.size()];
        for (int i = 0; i < spent.length; i++) spent[i] = state.cards.get(i).used;
        return spent;
    }

    private static long[] goalOf(ServerSync.ServerState state) {
        long[] goal = new long[state.cards.size()];
        for (int i = 0; i < goal.length; i++) goal[i] = state.cards.get(i).goal;
        return goal;
    }

    private static String[] nameOf(ServerSync.ServerState state) {
        String[] names = new String[state.cards.size()];
        for (int i = 0; i < names.length; i++) names[i] = state.cards.get(i).name;
        return names;
    }

    // ---------------------------------------------------------------- v1.0 상태 JSON (하위 호환)

    @Test
    public void parseState_v10_readsMetaAndThreeCardsAsLegacy() throws Exception {
        ServerSync.ServerState state = ServerSync.parseState(STATE_JSON_V10);

        assertEquals(1, state.apiVersion);          // apiVersion 없는 v1.0 응답
        assertEquals(0, state.maxCards);
        assertFalse(state.supportsDynamicCards());
        assertEquals("2026-12", state.month);
        assertEquals("2026-12-26 17:05:11", state.updatedAt);
        assertEquals("쿠팡와우카드", state.transitionCard);
        assertEquals(3, state.cards.size());

        ServerSync.CardState woori = state.cardForIndex(0);
        assertEquals("woori", woori.key);
        assertEquals("우리카드", woori.name);
        assertEquals("", woori.match);               // v1.0 에는 match 없음
        assertEquals(250000L, woori.used);
        assertEquals(300000L, woori.goal);

        assertEquals(400000L, state.cardForIndex(1).used);
        assertEquals(220000L, state.cardForIndex(2).used);
        assertEquals(500000L, state.cardForIndex(2).goal);
        assertNull(state.cardForIndex(3));
        assertNull(state.cardForIndex(-1));
    }

    // ---------------------------------------------------------------- v1.4 동적 카드 상태 JSON

    @Test
    public void parseState_v14_readsDynamicCardsInOrderWithMatch() throws Exception {
        ServerSync.ServerState state = ServerSync.parseState(STATE_JSON_V14);

        assertEquals(2, state.apiVersion);
        assertEquals(6, state.maxCards);
        assertTrue(state.supportsDynamicCards());
        assertEquals("KB 쿠팡와우카드", state.transitionCard);
        assertEquals(4, state.cards.size());

        ServerSync.CardState added = state.cardForIndex(3);
        assertEquals("cmf3k2ab", added.key);
        assertEquals("신한카드", added.name);
        assertEquals("신한", added.match);
        assertEquals(100000L, added.used);
        assertEquals(200000L, added.goal);

        assertNotNull(state.card("woori"));
        assertEquals("우리", state.card("WOORI").match); // 키는 소문자로 정규화
        assertNotNull(state.card("cmf3k2ab"));
        assertNull(state.card("unknown"));
    }

    @Test
    public void parseState_dynamicCards_feedCardPlanAcrossFourCards() throws Exception {
        ServerSync.ServerState state = ServerSync.parseState(STATE_JSON_V14);
        long[] spent = spentOf(state);
        long[] goal = goalOf(state);
        String[] names = nameOf(state);

        // 1~3번째 카드는 달성, 4번째(추가한 신한카드)가 첫 미달성 → 추천
        assertEquals(3, CardPlan.firstUnmetIndex(spent, goal));
        assertEquals("신한카드", CardPlan.heroName(spent, goal, names, state.transitionCard));
        assertEquals("4순위 진행중", CardPlan.badgeText(spent, goal));
        assertEquals("10.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, goal));
        assertEquals(50, CardPlan.heroPercent(spent, goal));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, goal);
        assertEquals(CardPlan.Status.DONE, statuses[0]);
        assertEquals(CardPlan.Status.DONE, statuses[2]);
        assertEquals(CardPlan.Status.RECOMMEND, statuses[3]);
        assertEquals("4. 신한카드", CardPlan.rowName(3, names[3]));
        assertEquals("우리카드 → 롯데카드 → 하나카드 → 신한카드 → KB 쿠팡와우카드",
                CardPlan.orderRule(names, state.transitionCard));
    }

    @Test
    public void parseState_dynamicAllMet_usesTransitionCard() throws Exception {
        String json = "{\"ok\":true,\"apiVersion\":2,\"maxCards\":6,\"month\":\"2026-12\","
                + "\"transitionCard\":\"KB 쿠팡와우카드\",\"cards\":["
                + "{\"key\":\"woori\",\"name\":\"우리카드\",\"match\":\"우리\",\"used\":300000,\"goal\":300000},"
                + "{\"key\":\"cmf3k2ab\",\"name\":\"신한카드\",\"match\":\"신한\",\"used\":250000,\"goal\":200000}"
                + "]}";
        ServerSync.ServerState state = ServerSync.parseState(json);
        long[] spent = spentOf(state);
        long[] goal = goalOf(state);
        String[] names = nameOf(state);

        assertTrue(CardPlan.isAllDone(spent, goal));
        assertEquals("KB 쿠팡와우카드", CardPlan.heroName(spent, goal, names, state.transitionCard));
        assertEquals("전부 달성", CardPlan.badgeText(spent, goal));
        assertEquals("완료", CardPlan.miniPillText(spent, goal));
        assertEquals(100, CardPlan.heroPercent(spent, goal));
    }

    @Test
    public void parseState_okFalseUnauthorized_explainsTokenError() {
        try {
            ServerSync.parseState("{\"ok\":false,\"error\":\"unauthorized\"}");
            fail("SyncException expected");
        } catch (ServerSync.SyncException e) {
            assertEquals("토큰이 올바르지 않아요", e.getMessage());
        }
    }

    @Test
    public void parseState_okFalseVariousCodes_explainsInKorean() {
        String[][] cases = {
                {"sheet_not_found", "시트에서 '사용내역' 탭을 찾지 못했어요"},
                {"invalid_card", "카드 정보를 알 수 없어요"},
                {"invalid_action", "요청 형식이 올바르지 않아요"},
                {"zero_amount", "금액이 0이에요"},
                {"cards_empty", "카드가 적어도 1장은 있어야 해요"},
                {"too_many_cards", "카드는 최대 6장까지 넣을 수 있어요"},
                {"invalid_card_key", "카드 키가 올바르지 않아요"},
                {"invalid_card_name", "카드 이름이 올바르지 않아요"},
                {"invalid_match", "집계 키워드가 올바르지 않아요"},
                {"match_not_in_name", "집계 키워드는 카드 이름 안에 들어 있어야 해요"},
                {"duplicate_key", "카드 키가 중복돼요"},
                {"duplicate_match", "집계 키워드가 다른 카드와 겹쳐요"},
                {"invalid_goal", "목표 금액이 올바르지 않아요"},
                {"invalid_config", "카드 구성이 올바르지 않아요"}
        };
        for (String[] c : cases) {
            try {
                ServerSync.parseState("{\"ok\":false,\"error\":\"" + c[0] + "\"}");
                fail("SyncException expected for " + c[0]);
            } catch (ServerSync.SyncException e) {
                assertEquals(c[1], e.getMessage());
            }
        }
        assertEquals("알 수 없는 서버 오류", ServerSync.explainError("알 수 없는 서버 오류"));
        assertEquals("서버가 요청을 거부했어요", ServerSync.explainError(null));
        assertEquals("서버가 요청을 거부했어요", ServerSync.explainError("  "));
    }

    @Test
    public void parseState_htmlOrEmptyOrBroken_throwsSyncException() {
        String[] badInputs = {null, "", "   "};
        for (String bad : badInputs) {
            try {
                ServerSync.parseState(bad);
                fail("SyncException expected");
            } catch (ServerSync.SyncException e) {
                assertEquals("서버 응답이 비어 있어요", e.getMessage());
            }
        }
        try {
            ServerSync.parseState("<!DOCTYPE html><html><body>로그인</body></html>");
            fail("SyncException expected");
        } catch (ServerSync.SyncException e) {
            assertTrue(e.getMessage().contains("웹페이지"));
        }
        try {
            ServerSync.parseState("{\"ok\":true,\"cards\":[");
            fail("SyncException expected");
        } catch (ServerSync.SyncException e) {
            assertTrue(e.getMessage().startsWith("서버 응답을 해석하지 못했어요"));
        }
        try {
            ServerSync.parseState("[]");
            fail("SyncException expected");
        } catch (ServerSync.SyncException e) {
            assertEquals("서버 응답 형식이 올바르지 않아요", e.getMessage());
        }
    }

    @Test
    public void parseState_noCards_throwsSyncException() {
        try {
            ServerSync.parseState("{\"ok\":true,\"month\":\"2026-12\",\"cards\":[]}");
            fail("SyncException expected");
        } catch (ServerSync.SyncException e) {
            assertEquals("서버 응답에 카드 정보가 없어요", e.getMessage());
        }
    }

    @Test
    public void parseState_handlesEscapesUnicodeAndStringNumbers() throws Exception {
        String json = "{\"ok\":true,\"apiVersion\":\"2\",\"month\":\"2026-12\","
                + "\"transitionCard\":\"\\uCFE0\\uD321\\uC640\\uC6B0\\uCE74\\uB4DC\","
                + "\"cards\":[{\"key\":\"WOORI\",\"name\":\"\\uC6B0\\uB9AC\\uCE74\\uB4DC\",\"match\":\"\\uC6B0\\uB9AC\","
                + "\"used\":1500.4,\"goal\":\"300,000\"},"
                + "{\"key\":\"cmf3k2ab\",\"name\":\"신한카드\",\"used\":-500,\"goal\":0}]}";
        ServerSync.ServerState state = ServerSync.parseState(json);
        assertEquals(2, state.apiVersion);            // 문자열 apiVersion 도 읽는다
        assertEquals("쿠팡와우카드", state.transitionCard); // 유니코드 이스케이프 해석

        ServerSync.CardState woori = state.card("woori"); // 대문자 키도 소문자로 정규화
        assertNotNull(woori);
        assertEquals("우리카드", woori.name);
        assertEquals("우리", woori.match);
        assertEquals(1500L, woori.used);          // 소수점 반올림
        assertEquals(300000L, woori.goal);        // 문자열·콤마 숫자 허용

        ServerSync.CardState added = state.cardForIndex(1); // 목록 순서 2번째
        assertNotNull(added);
        assertEquals("cmf3k2ab", added.key);
        assertEquals("", added.match);            // match 없으면 빈 문자열
        assertEquals(0L, added.used);             // 음수는 0으로 보정
        assertEquals(0L, added.goal);
        assertNull(state.card("unknown"));
    }

    // ---------------------------------------------------------------- 요청 만들기 (add / set / save_config)

    @Test
    public void buildActionJson_add_matchesApiSpec() {
        String json = ServerSync.buildActionJson("abc123", ServerSync.ACTION_ADD, "woori", 10000L,
                ServerSync.DEFAULT_NOTE);
        assertEquals("{\"token\":\"abc123\",\"action\":\"add\",\"cardKey\":\"woori\","
                + "\"amount\":10000,\"note\":\"위젯 앱 입력\"}", json);
    }

    @Test
    public void buildActionJson_set_matchesApiSpec() {
        String json = ServerSync.buildActionJson("abc123", ServerSync.ACTION_SET, "woori", 250000L,
                "위젯 앱 입력");
        assertEquals("{\"token\":\"abc123\",\"action\":\"set\",\"cardKey\":\"woori\","
                + "\"amount\":250000,\"note\":\"위젯 앱 입력\"}", json);
    }

    @Test
    public void buildActionJson_worksWithDynamicCardKey() {
        String json = ServerSync.buildActionJson("tok", ServerSync.ACTION_ADD, "cmf3k2ab", 50000L, null);
        assertTrue(json.contains("\"cardKey\":\"cmf3k2ab\""));
        assertTrue(json.contains("\"amount\":50000"));
    }

    @Test
    public void buildSaveConfigJson_matchesApiSpec_andPreservesOrder() throws Exception {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                new CardItem("woori", "우리카드", "우리", 300000L, 180000L),
                new CardItem("cmf3k2ab", "신한카드", "신한", 200000L, 0L),
                new CardItem("lotte", "롯데카드", "롯데", 400000L, 400000L)));

        String json = ServerSync.buildSaveConfigJson("abc123", "KB 쿠팡와우카드", cards);

        assertEquals("{\"token\":\"abc123\",\"action\":\"save_config\",\"transitionCard\":\"KB 쿠팡와우카드\","
                + "\"cards\":["
                + "{\"key\":\"woori\",\"name\":\"우리카드\",\"match\":\"우리\",\"goal\":300000},"
                + "{\"key\":\"cmf3k2ab\",\"name\":\"신한카드\",\"match\":\"신한\",\"goal\":200000},"
                + "{\"key\":\"lotte\",\"name\":\"롯데카드\",\"match\":\"롯데\",\"goal\":400000}"
                + "]}", json);
        assertFalse(json.contains("spent"));   // 사용액은 보내지 않는다
        assertFalse(json.contains("used"));

        // 만든 JSON을 다시 파서로 읽어 값이 그대로인지 확인
        Object parsed = ServerSync.parseJson(json);
        assertTrue(parsed instanceof java.util.Map);
        java.util.Map<?, ?> map = (java.util.Map<?, ?>) parsed;
        assertEquals("save_config", map.get("action"));
        assertEquals("KB 쿠팡와우카드", map.get("transitionCard"));
        assertEquals(3, ((java.util.List<?>) map.get("cards")).size());
        java.util.Map<?, ?> first = (java.util.Map<?, ?>) ((java.util.List<?>) map.get("cards")).get(0);
        assertEquals("woori", first.get("key"));
        assertEquals("우리", first.get("match"));
        assertEquals(300000L, first.get("goal"));
    }

    @Test
    public void buildSaveConfigJson_blankTransition_usesDefaultAndEscapesNames() throws Exception {
        List<CardItem> cards = new ArrayList<>(Arrays.asList(
                new CardItem("woori", "우리 \"카드\"", "우리", 300000L, 0L)));
        String json = ServerSync.buildSaveConfigJson(null, "   ", cards);
        assertTrue(json.contains("\"token\":\"\""));
        assertTrue(json.contains("\"transitionCard\":\"쿠팡와우카드\""));
        assertTrue(json.contains("\"name\":\"우리 \\\"카드\\\"\""));

        Object parsed = ServerSync.parseJson(json);
        java.util.Map<?, ?> map = (java.util.Map<?, ?>) parsed;
        java.util.Map<?, ?> first = (java.util.Map<?, ?>) ((java.util.List<?>) map.get("cards")).get(0);
        assertEquals("우리 \"카드\"", first.get("name"));
    }

    @Test
    public void buildActionJson_escapesTokenAndDefaultsNote() throws Exception {
        String json = ServerSync.buildActionJson("tok\"en\\x\n", ServerSync.ACTION_ADD, "hana", 30000L, null);
        assertEquals("{\"token\":\"tok\\\"en\\\\x\\n\",\"action\":\"add\",\"cardKey\":\"hana\","
                + "\"amount\":30000,\"note\":\"위젯 앱 입력\"}", json);

        // 만든 JSON을 그대로 파서로 다시 읽어도 같은 값이어야 한다.
        Object parsed = ServerSync.parseJson(json);
        assertTrue(parsed instanceof java.util.Map);
        assertEquals("tok\"en\\x\n", ((java.util.Map<?, ?>) parsed).get("token"));
        assertEquals(30000L, ((java.util.Map<?, ?>) parsed).get("amount"));
    }

    @Test
    public void buildGetUrl_appendsTokenAndEncodesQuery() {
        String base = "https://script.google.com/macros/s/EXAMPLE_DEPLOY_ID/exec";
        assertEquals(base + "?token=abc123", ServerSync.buildGetUrl(base, "abc123"));
        assertEquals(base + "?token=abc123", ServerSync.buildGetUrl("  " + base + "  ", " abc123 "));
        assertEquals("https://example.com/exec?a=1&token=a%20b",
                ServerSync.buildGetUrl("https://example.com/exec?a=1", "a b"));
        assertFalse(ServerSync.buildGetUrl(base, "한 글자").contains(" "));
    }

    @Test
    public void isValidServerUrl_requiresHttpsWithoutSpaces() {
        assertTrue(ServerSync.isValidServerUrl("https://script.google.com/macros/s/EXAMPLE/exec"));
        assertFalse(ServerSync.isValidServerUrl("http://script.google.com/macros/s/EXAMPLE/exec"));
        assertFalse(ServerSync.isValidServerUrl("https://"));
        assertFalse(ServerSync.isValidServerUrl("https://script.google.com/a b/exec"));
        assertFalse(ServerSync.isValidServerUrl(""));
        assertFalse(ServerSync.isValidServerUrl(null));
    }

    // ---------------------------------------------------------------- JSON 파싱 → 전환 로직 연동

    @Test
    public void parsedServerState_feedsCardPlanRecommendation() throws Exception {
        ServerSync.ServerState state = ServerSync.parseState(STATE_JSON_V10);
        long[] spent = spentOf(state);
        long[] target = goalOf(state);
        String[] names = nameOf(state);

        assertEquals("우리카드", CardPlan.heroName(spent, target, names, state.transitionCard));
        assertEquals("1순위 진행중", CardPlan.badgeText(spent, target));
        assertEquals("5.0만 원 더 쓰면 달성", CardPlan.heroSubText(spent, target));
        assertEquals("5.0만 남음", CardPlan.miniRemainText(spent, target));
        assertEquals(83, CardPlan.heroPercent(spent, target));
        assertEquals("25.0/30.0만", CardPlan.miniAmountText(spent[0], target[0]));

        CardPlan.Status[] statuses = CardPlan.statuses(spent, target);
        assertEquals(CardPlan.Status.RECOMMEND, statuses[0]);
        assertEquals(CardPlan.Status.DONE, statuses[1]);
        assertEquals(CardPlan.Status.WAIT, statuses[2]);
    }

    @Test
    public void parsedServerState_allMet_switchesToTransitionCard() throws Exception {
        String json = "{"
                + "\"ok\":true,\"month\":\"2026-12\",\"transitionCard\":\"쿠팡와우카드\","
                + "\"cards\":["
                + "{\"key\":\"woori\",\"used\":300000,\"goal\":300000},"
                + "{\"key\":\"lotte\",\"used\":400000,\"goal\":400000},"
                + "{\"key\":\"hana\",\"used\":500000,\"goal\":500000}"
                + "]}";
        ServerSync.ServerState state = ServerSync.parseState(json);
        long[] spent = spentOf(state);
        long[] target = goalOf(state);
        String[] names = nameOf(state);

        assertTrue(CardPlan.isAllDone(spent, target));
        assertEquals("쿠팡와우카드", CardPlan.heroName(spent, target, names, state.transitionCard));
        assertEquals("전부 달성", CardPlan.miniRemainText(spent, target));
        assertEquals("완료", CardPlan.miniPillText(spent, target));
        assertEquals("30.0/30.0만", CardPlan.miniAmountText(spent[0], target[0]));
        assertEquals("40.0/40.0만", CardPlan.miniAmountText(spent[1], target[1]));
        assertEquals("50.0/50.0만", CardPlan.miniAmountText(spent[2], target[2]));
    }

    @Test
    public void parsedServerState_zeroSpent_startsAtFirstCard() throws Exception {
        String json = "{"
                + "\"ok\":true,\"month\":\"2026-12\",\"transitionCard\":\"쿠팡와우카드\","
                + "\"cards\":["
                + "{\"key\":\"woori\",\"name\":\"우리카드\",\"used\":0,\"goal\":300000},"
                + "{\"key\":\"lotte\",\"name\":\"롯데카드\",\"used\":0,\"goal\":400000},"
                + "{\"key\":\"hana\",\"name\":\"하나카드\",\"used\":0,\"goal\":500000}"
                + "]}";
        ServerSync.ServerState state = ServerSync.parseState(json);
        long[] spent = spentOf(state);
        long[] target = goalOf(state);
        String[] names = nameOf(state);

        assertEquals("우리카드", CardPlan.heroName(spent, target, names, state.transitionCard));
        assertEquals("30.0만 남음", CardPlan.miniRemainText(spent, target));
        assertEquals("1순위", CardPlan.miniPillText(spent, target));
        assertEquals("0.0/30.0만", CardPlan.miniAmountText(spent[0], target[0]));
        assertEquals("0.0/40.0만", CardPlan.miniAmountText(spent[1], target[1]));
        assertEquals("0.0/50.0만", CardPlan.miniAmountText(spent[2], target[2]));
        assertEquals(0, CardPlan.heroPercent(spent, target));
    }
}
