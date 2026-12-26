package com.jiwon.cardwidget;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 메인 화면 — 카드 3장의 사용액을 편집하고 홈화면 위젯을 즉시 갱신한다.
 *
 * <ul>
 *   <li>카드별 +1만 / +3만 / +5만 / +10만 버튼, 직접 입력 후 저장</li>
 *   <li>구글 시트 CSV 주소를 넣어 사용액·목표를 불러오기 (선택)</li>
 *   <li>이번 달 0으로 초기화 / 임시 데이터로 되돌리기</li>
 * </ul>
 */
public class MainActivity extends Activity {

    /** +버튼이 더하는 금액 (원) */
    private static final long[] QUICK_ADD = {10000L, 30000L, 50000L, 100000L};

    private final List<CardUi> cardUis = new ArrayList<>();

    private TextView metaText;
    private TextView totalPill;
    private TextView totalRemainBig;
    private TextView totalSub;
    private ProgressBar totalBar;

    private EditText sheetUrl;
    private TextView btnSheetLoad;
    private TextView sheetStatus;

    // ---------------------------------------------------------------- 카드 1장 UI 묶음

    private final class CardUi {
        final int index;
        final TextView badge;
        final TextView amount;
        final TextView pct;
        final ProgressBar bar;
        final EditText input;

        CardUi(View root, int index) {
            this.index = index;
            TextView name = root.findViewById(R.id.card_name);
            badge = root.findViewById(R.id.card_badge);
            amount = root.findViewById(R.id.card_amount);
            pct = root.findViewById(R.id.card_pct);
            bar = root.findViewById(R.id.card_bar);
            input = root.findViewById(R.id.input_amount);
            name.setText(CardStore.getName(index));

            int[] quickIds = {R.id.btn_plus1, R.id.btn_plus3, R.id.btn_plus5, R.id.btn_plus10};
            for (int i = 0; i < quickIds.length; i++) {
                final long delta = QUICK_ADD[i];
                root.findViewById(quickIds[i]).setOnClickListener(v -> addQuick(delta));
            }
            root.findViewById(R.id.btn_save_amount).setOnClickListener(v -> saveTyped());
            input.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || actionId == EditorInfo.IME_ACTION_GO
                        || actionId == EditorInfo.IME_ACTION_SEND) {
                    saveTyped();
                    return true;
                }
                return false;
            });
        }

        void addQuick(long delta) {
            long spent = CardStore.getSpent(MainActivity.this, index) + delta;
            CardStore.setSpent(MainActivity.this, index, spent);
            afterChange(CardStore.getName(index) + " +" + CardStore.formatNumber(delta) + "원 → " + CardStore.formatWon(spent));
        }

        void saveTyped() {
            long parsed = CardStore.parseAmount(input.getText().toString());
            if (parsed < 0L) {
                Toast.makeText(MainActivity.this, "금액을 숫자로 입력해 주세요. (예: 230000)", Toast.LENGTH_SHORT).show();
                return;
            }
            CardStore.setSpent(MainActivity.this, index, parsed);
            input.setText("");
            hideKeyboard(input);
            afterChange(CardStore.getName(index) + " 사용액 " + CardStore.formatWon(parsed) + " 저장");
        }

        void bind() {
            long spent = CardStore.getSpent(MainActivity.this, index);
            long target = CardStore.getTarget(MainActivity.this, index);
            long remain = Math.max(0L, target - spent);
            int percent = CardStore.percent(spent, target);
            boolean achieved = target > 0L && spent >= target;

            amount.setText(CardStore.formatNumber(spent) + "원 / " + CardStore.formatNumber(target) + "원");
            pct.setText(percent + "%");
            bar.setProgress(percent);
            bar.setProgressDrawable(getDrawable(achieved ? R.drawable.progress_bar_done : R.drawable.progress_bar));
            tintBar(bar,
                    getColor(achieved ? R.color.green : R.color.text_primary),
                    getColor(R.color.track));

            if (achieved) {
                badge.setText(R.string.badge_done);
                badge.setTextColor(getColor(R.color.green));
                badge.setBackgroundResource(R.drawable.bg_badge_done);
            } else {
                badge.setText(CardStore.formatNumber(remain) + "원 남음");
                badge.setTextColor(getColor(R.color.amber));
                badge.setBackgroundResource(R.drawable.bg_badge_left);
            }
            int h = dp(10);
            int v = dp(4);
            badge.setPadding(h, v, h, v);
        }
    }

    // ---------------------------------------------------------------- 생명주기

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        metaText = findViewById(R.id.meta_text);
        totalPill = findViewById(R.id.total_pill);
        totalRemainBig = findViewById(R.id.total_remain_big);
        totalSub = findViewById(R.id.total_sub);
        totalBar = findViewById(R.id.total_bar);
        sheetUrl = findViewById(R.id.sheet_url);
        btnSheetLoad = findViewById(R.id.btn_sheet_load);
        sheetStatus = findViewById(R.id.sheet_status);

        LinearLayout container = findViewById(R.id.card_container);
        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            View item = getLayoutInflater().inflate(R.layout.item_card_editor, container, false);
            container.addView(item);
            cardUis.add(new CardUi(item, i));
        }

        findViewById(R.id.btn_sheet_save).setOnClickListener(v -> saveSheetUrl());
        btnSheetLoad.setOnClickListener(v -> loadFromSheet());
        findViewById(R.id.btn_reset).setOnClickListener(v -> showResetDialog());

        sheetUrl.setText(CardStore.getCsvUrl(this));
        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
    }

    // ---------------------------------------------------------------- 화면 갱신

    private void refreshUi() {
        long totalSpent = 0L;
        long totalTarget = 0L;
        int nextIndex = -1;
        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            long spent = CardStore.getSpent(this, i);
            long target = CardStore.getTarget(this, i);
            totalSpent += spent;
            totalTarget += target;
            if (nextIndex < 0 && spent < target) nextIndex = i;
        }

        long remain = Math.max(0L, totalTarget - totalSpent);
        int percent = CardStore.percent(totalSpent, totalTarget);
        boolean allDone = totalTarget > 0L && totalSpent >= totalTarget;

        totalRemainBig.setText(CardStore.formatWon(remain));
        totalSub.setText("사용 " + CardStore.formatWon(totalSpent) + " / 목표 " + CardStore.formatWon(totalTarget));
        totalBar.setProgress(percent);
        totalBar.setProgressDrawable(getDrawable(allDone ? R.drawable.progress_bar_hero_done : R.drawable.progress_bar_hero));
        tintBar(totalBar,
                getColor(allDone ? R.color.green_bright : R.color.on_hero),
                getColor(R.color.on_hero_track));
        totalPill.setText(allDone
                ? getString(R.string.hero_done_pill)
                : getString(R.string.hero_next_pill, CardStore.getName(nextIndex)));

        metaText.setText(CardStore.getMonth(this) + " · " + CardStore.sourceLabelLong(this));

        for (CardUi ui : cardUis) {
            ui.bind();
        }
        sheetStatus.setText(buildSheetStatus());
    }

    /** 어느 한 곳이 바뀌면 화면·위젯을 함께 갱신하고 토스트를 띄운다. */
    private void afterChange(String message) {
        refreshUi();
        CardWidgetProvider.updateAllWidgets(this);
        if (!TextUtils.isEmpty(message)) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    private String buildSheetStatus() {
        long last = CardStore.getLastSync(this);
        if (last <= 0L) {
            return getString(R.string.sheet_status_idle);
        }
        String when = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA).format(new Date(last));
        return "마지막 동기화: " + when;
    }

    // ---------------------------------------------------------------- 구글 시트 CSV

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
                result = CardStore.applyCsv(MainActivity.this, csv);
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
                    Toast.makeText(MainActivity.this, "시트를 불러오지 못했어요. 주소·공유 설정을 확인해 주세요.", Toast.LENGTH_LONG).show();
                    return;
                }
                afterChange("시트에서 " + finalResult.cards + "개 카드 불러왔어요 (" + finalResult.month + ")");
            });
        }, "sheet-load").start();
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

    // ---------------------------------------------------------------- 작은 유틸

    private void tintBar(ProgressBar bar, int progressColor, int trackColor) {
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(progressColor));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(trackColor));
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
        view.clearFocus();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
