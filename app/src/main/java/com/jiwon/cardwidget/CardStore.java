package com.jiwon.cardwidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 카드 실적 데이터 저장소.
 *
 * <p>SharedPreferences에 카드 목록(순서·키·이름·집계 키워드·목표·사용액), 기준월, 데이터 출처,
 * 구글 시트 CSV 주소, 마지막 동기화 시각을 보관하고, CSV 파싱·금액 서식·퍼센트 계산 유틸을 함께 제공한다.</p>
 *
 * <p><b>v1.4 — 동적 카드 목록(1~6장, 순서 유지):</b> 카드 데이터는 이제 {@code cards_v2} 키 하나에
 * JSON 배열({@link CardItem#toJsonList})로 저장한다. 예전 v1.3.2의 고정 3장 키
 * ({@code spent_0..2}, {@code target_0..2})는 {@code cards_v2}가 없을 때 딱 한 번만 읽어
 * 우리·롯데·하나 3장으로 마이그레이션하고, 그 뒤로는 읽지 않는다(기존 키는 지우지 않아 되돌리기 안전).</p>
 *
 * <p>v1.3: Google Apps Script 웹앱 실시간 양방향 연동 — 웹앱 URL(server_url), 보안 토큰(server_token),
 * 마지막 동기화 시각(server_last_sync), 마지막 오류(server_last_error)를 함께 보관한다.
 * URL·토큰이 모두 있으면 서버 모드로 GET/POST 동기화를 하고, 비어 있으면 100% 로컬 모드다.</p>
 */
public final class CardStore {

    private static final String PREFS_NAME = "card_widget_prefs";

    /** v1.4 동적 카드 목록 JSON (순서 = 추천 순서) */
    private static final String KEY_CARDS_V2 = "cards_v2";
    /** v1.3.2 이하 레거시 키 — 마이그레이션할 때만 읽는다 */
    private static final String KEY_SPENT = "spent_";
    private static final String KEY_TARGET = "target_";

    private static final String KEY_MONTH = "month";
    private static final String KEY_SOURCE = "source";
    private static final String KEY_CSV_URL = "csv_url";
    private static final String KEY_LAST_SYNC = "last_sync";
    private static final String KEY_WIDGET_ALPHA = "widget_alpha";
    private static final String KEY_WIDGET_THEME = "widget_theme";
    private static final String KEY_TRANSITION_CARD = "transition_card";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_SERVER_TOKEN = "server_token";
    private static final String KEY_SERVER_LAST_SYNC = "server_last_sync";
    private static final String KEY_SERVER_LAST_ERROR = "server_last_error";
    /** v1.5.2: 위젯 onUpdate가 마지막으로 자동 시트 동기화를 시도한 시각 (연속 중복 호출 방지) */
    private static final String KEY_WIDGET_SYNC_LAST_ATTEMPT = "widget_sync_last_attempt";

    /** 위젯 배경 투명도 기본값 (0~100, 55 = 적당히 배경화면이 비치는 반투명 글래스) */
    public static final int DEFAULT_WIDGET_ALPHA = 55;
    /** 위젯 테마: 어두운 배경화면용 다크 글래스 (기본값) */
    public static final String THEME_DARK = "dark";
    /** 위젯 테마: 밝은 배경화면용 라이트 글래스 */
    public static final String THEME_LIGHT = "light";

    /** 기본(임시) 데이터 */
    public static final String SOURCE_TEMP = "temp";
    /** 앱에서 직접 입력한 데이터 */
    public static final String SOURCE_MANUAL = "manual";
    /** 구글 시트 CSV에서 불러온 데이터 */
    public static final String SOURCE_SHEET = "sheet";
    /** Apps Script 실시간 서버와 동기화한 데이터 (v1.3) */
    public static final String SOURCE_SERVER = "server";

    /** 기본 기준월 (v1.3.2와 같은 값) */
    public static final String DEFAULT_MONTH = CardRules.DEFAULT_MONTH;

    private CardStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- 카드 목록 (v1.4 동적)

    /**
     * 지금 저장된 카드 목록을 순서대로 돌려준다.
     *
     * <p>{@code cards_v2}가 없으면(예전 v1.3.2 사용자) 레거시 키 {@code spent_0..2}·{@code target_0..2}를
     * 읽어 우리·롯데·하나 3장으로 한 번 마이그레이션해 저장하고 돌려준다. 기본값은 v1.3.2와 같다
     * (사용액 180,000 / 400,000 / 220,000 · 목표 300,000 / 400,000 / 500,000).</p>
     */
    public static List<CardItem> getCards(Context context) {
        SharedPreferences preferences = prefs(context);
        List<CardItem> parsed = CardItem.parseList(preferences.getString(KEY_CARDS_V2, null));
        if (!parsed.isEmpty()) {
            return sanitize(parsed);
        }
        List<CardItem> migrated = migrateLegacy(preferences);
        prefs(context).edit().putString(KEY_CARDS_V2, CardItem.toJsonList(migrated)).apply();
        return migrated;
    }

    /** 카드 목록 전체를 순서대로 저장한다. (검증은 호출 전에 {@link CardRules#validateCards}로) */
    public static void saveCards(Context context, List<CardItem> cards) {
        List<CardItem> clean = sanitize(cards);
        prefs(context).edit().putString(KEY_CARDS_V2, CardItem.toJsonList(clean)).apply();
    }

    /** 공백·중복 키·범위를 정리한다. 비면 기본 3장으로 되돌린다. */
    static List<CardItem> sanitize(List<CardItem> input) {
        List<CardItem> result = new ArrayList<>();
        if (input != null) {
            for (CardItem card : input) {
                if (card == null) continue;
                if (card.key.isEmpty()) continue;
                if (CardRules.indexOfKey(result, card.key) >= 0) continue;
                String name = CardRules.normalizeName(card.name);
                if (name.isEmpty()) name = card.key;
                String match = CardRules.normalizeMatch(card.match);
                if (match.isEmpty()) match = CardRules.matchFromName(name);
                long goal = card.goal > 0L ? card.goal : 1L;
                result.add(new CardItem(card.key, name, match, goal, Math.max(0L, card.spent)));
                if (result.size() >= CardRules.MAX_CARDS) break;
            }
        }
        if (result.isEmpty()) return CardRules.defaultCards();
        return result;
    }

    /** v1.3.2 이하 사용자의 고정 3장 키를 카드 목록으로 옮긴다. */
    private static List<CardItem> migrateLegacy(SharedPreferences preferences) {
        List<CardItem> cards = new ArrayList<>();
        for (int i = 0; i < CardRules.DEFAULT_KEYS.length; i++) {
            long spent = Math.max(0L, preferences.getLong(KEY_SPENT + i, CardRules.DEFAULT_SPENTS[i]));
            long goal = preferences.getLong(KEY_TARGET + i, CardRules.DEFAULT_GOALS[i]);
            if (goal <= 0L) goal = CardRules.DEFAULT_GOALS[i];
            cards.add(new CardItem(CardRules.DEFAULT_KEYS[i], CardRules.DEFAULT_NAMES[i],
                    CardRules.DEFAULT_MATCHES[i], goal, spent));
        }
        return cards;
    }

    /** key 로 카드 하나 찾기. 없으면 null */
    public static CardItem findCard(Context context, String key) {
        List<CardItem> cards = getCards(context);
        int index = CardRules.indexOfKey(cards, key);
        return index < 0 ? null : cards.get(index);
    }

    // ---------------------------------------------------------------- 사용액 / 목표

    /** 카드 한 장의 사용액을 절대값으로 저장하고 출처를 '직접 입력'으로 바꾼다. */
    public static void setSpent(Context context, String key, long value) {
        List<CardItem> cards = getCards(context);
        int index = CardRules.indexOfKey(cards, key);
        if (index < 0) return;
        cards.set(index, cards.get(index).withSpent(Math.max(0L, value)));
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_CARDS_V2, CardItem.toJsonList(cards));
        editor.putString(KEY_SOURCE, SOURCE_MANUAL);
        editor.apply();
    }

    public static long getTotalSpent(List<CardItem> cards) {
        long total = 0L;
        if (cards != null) {
            for (CardItem card : cards) total += Math.max(0L, card.spent);
        }
        return total;
    }

    public static long getTotalTarget(List<CardItem> cards) {
        long total = 0L;
        if (cards != null) {
            for (CardItem card : cards) total += Math.max(0L, card.goal);
        }
        return total;
    }

    // ---------------------------------------------------------------- 기본 정보

    public static String getMonth(Context context) {
        String month = prefs(context).getString(KEY_MONTH, DEFAULT_MONTH);
        return (month == null || month.trim().isEmpty()) ? DEFAULT_MONTH : month;
    }

    public static String getSource(Context context) {
        String source = prefs(context).getString(KEY_SOURCE, SOURCE_TEMP);
        return source == null ? SOURCE_TEMP : source;
    }

    /** 위젯 헤더용 짧은 출처 표기: 임시 / 직접 / 시트 / 서버 */
    public static String sourceLabelShort(Context context) {
        String source = getSource(context);
        if (SOURCE_SERVER.equals(source)) return "서버";
        if (SOURCE_SHEET.equals(source)) return "시트";
        if (SOURCE_MANUAL.equals(source)) return "직접";
        return "임시";
    }

    /** 앱 화면용 출처 표기: 임시 데이터 / 직접 입력 / 구글 시트 / 실시간 서버 */
    public static String sourceLabelLong(Context context) {
        String source = getSource(context);
        if (SOURCE_SERVER.equals(source)) return "실시간 서버";
        if (SOURCE_SHEET.equals(source)) return "구글 시트";
        if (SOURCE_MANUAL.equals(source)) return "직접 입력";
        return "임시 데이터";
    }

    // ---------------------------------------------------------------- 위젯 스타일 (v1.1)

    /** 위젯 배경 투명도 (0 = 완전 투명, 100 = 불투명에 가까운 진한 글래스) */
    public static int getWidgetAlpha(Context context) {
        int value = prefs(context).getInt(KEY_WIDGET_ALPHA, DEFAULT_WIDGET_ALPHA);
        return Math.max(0, Math.min(100, value));
    }

    public static void setWidgetAlpha(Context context, int alpha) {
        int clamped = Math.max(0, Math.min(100, alpha));
        prefs(context).edit().putInt(KEY_WIDGET_ALPHA, clamped).apply();
    }

    /** 위젯 테마 — "dark" 또는 "light" (그 밖의 값은 기본값 dark 로 읽는다) */
    public static String getWidgetTheme(Context context) {
        String theme = prefs(context).getString(KEY_WIDGET_THEME, THEME_DARK);
        return THEME_LIGHT.equals(theme) ? THEME_LIGHT : THEME_DARK;
    }

    public static void setWidgetTheme(Context context, String theme) {
        String value = THEME_LIGHT.equals(theme) ? THEME_LIGHT : THEME_DARK;
        prefs(context).edit().putString(KEY_WIDGET_THEME, value).apply();
    }

    // ---------------------------------------------------------------- 달성 후 전환 카드 (v1.2)

    /**
     * 모든 카드를 달성했을 때 안내할 전환 카드 이름.
     * 기본값은 {@link CardPlan#DEFAULT_TRANSITION_NAME} ("쿠팡와우카드").
     */
    public static String getTransitionCard(Context context) {
        String saved = prefs(context).getString(KEY_TRANSITION_CARD, CardPlan.DEFAULT_TRANSITION_NAME);
        return CardPlan.normalizeTransitionName(saved);
    }

    /** 전환 카드 이름 저장 (앞뒤 공백 제거, 빈 값은 기본값, 최대 20자) */
    public static void setTransitionCard(Context context, String name) {
        String clean = CardPlan.normalizeTransitionName(name);
        prefs(context).edit().putString(KEY_TRANSITION_CARD, clean).apply();
    }

    // ---------------------------------------------------------------- Apps Script 실시간 서버 (v1.3 → v1.4)

    public static String getServerUrl(Context context) {
        String url = prefs(context).getString(KEY_SERVER_URL, "");
        return url == null ? "" : url.trim();
    }

    public static String getServerToken(Context context) {
        String token = prefs(context).getString(KEY_SERVER_TOKEN, "");
        return token == null ? "" : token.trim();
    }

    /** 웹앱 URL과 보안 토큰을 함께 저장한다. 값이 바뀌면 이전 동기화 시각·오류는 지운다. */
    public static void setServerConfig(Context context, String url, String token) {
        String cleanUrl = url == null ? "" : url.trim();
        String cleanToken = token == null ? "" : token.trim();
        boolean changed = !cleanUrl.equals(getServerUrl(context))
                || !cleanToken.equals(getServerToken(context));
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_SERVER_URL, cleanUrl);
        editor.putString(KEY_SERVER_TOKEN, cleanToken);
        if (changed) {
            editor.remove(KEY_SERVER_LAST_SYNC);
            editor.remove(KEY_SERVER_LAST_ERROR);
        }
        editor.apply();
    }

    /** 웹앱 URL과 보안 토큰이 모두 있어 실시간 서버 모드로 동작하는지 */
    public static boolean isServerConfigured(Context context) {
        return !getServerUrl(context).isEmpty() && !getServerToken(context).isEmpty();
    }

    /**
     * v1.5.2: 서버(구글 시트 Apps Script) 연동 모드인지 — 웹앱 URL과 보안 토큰이 모두 설정됨.
     * ({@link #isServerConfigured(Context)}와 같은 조건 — 위젯 30분 자동 시트 동기화 판단에 쓴다.)
     */
    public static boolean isServerMode(Context context) {
        return isServerConfigured(context);
    }

    /** v1.5.2: 위젯 onUpdate가 마지막으로 자동 시트 동기화를 시도한 시각 (0 = 아직 없음) */
    public static long getWidgetSyncLastAttempt(Context context) {
        return prefs(context).getLong(KEY_WIDGET_SYNC_LAST_ATTEMPT, 0L);
    }

    /** v1.5.2: 위젯 자동 시트 동기화 시도 시각을 저장한다. (연속 중복 호출 방지용) */
    public static void setWidgetSyncLastAttempt(Context context, long millis) {
        prefs(context).edit().putLong(KEY_WIDGET_SYNC_LAST_ATTEMPT, Math.max(0L, millis)).apply();
    }

    public static long getServerLastSync(Context context) {
        return prefs(context).getLong(KEY_SERVER_LAST_SYNC, 0L);
    }

    public static String getServerError(Context context) {
        String error = prefs(context).getString(KEY_SERVER_LAST_ERROR, "");
        return error == null ? "" : error;
    }

    public static void setServerError(Context context, String message) {
        prefs(context).edit().putString(KEY_SERVER_LAST_ERROR, message == null ? "" : message).apply();
    }

    /**
     * 서버 상태 JSON을 해석한 결과를 로컬 저장소에 반영한다. (성공한 동기화에만 호출)
     *
     * <p>v1.4: 서버가 내려준 동적 카드 목록(순서·키·이름·집계 키워드·목표)과 사용액(used)으로
     * 로컬 카드 목록을 통째로 맞춘다. 서버 응답에 match 가 없으면(구 v1.0 서버) 로컬에 같은 키가
     * 있을 때 그 match 를 유지하고, 없으면 이름에서 자동으로 만든다. goal 이 0 이하이면 로컬 값·기본값을 쓴다.
     * 전환 카드 이름은 서버 값을 쓴다(빈 값이면 로컬 유지).</p>
     *
     * @return 반영한 카드 개수
     */
    public static int applyServerState(Context context, ServerSync.ServerState state) {
        if (state == null) return 0;
        List<CardItem> current = getCards(context);
        List<CardItem> next = new ArrayList<>();
        for (ServerSync.CardState card : state.cards) {
            if (card.key.isEmpty()) continue;
            int existingIndex = CardRules.indexOfKey(current, card.key);
            CardItem existing = existingIndex >= 0 ? current.get(existingIndex) : null;
            String name = card.name.isEmpty() ? (existing != null ? existing.name : card.key) : card.name;
            String match = card.match.isEmpty()
                    ? (existing != null ? existing.match : CardRules.matchFromName(name))
                    : card.match;
            long goal = card.goal > 0L ? card.goal : (existing != null ? existing.goal : 100000L);
            next.add(new CardItem(card.key, name, match, goal, card.used));
            if (next.size() >= CardRules.MAX_CARDS) break;
        }
        if (next.isEmpty()) return 0;

        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_CARDS_V2, CardItem.toJsonList(next));
        if (!state.month.isEmpty()) editor.putString(KEY_MONTH, state.month);
        if (!state.transitionCard.isEmpty()) {
            editor.putString(KEY_TRANSITION_CARD, CardPlan.normalizeTransitionName(state.transitionCard));
        }
        long now = System.currentTimeMillis();
        editor.putString(KEY_SOURCE, SOURCE_SERVER);
        editor.putLong(KEY_SERVER_LAST_SYNC, now);
        // v1.5.2: 하단 바 '마지막 시트 동기화' 시각 — CSV 불러오기(applyCsv)와 같은 키(KEY_LAST_SYNC)를 쓴다.
        editor.putLong(KEY_LAST_SYNC, now);
        editor.putString(KEY_SERVER_LAST_ERROR, "");
        editor.apply();
        return next.size();
    }

    // ---------------------------------------------------------------- CSV 주소 / 동기화

    public static String getCsvUrl(Context context) {
        String url = prefs(context).getString(KEY_CSV_URL, "");
        return url == null ? "" : url;
    }

    public static void setCsvUrl(Context context, String url) {
        String clean = url == null ? "" : url.trim();
        prefs(context).edit().putString(KEY_CSV_URL, clean).apply();
    }

    /**
     * 마지막 시트 동기화 시각 (ms, 0 = 아직 없음).
     * 구글 시트 CSV 불러오기({@link #applyCsv})와 실시간 서버 동기화({@link #applyServerState}) 성공 시 갱신된다.
     * 메인 화면 하단 바 왼쪽('마지막 시트 동기화: …')에 표시한다. (v1.5.2)
     */
    public static long getLastSync(Context context) {
        return prefs(context).getLong(KEY_LAST_SYNC, 0L);
    }

    // ---------------------------------------------------------------- 초기화

    /** 모든 값을 처음의 임시 데이터(우리·롯데·하나 3장)로 되돌린다. (CSV 주소는 유지) */
    public static void resetToTemp(Context context) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_CARDS_V2, CardItem.toJsonList(CardRules.defaultCards()));
        for (int i = 0; i < CardRules.DEFAULT_KEYS.length; i++) {
            editor.remove(KEY_SPENT + i);
            editor.remove(KEY_TARGET + i);
        }
        editor.remove(KEY_MONTH);
        editor.remove(KEY_LAST_SYNC);
        editor.putString(KEY_SOURCE, SOURCE_TEMP);
        editor.apply();
    }

    /** 이번 달 사용액을 모든 카드 0으로 만들고 기준월을 현재 달로 바꾼다. (카드 구성·목표는 유지) */
    public static void resetMonth(Context context) {
        List<CardItem> cards = getCards(context);
        List<CardItem> zeroed = new ArrayList<>();
        for (CardItem card : cards) zeroed.add(card.withSpent(0L));
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_CARDS_V2, CardItem.toJsonList(zeroed));
        editor.putString(KEY_MONTH, currentMonth());
        editor.putString(KEY_SOURCE, SOURCE_MANUAL);
        editor.apply();
    }

    public static String currentMonth() {
        return new SimpleDateFormat("yyyy-MM", Locale.KOREA).format(new Date());
    }

    // ---------------------------------------------------------------- 서식 / 계산

    public static String formatNumber(long value) {
        return String.format(Locale.KOREA, "%,d", value);
    }

    public static String formatWon(long value) {
        return formatNumber(value) + "원";
    }

    /** 0~100 사이의 진행률(%) */
    public static int percent(long spent, long target) {
        if (target <= 0L) return 0;
        double ratio = (spent * 100.0) / (double) target;
        if (ratio < 0) ratio = 0;
        if (ratio > 100) ratio = 100;
        return (int) Math.round(ratio);
    }

    /**
     * 금액 문자열을 숫자로 바꾼다. ("180,000" → 180000)
     * 숫자로 읽을 수 없으면 -1을 돌려준다.
     */
    public static long parseAmount(String raw) {
        if (raw == null) return -1L;
        String cleaned = raw.replace(",", "")
                .replace(" ", "")
                .replace("\u00A0", "")
                .replace("원", "")
                .replace("₩", "")
                .trim();
        if (cleaned.isEmpty()) return -1L;
        try {
            double value = Double.parseDouble(cleaned);
            if (Double.isNaN(value) || Double.isInfinite(value) || value < 0) return -1L;
            return Math.round(value);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    // ---------------------------------------------------------------- CSV 불러오기

    /** CSV 적용 결과 */
    public static final class CsvResult {
        public final int cards;
        public final String month;

        CsvResult(int cards, String month) {
            this.cards = cards;
            this.month = month;
        }
    }

    /**
     * 구글 시트 CSV 텍스트를 해석해 사용액·목표·기준월을 저장한다. (v1.4: 동적 카드 목록 기준)
     *
     * <p>기대 형식(첫 줄은 헤더라면 자동으로 무시됨):</p>
     * <pre>
     * 카드,사용액,목표,남은금액
     * 우리카드,180000,300000,120000
     * ...
     * 합계,800000,1200000,400000
     * 기준월,2026-12,,
     * </pre>
     *
     * <p>첫 칸 라벨에 카드의 집계 키워드(match)나 이름이 들어간 행의 2번째 칸을 사용액,
     * 3번째 칸을 목표로 읽는다.</p>
     */
    public static CsvResult applyCsv(Context context, String csv) {
        if (csv == null) throw new IllegalArgumentException("CSV 내용이 비어 있어요.");
        String trimmed = csv.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException("CSV 내용이 비어 있어요.");

        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("<!doctype") || lower.startsWith("<html") || lower.contains("<html")) {
            throw new IllegalArgumentException("시트가 비공개인 것 같아요. 공유 설정이나 '웹에 게시' CSV 주소를 확인해 주세요.");
        }

        List<CardItem> cards = getCards(context);
        List<String[]> rows = parseCsv(trimmed);
        long[] spent = new long[cards.size()];
        long[] target = new long[cards.size()];
        for (int i = 0; i < cards.size(); i++) {
            spent[i] = -1L;
            target[i] = -1L;
        }
        String month = null;

        for (String[] fields : rows) {
            if (fields == null || fields.length < 2) continue;
            String label = stripBom(fields[0]).trim();
            if (label.isEmpty() || label.equals("카드") || label.contains("합계")) continue;

            if (label.contains("기준월") || label.equals("월")) {
                String m = stripBom(fields[1]).trim();
                if (!m.isEmpty()) month = m;
                continue;
            }
            int index = matchCard(cards, label);
            if (index >= 0) {
                long spentValue = parseAmount(fields[1]);
                if (spentValue >= 0L) spent[index] = spentValue;
                if (fields.length >= 3) {
                    long targetValue = parseAmount(fields[2]);
                    if (targetValue > 0L) target[index] = targetValue;
                }
            }
        }

        int count = 0;
        List<CardItem> updated = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) {
            CardItem card = cards.get(i);
            if (spent[i] >= 0L) {
                count++;
                card = card.withSpent(spent[i]);
            }
            if (target[i] > 0L) card = card.withGoal(target[i]);
            updated.add(card);
        }
        if (count == 0) {
            throw new IllegalArgumentException("시트에서 카드 행을 찾지 못했어요. '위젯' 탭의 CSV 주소인지 확인해 주세요.");
        }

        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putString(KEY_CARDS_V2, CardItem.toJsonList(updated));
        if (month != null) editor.putString(KEY_MONTH, month);
        editor.putString(KEY_SOURCE, SOURCE_SHEET);
        editor.putLong(KEY_LAST_SYNC, System.currentTimeMillis());
        editor.apply();

        return new CsvResult(count, month != null ? month : getMonth(context));
    }

    /** CSV 라벨에서 카드를 찾는다. 집계 키워드(match) 우선, 없으면 이름으로. */
    private static int matchCard(List<CardItem> cards, String label) {
        for (int i = 0; i < cards.size(); i++) {
            CardItem card = cards.get(i);
            if (!card.match.isEmpty() && label.contains(card.match)) return i;
        }
        for (int i = 0; i < cards.size(); i++) {
            CardItem card = cards.get(i);
            if (!card.name.isEmpty() && label.contains(card.name)) return i;
        }
        return -1;
    }

    /** 아주 단순한 CSV 파서 (따옴표·따옴표 안 줄바꿈 지원) */
    static List<String[]> parseCsv(String text) {
        List<String[]> rows = new ArrayList<>();
        List<String> cells = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        int length = text.length();
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < length && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                cells.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                cells.add(field.toString());
                field.setLength(0);
                rows.add(cells.toArray(new String[0]));
                cells = new ArrayList<>();
            } else if (c != '\r') {
                field.append(c);
            }
        }
        if (field.length() > 0 || !cells.isEmpty()) {
            cells.add(field.toString());
            rows.add(cells.toArray(new String[0]));
        }
        return rows;
    }

    private static String stripBom(String value) {
        if (value == null) return "";
        if (!value.isEmpty() && value.charAt(0) == '\uFEFF') return value.substring(1);
        return value;
    }

    // ---------------------------------------------------------------- 네트워크

    /**
     * https URL에서 텍스트(CSV)를 내려받는다. 리다이렉트는 최대 5번 따라간다.
     * 이 메서드는 네트워크를 쓰므로 반드시 백그라운드 스레드에서 호출해야 한다.
     */
    public static String fetchUrl(String urlStr) throws IOException {
        return fetchUrl(urlStr, "text/csv, text/plain, */*");
    }

    /** HTTP 상태 코드를 함께 전달하는 예외 (예: 404 = 아직 릴리스 없음) */
    public static final class HttpStatusException extends IOException {
        public final int code;

        HttpStatusException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    // ---------------------------------------------------------------- Apps Script 서버 요청 (v1.3)

    /** GET {webAppUrl}?token={token} — 현재 서버 상태 JSON을 가져온다. (백그라운드 스레드 전용) */
    public static String fetchServerState(String webAppUrl, String token) throws IOException {
        return fetchUrl(ServerSync.buildGetUrl(webAppUrl, token), "application/json");
    }

    /**
     * v1.5.2 위젯 30분 자동 동기화용 GET — {@code goAsync()} 제한 시간(약 60초) 안에 끝나도록
     * 연결·읽기 제한 시간을 8초로 짧게 두고 리다이렉트도 3홉까지만 따라간다. (백그라운드 스레드 전용)
     */
    public static String fetchServerStateForWidget(String webAppUrl, String token) throws IOException {
        return fetchUrl(ServerSync.buildGetUrl(webAppUrl, token), "application/json", 8000, 3);
    }

    /**
     * POST {webAppUrl} (application/json) — add/set/save_config 요청을 보내고 최신 상태 JSON을 돌려받는다.
     *
     * <p>Google Apps Script는 POST에 HTTP 302 리다이렉트를 돌려주고, 그 목적지에 GET으로 다시 요청해야
     * 결과 JSON 본문을 준다. 그래서 리다이렉트를 직접 따라가며 301/302/303은 GET으로 전환하고,
     * 307/308은 POST와 본문을 유지한다. 백그라운드 스레드 전용.</p>
     */
    public static String postServerAction(String webAppUrl, String bodyJson) throws IOException {
        String current = webAppUrl;
        String method = "POST";
        byte[] payload = bodyJson == null ? new byte[0] : bodyJson.getBytes(StandardCharsets.UTF_8);
        for (int hop = 0; hop < 7; hop++) {
            URL url = new URL(current);
            String protocol = url.getProtocol();
            if (!"https".equals(protocol) && !"http".equals(protocol)) {
                throw new IOException("지원하지 않는 주소 형식이에요.");
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            try {
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CardWidget/" + BuildConfig.VERSION_NAME);
                conn.setRequestProperty("Accept", "application/json");

                if ("POST".equals(method)) {
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    conn.setFixedLengthStreamingMode(payload.length);
                    java.io.OutputStream out = conn.getOutputStream();
                    try {
                        out.write(payload);
                        out.flush();
                    } finally {
                        try {
                            out.close();
                        } catch (IOException ignored) {
                            // 닫기 실패는 무시
                        }
                    }
                } else {
                    conn.setRequestMethod("GET");
                }

                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        throw new IOException("리다이렉트 주소가 비어 있어요. (HTTP " + code + ")");
                    }
                    current = new URL(url, location).toString();
                    if (code != 307 && code != 308) {
                        method = "GET";
                    }
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new HttpStatusException(code, "HTTP " + code);
                }

                InputStream in = conn.getInputStream();
                try {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    return new String(out.toByteArray(), StandardCharsets.UTF_8);
                } finally {
                    try {
                        in.close();
                    } catch (IOException ignored) {
                        // 닫기 실패는 무시
                    }
                }
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("리다이렉트가 너무 많아요.");
    }

    /**
     * https URL에서 텍스트를 내려받는다. (Accept 헤더 지정 버전 — GitHub API 등)
     * 리다이렉트는 최대 5번 따라간다. 반드시 백그라운드 스레드에서 호출해야 한다.
     */
    public static String fetchUrl(String urlStr, String accept) throws IOException {
        return fetchUrl(urlStr, accept, 15000, 5);
    }

    /** 연결·읽기 제한 시간(timeoutMs)과 리다이렉트 최대 횟수를 지정하는 공통 https GET. (v1.5.2 위젯 자동 동기화용) */
    static String fetchUrl(String urlStr, String accept, int timeoutMs, int maxRedirects) throws IOException {
        String current = urlStr;
        for (int hop = 0; hop <= maxRedirects; hop++) {
            URL url = new URL(current);
            String protocol = url.getProtocol();
            if (!"https".equals(protocol) && !"http".equals(protocol)) {
                throw new IOException("지원하지 않는 주소 형식이에요.");
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            try {
                conn.setConnectTimeout(timeoutMs);
                conn.setReadTimeout(timeoutMs);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CardWidget/" + BuildConfig.VERSION_NAME);
                conn.setRequestProperty("Accept", accept);

                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        throw new IOException("리다이렉트 주소가 비어 있어요. (HTTP " + code + ")");
                    }
                    current = new URL(url, location).toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    String extra = "";
                    if (code == 401 || code == 403) {
                        extra = " · 시트가 비공개예요. 공유 설정을 확인해 주세요.";
                    } else if (code == 404) {
                        extra = " · 주소가 맞는지 확인해 주세요.";
                    }
                    throw new HttpStatusException(code, "HTTP " + code + extra);
                }

                InputStream in = conn.getInputStream();
                try {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                    return new String(out.toByteArray(), StandardCharsets.UTF_8);
                } finally {
                    try {
                        in.close();
                    } catch (IOException ignored) {
                        // 닫기 실패는 무시
                    }
                }
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("리다이렉트가 너무 많아요.");
    }
}
