package com.jiwon.cardwidget;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.method.PasswordTransformationMethod;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v1.5.0 — 메인({@link MainActivity})과 설정({@link SettingsActivity})이 함께 쓰는 공통 기반.
 *
 * <p>Apps Script 실시간 서버 연동(GET 동기화 · add/set POST · save_config POST · 상태 문구)과
 * 입력칸·진행바·외부 링크 헬퍼를 한곳에 모아 두었다. 서버 연동 UI(입력칸·상태 텍스트)는 설정 화면에만
 * 있으므로 {@link #serverStatus} 등은 null일 수 있다(메인 화면). null이면 상태 문구 갱신만 건너뛴다.</p>
 */
public abstract class CardBaseActivity extends Activity {

    /** 실시간 서버 요청 직렬화용 — 빠른 연속 입력도 보낸 순서대로 처리한다. */
    private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "card-server-sync");
        thread.setDaemon(true);
        return thread;
    });

    // 실시간 서버 연동 UI (SettingsActivity에만 있다 — MainActivity에서는 null)
    protected EditText serverUrlInput;
    protected EditText serverTokenInput;
    protected TextView btnServerSave;
    protected TextView btnServerSync;
    protected TextView btnTokenToggle;
    protected TextView serverStatus;
    protected boolean tokenVisible = false;
    /** 진행 중인 서버 요청 수 — 0보다 크면 상태 문구를 "동기화 중…"으로 유지한다. (UI 스레드에서만 바꿈) */
    protected int pendingServerOps = 0;

    /** 화면을 현재 저장 상태로 다시 그린다. (서버 동기화·초기화·카드 변경 뒤 호출) */
    protected abstract void refreshUi();

    /** 어느 한 곳이 바뀌면 화면·위젯을 함께 갱신하고 토스트를 띄운다. */
    protected void afterChange(String message) {
        refreshUi();
        CardWidgetProvider.updateAllWidgets(this);
        if (message != null && !message.isEmpty()) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- 실시간 서버 연동 (v1.3 Apps Script)

    /** 보안 토큰 입력칸 마스킹 표시/숨기기 토글 */
    protected void toggleTokenVisibility() {
        if (serverTokenInput == null || btnTokenToggle == null) return;
        tokenVisible = !tokenVisible;
        if (tokenVisible) {
            serverTokenInput.setTransformationMethod(null);
            btnTokenToggle.setText(R.string.server_token_hide);
        } else {
            serverTokenInput.setTransformationMethod(PasswordTransformationMethod.getInstance());
            btnTokenToggle.setText(R.string.server_token_show);
        }
        serverTokenInput.setSelection(serverTokenInput.getText().length());
    }

    /** [저장 · 동기화] — URL·토큰을 저장하고, URL이 있으면 바로 GET 동기화한다. URL이 비면 로컬 모드. */
    protected void saveServerConfig() {
        if (serverUrlInput == null || serverTokenInput == null) return;
        String url = serverUrlInput.getText().toString().trim();
        String token = serverTokenInput.getText().toString().trim();
        if (!url.isEmpty() && !ServerSync.isValidServerUrl(url)) {
            Toast.makeText(this, R.string.server_url_invalid, Toast.LENGTH_SHORT).show();
            serverUrlInput.requestFocus();
            return;
        }
        if (!url.isEmpty() && token.isEmpty()) {
            Toast.makeText(this, R.string.server_token_required, Toast.LENGTH_SHORT).show();
            serverTokenInput.requestFocus();
            return;
        }
        CardStore.setServerConfig(this, url, token);
        hideKeyboard(serverUrlInput);
        hideKeyboard(serverTokenInput);
        if (url.isEmpty()) {
            updateServerStatus();
            Toast.makeText(this, R.string.server_local_mode_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        syncFromServer(true);
    }

    /**
     * GET {webAppUrl}?token={token} 로 최신 상태를 받아 로컬 CardStore·화면·위젯(4×2·2×2)을 갱신한다.
     * 네트워크는 단일 백그라운드 스레드(SYNC_EXECUTOR)에서 순서대로 처리한다.
     */
    protected void syncFromServer(final boolean announce) {
        final String url = CardStore.getServerUrl(this);
        final String token = CardStore.getServerToken(this);
        if (url.isEmpty() || token.isEmpty()) {
            if (announce) {
                Toast.makeText(this, R.string.server_need_config, Toast.LENGTH_SHORT).show();
            }
            updateServerStatus();
            return;
        }
        if (!ServerSync.isValidServerUrl(url)) {
            String invalid = getString(R.string.server_url_invalid_short);
            CardStore.setServerError(this, invalid);
            updateServerStatus();
            if (announce) {
                Toast.makeText(this, getString(R.string.server_sync_failed_fmt, invalid), Toast.LENGTH_LONG).show();
            }
            return;
        }
        beginServerOp();
        SYNC_EXECUTOR.execute(() -> {
            String error = null;
            ServerSync.ServerState state = null;
            try {
                String json = CardStore.fetchServerState(url, token);
                state = ServerSync.parseState(json);
            } catch (Exception e) {
                error = errorMessage(e);
            }
            final String finalError = error;
            final ServerSync.ServerState finalState = state;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalError != null) {
                    CardStore.setServerError(CardBaseActivity.this, finalError);
                    endServerOp();
                    if (announce) {
                        Toast.makeText(CardBaseActivity.this,
                                getString(R.string.server_sync_failed_fmt, finalError), Toast.LENGTH_LONG).show();
                    }
                    return;
                }
                applyServerState(finalState);
                endServerOp();
                if (announce) {
                    Toast.makeText(CardBaseActivity.this, R.string.server_sync_done_toast, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    /**
     * +금액 버튼(add)이나 직접 수정 저장(set)을 시트에 POST하고, 응답으로 받은 최신 상태로 재동기화한다.
     * 로컬 반영은 호출 전에 이미 끝나 있다. 서버 모드가 아니면 아무 일도 하지 않는다.
     */
    protected void pushServerChange(String action, String cardKey, long amount) {
        if (!CardStore.isServerConfigured(this)) return;
        if (cardKey == null || cardKey.isEmpty()) return;
        final String url = CardStore.getServerUrl(this);
        final String token = CardStore.getServerToken(this);
        final String body = ServerSync.buildActionJson(token, action, cardKey, amount, ServerSync.DEFAULT_NOTE);
        beginServerOp();
        SYNC_EXECUTOR.execute(() -> {
            String error = null;
            ServerSync.ServerState state = null;
            try {
                String json = CardStore.postServerAction(url, body);
                state = ServerSync.parseState(json);
            } catch (Exception e) {
                error = errorMessage(e);
            }
            final String finalError = error;
            final ServerSync.ServerState finalState = state;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalError != null) {
                    CardStore.setServerError(CardBaseActivity.this, finalError);
                    endServerOp();
                    Toast.makeText(CardBaseActivity.this,
                            getString(R.string.server_save_failed_fmt, finalError), Toast.LENGTH_LONG).show();
                    return;
                }
                // 응답은 GET과 같은 최신 상태 JSON — 서버 기준으로 다시 맞춘다.
                applyServerState(finalState);
                endServerOp();
            });
        });
    }

    /**
     * 카드 구성(추가·수정·삭제·순서·전환 카드 이름)을 시트에 POST(save_config)한다. (v1.4)
     * 서버 모드가 아니면 아무 일도 하지 않는다. 성공하면 서버가 돌려준 최신 상태로 다시 맞춘다.
     */
    protected void pushServerSaveConfig() {
        if (!CardStore.isServerConfigured(this)) return;
        final String url = CardStore.getServerUrl(this);
        final String token = CardStore.getServerToken(this);
        final String body = ServerSync.buildSaveConfigJson(token,
                CardStore.getTransitionCard(this), CardStore.getCards(this));
        beginServerOp();
        SYNC_EXECUTOR.execute(() -> {
            String error = null;
            ServerSync.ServerState state = null;
            try {
                String json = CardStore.postServerAction(url, body);
                state = ServerSync.parseState(json);
            } catch (Exception e) {
                error = errorMessage(e);
            }
            final String finalError = error;
            final ServerSync.ServerState finalState = state;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (finalError != null) {
                    CardStore.setServerError(CardBaseActivity.this, finalError);
                    endServerOp();
                    Toast.makeText(CardBaseActivity.this,
                            getString(R.string.server_save_failed_fmt, finalError), Toast.LENGTH_LONG).show();
                    return;
                }
                applyServerState(finalState);
                endServerOp();
            });
        });
    }

    /** 서버 상태를 로컬에 저장하고 화면·위젯(4×2·2×2)을 바로 갱신한다. */
    protected void applyServerState(ServerSync.ServerState state) {
        CardStore.applyServerState(this, state);
        refreshUi();
        CardWidgetProvider.updateAllWidgets(this);
    }

    protected void beginServerOp() {
        pendingServerOps++;
        if (serverStatus != null) serverStatus.setText(R.string.server_status_syncing);
    }

    protected void endServerOp() {
        if (pendingServerOps > 0) pendingServerOps--;
        updateServerStatus();
    }

    /**
     * 상태 문구: 연결 안 됨 · 로컬 모드 / 동기화 중… / 동기화 완료 HH:mm / 오류: …
     * (설정 화면의 상태 텍스트가 없으면 건너뛴다.)
     */
    protected void updateServerStatus() {
        if (serverStatus == null) return;
        if (pendingServerOps > 0) {
            serverStatus.setText(R.string.server_status_syncing);
            return;
        }
        if (!CardStore.isServerConfigured(this)) {
            serverStatus.setText(R.string.server_status_idle);
            return;
        }
        String error = CardStore.getServerError(this);
        if (!error.isEmpty()) {
            serverStatus.setText(getString(R.string.server_status_error_fmt, error));
            return;
        }
        long last = CardStore.getServerLastSync(this);
        if (last <= 0L) {
            serverStatus.setText(R.string.server_status_pending);
            return;
        }
        String when = new SimpleDateFormat("HH:mm", Locale.KOREA).format(new Date(last));
        serverStatus.setText(getString(R.string.server_status_done_fmt, when));
    }

    protected static String errorMessage(Throwable error) {
        if (error == null) return "알 수 없는 오류";
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return error.getClass().getSimpleName();
        }
        return message;
    }

    // ---------------------------------------------------------------- 작은 유틸

    protected void tintBar(ProgressBar bar, int progressColor, int trackColor) {
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(progressColor));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(trackColor));
    }

    protected void hideKeyboard(View view) {
        if (view == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
        view.clearFocus();
    }

    protected int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** 외부 브라우저로 URL 열기 — 추가 권한이 필요 없다. */
    protected void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "브라우저를 열 수 없어요: " + url, Toast.LENGTH_LONG).show();
        }
    }
}
