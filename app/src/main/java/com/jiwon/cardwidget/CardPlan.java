package com.jiwon.cardwidget;

import java.util.Locale;

/**
 * 쿠팡 결제 추천 순서 로직 (순수 자바 — Android 의존 없음, 단위 테스트 대상).
 *
 * <p>쿠팡 결제 순환 규칙:</p>
 * <pre>
 *   1) 우리카드  (목표 30만 원)
 *   2) 롯데카드  (목표 40만 원)
 *   3) 하나카드  (목표 50만 원)
 *   4) 3장 모두 목표 달성 시 → 전환 카드 (기본값 "쿠팡와우카드", 앱에서 이름 변경 가능)
 * </pre>
 *
 * <p>"지금 쿠팡 결제 카드"는 순서대로 보았을 때 <b>첫 번째 미달성 카드</b>이고,
 * 모든 카드를 달성하면 전환 카드가 된다. 위젯(시안 3 · 큰 히어로 강조형)과 앱 상단 요약 카드가
 * 모두 이 클래스의 결과를 그대로 사용한다.</p>
 *
 * <p>v1.4: 카드 수가 1~6장으로 바뀌어도 그대로 동작한다 — 모든 함수가 배열 길이를 기준으로 계산한다.
 * 위젯에 다 못 보여 줄 만큼 카드가 많을 때 보여 줄 구간 계산({@link #windowStart})과
 * 잘린 목록 제목({@link #orderTitleWindow}, {@link #orderTitleCompactWindow})만 추가했다.</p>
 */
public final class CardPlan {

    /** 추천 카드 없음 = 모든 카드 달성 */
    public static final int NO_RECOMMENDATION = -1;

    /** 앱에서 이름을 바꾸지 않았을 때의 전환 카드 기본 이름 */
    public static final String DEFAULT_TRANSITION_NAME = "쿠팡와우카드";

    /** 전환 카드 이름 최대 길이 (저장 시 이 길이로 자른다) */
    public static final int MAX_TRANSITION_NAME_LENGTH = 20;

    /** 아래 순서 목록 각 줄의 상태 */
    public enum Status {
        /** 지금 써야 할 1순위 추천 카드 */
        RECOMMEND,
        /** 목표 달성 */
        DONE,
        /** 아직 순서가 오지 않은 미달성 카드 */
        WAIT
    }

    private CardPlan() {
    }

    // ---------------------------------------------------------------- 기본 판정

    /** 목표 달성 여부: 목표가 0보다 크고 사용액이 목표 이상 */
    public static boolean isAchieved(long spent, long target) {
        return target > 0L && spent >= target;
    }

    /**
     * 순서대로 보았을 때 첫 번째 미달성 카드의 인덱스 (0부터).
     * 모든 카드를 달성했으면 {@link #NO_RECOMMENDATION}(-1)을 돌려준다.
     */
    public static int firstUnmetIndex(long[] spent, long[] target) {
        int count = Math.min(spent.length, target.length);
        for (int i = 0; i < count; i++) {
            if (!isAchieved(spent[i], target[i])) return i;
        }
        return NO_RECOMMENDATION;
    }

    /** 모든 카드를 달성했는지 */
    public static boolean isAllDone(long[] spent, long[] target) {
        return firstUnmetIndex(spent, target) == NO_RECOMMENDATION;
    }

    // ---------------------------------------------------------------- 히어로 문구

    /** 추천 카드의 순위(1부터). 모든 카드를 달성하면 0 */
    public static int rank(long[] spent, long[] target) {
        int index = firstUnmetIndex(spent, target);
        return index < 0 ? 0 : index + 1;
    }

    /**
     * 히어로에 크게 보여 줄 카드명.
     * 첫 미달성 카드명, 모든 카드를 달성하면 전환 카드명(기본 "쿠팡와우카드").
     */
    public static String heroName(long[] spent, long[] target, String[] names, String transitionName) {
        int index = firstUnmetIndex(spent, target);
        if (index >= 0 && index < names.length) return names[index];
        return normalizeTransitionName(transitionName);
    }

    /** 우측 알약 뱃지 문구: "1순위 진행중" / "2순위 진행중" / "전부 달성" */
    public static String badgeText(long[] spent, long[] target) {
        int index = firstUnmetIndex(spent, target);
        if (index < 0) return "전부 달성";
        return String.format(Locale.KOREA, "%d순위 진행중", index + 1);
    }

    /** 추천 카드의 남은 금액(원). 모든 카드를 달성하면 0 */
    public static long heroRemain(long[] spent, long[] target) {
        int index = firstUnmetIndex(spent, target);
        if (index < 0) return 0L;
        return Math.max(0L, target[index] - spent[index]);
    }

    /**
     * 히어로 보조 문구.
     * 미달성: "12.0만 원 더 쓰면 달성" · 전부 달성: "실적 전부 달성"
     */
    public static String heroSubText(long[] spent, long[] target) {
        int index = firstUnmetIndex(spent, target);
        if (index < 0) return "실적 전부 달성";
        return remainPhrase(Math.max(0L, target[index] - spent[index]));
    }

    /**
     * "30.0만 원 더 쓰면 달성" · "12.7만 원 더 쓰면 달성" — 1만 원 이상은 만 원 단위 소수 첫째 자리까지 항상 표시(반올림, v1.3.2),
     * 1만 원 미만은 "5,000원 더 쓰면 달성"처럼 원 단위로 표시
     */
    public static String remainPhrase(long remainWon) {
        long remain = Math.max(0L, remainWon);
        if (remain < 10000L) {
            return String.format(Locale.KOREA, "%,d원 더 쓰면 달성", remain);
        }
        return manNumber(remain) + "만 원 더 쓰면 달성";
    }

    // ---------------------------------------------------------------- 2×2 미니 위젯 문구 (v1.3)

    /** 2×2 미니 위젯 상단 작은 알약: 미달성이 있으면 "1순위", 전부 달성하면 "완료" */
    public static String miniPillText(long[] spent, long[] target) {
        return isAllDone(spent, target) ? "완료" : "1순위";
    }

    /**
     * 2×2 미니 위젯 상단 우측 문구: "12.7만 남음" / 전부 달성 시 "전부 달성".
     * 1만 원 이상은 만 원 단위 소수 첫째 자리까지 항상 표시(반올림), 1만 원 미만은 "5,000원 남음"처럼 원 단위로 표시한다.
     */
    public static String miniRemainText(long[] spent, long[] target) {
        int index = firstUnmetIndex(spent, target);
        if (index < 0) return "전부 달성";
        long remain = Math.max(0L, target[index] - spent[index]);
        if (remain < 10000L) {
            return String.format(Locale.KOREA, "%,d원 남음", remain);
        }
        return manNumber(remain) + "만 남음";
    }

    /** 2×2 미니 위젯 각 줄의 금액: "18.0/30.0만" · "17.3/30.0만" · "0.0/30.0만" · "30.0/30.0만" */
    public static String miniAmountText(long spent, long target) {
        return manNumber(spent) + "/" + manNumber(target) + "만";
    }

    /** 2×2 미니 위젯 각 줄의 짧은 이름: "우리카드" → "우리" */
    public static String shortName(String cardName) {
        if (cardName == null) return "";
        String trimmed = cardName.trim();
        if (trimmed.endsWith("카드") && trimmed.length() > 2) {
            String shortName = trimmed.substring(0, trimmed.length() - 2).trim();
            if (!shortName.isEmpty()) return shortName;
        }
        return trimmed;
    }

    /**
     * 히어로 진행률: 추천 카드의 진행률(미달성이면 99를 넘지 않음), 모든 카드를 달성하면 100.
     */
    public static int heroPercent(long[] spent, long[] target) {
        int index = firstUnmetIndex(spent, target);
        if (index < 0) return 100;
        return barPercent(spent[index], target[index]);
    }

    // ---------------------------------------------------------------- 아래 순서 목록

    /** 줄별 상태 — 달성: DONE · 첫 미달성: RECOMMEND · 나머지 미달성: WAIT */
    public static Status[] statuses(long[] spent, long[] target) {
        int count = Math.min(spent.length, target.length);
        int recommend = firstUnmetIndex(spent, target);
        Status[] result = new Status[count];
        for (int i = 0; i < count; i++) {
            if (isAchieved(spent[i], target[i])) {
                result[i] = Status.DONE;
            } else if (i == recommend) {
                result[i] = Status.RECOMMEND;
            } else {
                result[i] = Status.WAIT;
            }
        }
        return result;
    }

    /** 상태 한글 라벨: 추천(파랑) / 달성(초록) / 대기(그레이) */
    public static String statusLabel(Status status) {
        if (status == Status.RECOMMEND) return "추천";
        if (status == Status.DONE) return "달성";
        return "대기";
    }

    /** 줄 앞에 붙는 이름: "1. 우리카드" */
    public static String rowName(int index, String cardName) {
        return String.format(Locale.KOREA, "%d. %s", index + 1, cardName);
    }

    /** 줄 금액: "18.0 / 30.0만" · "17.3 / 30.0만" */
    public static String rowAmountText(long spent, long target) {
        return manNumber(spent) + " / " + manNumber(target) + "만";
    }

    /** 소제목: "전체 순서 · 전환: 쿠팡와우카드" */
    public static String orderTitle(String transitionName) {
        return "전체 순서 · 전환: " + normalizeTransitionName(transitionName);
    }

    /** v1.3 컴팩트(2×2) 위젯 소제목: "전환: 쿠팡와우카드" (좁은 폭에서도 잘리지 않게 짧게) */
    public static String orderTitleCompact(String transitionName) {
        return "전환: " + normalizeTransitionName(transitionName);
    }

    // ---------------------------------------------------------------- 잘린 목록 (v1.4)

    /**
     * 위젯 목록에 카드를 다 보여 주지 못할 때(표시 칸 수 &lt; 전체 카드 수) 어느 카드부터 보여 줄지 정한다.
     * 추천 카드(첫 미달성)가 화면 밖으로 밀리지 않도록, 추천 카드가 표시 범위 밖이면 그 카드부터 시작한다.
     *
     * @param count           전체 카드 수
     * @param capacity        위젯에 보여 줄 수 있는 줄 수 (1 이상)
     * @param firstUnmetIndex 첫 미달성 카드 인덱스 (전부 달성 = -1)
     * @return 표시를 시작할 카드 인덱스 (0 ~ count - capacity)
     */
    public static int windowStart(int count, int capacity, int firstUnmetIndex) {
        if (count <= 0 || capacity <= 0) return 0;
        int cap = Math.min(capacity, count);
        if (count <= cap) return 0;
        if (firstUnmetIndex < 0 || firstUnmetIndex < cap) return 0;
        return Math.min(firstUnmetIndex, count - cap);
    }

    /**
     * 4×2 목록 소제목. 다 보여 줄 때는 기존 그대로, 잘렸을 때는 "전체 순서(6장 중 3장) · 전환: 쿠팡와우카드".
     */
    public static String orderTitleWindow(String transitionName, int totalCount, int shownCount) {
        if (totalCount > 0 && shownCount > 0 && shownCount < totalCount) {
            return "전체 순서(" + totalCount + "장 중 " + shownCount + "장) · 전환: " + normalizeTransitionName(transitionName);
        }
        return orderTitle(transitionName);
    }

    /**
     * 2×2 컴팩트 목록 소제목. 잘렸을 때는 "전환: 쿠팡와우카드 · 외 3장".
     */
    public static String orderTitleCompactWindow(String transitionName, int totalCount, int shownCount) {
        if (totalCount > 0 && shownCount > 0 && shownCount < totalCount) {
            return "전환: " + normalizeTransitionName(transitionName) + " · 외 " + (totalCount - shownCount) + "장";
        }
        return orderTitleCompact(transitionName);
    }

    /** 전환 규칙 한 줄: "우리카드 → 롯데카드 → 하나카드 → 쿠팡와우카드" */
    public static String orderRule(String[] names, String transitionName) {
        StringBuilder builder = new StringBuilder();
        for (String name : names) {
            builder.append(name).append(" → ");
        }
        builder.append(normalizeTransitionName(transitionName));
        return builder.toString();
    }

    // ---------------------------------------------------------------- 숫자 서식

    /**
     * 진행률(0~100). <b>미달성 카드는 99를 넘지 않게</b> 잘라서 막대가 100% 꽉 찬 것처럼
     * 보이는데 상태는 "추천"인 어긋남을 막는다.
     */
    public static int barPercent(long spent, long target) {
        if (target <= 0L) return 0;
        if (isAchieved(spent, target)) return 100;
        double ratio = (spent * 100.0) / (double) target;
        if (ratio < 0) ratio = 0;
        int percent = (int) Math.round(ratio);
        return Math.max(0, Math.min(99, percent));
    }

    /**
     * 만 원 단위 숫자 (소수 첫째 자리 반올림, 항상 소수 첫째 자리까지 표시 — v1.3.2).
     * 180000 → "18.0" · 300000 → "30.0" · 173000 → "17.3" · 5000 → "0.5" · 0 → "0.0" · 음수 → "0.0"
     */
    public static String manNumber(long won) {
        if (won <= 0L) return "0.0";
        long tenths = (won + 500L) / 1000L;   // 0.1만 = 1,000원 단위로 반올림
        return (tenths / 10L) + "." + (tenths % 10L);
    }

    /** 전환 카드 이름 정리: 비어 있으면 기본값, 너무 길면 자른다 */
    public static String normalizeTransitionName(String raw) {
        if (raw == null) return DEFAULT_TRANSITION_NAME;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return DEFAULT_TRANSITION_NAME;
        if (trimmed.length() > MAX_TRANSITION_NAME_LENGTH) {
            trimmed = trimmed.substring(0, MAX_TRANSITION_NAME_LENGTH).trim();
        }
        return trimmed.isEmpty() ? DEFAULT_TRANSITION_NAME : trimmed;
    }
}
