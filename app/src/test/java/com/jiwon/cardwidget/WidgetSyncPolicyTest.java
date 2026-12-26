package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * v1.5.2 위젯 30분 자동 시트 동기화 정책 단위 테스트 — {@link WidgetSyncPolicy} (순수 자바).
 *
 * <p>검증 항목: 서버 모드·URL·토큰이 모두 갖춰져야만 동기화 가능, 연속 중복 호출 방지(60초 간격),
 * 첫 호출(기록 없음)은 즉시 허용, 기기 시계가 뒤로 간 경우 허용.</p>
 */
public class WidgetSyncPolicyTest {

    private static final String URL = "https://script.google.com/macros/s/abc123/exec";
    private static final String TOKEN = "secret-token";
    private static final long NOW = 1_798_313_400_000L;

    // ---------------------------------------------------------------- isReady

    @Test
    public void isReady_requiresServerModeUrlAndToken() {
        assertTrue(WidgetSyncPolicy.isReady(true, URL, TOKEN));
        assertTrue(WidgetSyncPolicy.isReady(true, "  " + URL + "  ", " " + TOKEN + " "));

        assertFalse(WidgetSyncPolicy.isReady(false, URL, TOKEN));   // 서버 모드 아님
        assertFalse(WidgetSyncPolicy.isReady(true, "", TOKEN));     // URL 없음
        assertFalse(WidgetSyncPolicy.isReady(true, null, TOKEN));
        assertFalse(WidgetSyncPolicy.isReady(true, "   ", TOKEN));
        assertFalse(WidgetSyncPolicy.isReady(true, URL, ""));       // 토큰 없음
        assertFalse(WidgetSyncPolicy.isReady(true, URL, null));
        assertFalse(WidgetSyncPolicy.isReady(true, URL, "  "));
        assertFalse(WidgetSyncPolicy.isReady(true, "http://script.google.com/macros/s/abc/exec", TOKEN)); // https 아님
        assertFalse(WidgetSyncPolicy.isReady(true, "not a url", TOKEN));
    }

    // ---------------------------------------------------------------- shouldSync

    @Test
    public void shouldSync_firstCallAllowed() {
        assertTrue(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, 0L, NOW));
        assertTrue(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, -1L, NOW));
    }

    @Test
    public void shouldSync_skipsConsecutiveCallsWithinMinInterval() {
        assertEquals(60_000L, WidgetSyncPolicy.MIN_SYNC_INTERVAL_MS);
        long last = NOW - 1_000L; // 1초 전
        assertFalse(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, last, NOW));
        assertFalse(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, NOW - 59_999L, NOW)); // 59.999초 전
        assertFalse(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, NOW, NOW));           // 같은 시각
    }

    @Test
    public void shouldSync_allowsAfterMinInterval() {
        assertTrue(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, NOW - 60_000L, NOW));      // 정확히 60초
        assertTrue(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, NOW - 60_001L, NOW));
        assertTrue(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, NOW - 30 * 60_000L, NOW)); // 30분 주기
    }

    @Test
    public void shouldSync_allowsWhenClockMovedBackwards() {
        assertTrue(WidgetSyncPolicy.shouldSync(true, URL, TOKEN, NOW + 5_000L, NOW));
    }

    @Test
    public void shouldSync_neverWhenNotReady() {
        assertFalse(WidgetSyncPolicy.shouldSync(false, URL, TOKEN, 0L, NOW));
        assertFalse(WidgetSyncPolicy.shouldSync(true, "", TOKEN, 0L, NOW));
        assertFalse(WidgetSyncPolicy.shouldSync(true, URL, "", 0L, NOW));
        assertFalse(WidgetSyncPolicy.shouldSync(true, "http://example.com/exec", TOKEN, 0L, NOW));
    }
}
