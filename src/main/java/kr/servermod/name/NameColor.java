package kr.servermod.name;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * 사서 닉네임에 칠하는 색. 한 번 사면 계속 갖고, 가진 색끼리는 공짜로 바꿔 낀다.
 *
 * <p>염료 16색에서 하양과 검정을 뺐다. 하양은 원래 이름 색이라 살 이유가 없고, 검정은
 * 채팅창·이름표의 어두운 바탕에서 거의 안 읽힌다. 값은 염료 색 그대로가 아니라
 * 어두운 바탕에서 읽히게 조금씩 밝혔다.
 *
 * <p>DB 에는 {@link #id} 를 적는다. 이름을 바꿔도 되지만 id 는 바꾸면 산 색이 사라진다.
 */
public enum NameColor {

    LIGHT_GRAY("light_gray", "연회색", 0xC8C8C8, DyeColor.LIGHT_GRAY),
    GRAY("gray", "회색", 0x9A9A9A, DyeColor.GRAY),
    BROWN("brown", "갈색", 0xC4884E, DyeColor.BROWN),
    RED("red", "빨강", 0xFF5555, DyeColor.RED),
    ORANGE("orange", "주황", 0xFFA040, DyeColor.ORANGE),
    YELLOW("yellow", "노랑", 0xFFE55C, DyeColor.YELLOW),
    LIME("lime", "연두", 0x9CFF5A, DyeColor.LIME),
    GREEN("green", "초록", 0x3CC83C, DyeColor.GREEN),
    CYAN("cyan", "청록", 0x33C4C4, DyeColor.CYAN),
    LIGHT_BLUE("light_blue", "하늘", 0x70C8FF, DyeColor.LIGHT_BLUE),
    BLUE("blue", "파랑", 0x6680FF, DyeColor.BLUE),
    PURPLE("purple", "보라", 0xAA66FF, DyeColor.PURPLE),
    MAGENTA("magenta", "자홍", 0xFF5CE0, DyeColor.MAGENTA),
    PINK("pink", "분홍", 0xFFA0C8, DyeColor.PINK),

    /** 글자마다 색이 다르다. 값이 다섯 배인 대신 가장 눈에 띈다. */
    RAINBOW("rainbow", "무지개", 0, null);

    /** 무지개가 도는 폭. 한 바퀴(1.0)를 다 돌면 끝 글자가 다시 빨강이 돼서 조금 덜 돈다. */
    private static final float RAINBOW_SPAN = 0.8f;

    /** 채도를 조금 뺐다 — 원색 무지개는 채팅창에서 눈이 아프다. */
    private static final float RAINBOW_SATURATION = 0.6f;

    private final String id;
    private final String displayName;
    private final int rgb;
    private final DyeColor dye;

    NameColor(String id, String displayName, int rgb, DyeColor dye) {
        this.id = id;
        this.displayName = displayName;
        this.rgb = rgb;
        this.dye = dye;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    /** 창에 놓을 아이콘. 무지개만 염료가 없어서 이름표를 쓴다. */
    public Item icon() {
        return dye == null ? Items.NAME_TAG : Items.DYE.pick(dye);
    }

    /** {@code text} 를 이 색으로 칠한다. */
    public MutableComponent paint(String text) {

        if (this != RAINBOW) {
            return Component.literal(text).withColor(rgb);
        }

        MutableComponent out = Component.empty();
        int length = text.length();

        for (int i = 0; i < length; i++) {

            // 글자 수와 상관없이 첫 글자는 빨강, 끝 글자는 보라 — 짧은 이름도 무지개로 보이게
            float hue = length == 1 ? 0 : RAINBOW_SPAN * i / (length - 1);

            out.append(Component.literal(String.valueOf(text.charAt(i)))
                    .withColor(Mth.hsvToRgb(hue, RAINBOW_SATURATION, 1.0f)));
        }

        return out;
    }

    public static NameColor byId(String id) {

        for (NameColor color : values()) {
            if (color.id.equals(id)) {
                return color;
            }
        }

        return null;
    }
}
