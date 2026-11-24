package kr.servermod.client;

import kr.servermod.consumable.ReturnScrollWindow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 귀환 주문서 창 — 스폰과 내 침대 중 어디로 갈지 고른다(10-12 사용자: 남은 상자 창 "싹다"). 침대를 저장해 둔 사람이 주문서를
 * 우클릭하면 서버가 연다(침대가 없으면 창 없이 바로 스폰).
 *
 * <pre>
 *   [귀환 주문서                         ]
 *   [ [  나침반  ]      [   침대   ]     ]
 *   [  스폰으로          내 침대로        ]
 *   [ 3초 뒤 이동 · 움직이거나 맞으면 취소 ]
 *   [ 도착하면 주문서 한 장을 써요        ]
 * </pre>
 *
 * <p>고르면 서버에 알리고 창을 닫는다 — 귀환은 상자 창과 같은 함수라 안내(채팅)·소리가 같다. 모양 확인은 {@link DevPreview}
 * 의 {@code smallwindows}, 진짜 접속은 {@code smalllive}.
 */
public final class ReturnScrollScreen extends Screen {

    private static final int W = 232;
    private static final int H = 128;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int CARD_W = 104;
    private static final int CARD_H = 66;

    private int session;
    private boolean hasBed;

    private int left;
    private int top;

    ReturnScrollScreen(ReturnScrollWindow.Payload payload) {
        super(Component.literal("귀환 주문서"));
        this.session = payload.session();
        this.hasBed = payload.hasBed();
    }

    /** 서버가 보낸 창을 연다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ReturnScrollWindow.Payload.TYPE,
                (payload, context) -> Minecraft.getInstance().gui.setScreen(new ReturnScrollScreen(payload)));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    /** 0 스폰 · 1 침대. */
    private int[] card(int index) {
        int x0 = left + (W - CARD_W * 2 - 10) / 2;
        return new int[]{x0 + index * (CARD_W + 10), top + HEADER + 7, CARD_W, CARD_H};
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, "귀환 주문서", left + PAD + 2, top + 8, C_TEXT, false);

        drawCard(g, card(0), new ItemStack(Items.COMPASS), "스폰으로", true, mouseX, mouseY);
        drawCard(g, card(1), new ItemStack(Items.BED.pick(hasBed ? DyeColor.RED : DyeColor.GRAY)),
                hasBed ? "내 침대로" : "저장된 침대 없음", hasBed, mouseX, mouseY);

        int y = card(0)[1] + CARD_H + 7;
        centered(g, font, "3초 뒤 이동 · 움직이거나 맞으면 취소", left + W / 2, y, C_SUB);
        centered(g, font, "도착하면 주문서 한 장을 씁니다", left + W / 2, y + 11, C_SUB);

        int[] bed = card(1);
        if (!hasBed && inside(mouseX, mouseY, bed[0], bed[1], bed[2], bed[3])) {
            g.setComponentTooltipForNextFrame(font, List.of(Component.literal("저장된 침대 없음"),
                    gray("침대에서 한 번 자면 저장됩니다")), mouseX, mouseY);
        }
    }

    private void drawCard(GuiGraphicsExtractor g, int[] c, ItemStack icon, String label, boolean usable,
                          int mouseX, int mouseY) {

        boolean hover = usable && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
        box(g, c[0], c[1], c[2], c[3], 3, hover ? C_CARD_HOVER : C_CARD, hover ? C_OUTLINE : C_CARD_EDGE);
        drawBig(g, icon, c[0] + (c[2] - 32) / 2, c[1] + 8);
        if (!usable) {
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, C_FADE);
        }
        centered(g, font, label, c[0] + c[2] / 2, c[1] + 48, usable ? C_TEXT : C_SUB);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() == 0) {
            for (int i = 0; i < 2; i++) {
                int[] c = card(i);
                if (inside(event.x(), event.y(), c[0], c[1], c[2], c[3]) && (i == 0 || hasBed)) {
                    send(new ReturnScrollWindow.Action(session,
                            i == 0 ? ReturnScrollWindow.Action.SPAWN : ReturnScrollWindow.Action.BED));
                    click();
                    picked = true;
                    onClose();
                    return true;
                }
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    /** 골라서 닫았는지 — 미리보기·진짜 접속 시험이 본다. */
    private boolean picked;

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

    /** 닫히면 서버에 알린다(고른 뒤면 서버는 이미 그 창을 끝냈다). */
    @Override
    public void removed() {
        send(new ReturnScrollWindow.Action(session, ReturnScrollWindow.Action.CLOSE));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewCard(int index) {
        int[] c = card(index);
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    boolean previewHasBed() {
        return hasBed;
    }

    boolean previewPicked() {
        return picked;
    }
}
