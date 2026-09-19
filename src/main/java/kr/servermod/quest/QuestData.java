package kr.servermod.quest;

/**
 * 플레이어 한 명의 하루치 퀘스트 상태. 난이도마다 한 칸씩 세 칸.
 *
 * 레거시와 같은 구조지만 슬롯 번호 대신 {@link Difficulty} 로 접근한다.
 */
public final class QuestData {

    private static final int SLOTS = 3;

    private final String[] questIds = new String[SLOTS];
    private final QuestState[] states = new QuestState[SLOTS];
    private final int[] progress = new int[SLOTS];

    /** 진행 중인 난이도. 없으면 null — 한 번에 하나만 진행할 수 있다. */
    private Difficulty activeDifficulty;

    /** 오늘 수락한 횟수. 하루 3회까지. */
    private int acceptedCount;

    /** 마지막으로 초기화한 날짜 (KST, ISO). */
    private String resetDate = "";

    /**
     * 자정을 넘겨 이어가는 퀘스트의 마감 시각 (epoch millis). 0 이면 연장 중이 아니다.
     *
     * 어제 진행 중이던 퀘스트 하나만 오늘 새벽 한 시까지 살려두는 장치다.
     */
    private long graceUntil;

    public QuestData() {
        for (int i = 0; i < SLOTS; i++) {
            states[i] = QuestState.NONE;
        }
    }

    public String questId(Difficulty difficulty) {
        return questIds[difficulty.slot()];
    }

    public void setQuestId(Difficulty difficulty, String questId) {
        questIds[difficulty.slot()] = questId;
    }

    public QuestState state(Difficulty difficulty) {
        return states[difficulty.slot()];
    }

    public void setState(Difficulty difficulty, QuestState state) {
        states[difficulty.slot()] = state;
    }

    public int progress(Difficulty difficulty) {
        return progress[difficulty.slot()];
    }

    public void setProgress(Difficulty difficulty, int value) {
        progress[difficulty.slot()] = value;
    }

    public Difficulty activeDifficulty() {
        return activeDifficulty;
    }

    public void setActiveDifficulty(Difficulty difficulty) {
        this.activeDifficulty = difficulty;
    }

    public int acceptedCount() {
        return acceptedCount;
    }

    public void setAcceptedCount(int acceptedCount) {
        this.acceptedCount = acceptedCount;
    }

    public String resetDate() {
        return resetDate;
    }

    public void setResetDate(String resetDate) {
        this.resetDate = resetDate;
    }

    public long graceUntil() {
        return graceUntil;
    }

    public void setGraceUntil(long graceUntil) {
        this.graceUntil = graceUntil;
    }

    /** 세 난이도를 모두 완료했는지. */
    public boolean allCompleted() {

        for (QuestState state : states) {
            if (state != QuestState.COMPLETED) {
                return false;
            }
        }

        return true;
    }
}
