package com.jiwon.cardwidget;

import java.io.File;

/**
 * v1.5.1 인앱 자동 설치 — {@link ApkFileProvider}가 제공할 APK 파일 경로·URI 규칙을 담은 순수 자바 헬퍼.
 *
 * <p>AndroidX {@code FileProvider}를 쓸 수 없어(외부 라이브러리 0개) 직접 만든 경량 프로바이더의
 * 경로 검증을 여기에 모았다. Android 의존이 없어 JVM 단위 테스트로 경로 이탈(reason: {@code ..},
 * 인코딩된 슬래시, 심볼릭 링크 등) 방어를 그대로 검증할 수 있다.</p>
 *
 * <ul>
 *   <li>authority: {@code {applicationId}.apkprovider} — 매니페스트의 {@code ${applicationId}.apkprovider}와 같다</li>
 *   <li>URI: {@code content://{applicationId}.apkprovider/updates/card-widget-latest.apk}</li>
 *   <li>실제 파일: {@code getCacheDir()/updates/card-widget-latest.apk} (고정 이름, 덮어쓰기)</li>
 * </ul>
 */
public final class ApkProviderPaths {

    /** applicationId 뒤에 붙는 프로바이더 authority 접미사 */
    public static final String AUTHORITY_SUFFIX = ".apkprovider";

    /** APK를 담아 두는 캐시 하위 폴더 이름: getCacheDir()/updates */
    public static final String UPDATES_DIR = "updates";

    /** 인앱 다운로드가 덮어쓰는 APK 파일 이름 (고정 이름 — "(1)" 파일을 만들지 않는다) */
    public static final String APK_FILE_NAME = "card-widget-latest.apk";

    /** 시스템 설치 화면이 알아보는 APK MIME 타입 */
    public static final String MIME_TYPE = "application/vnd.android.package-archive";

    /** URI 경로 접두사 — authority 아래 첫 세그먼트는 항상 updates */
    public static final String URI_PATH_PREFIX = "/" + UPDATES_DIR + "/";

    /** 파일 이름 최대 길이 (비정상적으로 긴 이름 차단) */
    private static final int MAX_FILE_NAME_LENGTH = 100;

    private ApkProviderPaths() {
    }

    /** applicationId → 프로바이더 authority ({@code com.jiwon.cardwidget.apkprovider}) */
    public static String authority(String applicationId) {
        String id = applicationId == null ? "" : applicationId.trim();
        return id + AUTHORITY_SUFFIX;
    }

    /** 캐시 폴더 안의 updates 폴더 */
    public static File updatesDir(File cacheDir) {
        return new File(cacheDir, UPDATES_DIR);
    }

    /** 인앱 다운로드·설치가 함께 쓰는 고정 APK 경로: getCacheDir()/updates/card-widget-latest.apk */
    public static File apkFile(File cacheDir) {
        return new File(updatesDir(cacheDir), APK_FILE_NAME);
    }

    /**
     * APK를 가리키는 content:// URI 문자열을 만든다.
     * {@code content://{applicationId}.apkprovider/updates/{fileName}}
     * (안전하지 않은 이름이면 고정 이름 {@link #APK_FILE_NAME}으로 대체한다.)
     */
    public static String buildUriString(String applicationId, String fileName) {
        String safeName = isSafeApkFileName(fileName) ? fileName : APK_FILE_NAME;
        return "content://" + authority(applicationId) + URI_PATH_PREFIX + safeName;
    }

    /**
     * content:// URI의 path 부분(예: {@code "/updates/card-widget-latest.apk"})에서 파일 이름을 꺼낸다.
     * 형식이 다르거나 안전하지 않은 이름(경로 이탈·다른 확장자·하위 경로 등)이면 null.
     */
    public static String fileNameFromPath(String path) {
        if (path == null || !path.startsWith(URI_PATH_PREFIX)) return null;
        String name = path.substring(URI_PATH_PREFIX.length());
        return isSafeApkFileName(name) ? name : null;
    }

    /**
     * 파일 이름 하나만 허용한다 — 영문/숫자로 시작, 영문·숫자·{@code .}·{@code _}·{@code -}만,
     * {@code .apk}로 끝, {@code ..} 없음, 이름 부분이 비어 있지 않음. (슬래시·역슬래시·공백·% 등 불허)
     */
    public static boolean isSafeApkFileName(String fileName) {
        if (fileName == null) return false;
        if (fileName.length() <= ".apk".length() || fileName.length() > MAX_FILE_NAME_LENGTH) return false;
        if (!fileName.endsWith(".apk")) return false;
        if (fileName.contains("..")) return false;
        if (!isAsciiAlphanumeric(fileName.charAt(0))) return false;
        for (int i = 0; i < fileName.length(); i++) {
            char c = fileName.charAt(i);
            if (!isAsciiAlphanumeric(c) && c != '.' && c != '_' && c != '-') return false;
        }
        return true;
    }

    /**
     * URI path를 {@code cacheDir/updates} 안의 실제 파일로 안전하게 해석한다.
     *
     * <p>파일 이름 검증에 더해 canonical path가 캐시 폴더 안의 updates 바로 아래인지 확인하므로
     * 심볼릭 링크로 폴더 밖을 가리키는 파일도 거부한다. 파일이 없거나 폴더면 null.</p>
     */
    public static File resolveApkFile(File cacheDir, String path) {
        if (cacheDir == null) return null;
        String fileName = fileNameFromPath(path);
        if (fileName == null) return null;
        try {
            File canonicalCache = cacheDir.getCanonicalFile();
            File dir = updatesDir(canonicalCache).getCanonicalFile();
            if (!dir.getPath().startsWith(canonicalCache.getPath() + File.separator)) return null;
            File candidate = new File(dir, fileName).getCanonicalFile();
            if (!dir.equals(candidate.getParentFile())) return null;
            if (!candidate.getPath().startsWith(dir.getPath() + File.separator)) return null;
            if (!candidate.isFile()) return null;
            return candidate;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isAsciiAlphanumeric(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }
}
