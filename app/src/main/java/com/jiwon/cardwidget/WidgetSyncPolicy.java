package com.jiwon.cardwidget;

/**
 * v1.5.2 — 위젯 30분 주기 자동 시트 동기화 정책 (순수 자바, Android 의존 없음 — 단위 테스트 대상).
 *
 * <p>{@link CardWidgetProvider#onUpdate}가 불릴 때마다 서버로 GET 하면 배터리·트래픽을 낭비하고
 * 연달아 불리는 onUpdate(위젯 재배치·여러 위젯 갱신 등)가 중복 요청을 만들 수 있다. 그래서 아래일 때만
 * 백그라운드 동기화를 시작한다.</p>
 *
 * <ol>
 *   <li>서버 연동 모드({@link CardStore#isServerMode})이고 웹앱 URL·보안 토큰이 올바른 https 주소일 것</li>
 *   <li>마지막 시도로부터 {@link #MIN_SYNC_INTERVAL_MS}(60초) 이상 지났을 것 — 연속 중복 호출 방지</li>
 * </ol>
 */
public final class WidgetSyncPolicy {

    /** 위젯 onUpdate 자동 동기화의 최소 간격(ms) — 이 안에 다시 불리면 건너뛴다. (주기는 위젯 설정상 30분) */
    public static final long MIN_SYNC_INTERVAL_MS = 60_000L;

    private WidgetSyncPolicy() {
    }

    /** 서버 모드이고 URL·토큰이 있어 실제로 동기화를 시도할 수 있는 상태인지. */
    public static boolean isReady(boolean serverMode, String url, String token) {
        if (!serverMode) return false;
        if (url == null || url.trim().isEmpty()) return false;
        if (token == null || token.trim().isEmpty()) return false;
        return ServerSync.isValidServerUrl(url);
    }

    /**
     * 이번 onUpdate에서 백그라운드 시트 동기화를 시작해야 하는지.
     *
     * @param serverMode        {@link CardStore#isServerMode} 결과
     * @param url               웹앱 URL ({@link CardStore#getServerUrl})
     * @param token             보안 토큰 ({@link CardStore#getServerToken})
     * @param lastAttemptMillis 마지막 자동 동기화 시도 시각 (0 = 없음)
     * @param nowMillis         지금 시각 (System.currentTimeMillis())
     */
    public static boolean shouldSync(boolean serverMode, String url, String token,
                                     long lastAttemptMillis, long nowMillis) {
        if (!isReady(serverMode, url, token)) return false;
        if (lastAttemptMillis <= 0L) return true;
        if (nowMillis < lastAttemptMillis) return true; // 기기 시계가 뒤로 간 경우 — 막지 않는다
        return nowMillis - lastAttemptMillis >= MIN_SYNC_INTERVAL_MS;
    }
}
