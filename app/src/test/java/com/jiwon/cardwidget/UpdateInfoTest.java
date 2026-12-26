package com.jiwon.cardwidget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/**
 * v1.3.2 version.json 자동 업데이트 단위 테스트 — {@link UpdateInfo} (순수 자바).
 *
 * <p>검증 항목: version.json 해석(모든 필드), versionCode 비교(새 버전 있음 / 동일 / 낮은 버전),
 * 오류 JSON(빈 응답·HTML·깨진 JSON·버전 없음·잘못된 주소)의 한글 오류 메시지,
 * 캐시 방지 주소 조립, HTTP·네트워크 오류 안내 문구.</p>
 */
public class UpdateInfoTest {

    /** 실제 updates/version.json과 같은 모양 (v1.3.2 초기값) */
    private static final String VALID_JSON = "{"
            + "\"versionCode\":6,"
            + "\"versionName\":\"1.3.2\","
            + "\"apkUrl\":\"https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/card-widget-latest.apk\","
            + "\"notes\":\"업데이트 확인이 version.json 방식으로 바뀌었어요.\"}";

    // ---------------------------------------------------------------- 파싱

    @Test
    public void parse_validVersionJson_readsAllFields() throws Exception {
        UpdateInfo info = UpdateInfo.parse(VALID_JSON);

        assertEquals(6, info.versionCode);
        assertEquals("1.3.2", info.versionName);
        assertEquals("https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/card-widget-latest.apk", info.apkUrl);
        assertEquals("업데이트 확인이 version.json 방식으로 바뀌었어요.", info.notes);
    }

    @Test
    public void parse_stringVersionCodeMissingApkUrlAndNotes_usesDefaults() throws Exception {
        UpdateInfo info = UpdateInfo.parse("{\"versionCode\":\"7\",\"versionName\":\"1.4.0\"}");

        assertEquals(7, info.versionCode);
        assertEquals("1.4.0", info.versionName);
        assertEquals(UpdateInfo.DEFAULT_APK_URL, info.apkUrl);
        assertEquals("", info.notes);
    }

    @Test
    public void parse_missingVersionName_fallsBackToVersionCode() throws Exception {
        UpdateInfo info = UpdateInfo.parse("{\"versionCode\":6,\"apkUrl\":\"https://example.com/card-widget.apk\",\"notes\":\"  요약  \"}");

        assertEquals("6", info.versionName);
        assertEquals("https://example.com/card-widget.apk", info.apkUrl);
        assertEquals("요약", info.notes);
    }

    // ---------------------------------------------------------------- 버전 비교

    @Test
    public void isNewerThan_remoteHigher_true() throws Exception {
        assertTrue(UpdateInfo.parse(VALID_JSON).isNewerThan(5));
        assertTrue(UpdateInfo.parse("{\"versionCode\":7}").isNewerThan(6));
        assertTrue(UpdateInfo.parse("{\"versionCode\":100}").isNewerThan(6));
    }

    @Test
    public void isNewerThan_sameVersion_false() throws Exception {
        assertFalse(UpdateInfo.parse(VALID_JSON).isNewerThan(6));
    }

    @Test
    public void isNewerThan_remoteLower_false() throws Exception {
        assertFalse(UpdateInfo.parse("{\"versionCode\":5}").isNewerThan(6));
        assertFalse(UpdateInfo.parse("{\"versionCode\":4}").isNewerThan(6));
        assertFalse(UpdateInfo.parse("{\"versionCode\":1}").isNewerThan(6));
    }

    @Test
    public void compareVersionCode_ordersCodes() {
        assertTrue(UpdateInfo.compareVersionCode(6, 5) > 0);
        assertEquals(0, UpdateInfo.compareVersionCode(6, 6));
        assertTrue(UpdateInfo.compareVersionCode(5, 6) < 0);
    }

    // ---------------------------------------------------------------- 오류 JSON

    @Test
    public void parse_invalidJson_throwsFriendlyKoreanMessage() {
        String[] invalid = {
                null,
                "",
                "   ",
                "<html><body>404: Not Found</body></html>",
                "{broken",
                "[\"versionCode\", 6]",
                "{\"versionName\":\"1.3.2\"}",
                "{\"versionCode\":\"abc\"}",
                "{\"versionCode\":0}",
                "{\"versionCode\":-3}",
                "{\"versionCode\":6,\"apkUrl\":\"http://insecure.example/app.apk\"}",
                "{\"versionCode\":6,\"apkUrl\":\"javascript:alert(1)\"}",
                "{\"versionCode\":6,\"apkUrl\":\"https://example.com/app 1.apk\"}"
        };
        for (String json : invalid) {
            try {
                UpdateInfo.parse(json);
                fail("UpdateException expected for: " + json);
            } catch (UpdateInfo.UpdateException e) {
                String message = e.getMessage();
                assertTrue("message should not be empty for: " + json, message != null && !message.trim().isEmpty());
                assertTrue("message should be Korean guidance for: " + json, message.contains("업데이트") || message.contains("다운로드"));
            }
        }
    }

    // ---------------------------------------------------------------- 주소 · 안내 문구

    @Test
    public void defaultAddresses_pointToMainUpdates() {
        assertEquals("https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/version.json",
                UpdateInfo.VERSION_JSON_URL);
        assertEquals("https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/card-widget-latest.apk",
                UpdateInfo.DEFAULT_APK_URL);
    }

    @Test
    public void versionJsonUrl_appendsCacheBusterTimestamp() {
        assertEquals(UpdateInfo.VERSION_JSON_URL + "?t=1234567890",
                UpdateInfo.versionJsonUrl(1234567890L));
        assertEquals(UpdateInfo.VERSION_JSON_URL + "?t=0",
                UpdateInfo.versionJsonUrl(-1L));
    }

    @Test
    public void describeHttpError_isFriendlyKorean() {
        String notFound = UpdateInfo.describeHttpError(404);
        assertTrue(notFound.contains("404"));
        assertTrue(notFound.contains("찾지 못했어요"));

        String forbidden = UpdateInfo.describeHttpError(403);
        assertTrue(forbidden.contains("403"));

        String server = UpdateInfo.describeHttpError(500);
        assertTrue(server.contains("500"));
        assertTrue(server.contains("다시 시도"));
    }

    @Test
    public void describeNetworkError_appendsDetailOnlyWhenPresent() {
        String base = UpdateInfo.describeNetworkError(null);
        assertEquals(base, UpdateInfo.describeNetworkError("   "));
        assertTrue(base.contains("인터넷 연결"));

        String withDetail = UpdateInfo.describeNetworkError("Unable to resolve host");
        assertTrue(withDetail.startsWith(base));
        assertTrue(withDetail.contains("Unable to resolve host"));
    }
}
