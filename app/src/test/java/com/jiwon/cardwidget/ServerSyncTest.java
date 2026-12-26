package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/**
 * Apps Script 실시간 연동(v1.3) 순수 자바 로직 단위 테스트 — {@link ServerSync}.
 *
 * <p>검증 항목: 상태 JSON 해석(카드 3장·월·전환 카드), ok:false 오류 문구 변환,
 * 요청 JSON 조립·이스케이프, GET 주소 조립, URL 검증, 카드 key 매핑,
 * 그리고 해석한 상태를 기존 전환 로직({@link CardPlan})에 그대로 넘겼을 때의 추천 결과.</p>
 */
public class ServerSyncTest {

    /** Code.gs buildState() 응답과 같은 모양 (2026-12 예시 값) */
    private static final String STATE_JSON = "{"
            + "\"ok\":true,"
            + "\"month\":\"2026-12\","
            + "\"updatedAt\":\"2026-12-26 17:05:11\","
            + "\"transitionCard\":\"쿠팡와우카드\","
            + "\"cards\":["
            + "{\"key\":\"woori\",\"name\":\"우리카드\",\"used\":250000,\"goal\":300000},"
            + "{\"key\":\"lotte\",\"name\":\"롯데카드\",\"used\":400000,\"goal\":400000},"
            + "{\"key\":\"hana\",\"name\":\"하나카드\",\"used\":220000,\"goal\":500000}"
            + "]}";

    private static final String[] NAMES = {"우리카드", "롯데카드", "하나카드"};

    private static void extract(long[] spent, long[] target, ServerSync.ServerState state) {
        for (int i = 0; i < 3; i++) {
            ServerSync.CardState card = state.cardForIndex(i);
            assertNotNull("card " + i, card);
            spent[i] = card.used;
            target[i] = card.goal;
        }
    }

    // ---------------------------------------------------------------- 상태 JSON 해석

    @Test
    public void parseState_readsMetaAndThreeCards() throws Exception {
        ServerSync.ServerState state = ServerSync.parseState(STATE_JSON);

        assertEquals("2026-12", state.month);
        assertEquals("2026-12-26 17:05:11", state.updatedAt);
        assertEquals("쿠팡와우카드", state.transitionCard);
        assertEquals(3, state.cards.size());

        ServerSync.CardState woori = state.cardForIndex(0);
        assertEquals("woori", woori.key);
        assertEquals("우리카드", woori.name);
        assertEquals(250000L, woori.used);
        assertEquals(300000L, woori.goal);

        assertEquals(400000L, state.cardForIndex(1).used);
        assertEquals(220000L, state.cardForIndex(2).used);
        assertEquals(500000L, state.cardForIndex(2).goal);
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
                {"zero_amount", "금액이 0이에요"}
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
        String json = "{\"ok\":true,\"month\":\"2026-12\","
                + "\"transitionCard\":\"\\uCFE0\\uD321\\uC640\\uC6B0\\uCE74\\uB4DC\","
                + "\"cards\":[{\"key\":\"WOORI\",\"name\":\"\\uC6B0\\uB9AC\\uCE74\\uB4DC\","
                + "\"used\":1500.4,\"goal\":\"300,000\"},{\"key\":\"hana\",\"used\":-500,\"goal\":0}]}";
        ServerSync.ServerState state = ServerSync.parseState(json);
        assertEquals("쿠팡와우카드", state.transitionCard); // 유니코드 이스케이프 해석

        ServerSync.CardState woori = state.cardForIndex(0); // 대문자 키도 인식
        assertNotNull(woori);
        assertEquals("woori", woori.key);
        assertEquals("우리카드", woori.name);
        assertEquals(1500L, woori.used);          // 소수점 반올림
        assertEquals(300000L, woori.goal);        // 문자열·콤마 숫자 허용
        assertNull(state.cardForIndex(1));        // 없는 카드는 null

        ServerSync.CardState hana = state.cardForIndex(2);
        assertNotNull(hana);
        assertEquals(0L, hana.used);              // 음수는 0으로 보정
        assertEquals(0L, hana.goal);
    }

    // ---------------------------------------------------------------- 요청 만들기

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

    // ---------------------------------------------------------------- 카드 key 매핑

    @Test
    public void cardKeys_mapToAppIndexes() {
        assertEquals("woori", ServerSync.keyForIndex(0));
        assertEquals("lotte", ServerSync.keyForIndex(1));
        assertEquals("hana", ServerSync.keyForIndex(2));
        assertEquals("", ServerSync.keyForIndex(3));
        assertEquals("", ServerSync.keyForIndex(-1));

        assertEquals(0, ServerSync.indexForKey("woori"));
        assertEquals(1, ServerSync.indexForKey(" LOTTE "));
        assertEquals(2, ServerSync.indexForKey("hana"));
        assertEquals(-1, ServerSync.indexForKey("unknown"));
        assertEquals(-1, ServerSync.indexForKey(null));
    }

    // ---------------------------------------------------------------- JSON 파싱 → 전환 로직 연동

    @Test
    public void parsedServerState_feedsCardPlanRecommendation() throws Exception {
        ServerSync.ServerState state = ServerSync.parseState(STATE_JSON);
        long[] spent = new long[3];
        long[] target = new long[3];
        extract(spent, target, state);

        assertEquals("우리카드", CardPlan.heroName(spent, target, NAMES, state.transitionCard));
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
        long[] spent = new long[3];
        long[] target = new long[3];
        extract(spent, target, state);

        assertTrue(CardPlan.isAllDone(spent, target));
        assertEquals("쿠팡와우카드", CardPlan.heroName(spent, target, NAMES, state.transitionCard));
        assertEquals("전부 달성", CardPlan.miniRemainText(spent, target));
        assertEquals("완료", CardPlan.miniPillText(spent, target));
        assertEquals("30.0/30.0만", CardPlan.miniAmountText(spent[0], target[0]));
        assertEquals("40.0/40.0만", CardPlan.miniAmountText(spent[1], target[1]));
        assertEquals("50.0/50.0만", CardPlan.miniAmountText(spent[2], target[2]));
    }

    @Test
    public void parsedServerState_zeroSpent_startsAtWoori() throws Exception {
        String json = "{"
                + "\"ok\":true,\"month\":\"2026-12\",\"transitionCard\":\"쿠팡와우카드\","
                + "\"cards\":["
                + "{\"key\":\"woori\",\"used\":0,\"goal\":300000},"
                + "{\"key\":\"lotte\",\"used\":0,\"goal\":400000},"
                + "{\"key\":\"hana\",\"used\":0,\"goal\":500000}"
                + "]}";
        ServerSync.ServerState state = ServerSync.parseState(json);
        long[] spent = new long[3];
        long[] target = new long[3];
        extract(spent, target, state);

        assertEquals("우리카드", CardPlan.heroName(spent, target, NAMES, state.transitionCard));
        assertEquals("30.0만 남음", CardPlan.miniRemainText(spent, target));
        assertEquals("1순위", CardPlan.miniPillText(spent, target));
        assertEquals("0.0/30.0만", CardPlan.miniAmountText(spent[0], target[0]));
        assertEquals("0.0/40.0만", CardPlan.miniAmountText(spent[1], target[1]));
        assertEquals("0.0/50.0만", CardPlan.miniAmountText(spent[2], target[2]));
        assertEquals(0, CardPlan.heroPercent(spent, target));
    }
}
