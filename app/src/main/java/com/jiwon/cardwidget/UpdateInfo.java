package com.jiwon.cardwidget;

import java.util.Map;

/**
 * 자동 업데이트(v1.3.2) — main 브랜치의 {@code updates/version.json} 해석·버전 비교 순수 자바 헬퍼.
 *
 * <p>GitHub Releases API({@code /releases/latest})는 권한 문제(403)로 자동 업로드가 막혀서,
 * {@code https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/version.json}을 대신 읽는다.
 * version.json 형식:</p>
 * <pre>
 * {
 *   "versionCode": 6,
 *   "versionName": "1.3.2",
 *   "apkUrl": "https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/card-widget-latest.apk",
 *   "notes": "변경 요약"
 * }
 * </pre>
 *
 * <p>Android 의존 없음 — 네트워크({@link CardStore#fetchUrl})·대화상자는 {@code MainActivity}가 맡는다.</p>
 */
public final class UpdateInfo {

    /** main 브랜치의 업데이트 정보 파일 (공개 저장소, 추가 권한 없이 HTTPS GET) */
    public static final String VERSION_JSON_URL =
            "https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/version.json";

    /** apkUrl이 비어 있을 때 쓰는 기본 APK 주소 */
    public static final String DEFAULT_APK_URL =
            "https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/card-widget-latest.apk";

    /** 원격 version.json의 내용 */
    public final int versionCode;
    public final String versionName;
    public final String apkUrl;
    public final String notes;

    private UpdateInfo(int versionCode, String versionName, String apkUrl, String notes) {
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.apkUrl = apkUrl;
        this.notes = notes;
    }

    /** version.json이 없거나(404)·형식이 틀렸을 때 — 메시지는 그대로 사용자에게 보여 줄 한글 문구 */
    public static final class UpdateException extends Exception {
        public UpdateException(String message) {
            super(message);
        }
    }

    // ---------------------------------------------------------------- 주소

    /** 캐시 방지용 {@code ?t=타임스탬프} 쿼리를 붙인 version.json 주소 */
    public static String versionJsonUrl(long timestampMillis) {
        String base = VERSION_JSON_URL;
        String separator = base.contains("?") ? "&" : "?";
        return base + separator + "t=" + Math.max(0L, timestampMillis);
    }

    // ---------------------------------------------------------------- 파싱

    /**
     * version.json 문자열을 해석한다.
     * 빈 응답·HTML·깨진 JSON·버전 없음·잘못된 apkUrl이면 {@link UpdateException}을 던진다.
     */
    public static UpdateInfo parse(String json) throws UpdateException {
        if (json == null) {
            throw new UpdateException("업데이트 정보가 비어 있어요. 잠시 후 다시 시도해 주세요.");
        }
        String trimmed = json.trim();
        if (trimmed.isEmpty()) {
            throw new UpdateException("업데이트 정보가 비어 있어요. 잠시 후 다시 시도해 주세요.");
        }
        if (trimmed.startsWith("<")) {
            throw new UpdateException("업데이트 정보를 찾지 못했어요. (서버가 웹페이지를 돌려줬어요)");
        }

        Object root;
        try {
            root = ServerSync.parseJson(trimmed);
        } catch (IllegalArgumentException e) {
            throw new UpdateException("업데이트 정보를 해석하지 못했어요. 잠시 후 다시 시도해 주세요.");
        }
        if (!(root instanceof Map)) {
            throw new UpdateException("업데이트 정보 형식이 올바르지 않아요.");
        }
        Map<?, ?> map = (Map<?, ?>) root;

        int versionCode = parseVersionCode(map.get("versionCode"));
        if (versionCode <= 0) {
            throw new UpdateException("업데이트 정보에 버전 정보가 없어요.");
        }

        String versionName = asTrimmedString(map.get("versionName"));
        if (versionName.isEmpty()) {
            versionName = String.valueOf(versionCode);
        }

        String apkUrl = asTrimmedString(map.get("apkUrl"));
        if (apkUrl.isEmpty()) {
            apkUrl = DEFAULT_APK_URL;
        } else if (!isValidHttpsUrl(apkUrl)) {
            throw new UpdateException("업데이트 정보의 다운로드 주소가 올바르지 않아요.");
        }

        String notes = asTrimmedString(map.get("notes"));
        return new UpdateInfo(versionCode, versionName, apkUrl, notes);
    }

    private static int parseVersionCode(Object value) {
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return -1;
            return (int) Math.round(d);
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt(((String) value).trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }

    private static String asTrimmedString(Object value) {
        if (value == null) return "";
        return String.valueOf(value).trim();
    }

    private static boolean isValidHttpsUrl(String url) {
        if (!url.startsWith("https://")) return false;
        String rest = url.substring("https://".length());
        if (rest.isEmpty()) return false;
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (Character.isWhitespace(c) || c == '"' || c == '<' || c == '>') return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- 비교

    /** 원격 versionCode가 현재 빌드보다 높으면 새 버전이 있다. 같거나 낮으면 최신. */
    public boolean isNewerThan(int currentVersionCode) {
        return versionCode > currentVersionCode;
    }

    /** a가 b보다 높으면 양수, 같으면 0, 낮으면 음수 */
    public static int compareVersionCode(int a, int b) {
        if (a == b) return 0;
        return a > b ? 1 : -1;
    }

    // ---------------------------------------------------------------- 오류 문구

    /** HTTP 상태 코드(404·403 등)를 친절한 한글 안내로 바꾼다. */
    public static String describeHttpError(int code) {
        if (code == 404) {
            return "업데이트 정보를 찾지 못했어요 (HTTP 404). 잠시 후 다시 시도해 주세요.";
        }
        if (code == 403) {
            return "업데이트 정보를 확인할 권한이 없어요 (HTTP 403). 잠시 후 다시 시도해 주세요.";
        }
        return "업데이트 서버가 잠시 응답하지 않았어요 (HTTP " + code + "). 잠시 후 다시 시도해 주세요.";
    }

    /** 연결 실패·시간 초과 등 네트워크 오류를 친절한 한글 안내로 바꾼다. detail은 괄호 안에 덧붙인다. */
    public static String describeNetworkError(String detail) {
        String base = "업데이트 정보를 확인하지 못했어요. 인터넷 연결을 확인한 뒤 다시 시도해 주세요.";
        if (detail == null || detail.trim().isEmpty()) return base;
        return base + " (" + detail.trim() + ")";
    }
}
