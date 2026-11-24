package kr.servermod.story;

/**
 * 원정 난이도(10-29 사용자: 쉬움 · 보통 · 어려움 · 하드코어 — 하드코어는 "바닐라 최대 인챈트로도 힘들게", 죽으면 그 장 처음부터).
 * 설산 몹은 판 사람들이 같이 보는 몹이라 몹이 아니라 <b>그 사람이 받는 피해 ×{@link #taken}, 주는 피해 ÷{@link #dealt}</b> 로 건다
 * (같은 몹이 난이도마다 다른 세기가 된다). 값은 시작값 — 시험하며 맞춘다.
 */
public enum Difficulty {

    EASY("쉬움", 0.5f, 1f, "몹이 약합니다"),
    NORMAL("보통", 1f, 1f, "기본 세기입니다"),
    HARD("어려움", 1.5f, 1.5f, "몹이 세고 단단합니다"),
    // 보통(= 본 월드 세기)보다 받는 피해 3배 · 쓰러뜨리는 데 4배 — "최소 3배"(10-31 사용자 문장, N 은 작은 쪽)
    HARDCORE("하드코어", 3f, 4f, "이 난이도는 전투에 관한 난이도가 일반 월드에 비해 최소 3배 이상 강해집니다.");

    public final String label;
    public final float taken;
    public final float dealt;
    public final String description;

    Difficulty(String label, float taken, float dealt, String description) {
        this.label = label;
        this.taken = taken;
        this.dealt = dealt;
        this.description = description;
    }

    public static Difficulty of(int ordinal) {
        Difficulty[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NORMAL;
    }
}
