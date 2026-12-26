package com.jiwon.cardwidget;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 메인 화면 — v1.5.0 시안 A · 초심플 빠른 입력형.
 *
 * <p>설정 섹션(카드 관리·전환 카드·위젯 스타일·시트/서버 연결·초기화·업데이트 확인)은 모두
 * {@link SettingsActivity}(⚙️ 설정)로 옮기고, 메인에는 아래 두 가지만 남긴다.</p>
 *
 * <ol>
 *   <li>① 지금 쓸 1순위 카드 히어로 — 추천 배지 · 카드명 · 남은 금액 · 진행률 바 · 금액/진행률
 *       (소수 첫째 자리 고정 표기 등 v1.3.2/v1.4.0 포맷 유지)</li>
 *   <li>② 카드별 빠른 입력 목록 — 카드명 · 상태 배지 · 사용액/목표액 · 진행 바 · {@code +1만} ·
 *       {@code +5만} · {@code 직접 수정} 버튼</li>
 * </ol>
 *
 * <p>상단 바에는 {@code 새로고침}(화면·위젯 갱신 + 서버 모드면 GET 동기화)과
 * {@code ⚙️ 설정}({@link SettingsActivity}) 버튼이 있다. 설정 화면에서 돌아오면
 * {@link #onResume()}에서 화면과 위젯을 즉시 최신 상태로 다시 그린다.</p>
 */
public class MainActivity extends CardBaseActivity {

    /** 현재 카드 목록 스냅샷 (순서 = 추천 순서). refreshUi()에서 CardStore로부터 다시 읽는다. */
    private final List<CardItem> cards = new ArrayList<>();
    private final List<CardUi> cardUis = new ArrayList<>();

    private LinearLayout cardContainer;
    private TextView metaText;
    private TextView totalPill;
    private TextView heroName;
    private TextView heroSub;
    private TextView heroAmount;
    private TextView heroPct;
    private ProgressBar totalBar;
    private TextView btnRefresh;
    private TextView btnSettings;

    // ---------------------------------------------------------------- 카드 1장 UI 묶음 (빠른 입력 줄)

    /** 카드 빠른 입력 블록 하나 — 인덱스가 아니라 카드 key 로 묶는다. (순서가 바뀌어도 같은 카드를 가리킨다) */
    private final class CardUi {
        final String key;
        final TextView name;
        final TextView badge;
        final TextView amount;
        final ProgressBar bar;

        CardUi(View root, String key) {
            this.key = key;
            name = root.findViewById(R.id.card_name);
            badge = root.findViewById(R.id.card_badge);
            amount = root.findViewById(R.id.card_amount);
            bar = root.findViewById(R.id.card_bar);

            root.findViewById(R.id.btn_plus1).setOnClickListener(v -> addQuick(MainScreenModel.QUICK_ADD_1MAN));
            root.findViewById(R.id.btn_plus5).setOnClickListener(v -> addQuick(MainScreenModel.QUICK_ADD_5MAN));
            root.findViewById(R.id.btn_edit_amount).setOnClickListener(v -> showDirectEditDialog());
        }

        /** +1만 / +5만 — 로컬 즉시 반영 후 서버 모드면 POST add */
        void addQuick(long delta) {
            CardItem card = findCard(key);
            if (card == null) return;
            long spent = MainScreenModel.afterQuickAdd(card.spent, delta);
            CardStore.setSpent(MainActivity.this, key, spent);
            afterChange(card.name + " +" + CardStore.formatNumber(delta) + "원 → " + CardStore.formatWon(spent));
            pushServerChange(ServerSync.ACTION_ADD, key, delta);
        }

        /** 직접 수정 — 현재 사용액을 채운 입력 대화상자를 연다 */
        void showDirectEditDialog() {
            CardItem card = findCard(key);
            if (card == null) return;
            MainActivity.this.showDirectEditDialog(card);
        }

        void bind(MainScreenModel.QuickItem item) {
            if (item == null) return;
            name.setText(item.name);
            badge.setText(item.badge);
            if (item.achieved) {
                badge.setTextColor(getColor(R.color.green));
                badge.setBackgroundResource(R.drawable.bg_badge_done);
            } else if (item.recommended) {
                badge.setTextColor(getColor(R.color.blue));
                badge.setBackgroundResource(R.drawable.bg_badge_blue);
            } else {
                badge.setTextColor(getColor(R.color.text_quiet));
                badge.setBackgroundResource(R.drawable.bg_badge_wait);
            }
            int h = dp(10);
            int v = dp(4);
            badge.setPadding(h, v, h, v);

            amount.setText(item.amountText);
            bar.setProgress(item.percent);
            bar.setProgressDrawable(getDrawable(item.achieved ? R.drawable.progress_bar_done : R.drawable.progress_bar));
            int barColor = item.achieved ? R.color.green : (item.recommended ? R.color.blue : R.color.text_faint);
            tintBar(bar, getColor(barColor), getColor(R.color.track));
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
        heroAmount = findViewById(R.id.hero_amount);
        heroPct = findViewById(R.id.hero_pct);
        totalBar = findViewById(R.id.total_bar);
        cardContainer = findViewById(R.id.card_container);
        btnRefresh = findViewById(R.id.btn_refresh);
        btnSettings = findViewById(R.id.btn_settings);

        btnRefresh.setOnClickListener(v -> manualRefresh());
        btnSettings.setOnClickListener(v -> openSettings());

        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 설정 화면에서 카드·스타일·연결을 바꾸고 돌아오면 즉시 최신 상태로 다시 그린다. (v1.5.0)
        refreshUi();
        // 탭해서 앱이 열릴 때마다 홈화면 위젯도 현재 데이터로 새로 그린다.
        CardWidgetProvider.updateAllWidgets(this);
        // v1.3: 실시간 서버가 설정돼 있으면 열 때마다 백그라운드로 GET 동기화한다.
        if (CardStore.isServerConfigured(this)) {
            syncFromServer(false);
        }
    }

    // ---------------------------------------------------------------- 상단 바 동작

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    /**
     * 새로고침 — 화면·위젯을 다시 그리고, 서버 모드면 지금 바로 GET 동기화한다.
     * 로컬 모드에서는 안내 토스트만 띄운다.
     */
    private void manualRefresh() {
        refreshUi();
        CardWidgetProvider.updateAllWidgets(this);
        if (CardStore.isServerConfigured(this)) {
            syncFromServer(true);
        } else {
            Toast.makeText(this, R.string.refresh_done_toast, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- 카드 목록 · 동적 화면

    private void reloadCards() {
        cards.clear();
        cards.addAll(CardStore.getCards(this));
    }

    private CardItem findCard(String key) {
        int index = CardRules.indexOfKey(cards, key);
        return index < 0 ? null : cards.get(index);
    }

    /** 빠른 입력 블록이 현재 카드 목록과 순서·개수가 같은지 확인하고, 다르면 다시 만든다. */
    private void ensureCardEditorsMatch() {
        boolean same = cardUis.size() == cards.size();
        if (same) {
            for (int i = 0; i < cards.size(); i++) {
                if (!cardUis.get(i).key.equals(cards.get(i).key)) {
                    same = false;
                    break;
                }
            }
        }
        if (!same) rebuildCardEditors();
    }

    private void rebuildCardEditors() {
        cardContainer.removeAllViews();
        cardUis.clear();
        for (CardItem card : cards) {
            View item = getLayoutInflater().inflate(R.layout.item_card_editor, cardContainer, false);
            cardContainer.addView(item);
            cardUis.add(new CardUi(item, card.key));
        }
    }

    // ---------------------------------------------------------------- 직접 수정 대화상자

    /** 직접 수정 — 현재 사용액을 채운 입력칸에서 숫자를 고쳐 저장(POST set). */
    private void showDirectEditDialog(final CardItem card) {
        View view = getLayoutInflater().inflate(R.layout.dialog_amount_edit, null);
        final EditText input = view.findViewById(R.id.edit_amount);
        input.setText(String.valueOf(card.spent));
        input.setSelection(input.getText().length());

        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.direct_edit_title_fmt, card.name))
                .setView(view)
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(R.string.manager_cancel, null)
                .create();

        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_SEND) {
                if (dialog.isShowing()) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                }
                return true;
            }
            return false;
        });

        dialog.show();
        // 검증에 실패하면 대화상자를 닫지 않도록 기본 버튼 리스너를 덮어쓴다.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            long parsed = MainScreenModel.parseDirectAmount(input.getText().toString());
            if (parsed < 0L) {
                Toast.makeText(this, R.string.direct_edit_invalid, Toast.LENGTH_SHORT).show();
                input.requestFocus();
                return;
            }
            CardStore.setSpent(this, card.key, parsed);
            dialog.dismiss();
            hideKeyboard(input);
            afterChange(card.name + " 사용액 " + CardStore.formatWon(parsed) + " 저장");
            pushServerChange(ServerSync.ACTION_SET, card.key, parsed);
        });
    }

    // ---------------------------------------------------------------- 화면 갱신

    @Override
    protected void refreshUi() {
        reloadCards();
        ensureCardEditorsMatch();

        // ① 지금 쓸 1순위 카드 히어로 (v1.5 시안 A — v1.3.2/v1.4.0 금액 서식 유지)
        MainScreenModel.Hero hero = MainScreenModel.hero(cards, CardStore.getTransitionCard(this));
        totalPill.setText(hero.badge);
        totalPill.setBackgroundResource(hero.allDone ? R.drawable.bg_pill_green : R.drawable.bg_pill_blue);
        heroName.setText(hero.name);
        heroName.setTextColor(getColor(hero.allDone ? R.color.green_bright : R.color.on_hero));
        heroSub.setText(hero.sub);
        heroSub.setTextColor(getColor(hero.allDone ? R.color.green_bright : R.color.hero_blue));
        heroAmount.setText(hero.amountText);
        heroPct.setText(hero.percentText);

        totalBar.setProgress(hero.percent);
        totalBar.setProgressDrawable(getDrawable(hero.allDone ? R.drawable.progress_bar_hero_done : R.drawable.progress_bar_hero));
        tintBar(totalBar,
                getColor(hero.allDone ? R.color.green_bright : R.color.hero_blue),
                getColor(R.color.on_hero_track));

        metaText.setText(CardStore.getMonth(this) + " · " + CardStore.sourceLabelLong(this));

        // ② 카드별 빠른 입력 목록
        List<MainScreenModel.QuickItem> items = MainScreenModel.quickItems(cards);
        for (int i = 0; i < cardUis.size() && i < items.size(); i++) {
            cardUis.get(i).bind(items.get(i));
        }
    }
}
