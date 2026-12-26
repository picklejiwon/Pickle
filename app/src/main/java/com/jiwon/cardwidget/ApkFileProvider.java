package com.jiwon.cardwidget;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * v1.5.1 인앱 자동 설치용 경량 {@link ContentProvider} — AndroidX {@code FileProvider} 대체.
 *
 * <p>외부 라이브러리를 추가하지 않기 위해 표준 {@code android.content.ContentProvider}만 상속해
 * {@code getCacheDir()/updates/} 안의 APK 파일을 읽기 전용으로만 내어 준다.</p>
 *
 * <ul>
 *   <li>authority: {@code ${applicationId}.apkprovider} (매니페스트 {@code exported="false"}, {@code grantUriPermissions="true"})</li>
 *   <li>URI: {@code content://{applicationId}.apkprovider/updates/card-widget-latest.apk}</li>
 *   <li>{@link #getType(Uri)} → {@code application/vnd.android.package-archive}</li>
 *   <li>{@link #openFile(Uri, String)} → {@code "r"}만 허용, {@code ParcelFileDescriptor.MODE_READ_ONLY}</li>
 * </ul>
 *
 * <p>경로 검증(경로 이탈 방지)은 순수 자바 헬퍼 {@link ApkProviderPaths}에 맡겨 단위 테스트한다.
 * 시스템 설치 화면에는 {@code FLAG_GRANT_READ_URI_PERMISSION}으로 한 번만 읽기 권한을 빌려준다.</p>
 */
public class ApkFileProvider extends ContentProvider {

    /** 읽기 전용 모드만 허용한다. */
    private static final String MODE_READ = "r";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return resolveUri(uri) == null ? null : ApkProviderPaths.MIME_TYPE;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !MODE_READ.equals(mode)) {
            throw new SecurityException("APK 프로바이더는 읽기 전용이에요.");
        }
        File file = resolveUri(uri);
        if (file == null) {
            throw new FileNotFoundException("허용되지 않은 APK 경로예요.");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("읽기 전용 APK 프로바이더예요.");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("읽기 전용 APK 프로바이더예요.");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("읽기 전용 APK 프로바이더예요.");
    }

    /** URI의 authority가 이 앱의 apkprovider이고 getCacheDir()/updates 안의 APK면 그 파일, 아니면 null. */
    private File resolveUri(Uri uri) {
        Context context = getContext();
        if (context == null || uri == null) return null;
        String expectedAuthority = ApkProviderPaths.authority(context.getPackageName());
        if (!expectedAuthority.equals(uri.getAuthority())) return null;
        return ApkProviderPaths.resolveApkFile(context.getCacheDir(), uri.getPath());
    }

    /** 이 앱의 apkprovider가 제공하는 content:// URI를 만든다. (예: content://com.jiwon.cardwidget.apkprovider/updates/card-widget-latest.apk) */
    public static Uri uriFor(Context context, File apkFile) {
        String name = apkFile == null ? ApkProviderPaths.APK_FILE_NAME : apkFile.getName();
        return Uri.parse(ApkProviderPaths.buildUriString(context.getPackageName(), name));
    }
}
