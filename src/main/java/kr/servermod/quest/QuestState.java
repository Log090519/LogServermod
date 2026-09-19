package kr.servermod.quest;

/**
 * 슬롯 하나의 진행 상태.
 *
 * ordinal 이 레거시가 DB 에 넣던 정수(0~3)와 그대로 일치한다 — 스키마를 안 바꿔도 된다.
 */
public enum QuestState {

    /** 아직 수락하지 않음 */
    NONE,
    /** 진행 중 */
    ACTIVE,
    /** 목표 달성, 보상 수령 대기 */
    COMPLETABLE,
    /** 오늘 완료함 */
    COMPLETED;

    public int id() {
        return ordinal();
    }

    /** 알 수 없는 값이면 NONE 으로 본다 (DB 가 깨져도 서버는 떠야 한다). */
    public static QuestState byId(int id) {

        if (id < 0 || id >= values().length) {
            return NONE;
        }

        return values()[id];
    }
}
