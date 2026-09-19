package kr.servermod.quest;

import net.minecraft.ChatFormatting;
import net.minecraft.world.BossEvent;

/**
 * 퀘스트 난이도. 슬롯 번호를 겸한다.
 *
 * 레거시는 난이도를 {@code "easy"} 같은 문자열과 {@code 0~2} 슬롯 번호로 따로 들고 다녀서
 * 둘을 짝지어 넘기는 코드가 사방에 있었다. 하나로 합쳤다.
 */
public enum Difficulty {

    EASY("easy", "쉬움", ChatFormatting.GREEN, BossEvent.BossBarColor.GREEN),
    NORMAL("normal", "보통", ChatFormatting.YELLOW, BossEvent.BossBarColor.YELLOW),
    HARD("hard", "어려움", ChatFormatting.RED, BossEvent.BossBarColor.RED);

    private final String key;
    private final String displayName;
    private final ChatFormatting color;
    private final BossEvent.BossBarColor barColor;

    Difficulty(String key, String displayName, ChatFormatting color,
               BossEvent.BossBarColor barColor) {
        this.key = key;
        this.displayName = displayName;
        this.color = color;
        this.barColor = barColor;
    }

    /** 설정 파일과 퀘스트 ID 에 쓰는 영문 키. */
    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public ChatFormatting color() {
        return color;
    }

    public BossEvent.BossBarColor barColor() {
        return barColor;
    }

    /** 퀘스트 데이터의 슬롯 번호. ordinal 과 같다. */
    public int slot() {
        return ordinal();
    }

    /** 범위를 벗어나면 null. 저장된 슬롯 번호를 되돌릴 때 쓴다. */
    public static Difficulty bySlot(int slot) {

        if (slot < 0 || slot >= values().length) {
            return null;
        }

        return values()[slot];
    }

    public static Difficulty byKey(String key) {

        for (Difficulty difficulty : values()) {
            if (difficulty.key.equals(key)) {
                return difficulty;
            }
        }

        return null;
    }
}
