# 카드 실적 현황판 — 갤럭시 홈화면 위젯

카드 1~6장(기본 3장: 우리 → 롯데 → 하나)의 **이번 달 실적 달성률**을 홈화면 위젯(4×2, 리사이즈 가능)으로 보여 주고, **지금 쿠팡에서 결제해야 할 카드**(순서대로 첫 미달성 카드 → 모든 카드 달성 시 전환 카드)를 큰 히어로로 강조해 주는 아주 작은 안드로이드 앱입니다. 앱에서 사용액과 **카드 구성(추가·삭제·이름·목표·순서)** 을 바로 고치면 위젯에 즉시 반영되고, 서버 연동 중이면 구글 시트에도 함께 저장됩니다.

**v1.5.0부터** 메인 화면은 `지금 쓸 1순위 카드` 히어로와 카드별 빠른 입력(`+1만` · `+5만` · `직접 수정`)만 남기고, 카드 관리·전환 카드·위젯 스타일·시트/서버 연결·초기화·업데이트 확인은 모두 오른쪽 위 **`설정`** 화면(`SettingsActivity`)으로 옮겼습니다.

**v1.5.1부터** 설정의 `업데이트 확인` → `다운로드 및 설치`를 누르면 브라우저를 열지 않고 앱 안에서 새 APK를 직접 내려받아(`getCacheDir()/updates/card-widget-latest.apk`) 시스템 설치/업데이트 팝업을 바로 띄웁니다. 최초 1회만 '이 출처 허용'을 켜면 되고, 설정에서 돌아오면 설치 화면이 자동으로 이어집니다.

**v1.5.2부터** 메인 화면은 구글 시트에서 동기화된 사용액을 보여 주는 **읽기 전용 현황판**입니다. 직접 입력 버튼(`+1만`·`+5만`·`직접 수정`)은 빠졌고 상단 헤더(벡터 아이콘 3개: 새로고침·업데이트·설정)와 하단 바(마지막 시트 동기화 시각·버전)는 고정된 채 가운데만 스크롤됩니다. 새 버전이 있으면 ⬇️ 아이콘 빨간 점과 컴팩트 배너가 떠서 **메인에서 바로** 앱 안 다운로드·설치를 시작할 수 있고, 홈화면 위젯은 30분 주기로 시트를 자동 동기화합니다.

- 외부 라이브러리 **0개** — Android 표준 API(Java)만 사용해서 빌드 실패 요인이 거의 없습니다.
- GitHub Actions에서 무료로 `app-debug.apk`를 자동 빌드합니다.
- 앱 이름: `카드 실적 현황판` · 패키지: `com.jiwon.cardwidget`
- `compileSdk 34` · `targetSdk 34` · `minSdk 26` (Android 8.0 이상 — 갤럭시 Z Fold7 등 최신 기기 호환)

## 기본(임시) 데이터

| 카드 | 사용액 | 목표 | 남은 금액 | 진행률 |
|---|---:|---:|---:|---:|
| 우리카드 | 180,000 | 300,000 | 120,000 | 60% |
| 롯데카드 | 400,000 | 400,000 | 달성 | 100% |
| 하나카드 | 220,000 | 500,000 | 280,000 | 44% |
| **합계** | **800,000** | **1,200,000** | **400,000** | 67% |

처음 실행하면 위 임시 데이터가 뜨고, 앱에서 값을 저장하거나 구글 시트 CSV를 불러오면 그 값으로 바뀝니다.

## 1. GitHub Actions로 APK 빌드

1. 이 폴더의 내용을 GitHub 저장소의 **루트**에 올립니다(`main` 브랜치에 push하면 자동 실행).
2. 또는 저장소 **Actions** 탭 → `Build Debug APK` → **Run workflow**.
3. 실행이 끝나면 해당 run의 **Artifacts**에서 `card-widget-debug-apk`를 내려받습니다. 압축을 풀면 `app-debug.apk`가 있습니다.

워크플로 파일: `.github/workflows/build-apk.yml`

| 단계 | 내용 |
|---|---|
| Runner | `ubuntu-latest` |
| JDK | Temurin 17 |
| Android SDK | `platforms;android-34` · `build-tools;34.0.0` · `platform-tools` |
| Gradle | 8.7 (`gradle/actions/setup-gradle@v4`) |
| 빌드 | `gradle assembleDebug --no-daemon` |
| 결과물 | `app/build/outputs/apk/debug/app-debug.apk` → 아티팩트 업로드 |

> Gradle Wrapper(`gradlew`) 없이도 Actions에서 바로 빌드되도록 `setup-gradle`로 Gradle 8.7을 설치해 `gradle` 명령을 사용합니다.

## 2. PC에서 직접 빌드하기 (선택)

- **Android Studio**: 폴더를 열고 ▶ Run(또는 Build → Build App Bundle(s) / APK(s) → Build APK(s)).
- **명령줄**: JDK 17 + Android SDK(API 34, build-tools 34.0.0)를 설치한 뒤 프로젝트 루트에서

```bash
gradle assembleDebug
```

## 3. 폰에 설치하기

1. `app-debug.apk`를 폰으로 옮깁니다(드라이브·메일·USB·ADB 아무거나).
2. 파일 관리자에서 APK를 탭 → "출처를 알 수 없는 앱 설치"를 허용 → 설치.
3. 또는 PC와 연결해 `adb install -r app-debug.apk`.

## 4. 홈화면에 위젯 올리기

1. 홈화면 빈 곳을 길게 누르기 → **위젯** → 목록에서 **카드 실적 현황판**을 찾아 홈화면으로 끌어다 놓습니다(기본 4×2, 가로·세로 리사이즈 가능).
2. 위젯을 탭하면 앱이 열리고, 열리면서 데이터를 새로고침해 홈화면 위젯을 다시 그립니다.

## 5. 사용법 (v1.5.2)

- **메인 화면** — 순수 구글 시트 연동 현황판 (읽기 전용)
  - **상단 헤더(고정)**: `카드 실적 현황판` + 벡터 아이콘 3개 — `🔄 새로고침` · `⬇️ 업데이트` · `⚙️ 설정` (contentDescription 유지)
    - 새 버전이 있으면 `⬇️` 모서리에 **빨간 점 배지**가 붙고, 스크롤 영역 최상단에 컴팩트 배너 `새 버전 vX.Y.Z 출시됨 · [지금 업데이트]`가 자동으로 표시됩니다.
    - `⬇️` 아이콘이나 배너를 누르면 설정 화면을 거치지 않고 **메인에서 바로** 인앱 다운로드·설치 흐름이 시작됩니다(아직 버전을 모르면 확인부터).
  - **가운데 ScrollView(이 영역만 스크롤)**: 업데이트 배너 → 기준월 · 출처 → 히어로 → 카드별 현황
    - ① **지금 쓸 1순위 카드 히어로**: `추천`(전부 달성 시 초록색 `전부 달성`) 배지 · 카드명 · `12.0만 원 더 쓰면 달성` · 진행률 바 · `18.0만 / 30.0만` 과 `60%`
    - ② **카드별 현황**: 카드마다 카드명 · `사용액 / 목표액` · **남은 금액**(`12.0만 남음` / 1만 원 미만은 `5,000원 남음`) 또는 **`달성완료`** · 진행률 바 — 입력 버튼 없음
    - 목표를 달성한 카드는 **회색 톤 + alpha 0.32f**로 흐릿하게 표시되어 미달성 카드가 선명하게 돋보입니다. 모든 카드를 달성하면 히어로가 초록색 `전부 달성` 배지 + 전환 카드 이름 + 전체 합계(100%)로 바뀌고 아래 카드 목록은 전부 흐릿해집니다.
  - **하단 바(고정)**: 왼쪽 `마지막 시트 동기화: 2026-12-27 04:30`(기록이 없으면 `아직 없음`) · 오른쪽 `v1.5.2`
  - `🔄 새로고침` → 화면·위젯을 다시 그리고, 서버 모드면 바로 GET 동기화합니다.
  - `⚙️ 설정` → 아래 관리·설정을 모두 모은 **설정 화면**으로 이동합니다. 설정에서 돌아오면(`onResume`) 메인 화면과 위젯이 즉시 최신 상태로 갱신됩니다.
- **설정 화면 (`← 설정`)** — 세 묶음으로 정리:
  - **카드 관리 (추가 · 삭제 · 순서)**: 카드 추가·수정·삭제(최소 1장)·이름·목표금액·집계 키워드·순서 ▲▼ (v1.4)
  - **전환 카드 & 위젯 스타일**: 달성 후 전환 카드 이름(기본 `쿠팡와우카드`), 위젯 테마(다크/라이트 글래스)·투명도(0/35/55/80%) — 누르는 즉시 위젯 반영
  - **시트 연결 & 앱 관리**: 구글 시트 CSV 주소 · Apps Script 웹앱 URL·보안 토큰(저장 · 동기화 / 지금 동기화로 연결 테스트), 이번 달 사용액 초기화, 앱 업데이트 확인(`업데이트 확인` → 새 버전 다이얼로그 → `다운로드 및 설치`)
- **시트 동기화 시각** — 구글 시트 CSV 불러오기, Apps Script 실시간 서버 동기화(앱을 열 때·새로고침·위젯 30분 자동 동기화)가 성공할 때마다 `CardStore`의 `last_sync`가 갱신되어 하단 바 왼쪽에 표시됩니다.
- 위젯 표시 (v1.2 시안 3 · 큰 히어로 강조형):
  - 히어로: `지금 쿠팡 결제 카드` · 순위 알약(`1순위 진행중` 파랑 / `전부 달성` 초록) · 큰 카드명(첫 미달성 카드명, 전부 달성 시 전환 카드명) · `12만 원 더 쓰면 달성`(전부 달성 시 `실적 전부 달성`) · 굵은 진행률 바(파랑 / 전부 달성 초록 100%).
  - 그 아래 `전체 순서 · 전환: {전환카드명}` + 줄 목록(최대 6장): `1. 우리카드` | 게이지 바 | `18.0 / 30.0만` | `추천`(파랑) / `달성`(초록) / `대기`(그레이).
  - 전부 달성하면 히어로 패널에 은은한 초록 틴트 + 초록 테두리가 켜집니다.
- **위젯 30분 주기 자동 시트 동기화 (v1.5.2)**: 위젯 `onUpdate`(30분 주기)가 불리면 먼저 로컬 캐시로 즉시 그리고, 서버 연동 모드(`CardStore.isServerMode`)면 `goAsync()` 백그라운드 스레드로 Apps Script에서 최신 상태를 GET 해 `CardStore`에 반영한 뒤 위젯을 다시 그립니다. 연속 중복 호출은 60초 간격 정책(`WidgetSyncPolicy`)과 진행 중 플래그로 막고, 실패하면 기존 로컬 캐시를 그대로 둡니다.
- **초기화** 버튼:
  - `이번 달 사용액 0으로 초기화` — 사용액만 0, 목표는 유지, 기준월을 현재 달로.
  - `임시 데이터로 되돌리기` — 위 기본(임시) 데이터로 복귀.

## 6. 구글 시트 CSV 연동 (선택)

구글 스프레드시트의 `위젯` 탭을 CSV로 내보낸 주소를 앱 아래 입력칸에 넣으면, **시트에서 불러오기**로 사용액·목표를 자동으로 채울 수 있습니다. **주소를 비워 두면 앱에서 입력한 값(처음엔 임시 데이터)을 그대로 씁니다.**

### 시트 구성 (예시)

`위젯` 탭, A1:D6

| | A | B | C | D |
|---|---|---|---|---|
| 1 | 카드 | 사용액 | 목표 | 남은금액 |
| 2 | 우리카드 | 180000 | 300000 | `=MAX(0,C2-B2)` |
| 3 | 롯데카드 | 400000 | 400000 | `=MAX(0,C3-B3)` |
| 4 | 하나카드 | 220000 | 500000 | `=MAX(0,C4-B4)` |
| 5 | 합계 | `=SUM(B2:B4)` | `=SUM(C2:C4)` | `=MAX(0,C5-B5)` |
| 6 | 기준월 | 2026-12 | | |

- CSV의 `우리` / `롯데` / `하나`가 들어간 행의 **2번째 칸=사용액, 3번째 칸=목표**를 읽습니다. 카드 이름 뒤에 마스킹 표기 등이 붙어도 키워드만 맞으면 됩니다.
- `기준월` 행의 2번째 칸은 위젯 헤더의 기준월로 쓰입니다.
- 헤더 행(`카드, 사용액, …`)과 `합계` 행은 자동으로 건너뜁니다.

### CSV 주소 얻는 방법 (둘 중 하나)

**방법 A — 웹에 게시(탭 하나만 CSV로 공개, 추천)**

1. 스프레드시트 → **파일 → 공유 → 웹에 게시**
2. 링크 탭에서 `위젯` 탭을 고르고 형식을 **쉼표로 구분된 값(.csv)** 으로 선택 → **게시**
3. 나온 주소(`https://docs.google.com/spreadsheets/d/e/.../pub?gid=...&single=true&output=csv`)를 복사해 앱에 붙여넣기

**방법 B — 링크가 있는 모든 사용자(뷰어)로 공유 후 내보내기 주소**

```
https://docs.google.com/spreadsheets/d/YOUR_SHEET_ID/export?format=csv&gid=0
```

- `YOUR_SHEET_ID`: 시트 주소 `https://docs.google.com/spreadsheets/d/<여기>/edit`의 `<여기>` 값
- `gid`: `위젯` 탭의 시트 ID(탭 주소의 `#gid=` 숫자). 또는 탭 이름으로:
  `https://docs.google.com/spreadsheets/d/YOUR_SHEET_ID/gviz/tq?tqx=out:csv&sheet=위젯`

> **주의**: 방법 A·B 모두 **링크를 아는 사람이면 시트를 읽을 수 있게** 됩니다(편집은 불가). 민감한 내용이 있으면 시트를 비공개로 두고 이 기능을 쓰지 말고 앱에서 직접 입력하세요. `https://` 주소만 받습니다.

### 동작

1. 앱 아래 **구글 시트 연동** 칸에 CSV 주소를 붙여넣고 **주소 저장**.
2. **시트에서 불러오기** → 성공하면 카드 값·목표·기준월이 저장되고 출처 표시가 `시트`로 바뀌며 위젯이 바로 갱신됩니다. 아래에 `마지막 동기화: yyyy-MM-dd HH:mm`이 표시됩니다.
3. 실패하면 이유를 보여 줍니다: `HTTP 401/403`(비공개), `시트가 비공개인 것 같아요`(로그인 페이지), `카드 행을 찾지 못했어요`(다른 탭/잘못된 주소).
4. 시트에서 불러온 뒤 앱에서 손으로 고치면 출처가 `직접 입력`으로 바뀝니다.

## 7. 파일 구성

```
.
├── .github/workflows/build-apk.yml     # GitHub Actions: APK 자동 빌드·아티팩트 업로드
├── .gitignore
├── README.md
├── build.gradle                        # 루트 (AGP 8.5.2)
├── settings.gradle
├── gradle.properties
├── updates                           # 자동 업데이트 배포 파일 (v1.5.2)
│   ├── version.json                  # 최신 versionCode·versionName·apkUrl·notes
│   └── card-widget-latest.apk        # 최신 debug APK (version.json의 apkUrl이 가리키는 파일)
├── docs                              # 작업 이력·시트 연동 규격·Apps Script
│   ├── Code.gs                       # Apps Script 웹앱 v1.4 (설정·위젯·사용내역 탭, add/set/save_config)
│   ├── v1.4-sheet-sync.md            # API·시트 구조·오류 코드·배포 순서
│   ├── v1.4-design.md                # v1.4 설계·마이그레이션·위젯·검증 이력
│   ├── v1.5-design.md                # v1.5.0 심플 메인 + 설정 화면 분리 설계·검증 이력
│   ├── v1.5.1-inapp-updater.md       # v1.5.1 인앱 자동 설치 설계·검증 이력
│   └── v1.5.2-main-dashboard.md      # v1.5.2 메인 현황판·아이콘 헤더·위젯 자동 동기화 설계·검증 이력
└── app
    ├── build.gradle                    # compileSdk 34 / minSdk 26 / Java 17, 외부 의존성 없음(테스트용 JUnit만)
    ├── proguard-rules.pro
    └── src
        ├── main
        │   ├── AndroidManifest.xml     # INTERNET·REQUEST_INSTALL_PACKAGES 권한, MainActivity(LAUNCHER), SettingsActivity, ApkFileProvider(provider), CardWidgetProvider
        │   ├── java/com/jiwon/cardwidget
        │   │   ├── CardItem.java       # (순수 자바) 카드 한 장 모델(key·name·match·goal·spent) + JSON 목록 저장 (v1.4)
        │   │   ├── CardRules.java      # (순수 자바) 카드 추가·검증·키 생성·집계 키워드 자동값 (v1.4)
        │   │   ├── CardStore.java      # SharedPreferences: cards_v2 동적 목록 + v1.3.2 자동 마이그레이션 + 서버/CSV 반영
        │   │   ├── CardPlan.java       # (순수 자바) 쿠팡 추천 순서·추천 카드·문구·진행률·위젯 표시 구간 (v1.4)
        │   │   ├── MainScreenModel.java # (순수 자바) v1.5.2 메인 화면 계산 — 히어로·카드별 현황(남은 금액/달성완료)·하단 바·배너 문구
        │   │   ├── WidgetSyncPolicy.java   # (순수 자바) v1.5.2 위젯 30분 자동 시트 동기화 정책(서버 모드·60초 중복 방지) — 단위 테스트 대상
        │   │   ├── UpdateInfo.java     # (순수 자바) version.json 파싱·versionCode 비교·오류 안내 — 단위 테스트 대상 (v1.3.2)
        │   │   ├── UpdateDownloader.java   # (순수 자바) 인앱 APK HTTPS 스트리밍 다운로드·리다이렉트·최소 크기·ZIP 매직 검증·진행률 (v1.5.1)
        │   │   ├── ApkProviderPaths.java   # (순수 자바) apkprovider authority·URI·고정 경로(cache/updates)·경로 이탈 방지 — 단위 테스트 대상 (v1.5.1)
        │   │   ├── ApkFileProvider.java    # (Android) 읽기 전용 ContentProvider — content:// APK를 설치 화면에 제공 (v1.5.1)
        │   │   ├── ServerSync.java     # (순수 자바) Apps Script 요청/응답 JSON 파싱 · save_config (v1.4)
        │   │   ├── CardWidgetProvider.java # AppWidgetProvider: 히어로형 위젯 + 동적 카드 1~6장 + 컴팩트 자동 전환 + 30분 자동 시트 동기화(v1.5.2)
        │   │   ├── CardBaseActivity.java # v1.5 공통 기반: Apps Script 동기화(add/set/save_config)·헬퍼
        │   │   ├── MainActivity.java   # v1.5.2 메인: 고정 헤더(아이콘 3개) · 업데이트 배너/점 배지 · 히어로 · 읽기 전용 현황 · 고정 하단 바
        │   │   ├── UpdateFlow.java     # (Android) v1.5.2 메인·설정 공통 업데이트 흐름(버전 확인 → 인앱 다운로드 → 권한 확인/복귀 후 설치)
        │   │   └── SettingsActivity.java # v1.5 설정: 카드 관리·전환 카드·위젯 스타일·시트/서버 연결·초기화·업데이트
        │   └── res
        │       ├── drawable/           # 위젯·카드 둥근 배경, 진행률 바, 알약, 헤더 아이콘(ic_refresh·ic_update·ic_settings), 빨간 점, 업데이트 배너
        │       ├── layout/
        │       │   ├── widget_card.xml           # 홈화면 위젯(4×2) — 행 슬롯 6개
        │       │   ├── widget_card_compact.xml   # 2×2 컴팩트 — 행 슬롯 6개
        │       │   ├── activity_main.xml         # v1.5.2 메인 화면 (고정 헤더/하단 바 + 가운데 스크롤: 배너·히어로·현황)
        │       │   ├── activity_settings.xml     # v1.5 설정 화면 (세 묶음: 카드 관리 · 전환/스타일 · 시트/앱)
        │       │   ├── item_card_editor.xml      # v1.5.2 카드 1장 현황 블록(카드명·남은 금액/달성완료·사용액/목표액·진행률 바)
        │       │   ├── item_card_manager.xml     # 카드 관리 한 줄(▲▼·수정·삭제) (v1.4)
        │       │   └── dialog_card_edit.xml      # 카드 추가·수정 대화상자 (v1.4)
        │       ├── mipmap-anydpi-v26/ic_launcher.xml
        │       ├── values/                 # strings.xml, colors.xml, styles.xml
        │       └── xml/card_widget_info.xml# 4×2, 리사이즈, updatePeriodMillis 1800000
        └── test/java/com/jiwon/cardwidget
            ├── CardPlanTest.java       # 추천 순서·문구·동적 카드 수·표시 구간 단위 테스트
            ├── CardRulesTest.java      # 카드 규칙·검증·키 생성 단위 테스트 (v1.4)
            ├── CardItemTest.java       # 카드 모델·JSON 저장 단위 테스트 (v1.4)
            ├── MainScreenModelTest.java # v1.5.2 메인 히어로·카드별 현황·남은 금액/달성완료·하단 바·배너 문구 단위 테스트
            ├── WidgetSyncPolicyTest.java # v1.5.2 위젯 자동 동기화 정책(서버 모드·60초 중복 방지) 단위 테스트
            ├── ServerSyncTest.java     # Apps Script 응답·save_config·오류 문구 단위 테스트
            ├── UpdateInfoTest.java     # version.json 파싱·버전 비교·오류 JSON 단위 테스트 (v1.3.2)
            ├── ApkProviderPathsTest.java # apkprovider URI·경로 화이트리스트·경로 이탈 차단 단위 테스트 (v1.5.1)
            └── UpdateDownloaderTest.java # 로컬 HTTP 스텁 서버로 인앱 다운로더 단위 테스트 (v1.5.1)
```

## 8. 빌드 설정 요약

| 항목 | 값 |
|---|---|
| Android Gradle Plugin | 8.5.2 |
| Gradle | 8.7 |
| JDK | 17 |
| compileSdk / targetSdk / minSdk | 34 / 34 / 26 |
| 외부 의존성 | 없음 (AndroidX·Google Play Services 미사용) · 단위 테스트용 `junit:junit:4.13.2`만 `testImplementation`(APK 미포함) |
| 권한 | `INTERNET` (구글 시트 CSV·실시간 서버·위젯 자동 동기화·업데이트 확인·APK 다운로드용) · `REQUEST_INSTALL_PACKAGES` (v1.5.1 인앱 자동 설치용) |

## 9. v1.1 변경 사항 — 투명 글래스 스타일 · 스타일 설정 · 업데이트 확인

- **반투명 글래스 위젯** (세로 리스트형):
  - 둥근 24dp 배경은 루트 `FrameLayout` 맨 뒤 `ImageView(widget_bg)`가 담당하고, 투명도는 `setImageAlpha(0~255)`로 조절합니다. (벡터 도형이라 리사이즈해도 모서리가 깨지지 않음)
  - 카드 3행: 카드명 13sp bold · `사용액 / 목표` 11.5sp · 반투명 알약 상태 뱃지(남은 금액 앰버 / 달성 에메랄드) · **7dp 캡슐형 게이지 바**(우리 `#60A5FA` · 롯데 `#A78BFA` · 하나 `#C084FC`, 달성 시 `#34D399`).
  - 합계 행: 1dp 구분선 + `합계` · 금액 · 상태 뱃지 + **8dp 화이트 게이지 바**(달성 시 에메랄드).
- **앱의 `위젯 스타일` 섹션** — 누르면 즉시 `SharedPreferences`에 저장되고 홈화면 위젯이 바로 다시 그려집니다.
  - 테마: `다크 글래스`(기본, 화이트 글자) / `라이트 글래스`(다크 글자)
  - 투명도 프리셋: `완전 투명(0%)` / `은은(35%)` / `기본(55%)` / `진하게(80%)`
  - 저장 키: `widget_alpha`(int 0~100, 기본 55), `widget_theme`(`"dark"`/`"light"`, 기본 `"dark"`)
- **버전 표시 · 업데이트 확인**: 앱 하단에 `v1.1 (build 2)` 표시, `업데이트 확인` 버튼은 GitHub Releases API(`https://api.github.com/repos/picklejiwon/Pickle/releases/latest`)를 확인해 더 높은 버전이 있으면 안내 대화상자를 띄우고 `Intent.ACTION_VIEW`로 브라우저에서 릴리스 페이지를 엽니다. 릴리스가 없으면 `최신 버전이에요 (v1.1)` 토스트로 끝납니다. **추가 권한 없음 — `INTERNET`만 그대로 사용.** (v1.3.2부터는 Releases 대신 `main` 브랜치의 `updates/version.json`을 확인합니다 — 13번 참고)
- **버전**: `versionCode 2` · `versionName "1.1"` · 같은 `applicationId "com.jiwon.cardwidget"` · 같은 debug 서명 키 → v1.0 위에 그대로 덮어 설치하면 저장 데이터·위젯 배치가 유지됩니다.

## 10. v1.2 변경 사항 — 시안 3 · 큰 히어로 강조형 + 쿠팡 추천 순환

### 쿠팡 결제 추천 순서 (신규 기능)
- 순서: **우리카드(목표 30만) → 롯데카드(40만) → 하나카드(50만) → 3장 전부 달성 시 전환 카드**
- **지금 쿠팡 결제 카드** = 순서대로 보았을 때 첫 번째 미달성 카드. 3장을 모두 달성하면 앱에서 정한 **전환 카드**(기본값 `쿠팡와우카드`)가 된다.
- 이 로직은 Android에 의존하지 않는 순수 자바 클래스 `CardPlan.java`에 모아 두었고, 위젯과 앱 요약 카드가 같은 결과를 그대로 쓴다. (`CardPlanTest` 단위 테스트 12건 → v1.3에서 17건)

### 위젯 v1.2 — 시안 3 · 큰 히어로 강조형 (`widget_card.xml`, `CardWidgetProvider.java`)
- **히어로 섹션 (위쪽)**
  - 좌상단 라벨 `지금 쿠팡 결제 카드`, 우상단 알약 `{N}순위 진행중`(파랑 `#409AFD`) / `전부 달성`(초록 `#10B981`)
  - 큰 카드명 26sp bold (첫 미달성 카드명, 전부 달성 시 전환 카드명 — 길면 자동 축소 14~26sp, 그래도 길면 말줄임)
  - 보조 문구 `12만 원 더 쓰면 달성` (만 원 단위, 1만 원 미만은 `5,000원 더 쓰면 달성`) / 전부 달성 시 `실적 전부 달성`
  - 굵은 히어로 진행률 바 9dp: 미달성 파랑 `#4EA8FF` → 전부 달성 초록 `#3AD698` 100%
- **구분선** 1dp 반투명 (`#24FFFFFF` / 라이트 `#14000000`)
- **전체 순서 목록 (아래쪽)**
  - 소제목 `전체 순서 · 전환: {전환카드명}`
  - 3줄: `{순번}. {카드명}` (76dp) | 게이지 바 5dp | `{사용} / {목표}만` (예: `18 / 30만`) | 상태 `추천`(파랑) / `달성`(초록) / `대기`(그레이)
  - 상태 규칙: 달성한 카드 `달성` · 첫 미달성 카드 `추천` · 나머지 미달성 카드 `대기`
  - 막대 색: 추천 파랑 · 달성 초록 · 대기 그레이. 미달성 카드는 진행률이 99%를 넘지 않게 잘라 막대가 꽉 찬 것처럼 보이지 않게 함
- **전부 달성 상태 강조**: 히어로 패널 뒤에 은은한 초록 틴트 + 초록 테두리(`bg_hero_done_dark` / `bg_hero_done_light`, 14dp 라운드)가 켜지고, 라벨·카드명·보조 문구·알약·바·목록 상태가 모두 초록 계열로 바뀐다.
- **기존 v1.1 유지**: 둥근 24dp 글래스 배경(`widget_bg` + `setImageAlpha`로 투명도 0/35/55/80%), 다크/라이트 글래스 테마, 위젯 탭 → MainActivity(열리면서 `onResume`에서 새로고침 + 위젯 즉시 갱신).
- 위젯 크기 힌트: `minHeight 170dp` · `minResizeHeight 160dp` (히어로 + 3줄이 들어갈 높이), 4×2.

### 앱 (`MainActivity`) 반영
- 상단 히어로 요약 카드: `지금 쿠팡 결제 카드` 라벨 + 순위 알약(파랑/초록) + 큰 추천 카드명 + `12만 원 더 쓰면 달성` + 진행률 바(파랑→초록) + `전환 규칙: 우리카드 → 롯데카드 → 하나카드 → 쿠팡와우카드` + `전체 사용 … / 목표 …`
- **달성 후 전환 카드** 입력칸/저장 버튼 신규: 이름을 바꾸면 `SharedPreferences`의 `transition_card` 키에 저장되고 위젯 `전체 순서 · 전환:` 표시·전부 달성 히어로·앱 요약에 즉시 반영. 기본값 `쿠팡와우카드`, 최대 20자.
- 기존 `+1만 / +3만 / +5만 / +10만`, 직접 입력, 위젯 스타일(테마·투명도), 구글 시트 CSV, 초기화, `업데이트 확인`, 하단 `v1.2 (build 3)` 표시 유지.

### 버전 · 호환
- `versionCode 3` · `versionName "1.2"` · 같은 `applicationId "com.jiwon.cardwidget"` · 같은 debug 서명 키 → v1.1 위에 덮어 설치하면 저장 데이터·위젯 배치 유지.
- 권한 변경 없음(`android.permission.INTERNET`만), `AndroidManifest.xml` 무변경.
- v1.1에서만 쓰이던 위젯 드로어블(카드별 색 바, 반투명 뱃지, `bg_pill_hero`)은 정리하고 v1.2용 드로어블을 추가했다.

## 11. v1.3 변경 사항 — Apps Script 실시간 양방향 연동 + 2×2 컴팩트 자동 전환

### 1) Google Apps Script 웹앱 실시간 양방향 연동 (`ServerSync.java`, `CardStore.java`, `MainActivity.java`)
- 구글 시트는 **비공개로 둔 채**, Apps Script 웹앱 주소(`https://script.google.com/macros/s/.../exec`)와 보안 토큰만으로 위젯 앱과 양방향 동기화합니다.
- 서버 API 규격 (시트의 Apps Script 프로젝트에 웹앱으로 배포한 `Code.gs`):

| 요청 | 형식 | 내용 |
|---|---|---|
| GET | `{webAppUrl}?token={token}` | 최신 상태 JSON: `{"ok":true,"month":"2026-12","updatedAt":"...","transitionCard":"쿠팡와우카드","cards":[{"key":"woori","name":"우리카드","used":180000,"goal":300000}, ...]}` |
| POST | `{webAppUrl}` · `Content-Type: application/json` | 추가: `{"token":"...","action":"add","cardKey":"woori","amount":10000,"note":"위젯 앱 입력"}` · 정정: `{"token":"...","action":"set","cardKey":"woori","amount":250000,"note":"위젯 앱 입력"}` → 응답은 GET과 같은 최신 상태 JSON |

- **POST 302 리다이렉트 처리**: Apps Script는 POST에 HTTP 302를 돌려주고, 그 목적지(`Location`)에 GET으로 다시 요청해야 결과 JSON 본문을 줍니다. `CardStore.postServerAction()`은 리다이렉트를 직접 따라가며 301/302/303은 GET으로 전환하고(본문 JSON은 유지), 307/308은 POST를 유지합니다. (`setInstanceFollowRedirects(false)` + 최대 7홉)
- **앱 화면 「실시간 서버 연동 (Apps Script)」 섹션**:
  - `웹앱 URL` 입력칸 · `보안 토큰` 입력칸(기본 `textPassword` 마스킹, `표시`/`숨기기` 토글로 확인 가능)
  - `저장 · 동기화` 버튼 · `지금 동기화` 버튼 · 상태 텍스트(`연결 안 됨 · 로컬 모드` / `동기화 중…` / `연결됨 · 아직 동기화 전` / `동기화 완료 16:58` / `오류: ...`)
- **양방향 자동 반영**:
  - URL+토큰이 저장돼 있으면 앱을 열 때(`onResume`) · 위젯 탭으로 앱이 열릴 때 백그라운드 스레드에서 `GET` 동기화 → 성공 시 로컬 `CardStore`(사용액·목표·기준월) 갱신 → 앱 화면·홈화면 위젯 즉시 업데이트.
  - `+1만/+3만/+5만/+10만` 버튼은 로컬 즉시 반영 후 백그라운드 `POST add`, 직접 금액 입력 저장은 로컬 즉시 반영 후 백그라운드 `POST set` → 응답으로 받은 최신 상태 JSON으로 다시 맞춥니다.
  - 요청은 단일 백그라운드 실행기로 직렬 처리해 빠르게 연달아 눌러도 보낸 순서대로 반영됩니다.
  - URL이 비어 있으면 기존처럼 **100% 로컬 모드**로 동작합니다.
- **저장 키(v1.3 추가)**: `server_url`, `server_token`, `server_last_sync`, `server_last_error`. 데이터 출처가 서버 동기화면 앱 헤더에 `실시간 서버`로 표시됩니다(`SOURCE_SERVER = "server"`).
- **주의**: 보안 토큰은 앱 전용 `SharedPreferences`(MODE_PRIVATE)에 저장됩니다. 토큰을 아는 사람은 시트를 읽고 쓸 수 있으니 외부에 공유하지 마세요. 서버가 돌려주는 `transitionCard`는 고정값이므로 앱에서 정한 「달성 후 전환 카드」 이름은 덮어쓰지 않습니다.
- 서버 응답 JSON 해석은 Android 의존 없는 순수 자바 `ServerSync.java`의 작은 JSON 파서로 처리하며, `ok:false` 오류 코드(`unauthorized` · `sheet_not_found` · `invalid_card` · `invalid_action` · `zero_amount`)를 한글 문구로 바꿔 상태 표시에 보여 줍니다. (`ServerSyncTest` 단위 테스트 15건)

### 2) 위젯을 2×2까지 자유롭게 리사이즈 + 컴팩트 자동 전환 (`widget_card_compact.xml`, `CardWidgetProvider.java`)
- `res/xml/card_widget_info.xml`: `minResizeWidth 110dp` · `minResizeHeight 140dp` · `resizeMode="horizontal|vertical"` — 기본 4×2에서 손가락으로 가로 2칸(2×2)까지 줄일 수 있습니다. 위젯은 목록에 **하나**만 보입니다.
- `CardWidgetProvider.onAppWidgetOptionsChanged()` 구현: 위젯 옵션 `OPTION_APPWIDGET_MIN_WIDTH`가 **230dp 미만**이면 컴팩트 레이아웃(`widget_card_compact.xml`), 이상이면 기존 v1.2 4×2 레이아웃(`widget_card.xml`)으로 즉시 다시 그립니다. 앱에서 데이터·스타일을 바꿀 때도 위젯마다 현재 폭을 읽어 각각 맞는 레이아웃으로 갱신합니다.
- 디자인 톤은 v1.2와 동일(둥근 글래스 배경·투명도 `widget_alpha`·다크/라이트 테마·히어로·구분선·3줄 목록·전부 달성 초록 틴트/테두리). 좁은 폭에서는 글자·여백만 줄입니다:
  - 라벨 `지금 쿠팡` (넓을 땐 `지금 쿠팡 결제 카드`) · 알약 `1순위` / `완료` (넓을 땐 `1순위 진행중` / `전부 달성`)
  - 큰 카드명 `우리카드` / 전부 달성 시 `쿠팡와우카드` (autoSize 14~22sp, 넓을 땐 26sp) + 보조 문구 `12만 남음` / `전부 달성` (카드명 아래 작은 글씨)
  - 히어로 바(미달성 파랑 / 전부 달성 초록 100%) · 구분선 · 소제목 `전환: 쿠팡와우카드`
  - 목록 3줄: `우리` | 게이지 바 5dp | `18/30만` | `추천`/`달성`/`대기` (추천 파랑 · 달성 초록 · 대기 그레이, 금액도 상태 색)
  - **130dp 미만**으로 더 좁아지면 목록의 상태 글자만 숨기고 바·금액 색으로 구분합니다.
- 두 레이아웃은 뷰 id가 100% 같아 `CardWidgetProvider` 코드 한 벌이 그대로 채웁니다.

### 버전 · 호환
- `versionCode 4` · `versionName "1.3"` · 같은 `applicationId "com.jiwon.cardwidget"` · 같은 debug 서명 키 → v1.2 위에 덮어 설치하면 저장 데이터·위젯 배치 유지.
- 권한 변경 없음(`android.permission.INTERNET`만), 새 컴포넌트(리시버 등) 추가 없음 — `AndroidManifest.xml`은 v1.2와 동일.
- 하단 버전 표시 `v1.3 (build 4)`, `업데이트 확인`, 투명도/테마, `달성 후 전환 카드`, 구글 시트 CSV 연동 등 기존 기능 모두 유지.

## 12. v1.3.1 변경 사항 — 만 원 단위 소수 첫째 자리 표시 (`17.3만`)

- `CardPlan.manNumber()`를 **0.1만(1,000원) 단위 반올림**으로 변경했습니다. 위젯·앱에서 만 원 단위로 금액을 표시하는 모든 곳(`heroSubText` · `miniRemainText` · `miniAmountText` · `rowAmountText`)이 이 헬퍼를 쓰므로 함께 반영됩니다.
  - 정확히 1만 원 배수: `180,000` → `18` · `300,000` → `30` · `0` → `0` (`.0` 생략) — **v1.3.2부터 항상 `.0`을 표시(`18.0`, `30.0`, `0.0`) — 13번 참고**
  - 천 원 단위 포함: `173,000` → `17.3` · `127,000` → `12.7` · `185,500` → `18.6` → 예) `17.3 / 30만`, `12.7만 원 더 쓰면 달성`, `12.7만 남음`
  - 1만 원 미만 **잔여 금액**(더 쓰면 달성 / 남음)은 기존처럼 원 단위 표시: `5,000원 더 쓰면 달성`, `5,000원 남음` (목록의 사용액이 5,000원이면 `0.5 / 30만`)
- `CardPlanTest`에 `173,000 → 17.3` · `180,000 → 18` · `127,000 → 12.7` · `5,000 → 0.5` · `0 → 0` 및 문구 케이스 테스트를 추가했습니다.

### 버전 · 호환
- `versionCode 5` · `versionName "1.3.1"` · 같은 `applicationId "com.jiwon.cardwidget"` · 같은 debug 서명 키 → v1.3 위에 덮어 설치하면 저장 데이터·위젯 배치 유지.
- 권한 변경 없음(`android.permission.INTERNET`만), `AndroidManifest.xml` 무변경.
- 하단 버전 표시 `v1.3.1 (build 5)`.

## 13. v1.3.2 변경 사항 — 항상 소수 첫째 자리 표시 (`18.0만`) + `version.json` 자동 업데이트 전환

### 1) 만 원 단위 금액을 항상 소수점 첫째 자리까지 표시 (`CardPlan.manNumber`)
- `.0` 생략을 없앴습니다 — `180,000 → 18.0` · `300,000 → 30.0` · `400,000 → 40.0` · `120,000 → 12.0` · `173,000 → 17.3` · `0 → 0.0` · `5,000 → 0.5` · 음수 → `0.0`
- 예) `18.0 / 30.0만`, `12.0만 원 더 쓰면 달성`, `12.0만 남음`, `17.3/30.0만`, `0.0/30.0만`
- 1만 원 미만 **잔여 금액**(더 쓰면 달성 / 남음)은 기존대로 원 단위: `5,000원 더 쓰면 달성`, `5,000원 남음`
- `CardPlanTest` 기대값을 전부 `.0` 포함 형태로 갱신하고 `v132_phrases_alwaysShowOneDecimal` 테스트를 추가했습니다.

### 2) `version.json` 자동 업데이트 전환

GitHub Releases API(`/releases/latest`)는 403 권한 문제로 자동 업로드가 막혀, **`main` 브랜치의 `updates/version.json`을 확인하는 방식**으로 바뀌었습니다.

- **업데이트 확인 주소**: `https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/version.json` (GET, 캐시 방지용 `?t={타임스탬프}` 쿼리를 붙입니다). 추가 권한 없음 — `INTERNET`만 그대로 사용.
- **`updates/version.json` 형식**:
  ```json
  {
    "versionCode": 6,
    "versionName": "1.3.2",
    "apkUrl": "https://raw.githubusercontent.com/picklejiwon/Pickle/main/updates/card-widget-latest.apk",
    "notes": "변경 요약"
  }
  ```
- **비교 로직**: 원격 `versionCode > BuildConfig.VERSION_CODE`이면 새 버전 다이얼로그에 `v{versionName}` · `notes`를 보여 주고, **[다운로드]** 버튼을 누르면 `Intent.ACTION_VIEW`로 `apkUrl`을 엽니다. 같거나 낮으면 `최신 버전이에요 (v1.3.2)` 토스트.
- **오류 처리**: `version.json` 404·네트워크 오류·깨진 JSON·버전 누락·잘못된 `apkUrl`이면 친절한 한글 안내 문구만 표시하고 크래시 없이 끝납니다.
- **새 순수 자바 헬퍼 `UpdateInfo.java`**: version.json 파싱·`versionCode` 비교·오류 문구를 담당(`UpdateInfoTest` 단위 테스트).
- **새 파일 `updates/`**: `version.json`(현재 `versionCode 6` · `versionName "1.3.2"`)과 `card-widget-latest.apk`(최신 debug APK). `.gitignore`의 `*.apk` 예외로 `updates/card-widget-latest.apk`는 푸시 대상입니다.

### 버전 · 호환
- `versionCode 6` · `versionName "1.3.2"` · 같은 `applicationId "com.jiwon.cardwidget"` · 같은 debug 서명 키 → v1.3.1 위에 덮어 설치하면 저장 데이터·위젯 배치 유지.
- 권한 변경 없음(`android.permission.INTERNET`만), `AndroidManifest.xml` 무변경.
- 하단 버전 표시 `v1.3.2 (build 6)`.

## 14. v1.4.0 변경 사항 — 카드 편집(1~6장) + 시트 `설정` 탭 양방향 연동

### 1) 앱 안 카드 관리 (`MainActivity`, `CardItem`, `CardRules`)
- **카드 관리** 섹션: 카드 **추가**(최대 6장) · **삭제**(최소 1장 유지) · **이름** · **목표금액** · **집계 키워드** · 순서 **▲▼** 변경. 전환 카드 이름은 기존 입력칸에서 바꾸며 서버 모드면 시트에도 저장됩니다.
- 카드 데이터는 `card_widget_prefs` 의 새 키 **`cards_v2`**(JSON 배열, 순서 유지)에 저장합니다. 예)
  `[{"key":"woori","name":"우리카드","match":"우리","goal":300000,"spent":180000}, ...]`
- **v1.3.2 자동 마이그레이션**: `cards_v2` 가 없으면 예전 `spent_0..2`·`target_0..2` 를 읽어 우리·롯데·하나 3장으로 한 번 옮겨 저장합니다. 기본값(180,000 / 400,000 / 220,000 · 목표 300,000 / 400,000 / 500,000)은 v1.3.2와 같고, 레거시 키는 지우지 않습니다.
- 새 카드 키는 `c` + 36진수 시드(예: `cmf3k2ab`)로 만들고, 집계 키워드는 비우면 이름에서 `카드` 를 뗀 값(`우리카드→우리`)을 자동으로 씁니다.
- 검증 규칙(`CardRules.validateCards` — 서버 `Code.gs` 와 동일): 카드 1~6장, 이름 1~20자, 목표 1~9,999,999,999원, 집계 키워드 1~20자·이름 안에 포함·`* ? ~ "` 금지·카드끼리 겹침 금지.

### 2) 동적 카드 위젯 (`CardWidgetProvider`, `widget_card*.xml`)
- 두 레이아웃에 카드 행 슬롯 6개(`w_row1`~`w_row6`)를 두고, 카드 수만큼만 보여 줍니다.
- **위젯 높이**(`OPTION_APPWIDGET_MIN_HEIGHT`)로 표시 칸 수를 계산합니다 — 4×2(≈170dp) 3줄, 2×2(≈140dp) 3줄, 세로로 늘리면 최대 6줄.
- 카드가 표시 칸보다 많으면 **추천 카드가 목록에서 밀리지 않도록** 보여 줄 구간을 옮기고(`CardPlan.windowStart`), 소제목에 `전체 순서(6장 중 3장) · 전환: …` / `전환: … · 외 3장` 을 붙입니다. 히어로·알약·진행률은 전체 카드 기준입니다.

### 3) Apps Script v1.4 (`docs/Code.gs`) — `설정` 탭 + `save_config`
- 시트에 **`설정` 탭**(`key | name | match | goal | order` + `transitionCard`)이 없으면 기본 3장 + `쿠팡와우카드` 로 자동 생성합니다.
- 새 POST 액션 **`save_config`**: `{"token","action":"save_config","transitionCard","cards":[{"key","name","match","goal"},…]}` → 검증 → `설정` 탭 재작성 → `위젯` 탭(카드 행·`SUMIF` 수식·합계·우선순위) 재작성 → `사용내역` `B2:B1000` 드롭다운(ONE_OF_LIST) 갱신 → 최신 상태 JSON 반환.
- GET 응답에 `apiVersion:2` · `maxCards:6` · 카드별 `match` 추가(v1.0 필드는 그대로). `buildState` 의 사용액 합산은 `사용내역` 카드 텍스트에서 `match` 부분 일치로 동적화했습니다.
- 기존 `add`/`set` 액션·요청 형식은 그대로이며, `cardKey` 로 동적 카드 키를 받습니다. `set` 은 현재 합계와의 차이(±)를 `정정` 행으로 추가합니다.
- 보안: `var TOKEN = 'YOUR_SECRET_TOKEN';` 플레이스홀더 그대로면 모든 요청이 거부됩니다. 실제 토큰·시트 ID·이메일은 저장소에 없습니다.
- 규격·오류 코드·배포 순서: [`docs/v1.4-sheet-sync.md`](docs/v1.4-sheet-sync.md) · 설계/이력: [`docs/v1.4-design.md`](docs/v1.4-design.md)

### 4) 버전 · 검증
- `versionCode 7` · `versionName "1.4.0"` · 같은 `applicationId` · 같은 debug 서명 키 → 기존 앱 위에 덮어 설치하면 저장 데이터·위젯 배치 유지(첫 실행 시 자동 마이그레이션).
- 단위 테스트 **76개** — `CardItemTest`·`CardRulesTest` 신규, `CardPlanTest`·`ServerSyncTest` 확장. `ci/build-apk.yml` 에 `gradle testDebugUnitTest` 단계를 추가했습니다.
- `updates/version.json` → `versionCode 7`, `1.4.0`, `updates/card-widget-latest.apk` 도 이 버전 빌드로 교체합니다.

## 15. v1.5.0 변경 사항 — 심플 메인 + ⚙️ 설정 화면 분리 (시안 A · 초심플 빠른 입력형)

사용자가 고른 **시안 A(초심플 빠른 입력형)**: 메인 화면은 히어로와 카드별 빠른 입력만 남기고, 나머지 관리·설정은 모두 `⚙️ 설정` 화면으로 분리했습니다. (기존 저장 키·위젯·서버 규격 변경 없음 — 그대로 덮어 설치)

### 1) 메인 화면 (`MainActivity`, `activity_main.xml`, `item_card_editor.xml`, `dialog_amount_edit.xml`)
- **상단 바**: `카드 실적 현황판` + `새로고침` + `설정` 버튼
  - `새로고침` → 화면·위젯을 다시 그리고, 서버 모드면 GET 동기화(`동기화 중…` → 완료/오류 토스트), 로컬 모드면 `새로고침했어요.` 토스트
  - `설정` → `SettingsActivity` 열기
- **① 지금 쓸 1순위 카드 히어로**: `추천`(파랑) / `전부 달성`(초록) 배지 · 카드명 · `12.0만 원 더 쓰면 달성`(전부 달성 시 `실적 전부 달성`) · 진행률 바 · `18.0만 / 30.0만` 과 `60%` — 금액은 v1.3.2/v1.4.0 포맷(만 원 단위 소수 첫째 자리 고정, 반올림) 유지
- **② 카드별 빠른 입력**: 카드마다 카드명 · 상태 배지(`진행중` 파랑 / `달성 완료` 초록 / `대기` 그레이) · `사용액 / 목표액`(예: `17.3만 / 30.0만`) · 진행 바(추천 파랑 · 달성 초록 · 대기 그레이) · **`+1만` · `+5만` · `직접 수정`** 버튼만 남김
  - `+1만`(10,000원) · `+5만`(50,000원) → 로컬 즉시 저장 + 위젯 즉시 갱신 + 서버 모드면 `POST add`
  - `직접 수정` → 현재 누적 사용액이 채워진 입력 대화상자(`dialog_amount_edit.xml`, 숫자만) → 저장 시 로컬 저장 + `POST set`
- **메인에서 제거(→ 설정 화면으로 이동)**: 카드 관리(추가/삭제/수정/순서), 전환 카드, 위젯 테마·투명도, 구글 시트 CSV, Apps Script 서버 연결, 이번 달 초기화, 앱 업데이트 확인, 버전 표시
- `MainScreenModel`(순수 자바)이 히어로·빠른 입력 목록·직접 수정 파싱을 계산합니다. (`MainScreenModelTest` 14건)

### 2) 설정 화면 (`SettingsActivity`, `activity_settings.xml`, `AndroidManifest.xml`)
- 상단 `← 설정`(뒤로가기) + 세 묶음:
  - **카드 관리 (추가 · 삭제 · 순서)** — v1.4의 카드 추가·수정(이름·목표금액·집계 키워드)·삭제(최소 1장)·순서 ▲▼ 를 그대로 이동. 변경 시 위젯 즉시 갱신 + 서버 모드면 `save_config`
  - **전환 카드 & 위젯 스타일** — 달성 후 전환 카드 이름 저장(서버 모드면 `save_config`), 위젯 테마(다크/라이트 글래스)·투명도(0/35/55/80%) 즉시 적용
  - **시트 연결 & 앱 관리** — 구글 시트 CSV 주소 저장·불러오기, Apps Script 웹앱 URL·보안 토큰 저장 · 동기화 / `지금 동기화`(연결 테스트) · 상태 문구, 이번 달 사용액 초기화(0으로/임시 데이터), 앱 업데이트 확인(`updates/version.json`), 현재 버전 표시
- **상태 동기화**: `MainActivity`와 `SettingsActivity`가 `CardBaseActivity`(공통 기반)의 Apps Script 동기화(`add` · `set` · `save_config` · GET)와 위젯 갱신을 함께 씁니다.
  - 설정에서 바꾸고 `← 설정`으로 돌아오면 `MainActivity.onResume()`이 `refreshUi()` + `CardWidgetProvider.updateAllWidgets()`로 **메인 화면·위젯을 즉시 최신 상태로** 반영합니다.
  - 두 화면 모두 `onResume()`에서 서버 모드면 GET 동기화합니다.
- `AndroidManifest.xml`: `SettingsActivity`(`exported=false`, `parentActivityName=MainActivity`) 추가. 권한·위젯 변경 없음.

### 3) 버전 · 검증
- `app/build.gradle`: `versionCode 8` · `versionName "1.5.0"`
- `updates/version.json`: `versionCode 8` · `versionName "1.5.0"` · `notes` 갱신 (`apkUrl` 구조 유지, `updates/card-widget-latest.apk` 파일은 건드리지 않음 → 기존 서명 키로 별도 빌드·교체 필요)
- 단위 테스트 **90개 전체 통과** (`gradle testDebugUnitTest`: CardPlan 25 · ServerSync 20 · MainScreenModel 14 · UpdateInfo 12 · CardRules 12 · CardItem 7)
- `gradle lintDebug` **0 errors** (warning 11건 — 기존 유형: UnusedAttribute·ObsoleteSdkInt·TooManyViews·SetTextI18n)
- `gradle assembleDebug` 성공 (`app/build/outputs/apk/debug/app-debug.apk`, 약 112KB)
- 설계·검증 이력: [`docs/v1.5-design.md`](docs/v1.5-design.md)
- **실기기 확인 필요(자동화 불가)**: 메인에서 `+1만`/`+5만`/`직접 수정` 후 위젯 반영, `설정` 이동·`← 설정` 복귀 시 즉시 갱신, 설정 화면 스크롤 레이아웃

## 16. v1.5.1 변경 사항 — 인앱 자동 설치 (브라우저 없이 앱 안에서 내려받아 바로 설치)

`업데이트 확인` → 새 버전 다이얼로그 → **`다운로드 및 설치`**를 누르면 브라우저를 열지 않고, 앱 안에서 직접 새 APK를 내려받아 시스템 설치/업데이트 팝업을 바로 띄웁니다. 외부 라이브러리(AndroidX `FileProvider` 등)는 추가하지 않고 Android 표준 API만으로 만들었습니다.

### 1) 자체 `ContentProvider` — `ApkFileProvider` (AndroidX FileProvider 대체)
- `content://com.jiwon.cardwidget.apkprovider/updates/card-widget-latest.apk` → `getCacheDir()/updates/card-widget-latest.apk`
- `openFile(uri, "r")` → `ParcelFileDescriptor.MODE_READ_ONLY`, `getType()` → `application/vnd.android.package-archive` (`"r"` 외 모드는 `SecurityException`)
- `AndroidManifest.xml`: `<provider android:name=".ApkFileProvider" android:authorities="${applicationId}.apkprovider" android:exported="false" android:grantUriPermissions="true" />`
- 경로 검증은 순수 자바 헬퍼 `ApkProviderPaths`에 분리 — `/updates/{이름}` 형식 강제, 파일 이름 화이트리스트(영문/숫자·`. _ -`만, `.apk`만, `..` 금지), canonical path가 `cacheDir/updates` 바로 아래인지 확인해 경로 이탈·심볼릭 링크를 차단

### 2) 앱 안 다운로드 — `UpdateDownloader` + `SettingsActivity`
- `UpdateDownloader`(순수 자바, Android 의존 없음): `HttpURLConnection`으로 **https만 허용**하고 스트리밍 다운로드, 301/302/303/307/308 리다이렉트를 직접 따라감(최대 5홉, 매 홉 https 재확인), 비정상 상태 코드는 한글 안내(404·403·기타), **최소 크기 10KB + ZIP 매직(`PK\u0003\u0004`)** 검증
- 고정 목적지 덮어쓰기: 같은 폴더의 `card-widget-latest.apk.part`에 받아 검증을 통과하면 `Files.move(REPLACE_EXISTING …)`로 `card-widget-latest.apk`에 교체 — **`(1)` 파일을 만들지 않고**, 실패 시 기존 APK는 그대로 남김
- 다운로드 중에는 `업데이트 확인` 버튼이 비활성화되고 글자가 진행률로 바뀜: `내려받는 중… 45% (51KB / 112KB)` (전체 크기를 모르면 `내려받는 중… 51KB`)
- 실패 시 다이얼로그 `업데이트를 내려받지 못했어요` + 오류 안내 + **`브라우저로 열기`** 선택지(기존 `apkUrl`을 외부 브라우저로 여는 예전 방식)

### 3) 설치 권한 · 시스템 설치 팝업
- `AndroidManifest.xml`: `<uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />` 추가
- 다운로드 완료 후 Android 8.0(API 26)+ `getPackageManager().canRequestPackageInstalls()` 확인
  - **미허용(최초 1회)**: 안내 다이얼로그 `"최초 1회 '이 출처 허용'을 켜 주시면 바로 설치창이 떠요."` + `[설정 열기]` → `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES`(`package:com.jiwon.cardwidget`) 이동 → **설정에서 돌아오면(`onResume`) 대기 중인 APK 설치를 바로 이어서 띄움** (아직 꺼져 있으면 토스트로 한 번만 안내)
  - **허용**: `Intent(Intent.ACTION_VIEW)` + `setDataAndType(apkUri, "application/vnd.android.package-archive")` + `FLAG_GRANT_READ_URI_PERMISSION | FLAG_ACTIVITY_NEW_TASK` → 시스템 설치/업데이트 팝업
- 새 버전 다이얼로그 문구도 `[다운로드 및 설치]`·앱 내 설치 안내로 교체

### 4) 버전 · 검증
- `app/build.gradle`: `versionCode 9` · `versionName "1.5.1"`
- `updates/version.json`: `versionCode 9` · `versionName "1.5.1"` · `notes` 갱신 (`apkUrl` 유지, `updates/card-widget-latest.apk` 파일은 건드리지 않음 → 기존 서명 키로 별도 빌드·교체 필요)
- 단위 테스트 **121개 전체 통과** (v1.5.0 90개 + 신규 31개: `ApkProviderPathsTest` 13 · `UpdateDownloaderTest` 18 — 로컬 HTTP 스텁 서버로 실제 스트리밍 다운로드 검증)
- `gradle lintDebug` **0 errors** (warning 11건 — v1.5.0과 같은 기존 유형)
- `gradle assembleDebug --offline` 성공 (`app/build/outputs/apk/debug/app-debug.apk`, 123,728바이트 ≈ 121KB — `updates/`에 복사하지 않음)
- 설계·검증 이력: [`docs/v1.5.1-inapp-updater.md`](docs/v1.5.1-inapp-updater.md)
- **실기기 확인 필요(자동화 불가)**: 실제 GitHub raw HTTPS 다운로드·진행률 표시, system PackageInstaller의 `content://` APK 읽기·업데이트 팝업, 최초 1회 '이 출처 허용' 설정 왕복 후 자동 설치 팝업

## 17. v1.5.2 변경 사항 — 구글 시트 연동 현황판 + 아이콘 헤더 + 위젯 30분 자동 동기화

메인 화면의 직접 입력(`+1만` · `+5만` · `직접 수정`)을 없애고 구글 시트에서 동기화된 사용액을 보여 주는 읽기 전용 현황판으로 바꿨습니다. 상단 헤더와 하단 바는 고정되고 가운데만 스크롤됩니다.

### 1) 고정 헤더 + 벡터 아이콘 3개 (`activity_main.xml`, `ic_refresh.xml` · `ic_update.xml` · `ic_settings.xml`)
- 우측 상단 글자 버튼 → `ImageButton` 3개: `🔄 새로고침` · `⬇️ 업데이트` · `⚙️ 설정` (`contentDescription` = 새로고침 / 업데이트 / 설정, 원형 리플 배경 `bg_icon_button`)
- `MainActivity` 진입 시(`onCreate`, 1회) 백그라운드로 `updates/version.json` 자동 확인 → 새 버전이면 `⬇️` 모서리 **빨간 점 배지**(`update_dot`, `bg_dot_red`) + 스크롤 영역 최상단 **컴팩트 배너**(`update_banner`: `새 버전 vX.Y.Z 출시됨` + `[지금 업데이트]`, `bg_banner_update`)
- 배너/⬇️ 탭 → 설정 화면 없이 `MainActivity`에서 바로 인앱 다운로드·설치 시작. 아직 버전을 모르면 확인부터 하고, 새 버전이면 안내 대화상자를 띄움. 다운로드 중에는 배너 글자가 진행률(`내려받는 중… 45% …`)로 바뀜

### 2) 공통 업데이트 흐름 (`UpdateFlow.java` — 신규)
- v1.5.1 `SettingsActivity` 안에 있던 버전 확인 → `UpdateDownloader` 스트리밍 다운로드 → `canRequestPackageInstalls()` 확인 → '이 출처 허용' 설정 왕복 후 `onResume` 자동 재개 → `ApkFileProvider` `content://` 설치 팝업 → 실패/권한 대화상자를 `UpdateFlow`로 옮겨 **`MainActivity`와 `SettingsActivity`가 같은 코드**를 씀
- 화면별 표시(설정 화면 버튼 글자 · 메인 화면 배너/점)는 `UpdateFlow.Listener` 콜백으로 처리

### 3) 순수 구글 시트 연동 현황판 (`MainScreenModel`, `item_card_editor.xml`)
- 카드 줄: **카드명 · `사용액 / 목표액` · 남은 금액(달성 시 `달성완료`) · 진행률 바**만 표시 — 상태 배지·입력 버튼 제거
- 남은 금액: 1만 원 이상 `12.0만 남음`(소수 첫째 자리 고정), 1만 원 미만 `5,000원 남음`, 달성 시 `달성완료`

### 4) 달성 카드 흐릿하게 + 전부 달성 히어로 (`MainScreenModel.ACHIEVED_ALPHA = 0.32f`)
- 목표 달성(`achieved`) 카드: 회색 톤 글자·회색 진행 바 + `setAlpha(0.32f)`로 흐릿하게 → 미달성 카드가 선명히 돋보임
- 모든 카드를 달성하면 히어로가 초록색 `전부 달성` 배지 + 전환 카드 이름 + 전체 합계(`100%`, 초록 진행 바)로 표시되고, 아래 카드 목록은 전부 흐릿해짐

### 5) 가운데만 스크롤 + 하단 바 고정 (`CardStore`, `MainScreenModel.sheetSyncLabel`)
- 레이아웃: 고정 헤더 → `ScrollView`(`layout_weight=1`: 배너·기준월/출처·히어로·현황) → 고정 하단 바
- 하단 바 왼쪽 `마지막 시트 동기화: 2026-12-27 04:30`(Asia/Seoul, 기록 없으면 `아직 없음`) · 오른쪽 `v1.5.2`(`BuildConfig.VERSION_NAME`)
- `CardStore`의 `last_sync` 키를 CSV 불러오기(`applyCsv`)와 실시간 서버 동기화(`applyServerState`)가 함께 갱신

### 6) 위젯 30분 주기 자동 시트 동기화 (`CardWidgetProvider.onUpdate`, `WidgetSyncPolicy` — 신규)
- 서버 모드(`CardStore.isServerMode`)이고 웹앱 URL·토큰이 설정돼 있으면 `onUpdate`(30분 주기)에서 로컬 캐시로 먼저 즉시 그린 뒤, `goAsync()`로 백그라운드 스레드를 이어 받아 `CardStore.fetchServerStateForWidget`(8초 제한·최대 3홉) → `ServerSync.parseState` → `CardStore.applyServerState` → 위젯 다시 그림
- 연속 중복 호출 방지: `WidgetSyncPolicy`(최소 60초 간격, `widget_sync_last_attempt` 저장) + 진행 중 `AtomicBoolean`
- 실패하면 오류만 기록하고 **기존 로컬 캐시(카드·사용액)는 유지**

### 7) 버전 · 검증
- `app/build.gradle`: `versionCode 10` · `versionName "1.5.2"`
- `updates/version.json`: `versionCode 10` · `versionName "1.5.2"` · `notes` 갱신 (`apkUrl` 유지, `updates/card-widget-latest.apk` 파일은 건드리지 않음 → 기존 서명 키로 별도 빌드·교체 필요)
- 단위 테스트 **131개 전체 통과** (`MainScreenModelTest` 18 · `WidgetSyncPolicyTest` 6 등)
- `gradle lintDebug` **0 errors** (warning 11건 — v1.5.1과 같은 기존 유형)
- `gradle assembleDebug --offline` 성공 (`app/build/outputs/apk/debug/app-debug.apk`, versionCode 10 · versionName 1.5.2 — `updates/`에 복사하지 않음)
- 설계·검증 이력: [`docs/v1.5.2-main-dashboard.md`](docs/v1.5.2-main-dashboard.md)
- **실기기 확인 필요(자동화 불가)**: 벡터 아이콘 3개·빨간 점 배지·업데이트 배너 표시, 메인에서 배너/⬇️ 탭 → 인앱 다운로드·권한 왕복·설치 팝업, 위젯 30분 주기 자동 동기화(실제 Apps Script 응답), 달성 카드 흐림·전부 달성 초록 히어로, 하단 바 고정 스크롤
