package kr.servermod.client;

import kr.servermod.event.TraderWindow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 떠돌이 상인 창 — 오늘의 부탁(바닐라 도전 과제 하나)을 보여 준다(10-12 사용자: 남은 상자 창 "싹다"). 상인을 누르면 서버가
 * 연다. 깨는 순간 보상이 들어오니 누를 단추는 없다.
 *
 * <pre>
 *   [떠돌이 상인                         자정까지 3시간 12분]
 *   ["오늘 이 도전 과제를 깨 오면 후하게 쳐주지."             ]
 *   [ [아이콘]  도전 과제 이름                              ]
 *   [           설명(두 줄까지)                              ]
 *   [           보상 50,000 잎 · 시즌패스 +30점               ]
 *   [ 오늘 자정 전에 깨면 바로 보상이 들어와요     해낸 사람 3명 ]
 * </pre>
 *
 * <p>이름 · 설명은 바닐라 번역 그대로(서버가 글 조각째 보낸다). 남은 시간은 받은 뒤로 흐른 만큼 빼서 센다. 모양 확인은
 * {@link DevPreview} 의 {@code smallwindows}, 진짜 접속은 {@code smalllive}.
 */
public final class TraderScreen extends Screen {

    private static final int W = 272;
    private static final int H = 140;
    private static final int HEADER = 24;
    private static final int PAD = 7;

    /** 도전 과제 이름 — 바닐라 도전 알림처럼 보라. */
    private static final int C_CHALLENGE = 0xFF8E3FB0;

    private final TraderWindow.Payload state;
    private final long receivedAt = System.currentTimeMillis();

    private int left;
    private int top;

    TraderScreen(TraderWindow.Payload payload) {
        super(Component.literal("떠돌이 상인"));
        this.state = payload;
    }

    /** 서버가 보낸 창을 연다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(TraderWindow.Payload.TYPE,
                (payload, context) -> Minecraft.getInstance().gui.setScreen(new TraderScreen(payload)));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    private String timeLeft() {
        long ms = Math.max(0, state.msLeft() - (System.currentTimeMillis() - receivedAt));
        long minutes = Math.max(1, (ms + 59_999) / 60_000);
        return minutes >= 60 ? minutes / 60 + "시간 " + minutes % 60 + "분" : minutes + "분";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, "떠돌이 상인", left + PAD + 2, top + 8, C_TEXT, false);

        if (!state.active()) {
            centered(g, font, "상인이 떠났습니다", left + W / 2, top + H / 2 - 4, C_SUB);
            return;
        }

        String deadline = "자정까지 " + timeLeft();
        g.text(font, deadline, left + W - PAD - font.width(deadline), top + 8, C_SUB, false);

        int x = left + PAD + 2;
        g.text(font, "\"오늘 이 도전 과제를 깨 오면 후하게 쳐주지.\"", x, top + HEADER + 7, C_SUB, false);

        // 도전 과제 칸
        int cy = top + HEADER + 21;
        int ch = 72;
        box(g, left + PAD, cy, W - PAD * 2, ch, 3, C_CARD, C_CARD_EDGE);
        ItemStack icon = new ItemStack(BuiltInRegistries.ITEM.getValue(state.icon()));
        box(g, left + PAD + 6, cy + 6, 40, 40, 3, C_PANEL_LIGHT, C_CARD_EDGE);
        drawBig(g, icon, left + PAD + 10, cy + 10);

        int tx = left + PAD + 54;
        int tw = W - PAD * 2 - 60;
        g.text(font, fit(font, state.title().getString(), tw), tx, cy + 7, C_CHALLENGE, false);
        List<FormattedCharSequence> lines = font.split(state.description(), tw);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            g.text(font, lines.get(i), tx, cy + 20 + i * 10, C_TEXT, false);
        }
        String reward = String.format("보상 %,d 잎 · 시즌패스 +%d점", state.reward(), state.points());
        g.text(font, reward, tx, cy + 56, C_GOOD, false);

        // 상태 · 해낸 사람
        int sy = cy + ch + 7;
        String status = switch (state.status()) {
            case TraderWindow.Payload.DONE -> "해냈습니다! 보상을 받았습니다";
            case TraderWindow.Payload.DONE_BEFORE -> "예전에 이미 깬 도전 과제라 오늘은 할 수 없습니다";
            default -> "오늘 자정 전에 깨면 바로 보상이 들어옵니다";
        };
        int color = switch (state.status()) {
            case TraderWindow.Payload.DONE -> C_GOOD;
            case TraderWindow.Payload.DONE_BEFORE -> C_BAD;
            default -> C_SUB;
        };
        g.text(font, status, x, sy, color, false);
        String done = "해낸 사람 " + state.doneCount() + "명";
        g.text(font, done, left + W - PAD - 2 - font.width(done), sy, C_SUB, false);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        // 상자 창처럼 인벤토리 키(E)로도 닫힌다
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    boolean previewActive() {
        return state.active();
    }

    String previewTitle() {
        return state.title().getString();
    }

    int previewStatus() {
        return state.status();
    }
}
