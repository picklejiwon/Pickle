/**
 * 카드 실적 현황판 — Google Apps Script 웹앱 (v1.4)
 * =====================================================
 * 구글 스프레드시트에 붙여 넣어 웹앱으로 배포하면, 안드로이드 위젯 앱(v1.3 이상)이
 * 아래 API로 시트와 양방향 동기화합니다.
 *
 *   1) 시트 구성 (탭 3개)
 *      - '위젯'     : 카드별 사용액(SUMIF)·목표·남은금액·합계·기준월·우선순위 (자동 생성)
 *      - '사용내역' : 날짜 | 카드 | 가맹점/내역 | 금액 | 비고 (앱 add/set 이 한 줄씩 추가)
 *      - '설정'     : key | name | match | goal | order 카드 목록 + transitionCard (v1.4 자동 생성)
 *
 *   2) API (v1.0 응답·요청과 100% 하위 호환)
 *      GET  {webAppUrl}?token={token}
 *        → {"ok":true,"apiVersion":2,"maxCards":6,"month":"2026-12","updatedAt":"...",
 *           "transitionCard":"쿠팡와우카드",
 *           "cards":[{"key":"woori","name":"우리카드","match":"우리","used":180000,"goal":300000}, ...]}
 *      POST {webAppUrl}  (application/json)
 *        → {"token":"...","action":"add","cardKey":"woori","amount":10000,"note":"위젯 앱 입력"}
 *        → {"token":"...","action":"set","cardKey":"woori","amount":250000,"note":"위젯 앱 입력"}
 *        → {"token":"...","action":"save_config","transitionCard":"쿠팡와우카드",
 *           "cards":[{"key":"woori","name":"우리카드","match":"우리","goal":300000}, ...]}   (v1.4)
 *        응답은 GET과 같은 최신 상태 JSON.
 *
 *   3) 카드 집계 규칙 (v1.4)
 *      - 사용내역 '카드' 열(B) 텍스트에 설정 탭의 match 가 들어간 줄의 금액(D)을 합산합니다.
 *        (match 는 카드 이름(name) 안에 들어 있는 문자열이어야 하며, 카드끼리 겹치면 안 됩니다.)
 *      - add 는 [새 날짜, 카드 name, note, +금액] 행을 추가하고,
 *        set 은 현재 합계와의 차이(±)를 '정정' 행으로 추가합니다. (사용내역은 삭제하지 않음)
 *      - save_config 는 '설정' 탭을 다시 쓰고 '위젯' 탭(카드 행·합계·우선순위 수식)과
 *        '사용내역' B2:B1000 드롭다운(ONE_OF_LIST)을 새 카드 이름으로 다시 채웁니다.
 *
 *   4) 배포 방법
 *      - TOKEN 아래 'YOUR_SECRET_TOKEN' 을 본인만의 비밀 문자열로 바꿉니다. (저장소에는 절대 실제 값 금지)
 *      - 배포 → 새 배포 → 웹앱 → 실행: 나 / 액세스: 모든 사용자 → 배포.
 *      - 앱의 실시간 서버 연동 칸에 웹앱 URL과 같은 토큰을 넣습니다.
 *      - v1.3에서 v1.4로 올릴 때는 기존 웹앱을 그대로 두고 [배포 관리 → 편집 → 버전: 새 버전]으로 다시 배포하면
 *        URL이 유지됩니다.
 */

// ▼ 본인만의 비밀 토큰으로 바꿔 주세요. (플레이스홀더 그대로면 모든 요청을 거부합니다)
var TOKEN = 'YOUR_SECRET_TOKEN';

var SHEET_WIDGET = '위젯';
var SHEET_USAGE = '사용내역';
var SHEET_CONFIG = '설정';

var DEFAULT_TRANSITION = '쿠팡와우카드';
var DEFAULT_MONTH_FORMAT = 'yyyy-MM';

var MIN_CARDS = 1;
var MAX_CARDS = 6;
var MAX_NAME_LEN = 20;
var MAX_MATCH_LEN = 20;
var MAX_GOAL = 9999999999;
var KEY_PATTERN = /^[a-z][a-z0-9_]{1,23}$/;
var FORBIDDEN_MATCH = /[*?~"]/;
var PLACEHOLDER_TOKEN = 'YOUR_SECRET_TOKEN';

var USAGE_HEADER = ['날짜', '카드', '가맹점/내역', '금액', '비고'];
var WIDGET_HEADER = ['카드', '사용액', '목표', '남은금액'];
var CONFIG_HEADER = ['key', 'name', 'match', 'goal', 'order'];

var DEFAULT_CARDS = [
  { key: 'woori', name: '우리카드', match: '우리', goal: 300000 },
  { key: 'lotte', name: '롯데카드', match: '롯데', goal: 400000 },
  { key: 'hana', name: '하나카드', match: '하나', goal: 500000 }
];

// ====================================================================== HTTP 진입점

function doGet(e) {
  try {
    var token = (e && e.parameter) ? e.parameter.token : '';
    if (!isAuthorized_(token)) return jsonOut_({ ok: false, error: 'unauthorized' });
    return jsonOut_(buildState_());
  } catch (err) {
    return jsonOut_({ ok: false, error: 'invalid_config' });
  }
}

function doPost(e) {
  try {
    var body = parseBody_(e);
    if (!body || !isAuthorized_(body.token)) return jsonOut_({ ok: false, error: 'unauthorized' });

    var action = String(body.action || '').trim();
    if (action === 'add') return jsonOut_(handleAdd_(body));
    if (action === 'set') return jsonOut_(handleSet_(body));
    if (action === 'save_config') return jsonOut_(handleSaveConfig_(body));
    return jsonOut_({ ok: false, error: 'invalid_action' });
  } catch (err) {
    return jsonOut_({ ok: false, error: 'invalid_config' });
  }
}

function isAuthorized_(token) {
  var expected = String(TOKEN || '').trim();
  if (!expected || expected === PLACEHOLDER_TOKEN) return false;
  return String(token || '').trim() === expected;
}

function parseBody_(e) {
  if (!e || !e.postData || !e.postData.contents) return null;
  try {
    return JSON.parse(e.postData.contents);
  } catch (err) {
    return null;
  }
}

function jsonOut_(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}

// ====================================================================== 상태 (GET 응답)

/**
 * 현재 상태 JSON을 만든다.
 * v1.0 응답(ok, month, updatedAt, transitionCard, cards[key,name,used,goal])을 그대로 두고
 * apiVersion · maxCards · 카드별 match 만 추가했다.
 */
function buildState_() {
  var config = ensureConfig_();
  var usedMap = computeUsed_(config.cards);
  var cards = [];
  for (var i = 0; i < config.cards.length; i++) {
    var c = config.cards[i];
    cards.push({
      key: c.key,
      name: c.name,
      match: c.match,
      used: usedMap[c.key] || 0,
      goal: c.goal
    });
  }
  return {
    ok: true,
    apiVersion: 2,
    maxCards: MAX_CARDS,
    month: readMonth_(),
    updatedAt: Utilities.formatDate(new Date(), Session.getScriptTimeZone(), 'yyyy-MM-dd HH:mm:ss'),
    transitionCard: config.transitionCard,
    cards: cards
  };
}

// ====================================================================== 액션: add / set

function handleAdd_(body) {
  var config = ensureConfig_();
  var card = findCard_(config.cards, body.cardKey);
  if (!card) return { ok: false, error: 'invalid_card' };

  var amount = Number(body.amount);
  if (!isFinite(amount) || amount <= 0) return { ok: false, error: 'zero_amount' };
  amount = Math.round(amount);

  appendUsage_(config.cards, card, amount, cleanNote_(body.note));
  return buildState_();
}

function handleSet_(body) {
  var config = ensureConfig_();
  var card = findCard_(config.cards, body.cardKey);
  if (!card) return { ok: false, error: 'invalid_card' };

  var amount = Number(body.amount);
  if (!isFinite(amount) || amount < 0) return { ok: false, error: 'zero_amount' };
  amount = Math.round(amount);

  var usedMap = computeUsed_(config.cards);
  var current = usedMap[card.key] || 0;
  var delta = amount - current;
  if (delta !== 0) {
    appendUsage_(config.cards, card, delta, '정정: ' + cleanNote_(body.note));
  }
  return buildState_();
}

function appendUsage_(cards, card, amount, note) {
  var sheet = ensureUsageSheet_();
  // 드롭다운 목록(name)에 들어가는 카드 이름으로 기록한다. (name 안에 match 가 들어 있으므로 합산에 잡힌다)
  sheet.appendRow([new Date(), card.name, note, amount, '']);
}

function cleanNote_(note) {
  var text = String(note == null ? '' : note).trim();
  if (!text) return '위젯 앱 입력';
  return text.length > 100 ? text.substring(0, 100) : text;
}

function findCard_(cards, rawKey) {
  var key = String(rawKey || '').trim().toLowerCase();
  if (!key) return null;
  for (var i = 0; i < cards.length; i++) {
    if (cards[i].key === key) return cards[i];
  }
  return null;
}

// ====================================================================== 액션: save_config (v1.4)

function handleSaveConfig_(body) {
  var transition = normalizeTransition_(body.transitionCard);
  var rawCards = Array.isArray(body.cards) ? body.cards : [];
  var cards = [];
  for (var i = 0; i < rawCards.length; i++) {
    var raw = rawCards[i] || {};
    cards.push({
      key: String(raw.key == null ? '' : raw.key).trim().toLowerCase(),
      name: String(raw.name == null ? '' : raw.name).trim(),
      match: String(raw.match == null ? '' : raw.match).trim(),
      goal: Number(raw.goal)
    });
  }

  var error = validateConfig_(cards);
  if (error) return { ok: false, error: error };

  var month = readMonth_();
  var config = { cards: cards, transitionCard: transition };
  writeConfig_(config);
  rebuildWidgetSheet_(config, month);
  updateUsageValidation_(cards);
  return buildState_();
}

function normalizeTransition_(raw) {
  var text = String(raw == null ? '' : raw).trim();
  if (!text) return DEFAULT_TRANSITION;
  if (text.length > 20) text = text.substring(0, 20).trim();
  return text || DEFAULT_TRANSITION;
}

/** 카드 목록 검증 — 앱의 CardRules.validateCards 와 같은 규칙. 문제가 없으면 null, 있으면 오류 코드 */
function validateConfig_(cards) {
  if (!cards || cards.length < MIN_CARDS) return 'cards_empty';
  if (cards.length > MAX_CARDS) return 'too_many_cards';

  var seenKeys = {};
  var seenMatches = [];
  for (var i = 0; i < cards.length; i++) {
    var c = cards[i];
    if (!KEY_PATTERN.test(c.key)) return 'invalid_card_key';
    if (seenKeys[c.key]) return 'duplicate_key';
    seenKeys[c.key] = true;

    if (!c.name || c.name.length > MAX_NAME_LEN) return 'invalid_card_name';

    var goal = c.goal;
    if (!isFinite(goal) || goal < 1 || goal > MAX_GOAL || Math.floor(goal) !== goal) return 'invalid_goal';

    if (!c.match || c.match.length > MAX_MATCH_LEN || FORBIDDEN_MATCH.test(c.match)) return 'invalid_match';
    if (c.name.toLowerCase().indexOf(c.match.toLowerCase()) < 0) return 'match_not_in_name';

    var lower = c.match.toLowerCase();
    for (var j = 0; j < seenMatches.length; j++) {
      // 같은 키워드이거나 한쪽이 다른 쪽을 포함하면 SUMIF 합산이 겹치므로 거부한다.
      if (seenMatches[j].indexOf(lower) >= 0 || lower.indexOf(seenMatches[j]) >= 0) return 'duplicate_match';
    }
    seenMatches.push(lower);
  }
  return null;
}

// ====================================================================== '설정' 탭 (v1.4)

/**
 * '설정' 탭을 읽어 카드 목록과 전환 카드 이름을 돌려준다.
 * 탭이 없거나 내용이 비어 있거나 형식이 깨졌으면 기본 3장(우리·롯데·하나) + 쿠팡와우카드로 자동 초기화하고,
 * 그때 '위젯' 탭·'사용내역' 드롭다운도 새로 맞춘다.
 */
function ensureConfig_() {
  var sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_CONFIG);
  var config = sheet ? readConfig_(sheet) : null;
  if (config) return config;

  config = { cards: defaultCards_(), transitionCard: DEFAULT_TRANSITION };
  writeConfig_(config);
  var month = readMonth_();
  rebuildWidgetSheet_(config, month);
  ensureUsageSheet_();
  updateUsageValidation_(config.cards);
  return config;
}

function defaultCards_() {
  var cards = [];
  for (var i = 0; i < DEFAULT_CARDS.length; i++) {
    cards.push({
      key: DEFAULT_CARDS[i].key,
      name: DEFAULT_CARDS[i].name,
      match: DEFAULT_CARDS[i].match,
      goal: DEFAULT_CARDS[i].goal
    });
  }
  return cards;
}

function readConfig_(sheet) {
  var values = sheet.getDataRange().getValues();
  if (!values || values.length < 2) return null;

  var cards = [];
  var transition = '';
  for (var r = 1; r < values.length; r++) {
    var colA = String(values[r][0] == null ? '' : values[r][0]).trim();
    if (!colA) continue;
    if (colA.toLowerCase() === 'transitioncard') {
      transition = String(values[r][1] == null ? '' : values[r][1]).trim();
      continue;
    }
    var order = Number(values[r][4]);
    cards.push({
      key: colA.toLowerCase(),
      name: String(values[r][1] == null ? '' : values[r][1]).trim(),
      match: String(values[r][2] == null ? '' : values[r][2]).trim(),
      goal: Number(values[r][3]),
      order: isFinite(order) ? order : cards.length + 1,
      row: r
    });
  }
  if (!cards.length) return null;

  cards.sort(function (a, b) {
    if (a.order !== b.order) return a.order - b.order;
    return a.row - b.row;
  });
  for (var i = 0; i < cards.length; i++) {
    delete cards[i].order;
    delete cards[i].row;
  }
  if (validateConfig_(cards) !== null) return null;
  return { cards: cards, transitionCard: normalizeTransition_(transition) };
}

function writeConfig_(config) {
  var sheet = getOrCreateSheet_(SHEET_CONFIG);
  sheet.clear();
  var rows = [CONFIG_HEADER.slice()];
  for (var i = 0; i < config.cards.length; i++) {
    var c = config.cards[i];
    rows.push([c.key, c.name, c.match, c.goal, i + 1]);
  }
  rows.push(['', '', '', '', '']);
  rows.push(['transitionCard', config.transitionCard, '', '', '']);

  sheet.getRange(1, 1, rows.length, 5).setValues(padRows_(rows, 5));
  sheet.getRange(1, 1, 1, 5).setFontWeight('bold');
  sheet.getRange(rows.length, 1, 1, 2).setFontWeight('bold');
  sheet.getRange(2, 4, config.cards.length, 1).setNumberFormat('#,##0');
  SpreadsheetApp.flush();
}

// ====================================================================== '위젯' 탭 자동 동기화

/**
 * '위젯' 탭을 카드 목록에 맞춰 다시 쓴다. (v1.0의 A1:D6 4열 구조 유지)
 *   1행 헤더 / 2~(N+1)행 카드별 [이름, SUMIF(사용내역 by match), 목표, MAX(0, 목표-사용액)] /
 *   N+2행 합계 / N+3행 기준월 · 우선순위(카드 이름 → … → 전환 카드).
 */
function rebuildWidgetSheet_(config, month) {
  var sheet = getOrCreateSheet_(SHEET_WIDGET);
  sheet.clear();

  var n = config.cards.length;
  var rows = [WIDGET_HEADER.slice()];
  for (var i = 0; i < n; i++) {
    var c = config.cards[i];
    var r = i + 2;
    // 사용내역 '카드' 열에서 match 가 들어간 줄의 금액을 합산 (v1.4 동적 집계)
    var criterion = '"*' + escapeFormulaText_(c.match) + '*"';
    var formula = "=SUMIF('사용내역'!$B:$B," + criterion + ",'사용내역'!$D:$D)";
    rows.push([c.name, formula, c.goal, '=MAX(0,C' + r + '-B' + r + ')']);
  }

  var sumRow = n + 2;
  rows.push([
    '합계',
    '=SUM(B2:B' + (n + 1) + ')',
    '=SUM(C2:C' + (n + 1) + ')',
    '=MAX(0,C' + sumRow + '-B' + sumRow + ')'
  ]);

  var orderNames = [];
  for (var k = 0; k < n; k++) orderNames.push(config.cards[k].name);
  orderNames.push(config.transitionCard);
  rows.push(['기준월', month, '우선순위', orderNames.join('→')]);

  sheet.getRange(1, 1, rows.length, 4).setValues(rows);
  sheet.getRange(1, 1, 1, 4).setFontWeight('bold');
  sheet.getRange(sumRow, 1, 2, 4).setFontWeight('bold');
  sheet.getRange(2, 2, Math.max(1, n + 1), 3).setNumberFormat('#,##0');
  SpreadsheetApp.flush();
}

/** 위젯 시트의 '기준월' 옆 칸 값을 읽는다. 없으면 이번 달(yyyy-MM). */
function readMonth_() {
  var sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_WIDGET);
  if (sheet) {
    var values = sheet.getDataRange().getValues();
    for (var r = 0; r < values.length; r++) {
      for (var c = 0; c < values[r].length - 1; c++) {
        if (String(values[r][c]).trim() === '기준월') {
          var month = String(values[r][c + 1]).trim();
          if (month) return month;
        }
      }
    }
  }
  return Utilities.formatDate(new Date(), Session.getScriptTimeZone(), DEFAULT_MONTH_FORMAT);
}

/** SUMIF 조건 문자열 안에서 와일드카드로 해석되지 않게 ~ 로 이스케이프하고, 따옴표는 두 번 쓴다. */
function escapeFormulaText_(text) {
  return String(text)
    .replace(/~/g, '~~')
    .replace(/\*/g, '~*')
    .replace(/\?/g, '~?')
    .replace(/"/g, '""');
}

// ====================================================================== '사용내역' 탭 · 집계

function ensureUsageSheet_() {
  var sheet = getOrCreateSheet_(SHEET_USAGE);
  var header = sheet.getRange(1, 1, 1, 5).getValues()[0];
  if (!String(header[0] == null ? '' : header[0]).trim()) {
    sheet.getRange(1, 1, 1, 5).setValues([USAGE_HEADER.slice()]);
    sheet.getRange(1, 1, 1, 5).setFontWeight('bold');
  }
  return sheet;
}

/** 사용내역 '카드' 열(B)의 텍스트에 각 카드의 match 가 들어간 줄의 금액(D)을 카드 key 별로 합산한다. */
function computeUsed_(cards) {
  var map = {};
  for (var i = 0; i < cards.length; i++) map[cards[i].key] = 0;

  var sheet = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(SHEET_USAGE);
  if (!sheet) return map;
  var lastRow = sheet.getLastRow();
  if (lastRow < 2) return map;

  var values = sheet.getRange(2, 1, lastRow - 1, 5).getValues();
  var lowers = [];
  for (var c = 0; c < cards.length; c++) lowers.push(String(cards[c].match).toLowerCase());

  for (var r = 0; r < values.length; r++) {
    var text = String(values[r][1] == null ? '' : values[r][1]).trim().toLowerCase();
    if (!text) continue;
    var amount = Number(values[r][3]);
    if (!isFinite(amount) || amount === 0) continue;
    // 카드 순서대로 먼저 맞는 카드 하나에만 합산한다. (겹침은 save_config 검증으로 막지만 안전하게)
    for (var k = 0; k < cards.length; k++) {
      if (lowers[k] && text.indexOf(lowers[k]) >= 0) {
        map[cards[k].key] += amount;
        break;
      }
    }
  }
  return map;
}

/** 사용내역 B2:B1000 드롭다운(ONE_OF_LIST)을 현재 카드 이름 목록으로 다시 설정한다. */
function updateUsageValidation_(cards) {
  var sheet = ensureUsageSheet_();
  var names = [];
  for (var i = 0; i < cards.length; i++) names.push(cards[i].name);
  var rule = SpreadsheetApp.newDataValidation()
    .requireValueInList(names, true)
    .setAllowInvalid(true)   // 이름을 바꾸기 전의 기존 기록도 그대로 두기 위해 허용
    .build();
  sheet.getRange(2, 2, 999, 1).setDataValidation(rule);
  SpreadsheetApp.flush();
}

// ====================================================================== 도우미

function getOrCreateSheet_(name) {
  var ss = SpreadsheetApp.getActiveSpreadsheet();
  var sheet = ss.getSheetByName(name);
  if (!sheet) sheet = ss.insertSheet(name);
  return sheet;
}

function padRows_(rows, width) {
  var out = [];
  for (var r = 0; r < rows.length; r++) {
    var row = rows[r] ? rows[r].slice() : [];
    while (row.length < width) row.push('');
    if (row.length > width) row = row.slice(0, width);
    out.push(row);
  }
  return out;
}

// ====================================================================== 선택: 시트 메뉴

function onOpen() {
  try {
    SpreadsheetApp.getUi()
      .createMenu('카드 실적 현황판')
      .addItem('설정·위젯 탭 다시 맞추기', 'menuRebuild_')
      .addToUi();
  } catch (err) {
    // UI 가 없는 환경(트리거 등)에서는 무시
  }
}

/** 설정 탭을 읽어 위젯 탭과 사용내역 드롭다운을 다시 맞춘다. (수동 복구용) */
function menuRebuild_() {
  var config = ensureConfig_();
  rebuildWidgetSheet_(config, readMonth_());
  updateUsageValidation_(config.cards);
  SpreadsheetApp.getUi().alert('설정·위젯 탭을 다시 맞췄어요. 카드 ' + config.cards.length + '장.');
}
