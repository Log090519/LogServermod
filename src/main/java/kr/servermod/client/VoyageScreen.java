package kr.servermod.client;

import kr.servermod.event.VoyageWindow;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static kr.servermod.client.LeafUi.*;

/**
 * 선장 창 — 마을 선장은 "승선", 요트 선장은 "하선" 단추 하나(10-24 사용자). 남은 시간은 연 뒤로 여기서 줄여 보여 준다
 * (되는지는 누를 때 서버가 다시 본다). 모양 확인은 {@link DevPreview} 의 {@code smallwindows}.
 *
 * <pre>
 *   [선장                                ]
 *   [          [   보트   ]              ]
 *   [             승선                   ]
 *   [ 승선 마감까지 4:12                  ]
 *   [ 낚시 스팟에서는 입질 2배 · 대어 확률 업 ]
 *   [ 15분 뒤부터 하선 · 30분이면 돌아와요 ]
 * </pre>
 */
public final class VoyageScreen extends Screen {

    private static final int W = 232;
    private static final int H = 138;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int CARD_W = 104;
    private static final int CARD_H = 62;

    private final int session;
    private final boolean yacht;
    private final boolean canGo;
    private final int seconds;
    private final long openedAt = System.currentTimeMillis();

    private int left;
    private int top;
    private boolean picked;

    VoyageScreen(VoyageWindow.Payload payload) {
        super(Component.literal("선장"));
        this.session = payload.session();
        this.yacht = payload.yacht();
        this.canGo = payload.canGo();
        this.seconds = payload.seconds();
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(VoyageWindow.Payload.TYPE,
                (payload, context) -> Minecraft.getInstance().gui.setScreen(new VoyageScreen(payload)));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    /** 연 뒤로 줄어든 남은 초. */
    private int left() {
        return (int) Math.max(0, seconds - (System.currentTimeMillis() - openedAt) / 1000);
    }

    /** 지금 누를 수 있는지 — 승선은 마감 전까지, 하선은 기다림이 끝나면. */
    private boolean usable() {
        return yacht ? canGo || left() == 0 : canGo && left() > 0;
    }

    private int[] card() {
        return new int[]{left + (W - CARD_W) / 2, top + HEADER + 6, CARD_W, CARD_H};
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, "선장", left + PAD + 2, top + 8, C_TEXT, false);

        int[] c = card();
        boolean usable = usable();
        boolean hover = usable && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
        box(g, c[0], c[1], c[2], c[3], 3, hover ? C_CARD_HOVER : C_CARD, hover ? C_OUTLINE : C_CARD_EDGE);
        drawBig(g, new ItemStack(yacht ? Items.COMPASS : Items.OAK_BOAT), c[0] + (c[2] - 32) / 2, c[1] + 6);
        if (!usable) {
            g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, C_FADE);
        }
        centered(g, font, yacht ? "하선" : "승선", c[0] + c[2] / 2, c[1] + 46, usable ? C_TEXT : C_SUB);

        int y = c[1] + CARD_H + 7;
        if (yacht) {
            centered(g, font, usable ? "하선하면 마을로 돌아갑니다" : "하선은 " + clock(left()) + " 뒤부터 할 수 있습니다",
                    left + W / 2, y, usable ? C_TEXT : C_SUB);
            centered(g, font, "30분이 되면 모두 마을로 돌아갑니다", left + W / 2, y + 11, C_SUB);
        } else {
            centered(g, font, usable ? "승선 마감까지 " + clock(left()) : "이번 배는 이미 떠났습니다",
                    left + W / 2, y, usable ? C_TEXT : C_SUB);
            centered(g, font, "낚시 스팟에서는 입질 2배 · 대어 확률 업", left + W / 2, y + 11, C_SUB);
            centered(g, font, "15분 뒤부터 하선 · 30분이면 돌아옵니다", left + W / 2, y + 22, C_SUB);
        }
    }

    private static String clock(int seconds) {
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        int[] c = card();
        if (event.button() == 0 && usable() && inside(event.x(), event.y(), c[0], c[1], c[2], c[3])) {
            send(new VoyageWindow.Action(session, VoyageWindow.Action.GO));
            click();
            picked = true;
            onClose();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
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

    /** 닫히면 서버에 알린다(누른 뒤면 서버는 이미 그 창을 끝냈다). */
    @Override
    public void removed() {
        send(new VoyageWindow.Action(session, VoyageWindow.Action.CLOSE));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewCard() {
        int[] c = card();
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    boolean previewPicked() {
        return picked;
    }
}
