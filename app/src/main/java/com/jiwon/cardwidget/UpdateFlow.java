package com.jiwon.cardwidget;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.widget.Toast;

import java.io.File;

/**
 * v1.5.2 — 메인 화면({@link MainActivity})과 설정 화면({@link SettingsActivity})이 함께 쓰는
 * 인앱 업데이트 공통 흐름.
 *
 * <p>v1.5.1에서 {@link SettingsActivity} 안에만 있던 버전 확인 → 앱 안 다운로드({@link UpdateDownloader}) →
 * 설치 권한 확인({@code REQUEST_INSTALL_PACKAGES}) → 시스템 설치 화면({@link ApkFileProvider}) →
 * 권한 설정에서 돌아오면 자동 재개 흐름을 이 클래스로 옮겨 두 화면이 같은 코드를 쓴다.</p>
 *
 * <ul>
 *   <li>{@link #checkForUpdate(boolean)} — 백그라운드에서 {@code updates/version.json}을 읽어 최신 여부를 알린다.</li>
 *   <li>{@link #startDownload(UpdateInfo)} — {@code getCacheDir()/updates/card-widget-latest.apk}로 내려받는다.</li>
 *   <li>{@link #onResume()} — 액티비티 {@code onResume()}에서 호출. '이 출처 허용' 설정에서 돌아오면
 *       대기 중인 APK 설치 화면을 바로 이어서 띄운다.</li>
 *   <li>대화상자({@link #showUpdateDialog(UpdateInfo)}, {@link #showInstallPermissionDialog()},
 *       {@link #showDownloadFailedDialog(UpdateInfo, String)})도 두 화면이 함께 쓴다.</li>
 * </ul>
 *
 * <p>화면 표시(버튼 글자·배너·배지 점)는 각 액티비티가 {@link Listener} 콜백에서 처리한다.</p>
 */
public final class UpdateFlow {

    /** 화면별 표시 갱신 콜백 — 모두 UI 스레드에서 호출된다. */
    public interface Listener {
        /** 버전 확인 시작/종료 */
        void onCheckingChanged(boolean checking);

        /** 새 버전 발견 (manual = 사용자가 직접 확인을 눌렀는지) */
        void onUpdateAvailable(UpdateInfo info, boolean manual);

        /** 최신 버전임 (manual=false인 자동 확인이면 조용히 넘어간다) */
        void onUpdateLatest(boolean manual);

        /** 확인 실패 (manual=false인 자동 확인이면 조용히 넘어간다) */
        void onUpdateCheckFailed(String message, boolean manual);

        /** 앱 안 다운로드 시작 */
        void onDownloadStarted(UpdateInfo info);

        /** 다운로드 진행률 문구 (예: "내려받는 중… 45% (51KB / 112KB)") */
        void onDownloadProgress(UpdateInfo info, String progressText);

        /** 다운로드 완료 → 설치 권한 확인·설치 화면 단계로 넘어감 (진행률 표시 원복용) */
        void onDownloadFinished(UpdateInfo info);

        /** 다운로드 실패 — {@link #showDownloadFailedDialog(UpdateInfo, String)}로 안내 */
        void onDownloadFailed(UpdateInfo info, String error);

        /** '이 출처 허용'이 필요함 — 안내 대화상자({@link #showInstallPermissionDialog()})를 띄운다 */
        void onInstallPermissionRequired(UpdateInfo info);

        /** '이 출처 허용' 설정에서 돌아왔는데 아직 꺼져 있음 */
        void onInstallPermissionStillOff();
    }

    private final Activity activity;
    private final Listener listener;

    private boolean checking;
    private boolean downloading;
    /** 다운로드까지 끝났고 '이 출처 허용'을 기다리는 중 — onResume()에서 설치 화면을 이어서 띄운다. */
    private boolean pendingInstall;
    /** '이 출처 허용' 설정 화면을 열면서 나갔는지 — 돌아왔는데 아직 꺼져 있으면 한 번만 알려 준다. */
    private boolean leftForInstallSettings;

    public UpdateFlow(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
    }

    public boolean isChecking() {
        return checking;
    }

    public boolean isDownloading() {
        return downloading;
    }

    public boolean hasPendingInstall() {
        return pendingInstall;
    }

    // ---------------------------------------------------------------- 버전 확인

    /**
     * main 브랜치의 {@code updates/version.json}을 백그라운드에서 확인한다.
     * (추가 권한 없음 — HTTPS GET, v1.3.2 / GitHub Releases API 403 우회)
     *
     * @param manual true면 사용자가 직접 누른 확인 — 최신·실패도 안내해 준다. false면 자동 확인 — 새 버전이 있을 때만 알린다.
     */
    public void checkForUpdate(final boolean manual) {
        if (checking) return;
        checking = true;
        listener.onCheckingChanged(true);

        new Thread(() -> {
            UpdateInfo info = null;
            String error = null;
            try {
                String url = UpdateInfo.versionJsonUrl(System.currentTimeMillis());
                String json = CardStore.fetchUrl(url, "application/json");
                info = UpdateInfo.parse(json);
            } catch (CardStore.HttpStatusException e) {
                error = UpdateInfo.describeHttpError(e.code);
            } catch (UpdateInfo.UpdateException e) {
                error = e.getMessage();
            } catch (Exception e) {
                error = UpdateInfo.describeNetworkError(describeError(e));
            }

            final UpdateInfo fInfo = info;
            final String fError = error;
            activity.runOnUiThread(() -> {
                checking = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                listener.onCheckingChanged(false);
                if (fError != null) {
                    listener.onUpdateCheckFailed(fError, manual);
                } else if (fInfo != null && fInfo.isNewerThan(BuildConfig.VERSION_CODE)) {
                    listener.onUpdateAvailable(fInfo, manual);
                } else {
                    listener.onUpdateLatest(manual);
                }
            });
        }, "update-check").start();
    }

    // ---------------------------------------------------------------- 앱 안 다운로드 → 설치 (v1.5.1)

    /**
     * 앱 안에서 새 APK를 {@code getCacheDir()/updates/card-widget-latest.apk}에 직접 내려받는다.
     * (브라우저를 열지 않음 — 기존 파일 덮어쓰기, 다운로드 중 진행률을 콜백으로 표시)
     */
    public void startDownload(final UpdateInfo info) {
        if (downloading || pendingInstall || info == null) return;
        downloading = true;
        listener.onDownloadStarted(info);

        final File dest = ApkProviderPaths.apkFile(activity.getCacheDir());
        new Thread(() -> {
            String error = null;
            try {
                UpdateDownloader.download(info.apkUrl, dest, (downloaded, total) -> {
                    final String progress = UpdateDownloader.formatProgress(downloaded, total);
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (downloading) listener.onDownloadProgress(info, progress);
                    });
                });
            } catch (Exception e) {
                error = UpdateDownloader.describeError(e);
            }

            final String finalError = error;
            activity.runOnUiThread(() -> {
                downloading = false;
                if (activity.isFinishing() || activity.isDestroyed()) return;
                listener.onDownloadFinished(info);
                if (finalError != null) {
                    listener.onDownloadFailed(info, finalError);
                    return;
                }
                onApkReady(info, dest);
            });
        }, "update-download").start();
    }

    /**
     * 다운로드 완료 — '출처를 알 수 없는 앱 설치'가 허용돼 있으면 바로 시스템 설치/업데이트 팝업을 띄우고,
     * 아니면 최초 1회 안내 대화상자를 띄운 뒤 설정 화면으로 보내며, 돌아오면({@link #onResume()})
     * 설치를 이어서 띄운다.
     */
    private void onApkReady(UpdateInfo info, File apkFile) {
        if (canInstallPackages()) {
            launchInstaller(apkFile);
            return;
        }
        pendingInstall = true;
        listener.onInstallPermissionRequired(info);
    }

    /** '이 출처 허용' 안내에서 취소를 눌렀을 때 — 대기 상태를 지운다. */
    public void cancelPendingInstall() {
        pendingInstall = false;
    }

    /** '이 출처의 앱 설치' 허용 화면(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, package: URI)으로 이동. */
    public void openInstallPermissionSettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            leftForInstallSettings = true;
            activity.startActivity(intent);
            return;
        } catch (Exception e) {
            leftForInstallSettings = false;
        }
        // 일부 기기에서 출처 허용 화면이 없으면 앱 상세 설정으로 대신 안내한다.
        try {
            Intent detail = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName()));
            detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            leftForInstallSettings = true;
            activity.startActivity(detail);
        } catch (Exception e) {
            Toast.makeText(activity, R.string.update_install_settings_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    /** 액티비티 onResume()에서 호출 — 설정에서 돌아오면 대기 중인 APK 설치를 이어서 띄운다. */
    public void onResume() {
        if (!pendingInstall) return;
        if (canInstallPackages()) {
            pendingInstall = false;
            leftForInstallSettings = false;
            launchInstaller(ApkProviderPaths.apkFile(activity.getCacheDir()));
            return;
        }
        if (leftForInstallSettings) {
            leftForInstallSettings = false;
            listener.onInstallPermissionStillOff();
        }
    }

    /** Android 8.0(API 26)+ — 이 앱에 '출처를 알 수 없는 앱 설치'가 허용돼 있는지. (minSdk 26) */
    public boolean canInstallPackages() {
        return activity.getPackageManager().canRequestPackageInstalls();
    }

    /** 시스템 설치/업데이트 팝업(ACTION_VIEW)을 띄운다 — content:// URI + 읽기 허용 플래그. */
    public void launchInstaller(File apkFile) {
        if (apkFile == null || !apkFile.isFile()) {
            Toast.makeText(activity, R.string.update_apk_missing, Toast.LENGTH_LONG).show();
            return;
        }
        Uri apkUri = ApkFileProvider.uriFor(activity, apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(apkUri, ApkProviderPaths.MIME_TYPE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.update_installer_unavailable, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(activity,
                    activity.getString(R.string.update_install_failed_fmt, describeError(e)), Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- 공통 안내 대화상자

    /** 새 버전 안내 — v{versionName}과 notes를 보여 주고 [다운로드 및 설치]로 앱 안에서 내려받아 설치한다. (v1.5.1) */
    public void showUpdateDialog(final UpdateInfo info) {
        String current = activity.getString(R.string.version_fmt, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
        StringBuilder message = new StringBuilder();
        message.append("지금 버전: ").append(current).append('\n');
        message.append("새 버전: v").append(info.versionName).append('\n');
        if (!TextUtils.isEmpty(info.notes)) {
            message.append('\n').append(info.notes).append('\n');
        }
        message.append('\n').append(activity.getString(R.string.update_dialog_install_hint));

        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_dialog_title)
                .setMessage(message.toString())
                .setPositiveButton(R.string.update_download_install, (dialog, which) -> startDownload(info))
                .setNegativeButton(R.string.update_close, null)
                .show();
    }

    /** 설치 권한('이 출처 허용') 안내 — [설정 열기]로 이동하고 돌아오면 설치를 이어서 띄운다. */
    public void showInstallPermissionDialog() {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_install_permission_title)
                .setMessage(R.string.update_install_permission_message)
                .setPositiveButton(R.string.update_install_open_settings, (dialog, which) -> openInstallPermissionSettings())
                .setNegativeButton(R.string.update_install_cancel, (dialog, which) -> {
                    cancelPendingInstall();
                    Toast.makeText(activity, R.string.update_install_cancelled, Toast.LENGTH_SHORT).show();
                })
                .setOnCancelListener(dialog -> cancelPendingInstall())
                .show();
    }

    /** 다운로드 실패 — 오류 안내 + 원하면 브라우저로 직접 열기 선택지. */
    public void showDownloadFailedDialog(final UpdateInfo info, String error) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_download_failed_title)
                .setMessage(error + "\n\n" + activity.getString(R.string.update_download_failed_browser_hint))
                .setPositiveButton(R.string.update_open_browser, (dialog, which) -> openExternalUrl(info.apkUrl))
                .setNegativeButton(R.string.update_close, null)
                .show();
    }

    /** 외부 브라우저로 URL 열기 — 추가 권한이 필요 없다. */
    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(activity, "브라우저를 열 수 없어요: " + url, Toast.LENGTH_LONG).show();
        }
    }

    private static String describeError(Throwable error) {
        if (error == null) return "알 수 없는 오류";
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return message;
    }
}
