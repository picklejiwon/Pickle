package com.jiwon.cardwidget;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 메인 화면 — 카드 3장의 사용액을 편집하고 홈화면 위젯을 즉시 갱신한다.
 *
 * <ul>
 *   <li>카드별 +1만 / +3만 / +5만 / +10만 버튼, 직접 입력 후 저장</li>
 *   <li>구글 시트 CSV 주소를 넣어 사용액·목표를 불러오기 (선택)</li>
 *   <li>이번 달 0으로 초기화 / 임시 데이터로 되돌리기</li>
 *   <li>위젯 스타일(다크/라이트 글래스 테마, 투명도 프리셋) 즉시 적용 (v1.1)</li>
 *   <li>현재 버전 표시 · 업데이트 확인(GitHub Releases) (v1.1)</li>
 *   <li>지금 쿠팡 결제 카드 요약 카드 + 달성 후 전환 카드 이름 설정 (v1.2)</li>
 * </ul>
 */
public class MainActivity extends Activity {

    /** +버튼이 더하는 금액 (원) */
    private static final long[] QUICK_ADD = {10000L, 30000L, 50000L, 100000L};

    /** 위젯 투명도 프리셋 (%) — 버튼 순서와 같다 */
    private static final int[] ALPHA_PRESETS = {0, 35, 55, 80};

    /** 업데이트 확인 — 공개 저장소의 최신 릴리스 (추가 권한 없이 HTTPS GET + 브라우저 열기만 사용) */
    private static final String RELEASES_LATEST_API =
            "https://api.github.com/repos/picklejiwon/Pickle/releases/latest";
    private static final String RELEASES_LATEST_PAGE =
            "https://github.com/picklejiwon/Pickle/releases/latest";
    private static final String GITHUB_ACCEPT = "application/vnd.github+json";

    private final List<CardUi> cardUis = new ArrayList<>();
    private final List<TextView> alphaButtons = new ArrayList<>();

    private TextView metaText;
    private TextView totalPill;
    private TextView heroName;
    private TextView heroSub;
    private TextView heroRule;
    private TextView totalSub;
    private ProgressBar totalBar;

    private EditText transitionNameInput;
    private TextView transitionSave;

    private EditText sheetUrl;
    private TextView btnSheetLoad;
    private TextView sheetStatus;

    private TextView styleSummary;
    private TextView themeDarkBtn;
    private TextView themeLightBtn;
    private TextView btnUpdate;
    private boolean updateChecking = false;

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
        heroName = findViewById(R.id.hero_name);
        heroSub = findViewById(R.id.hero_sub);
        heroRule = findViewById(R.id.hero_rule);
        totalSub = findViewById(R.id.total_sub);
        totalBar = findViewById(R.id.total_bar);

        // 달성 후 전환 카드 이름 (v1.2)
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
        sheetUrl = findViewById(R.id.sheet_url);
        btnSheetLoad = findViewById(R.id.btn_sheet_load);
        sheetStatus = findViewById(R.id.sheet_status);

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

        // 버전 · 업데이트 확인 (v1.1)
        btnUpdate = findViewById(R.id.btn_update);
        btnUpdate.setOnClickListener(v -> checkUpdate());
        TextView versionText = findViewById(R.id.version_text);
        versionText.setText(getString(R.string.version_fmt, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));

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
        // 탭해서 앱이 열릴 때마다 홈화면 위젯도 현재 데이터로 새로 그린다. (v1.2 새로고침 탭 동작)
        CardWidgetProvider.updateAllWidgets(this);
    }

    // ---------------------------------------------------------------- 화면 갱신

    private void refreshUi() {
        long totalSpent = 0L;
        long totalTarget = 0L;
        long[] spentArr = new long[CardStore.CARD_COUNT];
        long[] targetArr = new long[CardStore.CARD_COUNT];
        String[] nameArr = new String[CardStore.CARD_COUNT];
        for (int i = 0; i < CardStore.CARD_COUNT; i++) {
            spentArr[i] = CardStore.getSpent(this, i);
            targetArr[i] = CardStore.getTarget(this, i);
            nameArr[i] = CardStore.getName(i);
            totalSpent += spentArr[i];
            totalTarget += targetArr[i];
        }

        // 지금 쿠팡 결제 카드 (v1.2): 첫 미달성 카드, 3장 전부 달성하면 전환 카드
        String transition = CardStore.getTransitionCard(this);
        boolean allDone = CardPlan.isAllDone(spentArr, targetArr);
        int heroPercent = CardPlan.heroPercent(spentArr, targetArr);

        totalPill.setText(CardPlan.badgeText(spentArr, targetArr));
        totalPill.setBackgroundResource(allDone ? R.drawable.bg_pill_green : R.drawable.bg_pill_blue);
        heroName.setText(CardPlan.heroName(spentArr, targetArr, nameArr, transition));
        heroName.setTextColor(getColor(allDone ? R.color.green_bright : R.color.on_hero));
        heroSub.setText(CardPlan.heroSubText(spentArr, targetArr));
        heroSub.setTextColor(getColor(allDone ? R.color.green_bright : R.color.hero_blue));

        totalBar.setProgress(heroPercent);
        totalBar.setProgressDrawable(getDrawable(allDone ? R.drawable.progress_bar_hero_done : R.drawable.progress_bar_hero));
        tintBar(totalBar,
                getColor(allDone ? R.color.green_bright : R.color.hero_blue),
                getColor(R.color.on_hero_track));

        heroRule.setText(getString(R.string.hero_rule_fmt, CardPlan.orderRule(nameArr, transition)));
        totalSub.setText(getString(R.string.hero_total_fmt,
                CardStore.formatWon(totalSpent), CardStore.formatWon(totalTarget)));

        metaText.setText(CardStore.getMonth(this) + " · " + CardStore.sourceLabelLong(this));

        for (CardUi ui : cardUis) {
            ui.bind();
        }
        sheetStatus.setText(buildSheetStatus());
        bindStyle();
    }

    /** 달성 후 전환 카드 이름 저장 (v1.2) */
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
        afterChange("달성 후 전환 카드: " + clean);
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

    // ---------------------------------------------------------------- 업데이트 확인 (v1.1)

    /**
     * GitHub Releases 최신 릴리스를 확인한다. (추가 권한 없음 — HTTPS GET)
     * 더 높은 버전이 있으면 안내 대화상자를 띄우고, 버튼을 누르면 외부 브라우저(ACTION_VIEW)로
     * 릴리스 페이지를 연다. 릴리스가 없으면 "최신 버전이에요 (v1.1)" 토스트로 끝낸다.
     */
    private void checkUpdate() {
        if (updateChecking) return;
        updateChecking = true;
        setUpdateBusy(true);

        new Thread(() -> {
            String error = null;
            String tag = null;
            String name = null;
            String url = null;
            try {
                String json = CardStore.fetchUrl(RELEASES_LATEST_API, GITHUB_ACCEPT);
                JSONObject obj = new JSONObject(json);
                tag = obj.optString("tag_name", "").trim();
                name = obj.optString("name", "").trim();
                url = obj.optString("html_url", "").trim();
            } catch (CardStore.HttpStatusException e) {
                // 404 = 아직 등록된 릴리스가 없음 → '최신 버전'과 같이 깔끔하게 처리
                if (e.code != 404) error = "HTTP " + e.code;
            } catch (Exception e) {
                String message = e.getMessage();
                error = (message == null || message.isEmpty()) ? e.getClass().getSimpleName() : message;
            }

            final String fTag = tag;
            final String fName = name;
            final String fUrl = url;
            final String fError = error;
            runOnUiThread(() -> {
                updateChecking = false;
                setUpdateBusy(false);
                if (fError != null) {
                    Toast.makeText(this, "업데이트 정보를 확인하지 못했어요 (" + fError + ")", Toast.LENGTH_LONG).show();
                    return;
                }
                if (fTag == null || fTag.isEmpty()) {
                    showLatestToast();
                    return;
                }
                int[] latest = parseVersion(fTag);
                int[] current = parseVersion(BuildConfig.VERSION_NAME);
                if (latest == null || compareVersion(latest, current) > 0) {
                    showUpdateDialog(fTag, fName, fUrl);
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

    private void showUpdateDialog(String tag, String name, String url) {
        String current = getString(R.string.version_fmt, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
        StringBuilder message = new StringBuilder();
        if (!TextUtils.isEmpty(name) && !name.equals(tag)) {
            message.append(name).append('\n');
        }
        message.append("지금 버전: ").append(current).append('\n');
        message.append("새 버전: ").append(tag).append("\n\n");
        message.append("브라우저에서 릴리스 페이지를 열어 새 APK를 내려받은 뒤, 기존 앱 위에 그대로 설치하면 됩니다.");

        final String target = TextUtils.isEmpty(url) ? RELEASES_LATEST_PAGE : url;
        new AlertDialog.Builder(this)
                .setTitle("새 버전이 있어요")
                .setMessage(message.toString())
                .setPositiveButton("릴리스 페이지 열기", (dialog, which) -> openExternalUrl(target))
                .setNegativeButton("닫기", null)
                .show();
    }

    /** 외부 브라우저로 URL 열기 — 추가 권한이 필요 없다. */
    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "브라우저를 열 수 없어요: " + url, Toast.LENGTH_LONG).show();
        }
    }

    /** "v1.2" · "1.2.3" · "app-v1.2" 같은 문자열에서 메이저·마이너·패치 숫자를 뽑는다. */
    static int[] parseVersion(String raw) {
        if (raw == null) return null;
        Matcher matcher = Pattern.compile("(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?").matcher(raw);
        if (!matcher.find()) return null;
        int[] version = new int[3];
        for (int i = 0; i < 3; i++) {
            String group = matcher.group(i + 1);
            if (group == null || group.isEmpty()) {
                version[i] = 0;
            } else {
                try {
                    version[i] = Integer.parseInt(group);
                } catch (NumberFormatException e) {
                    version[i] = 0;
                }
            }
        }
        return version;
    }

    /** a가 b보다 높으면 양수, 같으면 0, 낮으면 음수 */
    static int compareVersion(int[] a, int[] b) {
        if (a == null) return 1;
        if (b == null) return -1;
        for (int i = 0; i < 3; i++) {
            int av = i < a.length ? a[i] : 0;
            int bv = i < b.length ? b[i] : 0;
            if (av != bv) return av < bv ? -1 : 1;
        }
        return 0;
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
