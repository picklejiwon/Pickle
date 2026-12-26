package com.jiwon.cardwidget;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v1.5.1 인앱 자동 설치 — {@link UpdateDownloader} 단위 테스트 (순수 자바 + 로컬 HTTP 스텁 서버).
 *
 * <p>JDK의 {@code com.sun.net.httpserver}는 안드로이드 단위 테스트 컴파일 경로에 없어서
 * {@link ServerSocket}으로 아주 작은 HTTP/1.1 응답 서버를 직접 띄운다(127.0.0.1 임의 포트).
 * 실제 스트리밍 다운로드를 돌려 검증한다: 200 다운로드·진행률 콜백·덮어쓰기("(1)" 파일 없음)·
 * 상대/절대 리다이렉트(301·302·308)·리다이렉트 과다·Location 누락·HTTP 404/403/500·
 * 최소 크기 미달(Content-Length/청크)·APK 매직 아님·전체 크기 모름·실패 시 기존 APK 보존·https 필수 검사.
 * 그리고 진행률·용량 서식과 오류 문구.</p>
 */
public class UpdateDownloaderTest {

    private static final int APK_SIZE = 20_000;

    private ServerSocket serverSocket;
    private Thread serverThread;
    private volatile boolean running;
    private int port;
    private File tempRoot;

    @Before
    public void setUp() throws Exception {
        tempRoot = Files.createTempDirectory("update-downloader-test").toFile();
        serverSocket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        port = serverSocket.getLocalPort();
        running = true;
        serverThread = new Thread(this::serveLoop, "test-http-stub");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    @After
    public void tearDown() throws Exception {
        running = false;
        if (serverSocket != null) serverSocket.close();
        if (serverThread != null) serverThread.join(2000);
        deleteRecursively(tempRoot);
    }

    // ---------------------------------------------------------------- 성공 경로

    @Test
    public void download_direct200_savesApkAndReportsProgress() throws Exception {
        File dest = new File(tempRoot, "cache/updates/card-widget-latest.apk");
        List<long[]> progress = Collections.synchronizedList(new ArrayList<>());

        UpdateDownloader.Result result = UpdateDownloader.download(
                url("/apk"), dest, (downloaded, total) -> progress.add(new long[]{downloaded, total}), false);

        assertTrue(dest.isFile());
        assertArrayEquals(fakeApk(APK_SIZE), Files.readAllBytes(dest.toPath()));
        assertEquals(APK_SIZE, result.bytes);
        assertEquals(url("/apk"), result.finalUrl);
        assertEquals(dest, result.file);

        // 시작(0) → 진행 → 완료(100%) 순서로 콜백이 왔다.
        assertTrue("progress callbacks expected", progress.size() >= 3);
        assertEquals(0L, progress.get(0)[0]);
        assertEquals(APK_SIZE, progress.get(0)[1]);
        long[] last = progress.get(progress.size() - 1);
        assertEquals(APK_SIZE, last[0]);
        assertEquals(APK_SIZE, last[1]);

        // 임시 .part 파일은 남지 않고, 고정 이름 파일 하나만 있다.
        File[] files = dest.getParentFile().listFiles();
        assertNotNull(files);
        assertEquals(1, files.length);
        assertEquals("card-widget-latest.apk", files[0].getName());
    }

    @Test
    public void download_overwritesExistingFileWithoutCreatingNumberedCopy() throws Exception {
        File dir = new File(tempRoot, "cache/updates");
        assertTrue(dir.mkdirs());
        File dest = new File(dir, "card-widget-latest.apk");
        try (FileOutputStream out = new FileOutputStream(dest)) {
            out.write("old-apk".getBytes("UTF-8"));
        }

        UpdateDownloader.download(url("/apk"), dest, null, false);

        assertArrayEquals(fakeApk(APK_SIZE), Files.readAllBytes(dest.toPath()));
        File[] files = dir.listFiles();
        assertNotNull(files);
        assertEquals(1, files.length);
        for (File f : files) {
            assertFalse("(1) copy must not be created: " + f.getName(), f.getName().contains("(1)"));
        }
    }

    @Test
    public void download_followsRelativeAbsoluteAnd308Redirects() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");

        UpdateDownloader.Result relative = UpdateDownloader.download(url("/redirect"), dest, null, false);
        assertEquals(url("/apk"), relative.finalUrl);
        assertArrayEquals(fakeApk(APK_SIZE), Files.readAllBytes(dest.toPath()));

        UpdateDownloader.Result absolute = UpdateDownloader.download(url("/redirect-abs"), dest, null, false);
        assertEquals(url("/apk"), absolute.finalUrl);

        UpdateDownloader.Result permanent = UpdateDownloader.download(url("/redirect308"), dest, null, false);
        assertEquals(url("/apk"), permanent.finalUrl);

        UpdateDownloader.Result chain = UpdateDownloader.download(url("/redirect-chain"), dest, null, false);
        assertEquals(url("/apk"), chain.finalUrl);
        assertArrayEquals(fakeApk(APK_SIZE), Files.readAllBytes(dest.toPath()));
    }

    @Test
    public void download_unknownContentLength_reportsByteProgressAndSucceeds() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");
        List<long[]> progress = Collections.synchronizedList(new ArrayList<>());

        UpdateDownloader.Result result = UpdateDownloader.download(
                url("/nolen"), dest, (downloaded, total) -> progress.add(new long[]{downloaded, total}), false);

        assertEquals(APK_SIZE, result.bytes);
        assertArrayEquals(fakeApk(APK_SIZE), Files.readAllBytes(dest.toPath()));
        assertTrue(progress.size() >= 2);
        assertEquals(-1L, progress.get(0)[1]);
        assertEquals(APK_SIZE, progress.get(progress.size() - 1)[0]);
    }

    // ---------------------------------------------------------------- 실패 경로

    @Test
    public void download_tooManyRedirects_failsWithKoreanMessage() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");
        String message = expectDownloadFailure(url("/loop"), dest);
        assertTrue(message, message.contains("리다이렉트가 너무 많아요"));
        assertFalse(dest.exists());
    }

    @Test
    public void download_redirectWithoutLocation_failsWithKoreanMessage() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");
        String message = expectDownloadFailure(url("/no-location"), dest);
        assertTrue(message, message.contains("리다이렉트 주소가 비어 있어요"));
    }

    @Test
    public void download_http404And403_failWithFriendlyMessages() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");

        String notFound = expectDownloadFailure(url("/missing"), dest);
        assertTrue(notFound, notFound.contains("404"));
        assertTrue(notFound, notFound.contains("찾지 못했어요"));

        String forbidden = expectDownloadFailure(url("/forbidden"), dest);
        assertTrue(forbidden, forbidden.contains("403"));
        assertTrue(forbidden, forbidden.contains("권한"));

        String serverError = expectDownloadFailure(url("/error500"), dest);
        assertTrue(serverError, serverError.contains("500"));
        assertTrue(serverError, serverError.contains("다시 시도"));
    }

    @Test
    public void download_tooSmallResponse_isRejected() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");

        String withLength = expectDownloadFailure(url("/small"), dest);
        assertTrue(withLength, withLength.contains("너무 작아요"));
        assertFalse(dest.exists());

        String chunked = expectDownloadFailure(url("/small-chunked"), dest);
        assertTrue(chunked, chunked.contains("너무 작아요"));
        assertFalse(dest.exists());
    }

    @Test
    public void download_htmlPageInsteadOfApk_isRejected() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");
        String message = expectDownloadFailure(url("/html"), dest);
        assertTrue(message, message.contains("올바른 APK가 아니에요"));
        assertFalse(dest.exists());
    }

    @Test
    public void download_failureKeepsPreviousApkAndRemovesPartFile() throws Exception {
        File dir = new File(tempRoot, "cache/updates");
        assertTrue(dir.mkdirs());
        File dest = new File(dir, "card-widget-latest.apk");
        byte[] previous = fakeApk(APK_SIZE);
        try (FileOutputStream out = new FileOutputStream(dest)) {
            out.write(previous);
        }

        expectDownloadFailure(url("/missing"), dest);
        expectDownloadFailure(url("/html"), dest);

        // 실패해도 이전 APK는 그대로 남고, 임시 .part 파일도 지워졌다.
        assertArrayEquals(previous, Files.readAllBytes(dest.toPath()));
        File[] files = dir.listFiles();
        assertNotNull(files);
        assertEquals(1, files.length);
    }

    // ---------------------------------------------------------------- https 필수

    @Test
    public void download_requiresHttpsForUrlAndRedirects() throws Exception {
        File dest = new File(tempRoot, "updates/card-widget-latest.apk");
        try {
            UpdateDownloader.download(url("/apk"), dest, null, true);
            fail("http URL must be rejected when https is required");
        } catch (UpdateDownloader.DownloadException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("https"));
        }
        assertFalse(dest.exists());
    }

    @Test
    public void parseAllowedUrl_checksSchemeAndHost() throws Exception {
        assertEquals("https", UpdateDownloader.parseAllowedUrl("https://example.com/app.apk", true).getProtocol());
        assertEquals("http", UpdateDownloader.parseAllowedUrl("http://127.0.0.1/app.apk", false).getProtocol());

        String[] rejectedHttps = {"http://example.com/app.apk", "ftp://example.com/app.apk", "not a url", "https:///no-host.apk"};
        for (String url : rejectedHttps) {
            try {
                UpdateDownloader.parseAllowedUrl(url, true);
                fail("should reject: " + url);
            } catch (UpdateDownloader.DownloadException e) {
                assertNotNull(e.getMessage());
                assertFalse(e.getMessage().trim().isEmpty());
            }
        }
        try {
            UpdateDownloader.parseAllowedUrl("file:///sdcard/app.apk", false);
            fail("file scheme must be rejected");
        } catch (UpdateDownloader.DownloadException e) {
            assertTrue(e.getMessage().contains("지원하지 않는"));
        }
    }

    // ---------------------------------------------------------------- APK 검증

    @Test
    public void validateApkFile_acceptsZipWithEnoughBytesAndRejectsEverythingElse() throws Exception {
        File dir = new File(tempRoot, "validate");
        assertTrue(dir.mkdirs());

        File valid = new File(dir, "valid.apk");
        writeBytes(valid, fakeApk(APK_SIZE));
        UpdateDownloader.validateApkFile(valid);

        File tiny = new File(dir, "tiny.apk");
        writeBytes(tiny, fakeApk(100));
        assertValidateRejects(tiny, "너무 작아요");

        File notZip = new File(dir, "notzip.apk");
        writeBytes(notZip, htmlPage(APK_SIZE));
        assertValidateRejects(notZip, "올바른 APK가 아니에요");

        assertValidateRejects(new File(dir, "missing.apk"), "찾지 못했어요");
        assertValidateRejects(null, "찾지 못했어요");
    }

    // ---------------------------------------------------------------- 진행률 · 오류 문구

    @Test
    public void formatProgress_showsPercentAndBytes() {
        assertEquals("내려받는 중… 0% (0B / 1000B)", UpdateDownloader.formatProgress(0L, 1000L));
        assertEquals("내려받는 중… 45% (450B / 1000B)", UpdateDownloader.formatProgress(450L, 1000L));
        assertEquals("내려받는 중… 100% (112KB / 112KB)",
                UpdateDownloader.formatProgress(112L * 1024L, 112L * 1024L));
        // 전체 크기를 모르면 받은 바이트만 보여 준다.
        assertEquals("내려받는 중… 51KB", UpdateDownloader.formatProgress(51L * 1024L, -1L));
        assertEquals("내려받는 중… 51KB", UpdateDownloader.formatProgress(51L * 1024L, 0L));
        // 전체 크기보다 많이 받은 값도 100%로 자른다.
        assertEquals("내려받는 중… 100% (2KB / 1KB)", UpdateDownloader.formatProgress(2048L, 1024L));
    }

    @Test
    public void formatBytes_and_percentOf_handleUnitsAndBounds() {
        assertEquals("0B", UpdateDownloader.formatBytes(-5L));
        assertEquals("512B", UpdateDownloader.formatBytes(512L));
        assertEquals("1023B", UpdateDownloader.formatBytes(1023L));
        assertEquals("1KB", UpdateDownloader.formatBytes(1024L));
        assertEquals("112KB", UpdateDownloader.formatBytes(112L * 1024L));
        assertEquals("1.5MB", UpdateDownloader.formatBytes(1536L * 1024L));

        assertEquals(0, UpdateDownloader.percentOf(10L, 0L));
        assertEquals(0, UpdateDownloader.percentOf(-1L, 100L));
        assertEquals(45, UpdateDownloader.percentOf(450L, 1000L));
        assertEquals(100, UpdateDownloader.percentOf(2000L, 1000L));
    }

    @Test
    public void describeHttpError_isFriendlyKorean() {
        assertTrue(UpdateDownloader.describeHttpError(404).contains("404"));
        assertTrue(UpdateDownloader.describeHttpError(403).contains("403"));
        assertTrue(UpdateDownloader.describeHttpError(500).contains("500"));
        assertTrue(UpdateDownloader.describeHttpError(500).contains("다시 시도"));
    }

    @Test
    public void describeError_keepsDownloadMessagesAndWrapsNetworkErrors() {
        // 다운로더가 만든 한글 안내는 그대로 보여 준다.
        assertEquals("업데이트 파일을 찾지 못했어요 (HTTP 404). 잠시 후 다시 시도해 주세요.",
                UpdateDownloader.describeError(new UpdateDownloader.DownloadException(
                        "업데이트 파일을 찾지 못했어요 (HTTP 404). 잠시 후 다시 시도해 주세요.")));
        assertEquals("업데이트 파일을 내려받지 못했어요.",
                UpdateDownloader.describeError(new UpdateDownloader.DownloadException("  ")));

        // 연결 실패·시간 초과 등 일반 IOException은 인터넷 연결 안내로 감싼다.
        String wrapped = UpdateDownloader.describeError(new IOException("Unable to resolve host"));
        assertTrue(wrapped.contains("인터넷 연결"));
        assertTrue(wrapped.contains("Unable to resolve host"));
        String noDetail = UpdateDownloader.describeError(new IOException());
        assertTrue(noDetail.contains("인터넷 연결"));
        assertFalse(noDetail.contains("("));
    }

    @Test
    public void download_rejectsNullArguments() {
        try {
            UpdateDownloader.download("https://example.com/app.apk", null, null, false);
            fail("null dest must be rejected");
        } catch (Exception e) {
            assertTrue(e instanceof UpdateDownloader.DownloadException);
        }
        try {
            UpdateDownloader.download("   ", new File(tempRoot, "x.apk"), null, false);
            fail("blank url must be rejected");
        } catch (Exception e) {
            assertTrue(e instanceof UpdateDownloader.DownloadException);
        }
    }

    // ---------------------------------------------------------------- 작은 HTTP 스텁 서버

    private void serveLoop() {
        while (running) {
            try (Socket socket = serverSocket.accept()) {
                handleConnection(socket);
            } catch (SocketException e) {
                return; // 서버 소켓을 닫으면 accept가 SocketException으로 끝난다.
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void handleConnection(Socket socket) throws IOException {
        socket.setSoTimeout(3000);
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
        String requestLine = reader.readLine();
        if (requestLine == null || requestLine.isEmpty()) return;
        String line;
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
            // 요청 헤더는 읽어서 버린다.
        }
        String target = requestLine.split(" ")[1];
        int query = target.indexOf('?');
        if (query >= 0) target = target.substring(0, query);

        int status = 200;
        Map<String, String> headers = new LinkedHashMap<>();
        byte[] body = new byte[0];
        boolean chunked = false;

        switch (target) {
            case "/apk":
                body = fakeApk(APK_SIZE);
                break;
            case "/redirect":
                status = 302;
                headers.put("Location", "/apk");
                break;
            case "/redirect-abs":
                status = 302;
                headers.put("Location", url("/apk"));
                break;
            case "/redirect308":
                status = 308;
                headers.put("Location", "/apk");
                break;
            case "/redirect-chain":
                status = 301;
                headers.put("Location", "/redirect");
                break;
            case "/loop":
                status = 302;
                headers.put("Location", "/loop");
                break;
            case "/no-location":
                status = 302;
                break;
            case "/missing":
                status = 404;
                break;
            case "/forbidden":
                status = 403;
                break;
            case "/error500":
                status = 500;
                break;
            case "/small":
                body = "tiny".getBytes(StandardCharsets.UTF_8);
                break;
            case "/small-chunked":
                body = "tiny".getBytes(StandardCharsets.UTF_8);
                chunked = true;
                break;
            case "/html":
                body = htmlPage(APK_SIZE);
                break;
            case "/nolen":
                body = fakeApk(APK_SIZE);
                chunked = true;
                break;
            default:
                status = 404;
                break;
        }

        OutputStream out = socket.getOutputStream();
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(status).append(' ').append(reasonPhrase(status)).append("\r\n");
        head.append("Connection: close\r\n");
        head.append("Content-Type: application/octet-stream\r\n");
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            head.append(entry.getKey()).append(": ").append(entry.getValue()).append("\r\n");
        }
        if (chunked) {
            head.append("Transfer-Encoding: chunked\r\n\r\n");
            out.write(head.toString().getBytes(StandardCharsets.US_ASCII));
            out.write((Integer.toHexString(body.length) + "\r\n").getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        } else {
            head.append("Content-Length: ").append(body.length).append("\r\n\r\n");
            out.write(head.toString().getBytes(StandardCharsets.US_ASCII));
            out.write(body);
        }
        out.flush();
    }

    private static String reasonPhrase(int status) {
        switch (status) {
            case 200: return "OK";
            case 301: return "Moved Permanently";
            case 302: return "Found";
            case 308: return "Permanent Redirect";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            default: return "Error";
        }
    }

    // ---------------------------------------------------------------- 도우미

    private String expectDownloadFailure(String url, File dest) throws Exception {
        try {
            UpdateDownloader.download(url, dest, null, false);
            fail("DownloadException expected for " + url);
            return "";
        } catch (UpdateDownloader.DownloadException e) {
            assertNotNull(e.getMessage());
            assertFalse(e.getMessage().trim().isEmpty());
            return e.getMessage();
        }
    }

    private void assertValidateRejects(File file, String expectedFragment) throws Exception {
        try {
            UpdateDownloader.validateApkFile(file);
            fail("DownloadException expected for " + (file == null ? "null" : file.getName()));
        } catch (UpdateDownloader.DownloadException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expectedFragment));
        }
    }

    private String url(String path) {
        return String.format(Locale.ROOT, "http://127.0.0.1:%d%s", port, path);
    }

    private static byte[] fakeApk(int size) {
        byte[] data = new byte[size];
        byte[] magic = {'P', 'K', 3, 4};
        System.arraycopy(magic, 0, data, 0, magic.length);
        for (int i = magic.length; i < size; i++) {
            data[i] = (byte) (i % 251);
        }
        return data;
    }

    private static byte[] htmlPage(int size) {
        byte[] data = new byte[size];
        byte[] head = "<html><body>404 Not Found</body></html>".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(head, 0, data, 0, head.length);
        return data;
    }

    private static void writeBytes(File file, byte[] data) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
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
