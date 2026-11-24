package kr.servermod.client;

import kr.servermod.travel.WorldTravel;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 월드 이동 창 — 로비 입구 주민을 우클릭하면 월드 1 · 2 · 3 중 어디로 갈지 고른다(11-11 사용자). 귀환 주문서 창과 같은 틀.
 *
 * <pre>
 *   [어느 월드로 갈까요?                               ]
 *   [ [ 풀 블록 ]   [ 참나무 묘목 ]   [ 가문비 묘목 ]   ]
 *   [  월드 1        월드 2           월드 3           ]
 *   [  지금 여기                                      ]
 *   [ X · Z -1024 ~ 1024 사이 무작위 땅 위로 가요       ]
 *   [ 귀환 주문서가 있어야 가요(쓰지 않음)              ]
 * </pre>
 *
 * <p>고르면 서버에 알리고 닫는다 — 주문서는 서버가 다시 본다.
 */
public final class WorldTravelScreen extends Screen {

    private static final int W = 252;
    private static final int H = 134;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int CARD_W = 74;
    private static final int CARD_H = 66;
    private static final int GAP = 8;

    /** 창이 열릴 때 만든다 — 게임이 켜질 때(클래스를 읽을 때) 아이템을 만들면 아직 등록 전이라 게임이 안 켜진다. */
    private final ItemStack[] icons = {
            new ItemStack(Items.GRASS_BLOCK), new ItemStack(Items.OAK_SAPLING), new ItemStack(Items.SPRUCE_SAPLING)};

    private final int session;
    private final boolean hasScroll;
    private final int here;

    private int left;
    private int top;

    WorldTravelScreen(WorldTravel.Payload payload) {
        super(Component.literal("월드 이동"));
        this.session = payload.session();
        this.hasScroll = payload.hasScroll();
        this.here = payload.here();
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(WorldTravel.Payload.TYPE,
                (payload, context) -> Minecraft.getInstance().gui.setScreen(new WorldTravelScreen(payload)));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    /** 0 = 월드 1 · 1 = 월드 2 · 2 = 월드 3. */
    private int[] card(int index) {
        int x0 = left + (W - CARD_W * 3 - GAP * 2) / 2;
        return new int[]{x0 + index * (CARD_W + GAP), top + HEADER + 7, CARD_W, CARD_H};
    }

    private boolean usable(int index) {
        return index > 0 && hasScroll && index + 1 != here;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, "어느 월드로 가시겠습니까?", left + PAD + 2, top + 8, C_TEXT, false);

        for (int i = 0; i < 3; i++) {
            int[] c = card(i);
            boolean on = usable(i);
            boolean hover = on && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
            box(g, c[0], c[1], c[2], c[3], 3, hover ? C_CARD_HOVER : C_CARD, hover ? C_OUTLINE : C_CARD_EDGE);
            drawBig(g, icons[i], c[0] + (c[2] - 32) / 2, c[1] + 6);
            if (!on) {
                g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, C_FADE);
            }
            centered(g, font, "월드 " + (i + 1), c[0] + c[2] / 2, c[1] + 42, on ? C_TEXT : C_SUB);
            String sub = i + 1 == here ? "지금 여기" : i == 0 ? "로비 · 본 월드" : "야생";
            centered(g, font, sub, c[0] + c[2] / 2, c[1] + 53, C_SUB);
        }

        int y = card(0)[1] + CARD_H + 7;
        centered(g, font, "X · Z -1024 ~ 1024 사이 무작위 땅 위로 갑니다", left + W / 2, y, C_SUB);
        centered(g, font, hasScroll ? "귀환 주문서가 있어야 갑니다. 쓰지는 않습니다" : "귀환 주문서가 없어서 갈 수 없습니다",
                left + W / 2, y + 11, hasScroll ? C_SUB : C_BAD);

        int[] first = card(0);
        if (here == 1 && inside(mouseX, mouseY, first[0], first[1], first[2], first[3])) {
            g.setComponentTooltipForNextFrame(font, List.of(Component.literal("지금 있는 월드"),
                    gray("다른 월드에서 돌아올 땐 귀환 주문서 → 스폰으로")), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() == 0) {
            for (int i = 1; i < 3; i++) {
                int[] c = card(i);
                if (usable(i) && inside(event.x(), event.y(), c[0], c[1], c[2], c[3])) {
                    send(new WorldTravel.Action(session, i + 1));
                    click();
                    picked = true;
                    onClose();
                    return true;
                }
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    private boolean picked;

    @Override
    public boolean keyPressed(KeyEvent event) {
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

    @Override
    public void removed() {
        if (!picked) {
            send(new WorldTravel.Action(session, WorldTravel.Action.CLOSE));
        }
        super.removed();
    }
}
