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

    /**
     * 자정을 넘겨 어제 것을 이어 가는 칸(연장 중일 때만 뜻이 있다). 1.5.0 전엔 한 번에 하나만 진행해서 "진행 중인 칸" 하나를 적었는데,
     * 11-13 사용자 "퀘스트 한 번에 받을 수 있게" — 이제 셋을 함께 진행하니 진행 중인 칸은 상태(ACTIVE · COMPLETABLE)로 보고,
     * 여기엔 어제에서 넘어온 칸만 적는다. DB 칸 {@code active_slot} 을 그대로 쓴다({@link #carriedCode()}).
     */
    private final java.util.EnumSet<Difficulty> carried = java.util.EnumSet.noneOf(Difficulty.class);

    /** 오늘 수락한 횟수. 하루 3회까지. */
    private int acceptedCount;

    /** 마지막으로 초기화한 날짜 (KST, ISO). */
    private String resetDate = "";

    /**
     * 자정을 넘겨 이어가는 퀘스트의 마감 시각 (epoch millis). 0 이면 연장 중이 아니다.
     *
     * 어제 진행 중이던 퀘스트({@link #carried})를 오늘 새벽 한 시까지 살려두는 장치다.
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

    /** 진행 중(받았고 아직 보상 전)인 난이도들 — 쉬움 · 보통 · 어려움 순. */
    public java.util.List<Difficulty> working() {
        java.util.List<Difficulty> out = new java.util.ArrayList<>();
        for (Difficulty difficulty : Difficulty.values()) {
            QuestState state = state(difficulty);
            if (state == QuestState.ACTIVE || state == QuestState.COMPLETABLE) {
                out.add(difficulty);
            }
        }
        return out;
    }

    /** 어제에서 넘어온 칸(바꿔도 되는 진짜 집합). */
    public java.util.Set<Difficulty> carried() {
        return carried;
    }

    /**
     * DB {@code active_slot} 에 적는 값 — 없으면 -1, 있으면 8 + 칸 비트. 옛 값 0 · 1 · 2(1.5.0 전 "진행 중인 칸" 하나)는
     * 연장 중이었다면 바로 그 칸 하나가 넘어온 것이라 그대로 그 칸으로 읽는다({@link #setCarriedCode}).
     */
    public int carriedCode() {
        int mask = 0;
        for (Difficulty difficulty : carried) {
            mask |= 1 << difficulty.slot();
        }
        return mask == 0 ? -1 : 8 + mask;
    }

    public void setCarriedCode(int code) {
        carried.clear();
        if (code >= 0 && code < SLOTS) {
            Difficulty one = Difficulty.bySlot(code);
            if (one != null) {
                carried.add(one);
            }
        } else if (code >= 8) {
            for (Difficulty difficulty : Difficulty.values()) {
                if (((code - 8) & (1 << difficulty.slot())) != 0) {
                    carried.add(difficulty);
                }
            }
        }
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
