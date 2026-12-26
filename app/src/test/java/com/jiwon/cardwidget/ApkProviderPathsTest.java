package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * v1.5.1 인앱 자동 설치 — {@link ApkProviderPaths} 단위 테스트 (순수 자바).
 *
 * <p>검증 항목: authority·URI 형식, 고정 APK 경로(getCacheDir()/updates/card-widget-latest.apk),
 * 경로 이탈({@code ..}·인코딩된 슬래시·하위 경로·심볼릭 링크) 방지, 허용 확장자, 실제 파일 해석.</p>
 */
public class ApkProviderPathsTest {

    private static final String APP_ID = "com.jiwon.cardwidget";

    private File tempRoot;
    private File cacheDir;
    private File updatesDir;

    @Before
    public void setUp() throws Exception {
        tempRoot = Files.createTempDirectory("apk-paths-test").toFile();
        cacheDir = new File(tempRoot, "cache");
        updatesDir = new File(cacheDir, ApkProviderPaths.UPDATES_DIR);
        assertTrue(updatesDir.mkdirs());
    }

    @After
    public void tearDown() {
        deleteRecursively(tempRoot);
    }

    // ---------------------------------------------------------------- authority · 경로 · URI

    @Test
    public void authority_appendsApkProviderSuffix() {
        assertEquals("com.jiwon.cardwidget.apkprovider", ApkProviderPaths.authority(APP_ID));
        assertEquals("com.jiwon.cardwidget.apkprovider", ApkProviderPaths.authority("  " + APP_ID + "  "));
        assertEquals(".apkprovider", ApkProviderPaths.authority(null));
    }

    @Test
    public void apkFile_isFixedFileUnderCacheUpdates() {
        File apk = ApkProviderPaths.apkFile(cacheDir);
        assertEquals(new File(new File(cacheDir, "updates"), "card-widget-latest.apk"), apk);
        assertEquals(ApkProviderPaths.APK_FILE_NAME, apk.getName());
        assertEquals("card-widget-latest.apk", ApkProviderPaths.APK_FILE_NAME);
        assertEquals("updates", ApkProviderPaths.UPDATES_DIR);
        assertEquals(updatesDir, ApkProviderPaths.updatesDir(cacheDir));
    }

    @Test
    public void buildUriString_formatsContentUriWithAuthorityAndUpdatesPath() {
        String uri = ApkProviderPaths.buildUriString(APP_ID, ApkProviderPaths.APK_FILE_NAME);
        assertEquals("content://com.jiwon.cardwidget.apkprovider/updates/card-widget-latest.apk", uri);
        assertEquals("application/vnd.android.package-archive", ApkProviderPaths.MIME_TYPE);
    }

    @Test
    public void buildUriString_unsafeFileNameFallsBackToFixedName() {
        assertEquals("content://com.jiwon.cardwidget.apkprovider/updates/card-widget-latest.apk",
                ApkProviderPaths.buildUriString(APP_ID, "../../shared_prefs/x.apk"));
        assertEquals("content://com.jiwon.cardwidget.apkprovider/updates/card-widget-latest.apk",
                ApkProviderPaths.buildUriString(APP_ID, null));
        assertEquals("content://com.jiwon.cardwidget.apkprovider/updates/card-widget-latest.apk",
                ApkProviderPaths.buildUriString(APP_ID, "notes.txt"));
    }

    // ---------------------------------------------------------------- 파일 이름 검증

    @Test
    public void isSafeApkFileName_acceptsSimpleApkNames() {
        assertTrue(ApkProviderPaths.isSafeApkFileName("card-widget-latest.apk"));
        assertTrue(ApkProviderPaths.isSafeApkFileName("a.apk"));
        assertTrue(ApkProviderPaths.isSafeApkFileName("App_v2-beta.1.apk"));
    }

    @Test
    public void isSafeApkFileName_rejectsTraversalSeparatorsAndOtherExtensions() {
        String longName = repeat('a', 101) + ".apk";
        String[] bad = {
                null,
                "",
                ".apk",
                ".hidden.apk",
                "..apk",
                "../secret.apk",
                "..\\secret.apk",
                "updates/card-widget-latest.apk",
                "card-widget-latest.apk/",
                "card-widget-latest.APK",
                "card-widget-latest.apk.txt",
                "notes.txt",
                "card widget.apk",
                "card-widget-latest.apk%00",
                "..%2Fsecret.apk",
                "한글.apk",
                longName
        };
        for (String name : bad) {
            assertFalse("should reject: " + name, ApkProviderPaths.isSafeApkFileName(name));
        }
    }

    // ---------------------------------------------------------------- URI path 해석

    @Test
    public void fileNameFromPath_extractsNameFromUpdatesPath() {
        assertEquals("card-widget-latest.apk",
                ApkProviderPaths.fileNameFromPath("/updates/card-widget-latest.apk"));
        assertEquals("app-v2.apk", ApkProviderPaths.fileNameFromPath("/updates/app-v2.apk"));
    }

    @Test
    public void fileNameFromPath_rejectsTraversalAndMalformedPaths() {
        String[] bad = {
                null,
                "",
                "/updates/",
                "/updates",
                "updates/card-widget-latest.apk",
                "/updates/../card-widget-latest.apk",
                "/updates/../../shared_prefs/prefs.apk",
                "/updates/..%2F..%2Fsecret.apk",
                "/updates/sub/card-widget-latest.apk",
                "/other/card-widget-latest.apk",
                "/updates/card-widget-latest.txt",
                "/updates/.apk",
                "/updates/.hidden.apk",
                "/updates/card-widget-latest.apk/",
                "/updates/card-widget-latest.apk?x=1"
        };
        for (String path : bad) {
            assertNull("should reject: " + path, ApkProviderPaths.fileNameFromPath(path));
        }
    }

    // ---------------------------------------------------------------- 실제 파일 해석

    @Test
    public void resolveApkFile_returnsExistingApkInsideUpdatesDir() throws Exception {
        File apk = writeFile(new File(updatesDir, ApkProviderPaths.APK_FILE_NAME), 32);

        File resolved = ApkProviderPaths.resolveApkFile(cacheDir, "/updates/" + ApkProviderPaths.APK_FILE_NAME);

        assertNotNull(resolved);
        assertEquals(apk.getCanonicalFile(), resolved);
    }

    @Test
    public void resolveApkFile_returnsNullWhenMissingOrDirectory() throws Exception {
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/card-widget-latest.apk"));

        File dirNamedApk = new File(updatesDir, "folder.apk");
        assertTrue(dirNamedApk.mkdirs());
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/folder.apk"));
    }

    @Test
    public void resolveApkFile_rejectsTraversalEvenWhenOutsideFileExists() throws Exception {
        writeFile(new File(cacheDir, "secret.apk"), 16);
        writeFile(new File(tempRoot, "secret.apk"), 16);

        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/../secret.apk"));
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/../../secret.apk"));
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/..%2Fsecret.apk"));
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, null));
        assertNull(ApkProviderPaths.resolveApkFile(null, "/updates/card-widget-latest.apk"));
    }

    @Test
    public void resolveApkFile_rejectsNonApkFilesInUpdatesDir() throws Exception {
        writeFile(new File(updatesDir, "card-widget-latest.apk.part"), 16);
        writeFile(new File(updatesDir, "notes.txt"), 16);

        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/card-widget-latest.apk.part"));
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/notes.txt"));
    }

    @Test
    public void resolveApkFile_rejectsSymlinkEscapingUpdatesDir() throws Exception {
        File outside = writeFile(new File(tempRoot, "outside.apk"), 16);
        Path link = new File(updatesDir, "link.apk").toPath();
        try {
            Files.createSymbolicLink(link, outside.toPath());
        } catch (UnsupportedOperationException | IOException e) {
            // 심볼릭 링크를 만들 수 없는 파일 시스템이면 이 방어만 건너뛴다.
            return;
        }
        assertNull(ApkProviderPaths.resolveApkFile(cacheDir, "/updates/link.apk"));
    }

    // ---------------------------------------------------------------- 도우미

    private static File writeFile(File file, int size) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory()) assertTrue(parent.mkdirs());
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(new byte[size]);
        }
        return file;
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) sb.append(c);
        return sb.toString();
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursively(child);
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
