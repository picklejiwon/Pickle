package com.jiwon.cardwidget;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 설정 화면 — v1.5.0 시안 A에서 메인 화면의 모든 관리·설정 기능을 옮겨 온 화면.
 *
 * <p>상단 {@code ← 설정}으로 메인에 돌아가며, 아래 세 묶음으로 정리했다.</p>
 * <ul>
 *   <li><b>카드 관리</b> — 카드 추가·수정·삭제(최소 1장)·이름·목표금액·집계 키워드·순서(▲▼) 변경 (v1.4)</li>
 *   <li><b>전환 카드 &amp; 위젯 스타일</b> — 달성 후 전환 카드 이름, 위젯 테마(다크/라이트 글래스)·투명도</li>
 *   <li><b>시트 연결 &amp; 앱 관리</b> — 구글 시트 CSV · Apps Script 실시간 서버(URL·토큰·연결 테스트),
 *       이번 달 사용액 초기화, 앱 업데이트 확인(인앱 업데이터)</li>
 * </ul>
 *
 * <p>여기서 바꾼 값은 저장 즉시 위젯에 반영되고, {@code ← 설정}으로 메인에 돌아가면
 * {@link MainActivity#onResume()}이 화면·위젯을 다시 그려 최신 상태를 보여 준다.</p>
 */
public class SettingsActivity extends CardBaseActivity {

    /** 위젯 투명도 프리셋 (%) — 버튼 순서와 같다 */
    private static final int[] ALPHA_PRESETS = {0, 35, 55, 80};

    /** 현재 카드 목록 스냅샷 (순서 = 추천 순서). */
    private final List<CardItem> cards = new ArrayList<>();
    private final List<TextView> alphaButtons = new ArrayList<>();

    private TextView btnBack;

    // 카드 관리 (v1.4)
    private LinearLayout managerContainer;
    private TextView managerCount;
    private TextView btnAddCard;

    // 전환 카드 (v1.2)
    private EditText transitionNameInput;
    private TextView transitionSave;

    // 위젯 스타일 (v1.1)
    private TextView styleSummary;
    private TextView themeDarkBtn;
    private TextView themeLightBtn;

    // 구글 시트 CSV (선택)
    private EditText sheetUrl;
    private TextView btnSheetLoad;
    private TextView sheetStatus;

    // 앱 관리
    private TextView btnUpdate;
    private boolean updateChecking = false;
    // v1.5.1 인앱 자동 설치
    private boolean updateDownloading = false;
    /** 다운로드까지 끝났고 '이 출처 허용'을 기다리는 중 — 설정에서 돌아오면(onResume) 설치 화면을 이어서 띄운다. */
    private boolean pendingInstall = false;
    /** '이 출처 허용' 설정 화면을 열면서 나갔는지 — 돌아왔는데 아직 꺼져 있으면 한 번만 알려 준다. */
    private boolean leftForInstallSettings = false;

    // ---------------------------------------------------------------- 생명주기

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        // 상단 뒤로가기 (← 설정)
        btnBack = findViewById(R.id.btn_back);
        btnBack.setOnClickListener(v -> finish());

        // 카드 관리 (v1.4)
        managerContainer = findViewById(R.id.manager_container);
        managerCount = findViewById(R.id.manager_count);
        btnAddCard = findViewById(R.id.btn_add_card);
        btnAddCard.setOnClickListener(v -> showCardDialog(null));

        // 달성 후 전환 카드 이름 (v1.2 → v1.4 서버 동기화)
        transitionNameInput = findViewById(R.id.transition_name);
        transitionSave = findViewById(R.id.btn_transition_save);
        transitionNameInput.setText(CardStore.getTransitionCard(this));
        transitionSave.setOnClickListener(v -> saveTransitionName());
        transitionNameInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_SEND) {
                saveTransitionName();
                return true;
            }
            return false;
        });

        // 위젯 스타일 (v1.1)
        styleSummary = findViewById(R.id.style_summary);
        themeDarkBtn = findViewById(R.id.style_theme_dark);
        themeLightBtn = findViewById(R.id.style_theme_light);
        int[] alphaIds = {R.id.style_alpha_0, R.id.style_alpha_35, R.id.style_alpha_55, R.id.style_alpha_80};
        for (int i = 0; i < alphaIds.length; i++) {
            final int preset = ALPHA_PRESETS[i];
            TextView btn = findViewById(alphaIds[i]);
            btn.setOnClickListener(v -> applyWidgetAlpha(preset));
            alphaButtons.add(btn);
        }
        themeDarkBtn.setOnClickListener(v -> applyWidgetTheme(CardStore.THEME_DARK));
        themeLightBtn.setOnClickListener(v -> applyWidgetTheme(CardStore.THEME_LIGHT));

        // 구글 시트 CSV 연동 (선택)
        sheetUrl = findViewById(R.id.sheet_url);
        btnSheetLoad = findViewById(R.id.btn_sheet_load);
        sheetStatus = findViewById(R.id.sheet_status);
        findViewById(R.id.btn_sheet_save).setOnClickListener(v -> saveSheetUrl());
        btnSheetLoad.setOnClickListener(v -> loadFromSheet());
        sheetUrl.setText(CardStore.getCsvUrl(this));

        // 실시간 서버 연동 (v1.3 Apps Script)
        serverUrlInput = findViewById(R.id.server_url);
        serverTokenInput = findViewById(R.id.server_token);
        btnServerSave = findViewById(R.id.btn_server_save);
        btnServerSync = findViewById(R.id.btn_server_sync);
        btnTokenToggle = findViewById(R.id.btn_token_toggle);
        serverStatus = findViewById(R.id.server_status);
        serverUrlInput.setText(CardStore.getServerUrl(this));
        serverTokenInput.setText(CardStore.getServerToken(this));
        btnServerSave.setOnClickListener(v -> saveServerConfig());
        btnServerSync.setOnClickListener(v -> syncFromServer(true));
        btnTokenToggle.setOnClickListener(v -> toggleTokenVisibility());
        serverTokenInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                saveServerConfig();
                return true;
            }
            return false;
        });

        // 초기화
        findViewById(R.id.btn_reset).setOnClickListener(v -> showResetDialog());

        // 버전 · 업데이트 확인 (v1.1 → v1.3.2 version.json)
        btnUpdate = findViewById(R.id.btn_update);
        btnUpdate.setOnClickListener(v -> checkUpdate());
        TextView versionText = findViewById(R.id.version_text);
        versionText.setText(getString(R.string.version_fmt, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));

        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
        // 서버 모드면 설정 화면을 다시 열 때마다 최신 상태로 맞춘다.
        if (CardStore.isServerConfigured(this)) {
            syncFromServer(false);
        }
        // v1.5.1: '이 출처 허용' 설정에서 돌아오면 대기 중인 APK 설치 화면을 바로 이어서 띄운다.
        resumePendingInstallIfNeeded();
    }

    // ---------------------------------------------------------------- 화면 갱신

    @Override
    protected void refreshUi() {
        reloadCards();
        rebuildManagerRows();
        if (!transitionNameInput.hasFocus()) {
            transitionNameInput.setText(CardStore.getTransitionCard(this));
        }
        sheetStatus.setText(buildSheetStatus());
        bindStyle();
        updateServerStatus();
    }

    private void reloadCards() {
        cards.clear();
        cards.addAll(CardStore.getCards(this));
    }

    /** 카드 관리 목록(이름·목표·집계 키워드 + ▲▼수정삭제)을 현재 카드로 다시 그린다. */
    private void rebuildManagerRows() {
        managerContainer.removeAllViews();
        int count = cards.size();
        managerCount.setText(getString(R.string.manager_count_fmt, count, CardRules.MAX_CARDS));
        boolean canAdd = count < CardRules.MAX_CARDS;
        btnAddCard.setEnabled(canAdd);
        btnAddCard.setAlpha(canAdd ? 1f : 0.45f);

        for (int i = 0; i < count; i++) {
            final CardItem card = cards.get(i);
            View row = getLayoutInflater().inflate(R.layout.item_card_manager, managerContainer, false);
            TextView name = row.findViewById(R.id.mgr_name);
            TextView sub = row.findViewById(R.id.mgr_sub);
            TextView up = row.findViewById(R.id.mgr_up);
            TextView down = row.findViewById(R.id.mgr_down);
            TextView edit = row.findViewById(R.id.mgr_edit);
            TextView delete = row.findViewById(R.id.mgr_delete);

            name.setText((i + 1) + ". " + card.name);
            sub.setText(getString(R.string.manager_sub_fmt,
                    CardStore.formatWon(card.goal), card.match));

            boolean canUp = i > 0;
            boolean canDown = i < count - 1;
            up.setEnabled(canUp);
            up.setAlpha(canUp ? 1f : 0.3f);
            down.setEnabled(canDown);
            down.setAlpha(canDown ? 1f : 0.3f);

            up.setOnClickListener(v -> moveCard(card.key, -1));
            down.setOnClickListener(v -> moveCard(card.key, +1));
            edit.setOnClickListener(v -> showCardDialog(card));
            delete.setOnClickListener(v -> confirmDeleteCard(card));

            managerContainer.addView(row);
        }
    }

    // ---------------------------------------------------------------- 카드 관리 동작 (v1.4)

    private void moveCard(String key, int delta) {
        reloadCards();
        int index = CardRules.indexOfKey(cards, key);
        int target = index + delta;
        if (index < 0 || target < 0 || target >= cards.size()) return;
        List<CardItem> updated = new ArrayList<>(cards);
        CardItem moved = updated.get(index);
        updated.set(index, updated.get(target));
        updated.set(target, moved);
        CardStore.saveCards(this, updated);
        afterCardConfigChange(getString(R.string.manager_moved_fmt, moved.name));
    }

    private void confirmDeleteCard(CardItem card) {
        if (cards.size() <= CardRules.MIN_CARDS) {
            Toast.makeText(this, R.string.manager_min_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.manager_delete_title)
                .setMessage(getString(R.string.manager_delete_message_fmt, card.name))
                .setPositiveButton(R.string.manager_delete, (dialog, which) -> deleteCard(card.key))
                .setNegativeButton(R.string.manager_cancel, null)
                .show();
    }

    private void deleteCard(String key) {
        reloadCards();
        int index = CardRules.indexOfKey(cards, key);
        if (index < 0) return;
        if (cards.size() <= CardRules.MIN_CARDS) {
            Toast.makeText(this, R.string.manager_min_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        List<CardItem> updated = new ArrayList<>(cards);
        CardItem removed = updated.remove(index);
        CardStore.saveCards(this, updated);
        afterCardConfigChange(getString(R.string.manager_deleted_fmt, removed.name));
    }

    /** 카드 추가(editing == null) 또는 수정 대화상자. 이름·목표금액·집계 키워드 입력. */
    private void showCardDialog(CardItem editing) {
        reloadCards();
        if (editing == null && cards.size() >= CardRules.MAX_CARDS) {
            Toast.makeText(this, R.string.manager_max_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        View view = getLayoutInflater().inflate(R.layout.dialog_card_edit, null);
        EditText nameInput = view.findViewById(R.id.edit_name);
        EditText goalInput = view.findViewById(R.id.edit_goal);
        EditText matchInput = view.findViewById(R.id.edit_match);
        if (editing != null) {
            nameInput.setText(editing.name);
            goalInput.setText(String.valueOf(editing.goal));
            matchInput.setText(editing.match);
        } else {
            goalInput.setText("300000");
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(editing == null ? R.string.card_dialog_add_title : R.string.card_dialog_edit_title)
                .setView(view)
                .setPositiveButton(R.string.card_dialog_save, null)
                .setNegativeButton(R.string.manager_cancel, null)
                .create();
        dialog.show();
        // 검증에 실패하면 대화상자를 닫지 않도록 기본 버튼 리스너를 덮어쓴다.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = CardRules.normalizeName(nameInput.getText().toString());
            if (!CardRules.isValidName(name)) {
                Toast.makeText(this, R.string.card_name_invalid, Toast.LENGTH_SHORT).show();
                nameInput.requestFocus();
                return;
            }
            long goal = CardStore.parseAmount(goalInput.getText().toString());
            if (!CardRules.isValidGoal(goal)) {
                Toast.makeText(this, R.string.card_goal_invalid, Toast.LENGTH_SHORT).show();
                goalInput.requestFocus();
                return;
            }
            String rawMatch = matchInput.getText().toString().trim();
            String match = rawMatch.isEmpty() ? CardRules.matchFromName(name) : CardRules.normalizeMatch(rawMatch);

            reloadCards();
            List<CardItem> candidate = new ArrayList<>();
            if (editing == null) {
                if (cards.size() >= CardRules.MAX_CARDS) {
                    Toast.makeText(this, R.string.manager_max_toast, Toast.LENGTH_SHORT).show();
                    return;
                }
                List<String> keys = new ArrayList<>();
                for (CardItem c : cards) keys.add(c.key);
                String key = CardRules.generateKey(keys, System.currentTimeMillis());
                candidate.addAll(cards);
                candidate.add(new CardItem(key, name, match, goal, 0L));
            } else {
                for (CardItem c : cards) {
                    if (c.key.equals(editing.key)) {
                        candidate.add(c.withName(name).withMatch(match).withGoal(goal));
                    } else {
                        candidate.add(c);
                    }
                }
            }
            String error = CardRules.validateCards(candidate);
            if (error != null) {
                Toast.makeText(this, ServerSync.explainError(error), Toast.LENGTH_LONG).show();
                return;
            }
            CardStore.saveCards(this, candidate);
            dialog.dismiss();
            afterCardConfigChange(getString(
                    editing == null ? R.string.manager_added_fmt : R.string.manager_edited_fmt, name));
        });
    }

    /** 카드 구성(추가·수정·삭제·순서·전환 카드 이름)이 바뀌면 화면·위젯 갱신 + 서버 모드면 save_config 전송 */
    private void afterCardConfigChange(String message) {
        afterChange(message);
        pushServerSaveConfig();
    }

    /** 달성 후 전환 카드 이름 저장 (v1.2 → v1.4: 서버 모드면 save_config로 시트에도 저장) */
    private void saveTransitionName() {
        String raw = transitionNameInput.getText().toString().trim();
        if (raw.isEmpty()) {
            Toast.makeText(this, "전환 카드 이름을 입력해 주세요.", Toast.LENGTH_SHORT).show();
            return;
        }
        String clean = CardPlan.normalizeTransitionName(raw);
        CardStore.setTransitionCard(this, clean);
        transitionNameInput.setText(clean);
        hideKeyboard(transitionNameInput);
        afterCardConfigChange("달성 후 전환 카드: " + clean);
    }

    private String buildSheetStatus() {
        long last = CardStore.getLastSync(this);
        if (last <= 0L) {
            return getString(R.string.sheet_status_idle);
        }
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(new Date(last));
        return "마지막 동기화: " + when;
    }

    // ---------------------------------------------------------------- 구글 시트 CSV (선택)

    private void saveSheetUrl() {
        String url = sheetUrl.getText().toString().trim();
        if (!url.isEmpty() && !url.startsWith("https://")) {
            Toast.makeText(this, "https:// 로 시작하는 주소만 넣어 주세요.", Toast.LENGTH_SHORT).show();
            return;
        }
        CardStore.setCsvUrl(this, url);
        hideKeyboard(sheetUrl);
        Toast.makeText(this, url.isEmpty() ? "CSV 주소를 비웠어요." : "CSV 주소를 저장했어요.", Toast.LENGTH_SHORT).show();
    }

    private void loadFromSheet() {
        final String url = sheetUrl.getText().toString().trim();
        if (url.isEmpty()) {
            Toast.makeText(this, "먼저 구글 시트 CSV 주소를 넣어 주세요.", Toast.LENGTH_SHORT).show();
            sheetUrl.requestFocus();
            return;
        }
        if (!url.startsWith("https://")) {
            Toast.makeText(this, "https:// 로 시작하는 주소만 넣어 주세요.", Toast.LENGTH_SHORT).show();
            return;
        }

        CardStore.setCsvUrl(this, url);
        hideKeyboard(sheetUrl);
        btnSheetLoad.setEnabled(false);
        btnSheetLoad.setAlpha(0.6f);
        sheetStatus.setText(R.string.sheet_status_loading);

        new Thread(() -> {
            String error = null;
            CardStore.CsvResult result = null;
            try {
                String csv = CardStore.fetchUrl(url);
                result = CardStore.applyCsv(SettingsActivity.this, csv);
            } catch (Exception e) {
                String message = e.getMessage();
                error = (message == null || message.isEmpty()) ? e.getClass().getSimpleName() : message;
            }

            final String finalError = error;
            final CardStore.CsvResult finalResult = result;
            runOnUiThread(() -> {
                btnSheetLoad.setEnabled(true);
                btnSheetLoad.setAlpha(1f);
                if (finalError != null) {
                    sheetStatus.setText("불러오기 실패: " + finalError);
                    Toast.makeText(SettingsActivity.this, "시트를 불러오지 못했어요. 주소·공유 설정을 확인해 주세요.", Toast.LENGTH_LONG).show();
                    return;
                }
                afterChange("시트에서 " + finalResult.cards + "개 카드 불러왔어요 (" + finalResult.month + ")");
            });
        }, "sheet-load").start();
    }

    // ---------------------------------------------------------------- 위젯 스타일 (v1.1)

    /** 테마 칩·투명도 프리셋·현재 설정 요약을 화면에 반영한다. */
    private void bindStyle() {
        boolean dark = !CardStore.THEME_LIGHT.equals(CardStore.getWidgetTheme(this));
        int alpha = CardStore.getWidgetAlpha(this);
        styleSummary.setText(getString(R.string.style_summary_fmt,
                getString(dark ? R.string.style_theme_dark : R.string.style_theme_light), alpha));
        setChipSelected(themeDarkBtn, dark);
        setChipSelected(themeLightBtn, !dark);
        for (int i = 0; i < alphaButtons.size(); i++) {
            if (i < ALPHA_PRESETS.length) {
                setChipSelected(alphaButtons.get(i), ALPHA_PRESETS[i] == alpha);
            }
        }
    }

    private void setChipSelected(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_btn_key : R.drawable.bg_chip);
        chip.setTextColor(getColor(selected ? R.color.on_hero : R.color.text_primary));
    }

    /** 테마 변경 → 저장 → 위젯 즉시 반영 */
    private void applyWidgetTheme(String theme) {
        CardStore.setWidgetTheme(this, theme);
        bindStyle();
        CardWidgetProvider.updateAllWidgets(this);
        Toast.makeText(this,
                "위젯 테마: " + getString(CardStore.THEME_LIGHT.equals(theme) ? R.string.style_theme_light : R.string.style_theme_dark),
                Toast.LENGTH_SHORT).show();
    }

    /** 투명도 변경 → 저장 → 위젯 즉시 반영 */
    private void applyWidgetAlpha(int alpha) {
        CardStore.setWidgetAlpha(this, alpha);
        bindStyle();
        CardWidgetProvider.updateAllWidgets(this);
        Toast.makeText(this, "위젯 투명도 " + alpha + "%", Toast.LENGTH_SHORT).show();
    }

    // ---------------------------------------------------------------- 업데이트 확인 (v1.1 → v1.3.2 version.json)

    /**
     * main 브랜치의 {@code updates/version.json}을 확인한다. (추가 권한 없음 — HTTPS GET, v1.3.2)
     * GitHub Releases API는 403 권한 문제로 자동 업로드가 막혀 version.json 방식으로 바꿨다.
     */
    private void checkUpdate() {
        if (updateChecking) return;
        updateChecking = true;
        setUpdateBusy(true);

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
                error = UpdateInfo.describeNetworkError(errorMessage(e));
            }

            final UpdateInfo fInfo = info;
            final String fError = error;
            runOnUiThread(() -> {
                updateChecking = false;
                setUpdateBusy(false);
                if (isFinishing() || isDestroyed()) return;
                if (fError != null) {
                    Toast.makeText(SettingsActivity.this, fError, Toast.LENGTH_LONG).show();
                    return;
                }
                if (fInfo != null && fInfo.isNewerThan(BuildConfig.VERSION_CODE)) {
                    showUpdateDialog(fInfo);
                } else {
                    showLatestToast();
                }
            });
        }, "update-check").start();
    }

    private void setUpdateBusy(boolean busy) {
        btnUpdate.setEnabled(!busy);
        btnUpdate.setAlpha(busy ? 0.6f : 1f);
        btnUpdate.setText(busy ? R.string.update_checking : R.string.update_check);
    }

    private void showLatestToast() {
        Toast.makeText(this, "최신 버전이에요 (v" + BuildConfig.VERSION_NAME + ")", Toast.LENGTH_SHORT).show();
    }

    /** 새 버전 안내 — v{versionName}과 notes를 보여 주고 [다운로드 및 설치]로 앱 안에서 내려받아 설치한다. (v1.5.1) */
    private void showUpdateDialog(final UpdateInfo info) {
        String current = getString(R.string.version_fmt, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
        StringBuilder message = new StringBuilder();
        message.append("지금 버전: ").append(current).append('\n');
        message.append("새 버전: v").append(info.versionName).append('\n');
        if (!TextUtils.isEmpty(info.notes)) {
            message.append('\n').append(info.notes).append('\n');
        }
        message.append('\n').append(getString(R.string.update_dialog_install_hint));

        new AlertDialog.Builder(this)
                .setTitle("새 버전이 있어요")
                .setMessage(message.toString())
                .setPositiveButton(R.string.update_download_install, (dialog, which) -> startInAppUpdate(info))
                .setNegativeButton(R.string.update_close, null)
                .show();
    }

    // ---------------------------------------------------------------- 인앱 자동 설치 (v1.5.1)

    /**
     * 앱 안에서 새 APK를 {@code getCacheDir()/updates/card-widget-latest.apk}에 직접 내려받는다.
     * (브라우저를 열지 않음 — 기존 파일 덮어쓰기, 다운로드 중 진행률을 버튼 글자로 표시)
     */
    private void startInAppUpdate(final UpdateInfo info) {
        if (updateDownloading) return;
        updateDownloading = true;
        btnUpdate.setEnabled(false);
        btnUpdate.setAlpha(0.6f);
        btnUpdate.setText(R.string.update_downloading);

        final File dest = ApkProviderPaths.apkFile(getCacheDir());
        new Thread(() -> {
            String error = null;
            try {
                UpdateDownloader.download(info.apkUrl, dest, (downloaded, total) -> {
                    final String progress = UpdateDownloader.formatProgress(downloaded, total);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (updateDownloading) btnUpdate.setText(progress);
                    });
                });
            } catch (Exception e) {
                error = UpdateDownloader.describeError(e);
            }

            final String finalError = error;
            runOnUiThread(() -> {
                updateDownloading = false;
                if (isFinishing() || isDestroyed()) return;
                btnUpdate.setEnabled(true);
                btnUpdate.setAlpha(1f);
                btnUpdate.setText(R.string.update_check);
                if (finalError != null) {
                    showUpdateDownloadFailedDialog(info, finalError);
                    return;
                }
                onUpdateApkReady(dest);
            });
        }, "update-download").start();
    }

    /**
     * 다운로드 완료 — '출처를 알 수 없는 앱 설치'가 허용돼 있으면 바로 시스템 설치/업데이트 팝업을 띄우고,
     * 아니면 최초 1회 안내 후 설정 화면으로 보내며, 설정에서 돌아오면(onResume) 설치를 이어서 띄운다.
     */
    private void onUpdateApkReady(final File apkFile) {
        if (canInstallPackages()) {
            launchInstaller(apkFile);
            return;
        }
        pendingInstall = true;
        new AlertDialog.Builder(this)
                .setTitle(R.string.update_install_permission_title)
                .setMessage(R.string.update_install_permission_message)
                .setPositiveButton(R.string.update_install_open_settings, (dialog, which) -> openInstallPermissionSettings())
                .setNegativeButton(R.string.update_install_cancel, (dialog, which) -> {
                    pendingInstall = false;
                    Toast.makeText(SettingsActivity.this, R.string.update_install_cancelled, Toast.LENGTH_SHORT).show();
                })
                .setOnCancelListener(dialog -> pendingInstall = false)
                .show();
    }

    /** '이 출처의 앱 설치' 허용 화면(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, package: URI)으로 이동. */
    private void openInstallPermissionSettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            leftForInstallSettings = true;
            startActivity(intent);
            return;
        } catch (Exception e) {
            leftForInstallSettings = false;
        }
        // 일부 기기에서 출처 허용 화면이 없으면 앱 상세 설정으로 대신 안내한다.
        try {
            Intent detail = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            detail.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            leftForInstallSettings = true;
            startActivity(detail);
        } catch (Exception e) {
            Toast.makeText(this, R.string.update_install_settings_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    /** 설정에서 돌아오면 대기 중인 APK 설치를 이어서 띄운다. (권한이 아직 없으면 안내만 남긴다) */
    private void resumePendingInstallIfNeeded() {
        if (!pendingInstall) return;
        if (canInstallPackages()) {
            pendingInstall = false;
            leftForInstallSettings = false;
            launchInstaller(ApkProviderPaths.apkFile(getCacheDir()));
            return;
        }
        if (leftForInstallSettings) {
            leftForInstallSettings = false;
            Toast.makeText(this, R.string.update_install_permission_still_off, Toast.LENGTH_LONG).show();
        }
    }

    /** Android 8.0(API 26)+ — 이 앱에 '출처를 알 수 없는 앱 설치'가 허용돼 있는지. (minSdk 26) */
    private boolean canInstallPackages() {
        return getPackageManager().canRequestPackageInstalls();
    }

    /** 시스템 설치/업데이트 팝업(ACTION_VIEW)을 띄운다 — content:// URI + 읽기 허용 플래그. */
    private void launchInstaller(File apkFile) {
        if (apkFile == null || !apkFile.isFile()) {
            Toast.makeText(this, R.string.update_apk_missing, Toast.LENGTH_LONG).show();
            return;
        }
        Uri apkUri = ApkFileProvider.uriFor(this, apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(apkUri, ApkProviderPaths.MIME_TYPE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.update_installer_unavailable, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.update_install_failed_fmt, errorMessage(e)), Toast.LENGTH_LONG).show();
        }
    }

    /** 다운로드 실패 — 오류 안내 + 원하면 브라우저로 직접 열기 선택지. */
    private void showUpdateDownloadFailedDialog(final UpdateInfo info, String error) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.update_download_failed_title)
                .setMessage(error + "\n\n" + getString(R.string.update_download_failed_browser_hint))
                .setPositiveButton(R.string.update_open_browser, (dialog, which) -> openExternalUrl(info.apkUrl))
                .setNegativeButton(R.string.update_close, null)
                .show();
    }

    // ---------------------------------------------------------------- 초기화

    private void showResetDialog() {
        final String[] items = {
                getString(R.string.reset_zero),
                getString(R.string.reset_temp),
                getString(R.string.reset_cancel)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.reset_title)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        CardStore.resetMonth(this);
                        afterChange("이번 달 사용액을 0으로 초기화했어요. (" + CardStore.getMonth(this) + ")");
                    } else if (which == 1) {
                        CardStore.resetToTemp(this);
                        afterChange("임시 데이터로 되돌렸어요.");
                    }
                })
                .show();
    }
}
