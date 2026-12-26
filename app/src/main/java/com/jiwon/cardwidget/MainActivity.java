package com.jiwon.cardwidget;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 메인 화면 — v1.5.2 순수 구글 시트 연동 현황판.
 *
 * <p>v1.5.0의 {@code +1만} · {@code +5만} · {@code 직접 수정} 버튼은 모두 빠지고, 구글 시트에서
 * 동기화된 사용액을 읽기 전용으로 보여 준다. 화면은 위·가운데·아래 세 층이다.</p>
 *
 * <ol>
 *   <li><b>상단 헤더(고정)</b> — 제목 + 벡터 아이콘 3개({@code 🔄 새로고침} · {@code ⬇️ 업데이트} · {@code ⚙️ 설정}).
 *       새 버전이 있으면 ⬇️ 모서리에 빨간 점 배지를 표시한다.</li>
 *   <li><b>가운데 스크롤 영역</b> — 컴팩트 업데이트 배너({@code 새 버전 vX.Y.Z 출시됨 · [지금 업데이트]}) ·
 *       기준월/출처 · ① 지금 쓸 1순위 카드 히어로 · ② 카드별 현황 목록
 *       (카드명 · 사용액/목표액 · 남은 금액/달성완료 · 진행률 바). 목표 달성 카드는 회색 톤 + alpha 0.32f로 흐릿하다.</li>
 *   <li><b>하단 바(고정)</b> — 왼쪽 마지막 시트 동기화 시각 · 오른쪽 버전({@code v1.5.2}).</li>
 * </ol>
 *
 * <p>진입 시 백그라운드로 {@code updates/version.json}을 1회 확인해 새 버전이 있으면 배너·빨간 점을 띄우고,
 * ⬇️ 아이콘이나 [지금 업데이트]를 누르면 설정 화면을 거치지 않고 여기서 바로 인앱 다운로드·설치 흐름
 * ({@link UpdateFlow} — {@link SettingsActivity}와 공통)을 시작한다.</p>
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
    private ImageButton btnRefresh;
    private ImageButton btnUpdate;
    private ImageButton btnSettings;
    private View updateDot;
    private LinearLayout updateBanner;
    private TextView updateBannerText;
    private TextView updateBannerAction;
    private TextView syncTimeText;
    private TextView versionText;

    private UpdateFlow updateFlow;
    /** 마지막으로 확인된 새 버전 정보 — 없으면 null (최신이거나 아직 확인 전) */
    private UpdateInfo availableUpdate;

    // ---------------------------------------------------------------- 카드 1장 UI 묶음 (현황판 한 줄)

    /** 카드 현황 블록 하나 — 인덱스가 아니라 카드 key 로 묶는다. (순서가 바뀌어도 같은 카드를 가리킨다) */
    private final class CardUi {
        final String key;
        final View root;
        final TextView name;
        final TextView remain;
        final TextView amount;
        final ProgressBar bar;

        CardUi(View root, String key) {
            this.key = key;
            this.root = root;
            name = root.findViewById(R.id.card_name);
            remain = root.findViewById(R.id.card_remain);
            amount = root.findViewById(R.id.card_amount);
            bar = root.findViewById(R.id.card_bar);
        }

        void bind(MainScreenModel.CardRow item) {
            if (item == null) return;
            // 목표 달성 카드 — 회색 톤 + alpha 0.32f로 흐릿하게 (미달성 카드가 선명히 돋보인다)
            root.setAlpha(item.achieved ? MainScreenModel.ACHIEVED_ALPHA : 1f);

            name.setText(item.name);
            name.setTextColor(getColor(item.achieved ? R.color.text_quiet : R.color.text_primary));

            remain.setText(item.remainText);
            remain.setTextColor(getColor(item.achieved ? R.color.text_faint
                    : (item.recommended ? R.color.blue : R.color.text_primary)));

            amount.setText(item.amountText);
            amount.setTextColor(getColor(item.achieved ? R.color.text_faint : R.color.text_quiet));

            bar.setProgress(item.percent);
            bar.setProgressDrawable(getDrawable(R.drawable.progress_bar));
            int barColor = item.achieved ? R.color.text_faint
                    : (item.recommended ? R.color.blue : R.color.text_quiet);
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
        btnUpdate = findViewById(R.id.btn_update);
        btnSettings = findViewById(R.id.btn_settings);
        updateDot = findViewById(R.id.update_dot);
        updateBanner = findViewById(R.id.update_banner);
        updateBannerText = findViewById(R.id.update_banner_text);
        updateBannerAction = findViewById(R.id.update_banner_action);
        syncTimeText = findViewById(R.id.sync_time_text);
        versionText = findViewById(R.id.version_text);

        // 하단 바 오른쪽: 현재 버전 고정 표시 (v1.5.2)
        versionText.setText(MainScreenModel.versionLabel(BuildConfig.VERSION_NAME));

        btnRefresh.setOnClickListener(v -> manualRefresh());
        btnUpdate.setOnClickListener(v -> onUpdateTap());
        updateBanner.setOnClickListener(v -> onUpdateTap());
        btnSettings.setOnClickListener(v -> openSettings());

        updateFlow = new UpdateFlow(this, new MainUpdateListener());
        refreshUi();

        // 진입 시 1회(onCreate) 백그라운드 자동 버전 체크 — 새 버전이 있으면 빨간 점 배지 + 컴팩트 배너를 띄운다.
        // (onResume에서는 다시 확인하지 않아 설정 화면을 오갈 때 중복 요청이 생기지 않는다)
        updateFlow.checkForUpdate(false);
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
        // v1.5.2: '이 출처 허용' 설정에서 돌아오면 대기 중인 APK 설치 화면을 바로 이어서 띄운다.
        updateFlow.onResume();
    }

    // ---------------------------------------------------------------- 상단 아이콘 · 업데이트 배너 동작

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

    /**
     * ⬇️ 아이콘 · [지금 업데이트] 배너 탭.
     * 새 버전을 알고 있으면 바로 인앱 다운로드·설치 흐름을 시작하고, 아직 모르면 버전을 확인한다.
     */
    private void onUpdateTap() {
        if (updateFlow.isDownloading()) return;
        if (availableUpdate != null) {
            updateFlow.startDownload(availableUpdate);
        } else {
            updateFlow.checkForUpdate(true);
        }
    }

    /** 새 버전 발견 — ⬇️ 모서리 빨간 점 + 스크롤 영역 최상단 컴팩트 배너. */
    private void showUpdateKnown(UpdateInfo info) {
        availableUpdate = info;
        updateDot.setVisibility(View.VISIBLE);
        updateBanner.setVisibility(View.VISIBLE);
        updateBannerText.setText(MainScreenModel.updateBannerTitle(info.versionName));
        updateBannerAction.setText(R.string.update_banner_action);
        updateBannerAction.setVisibility(View.VISIBLE);
    }

    /** 메인 화면의 {@link UpdateFlow} 콜백 — 버튼·배너·점 배지로 상태를 보여 준다. */
    private final class MainUpdateListener implements UpdateFlow.Listener {

        @Override
        public void onCheckingChanged(boolean checking) {
            btnUpdate.setAlpha(checking ? 0.5f : 1f);
        }

        @Override
        public void onUpdateAvailable(UpdateInfo info, boolean manual) {
            showUpdateKnown(info);
            if (manual) {
                // 사용자가 ⬇️를 직접 눌러 확인한 경우 — 설정 화면과 같은 새 버전 안내 대화상자를 띄운다.
                updateFlow.showUpdateDialog(info);
            }
        }

        @Override
        public void onUpdateLatest(boolean manual) {
            if (!manual) return;
            Toast.makeText(MainActivity.this,
                    getString(R.string.update_latest_toast_fmt, BuildConfig.VERSION_NAME),
                    Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onUpdateCheckFailed(String message, boolean manual) {
            if (!manual) return;
            Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
        }

        @Override
        public void onDownloadStarted(UpdateInfo info) {
            updateDot.setVisibility(View.VISIBLE);
            updateBanner.setVisibility(View.VISIBLE);
            updateBannerText.setText(R.string.update_downloading);
            updateBannerAction.setVisibility(View.GONE);
        }

        @Override
        public void onDownloadProgress(UpdateInfo info, String progressText) {
            if (updateFlow.isDownloading()) updateBannerText.setText(progressText);
        }

        @Override
        public void onDownloadFinished(UpdateInfo info) {
            // 배너를 다시 '지금 업데이트' 상태로 원복한다. (다음 단계는 권한 확인/설치 화면)
            if (availableUpdate != null) {
                updateBannerText.setText(MainScreenModel.updateBannerTitle(availableUpdate.versionName));
                updateBannerAction.setText(R.string.update_banner_action);
                updateBannerAction.setVisibility(View.VISIBLE);
            }
        }

        @Override
        public void onDownloadFailed(UpdateInfo info, String error) {
            updateFlow.showDownloadFailedDialog(info, error);
        }

        @Override
        public void onInstallPermissionRequired(UpdateInfo info) {
            updateFlow.showInstallPermissionDialog();
        }

        @Override
        public void onInstallPermissionStillOff() {
            Toast.makeText(MainActivity.this,
                    R.string.update_install_permission_still_off, Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- 카드 목록 · 동적 화면

    private void reloadCards() {
        cards.clear();
        cards.addAll(CardStore.getCards(this));
    }

    /** 현황 블록이 현재 카드 목록과 순서·개수가 같은지 확인하고, 다르면 다시 만든다. */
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

    // ---------------------------------------------------------------- 화면 갱신

    @Override
    protected void refreshUi() {
        reloadCards();
        ensureCardEditorsMatch();

        // ① 지금 쓸 1순위 카드 히어로 (v1.5 — 전부 달성 시 초록 강조 '전부 달성' 배지 + 전환 카드 + 전체 합계 100%)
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

        // ② 카드별 현황 목록 (읽기 전용 — 카드명 · 사용액/목표액 · 남은 금액/달성완료 · 진행률 바)
        List<MainScreenModel.CardRow> rows = MainScreenModel.cardRows(cards);
        for (int i = 0; i < cardUis.size() && i < rows.size(); i++) {
            cardUis.get(i).bind(rows.get(i));
        }

        // ③ 하단 바 왼쪽: 마지막 시트 동기화 시각 (CSV 불러오기·실시간 서버 동기화·위젯 자동 동기화 공통)
        syncTimeText.setText(MainScreenModel.sheetSyncLabel(CardStore.getLastSync(this)));
    }
}
