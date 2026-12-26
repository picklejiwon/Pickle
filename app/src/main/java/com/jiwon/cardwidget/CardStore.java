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
 * <p>SharedPreferences에 카드별 사용액/목표, 기준월, 데이터 출처, 구글 시트 CSV 주소,
 * 마지막 동기화 시각을 보관하고, CSV 파싱·금액 서식·퍼센트 계산 유틸을 함께 제공한다.</p>
 *
 * <p>처음 실행할 때는 임시 데이터(우리 180,000 / 롯데 400,000 / 하나 220,000,
 * 목표 300,000 / 400,000 / 500,000)가 기본값으로 보인다.</p>
 *
 * <p>v1.2: 위젯 스타일 키(widget_alpha, widget_theme)와 함께 달성 후 전환 카드 이름
 * (transition_card, 기본 "쿠팡와우카드")을 보관한다. 기존 키는 그대로라 v1.1 데이터가 유지된다.</p>
 *
 * <p>v1.3: Google Apps Script 웹앱 실시간 양방향 연동 — 웹앱 URL(server_url), 보안 토큰(server_token),
 * 마지막 동기화 시각(server_last_sync), 마지막 오류(server_last_error)를 함께 보관한다.
 * URL·토큰이 모두 있으면 서버 모드로 GET/POST 동기화를 하고, 비어 있으면 기존처럼 100% 로컬 모드다.</p>
 */
public final class CardStore {

    /** 카드 개수 (우리 · 롯데 · 하나) */
    public static final int CARD_COUNT = 3;

    private static final String PREFS_NAME = "card_widget_prefs";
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

    private static final String[] CARD_NAMES = {"우리카드", "롯데카드", "하나카드"};
    private static final long[] DEFAULT_SPENT = {180000L, 400000L, 220000L};
    private static final long[] DEFAULT_TARGET = {300000L, 400000L, 500000L};
    private static final String DEFAULT_MONTH = "2026-12";

    private CardStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- 기본 정보

    public static String getName(int index) {
        if (index < 0 || index >= CARD_COUNT) return "";
        return CARD_NAMES[index];
    }

    public static String getMonth(Context context) {
        String month = prefs(context).getString(KEY_MONTH, DEFAULT_MONTH);
        return (month == null || month.trim().isEmpty()) ? DEFAULT_MONTH : month;
    }

    public static String getSource(Context context) {
        String source = prefs(context).getString(KEY_SOURCE, SOURCE_TEMP);
        return source == null ? SOURCE_TEMP : source;
    }

    /** 위젯 헤더용 짧은 출처 표기: 임시 / 직접 / 시트 */
    public static String sourceLabelShort(Context context) {
        String source = getSource(context);
        if (SOURCE_SERVER.equals(source)) return "서버";
        if (SOURCE_SHEET.equals(source)) return "시트";
        if (SOURCE_MANUAL.equals(source)) return "직접";
        return "임시";
    }

    /** 앱 화면용 출처 표기: 임시 데이터 / 직접 입력 / 구글 시트 */
    public static String sourceLabelLong(Context context) {
        String source = getSource(context);
        if (SOURCE_SERVER.equals(source)) return "실시간 서버";
        if (SOURCE_SHEET.equals(source)) return "구글 시트";
        if (SOURCE_MANUAL.equals(source)) return "직접 입력";
        return "임시 데이터";
    }

    // ---------------------------------------------------------------- 사용액 / 목표

    public static long getSpent(Context context, int index) {
        long value = prefs(context).getLong(KEY_SPENT + index, DEFAULT_SPENT[index]);
        return Math.max(0L, value);
    }

    /** 사용액을 절대값으로 저장하고 출처를 '직접 입력'으로 바꾼다. */
    public static void setSpent(Context context, int index, long value) {
        SharedPreferences.Editor editor = prefs(context).edit();
        editor.putLong(KEY_SPENT + index, Math.max(0L, value));
        editor.putString(KEY_SOURCE, SOURCE_MANUAL);
        editor.apply();
    }

    public static long getTarget(Context context, int index) {
        long value = prefs(context).getLong(KEY_TARGET + index, DEFAULT_TARGET[index]);
        return value > 0L ? value : DEFAULT_TARGET[index];
    }

    public static long getTotalSpent(Context context) {
        long total = 0L;
        for (int i = 0; i < CARD_COUNT; i++) {
            total += getSpent(context, i);
        }
        return total;
    }

    public static long getTotalTarget(Context context) {
        long total = 0L;
        for (int i = 0; i < CARD_COUNT; i++) {
            total += getTarget(context, i);
        }
        return total;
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
     * 우리 · 롯데 · 하나 3장을 모두 달성했을 때 안내할 전환 카드 이름.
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

    // ---------------------------------------------------------------- Apps Script 실시간 서버 (v1.3)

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
     * <p>카드별 사용액(used)은 항상 덮어쓰고, 목표(goal)는 0보다 클 때만 덮어쓴다.
     * 기준월도 받은 값으로 바꾼다. 전환 카드 이름은 서버가 고정값을 돌려주므로
     * 사용자가 앱에서 정한 로컬 값(transition_card)을 덮어쓰지 않는다.</p>
     *
     * @return 반영한 카드 개수
     */
    public static int applyServerState(Context context, ServerSync.ServerState state) {
        if (state == null) return 0;
        SharedPreferences.Editor editor = prefs(context).edit();
        int count = 0;
        for (int i = 0; i < CARD_COUNT; i++) {
            ServerSync.CardState card = state.cardForIndex(i);
            if (card == null) continue;
            editor.putLong(KEY_SPENT + i, Math.max(0L, card.used));
            if (card.goal > 0L) editor.putLong(KEY_TARGET + i, card.goal);
            count++;
        }
        if (!state.month.isEmpty()) editor.putString(KEY_MONTH, state.month);
        editor.putString(KEY_SOURCE, SOURCE_SERVER);
        editor.putLong(KEY_SERVER_LAST_SYNC, System.currentTimeMillis());
        editor.putString(KEY_SERVER_LAST_ERROR, "");
        editor.apply();
        return count;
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

    public static long getLastSync(Context context) {
        return prefs(context).getLong(KEY_LAST_SYNC, 0L);
    }

    // ---------------------------------------------------------------- 초기화

    /** 모든 값을 처음의 임시 데이터로 되돌린다. (CSV 주소는 유지) */
    public static void resetToTemp(Context context) {
        SharedPreferences.Editor editor = prefs(context).edit();
        for (int i = 0; i < CARD_COUNT; i++) {
            editor.remove(KEY_SPENT + i);
            editor.remove(KEY_TARGET + i);
        }
        editor.remove(KEY_MONTH);
        editor.remove(KEY_LAST_SYNC);
        editor.putString(KEY_SOURCE, SOURCE_TEMP);
        editor.apply();
    }

    /** 이번 달 사용액을 모두 0으로 만들고 기준월을 현재 달로 바꾼다. (목표는 유지) */
    public static void resetMonth(Context context) {
        SharedPreferences.Editor editor = prefs(context).edit();
        for (int i = 0; i < CARD_COUNT; i++) {
            editor.putLong(KEY_SPENT + i, 0L);
        }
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
     * 구글 시트 CSV 텍스트를 해석해 사용액·목표·기준월을 저장한다.
     *
     * <p>기대 형식(첫 줄은 헤더라면 자동으로 무시됨):</p>
     * <pre>
     * 카드,사용액,목표,남은금액
     * 우리카드,180000,300000,120000
     * 롯데카드,400000,400000,0
     * 하나카드,220000,500000,280000
     * 합계,800000,1200000,400000
     * 기준월,2026-12,,
     * </pre>
     *
     * <p>'우리' '롯데' '하나' 키워드가 들어간 행의 2번째 칸을 사용액, 3번째 칸을 목표로 읽는다.
     * 카드 이름은 끝자리 등이 붙어도 키워드만 맞으면 인식한다.</p>
     */
    public static CsvResult applyCsv(Context context, String csv) {
        if (csv == null) throw new IllegalArgumentException("CSV 내용이 비어 있어요.");
        String trimmed = csv.trim();
        if (trimmed.isEmpty()) throw new IllegalArgumentException("CSV 내용이 비어 있어요.");

        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("<!doctype") || lower.startsWith("<html") || lower.contains("<html")) {
            throw new IllegalArgumentException("시트가 비공개인 것 같아요. 공유 설정이나 '웹에 게시' CSV 주소를 확인해 주세요.");
        }

        List<String[]> rows = parseCsv(trimmed);
        long[] spent = {-1L, -1L, -1L};
        long[] target = {-1L, -1L, -1L};
        String month = null;

        for (String[] fields : rows) {
            if (fields == null || fields.length < 2) continue;
            String label = stripBom(fields[0]).trim();
            if (label.isEmpty()) continue;

            int index = matchCard(label);
            if (index >= 0) {
                long spentValue = parseAmount(fields[1]);
                if (spentValue >= 0L) spent[index] = spentValue;
                if (fields.length >= 3) {
                    long targetValue = parseAmount(fields[2]);
                    if (targetValue > 0L) target[index] = targetValue;
                }
            } else if (label.contains("기준월") || label.equals("월")) {
                String m = stripBom(fields[1]).trim();
                if (!m.isEmpty()) month = m;
            }
        }

        int count = 0;
        for (int i = 0; i < CARD_COUNT; i++) {
            if (spent[i] >= 0L) count++;
        }
        if (count == 0) {
            throw new IllegalArgumentException("시트에서 카드 행(우리·롯데·하나)을 찾지 못했어요. '위젯' 탭의 CSV 주소인지 확인해 주세요.");
        }

        SharedPreferences.Editor editor = prefs(context).edit();
        for (int i = 0; i < CARD_COUNT; i++) {
            if (spent[i] >= 0L) editor.putLong(KEY_SPENT + i, spent[i]);
            if (target[i] > 0L) editor.putLong(KEY_TARGET + i, target[i]);
        }
        if (month != null) editor.putString(KEY_MONTH, month);
        editor.putString(KEY_SOURCE, SOURCE_SHEET);
        editor.putLong(KEY_LAST_SYNC, System.currentTimeMillis());
        editor.apply();

        return new CsvResult(count, month != null ? month : getMonth(context));
    }

    private static int matchCard(String label) {
        if (label.contains("합계")) return -1;
        if (label.contains("우리")) return 0;
        if (label.contains("롯데")) return 1;
        if (label.contains("하나")) return 2;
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
     * POST {webAppUrl} (application/json) — add/set 요청을 보내고 최신 상태 JSON을 돌려받는다.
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
        String current = urlStr;
        for (int hop = 0; hop < 6; hop++) {
            URL url = new URL(current);
            String protocol = url.getProtocol();
            if (!"https".equals(protocol) && !"http".equals(protocol)) {
                throw new IOException("지원하지 않는 주소 형식이에요.");
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            try {
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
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
