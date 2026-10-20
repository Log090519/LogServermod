package kr.servermod.client;

import kr.servermod.guide.ItemGuide;
import kr.servermod.guide.ItemGuides;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 모드 전용 아이템을 처음 얻었을 때 한 번 뜨는 안내 창(10-20 사용자 "GUI 도 우리 것으로"). 서버
 * ({@link ItemGuides})가 어느 안내인지 보내면, 글은 {@link ItemGuide} 표에서 찾아 그린다.
 *
 * <pre>
 *   [처음 얻은 아이템                              남은 안내 1]
 *   [ [아이콘]  강화 망치                                     ]
 *   [           추가 강화                                     ]
 *   [ • 도구를 주 손에, 강화 망치를 보조 손(F키)에 들고 …     ]
 *   [ • …                                                     ]
 *   [                                             [ 알겠어요 ]]
 * </pre>
 *
 * <p><b>바로 띄우지 않는다</b> — 아이템은 대개 상점 · 퀘스트 · 시즌패스 창 안에서 얻으니, 그 창을 덮지 않게 줄에
 * 세워 두었다가 열린 창이 없을 때(닫히고 반 초 뒤) 띄운다. 여럿이면 [다음]으로 이어 본다.
 * 모양 확인은 {@link DevPreview} 의 {@code smallwindows}.
 */
public final class ItemGuideScreen extends Screen {

    private static final int W = 280;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int LINE = 10;
    private static final int BUTTON_W = 64;
    private static final int BUTTON_H = 18;

    /** 열린 창이 닫힌 뒤 이만큼(틱) 기다렸다 띄운다 — 창이 닫히자마자 다음 창이 덮치지 않게. */
    private static final int IDLE_TICKS = 10;

    private static final Deque<ItemGuides.Payload> QUEUE = new ArrayDeque<>();
    private static int idle;

    private final ItemGuide guide;
    private final ItemStack icon;

    /** 줄마다 접은 글 — 첫 줄 앞에만 "•". */
    private final List<List<FormattedCharSequence>> wrapped = new ArrayList<>();

    private int left;
    private int top;
    private int height2;

    ItemGuideScreen(ItemGuide guide, ItemStack icon) {
        super(Component.literal("처음 얻은 아이템"));
        this.guide = guide;
        this.icon = icon;
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(ItemGuides.Payload.TYPE, (payload, context) -> QUEUE.add(payload));

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {

            if (minecraft.player == null) {
                QUEUE.clear();
                return;
            }

            // 미리보기는 장면이 직접 연다 — 장면 사이 빈 틈에 줄의 안내가 끼어들지 않게
            if (DevPreview.staticPreview()) {
                return;
            }

            if (minecraft.gui.screen() != null) {
                idle = 0;
                return;
            }

            if (++idle >= IDLE_TICKS) {
                openNext(minecraft);
            }
        });
    }

    /** 줄의 다음 안내를 연다. 없으면(또는 모르는 안내뿐이면) 아무것도 안 하고 false. */
    private static boolean openNext(Minecraft minecraft) {

        while (!QUEUE.isEmpty()) {
            ItemGuides.Payload next = QUEUE.poll();
            ItemGuide guide = ItemGuide.byId(next.guide());
            if (guide != null) {
                minecraft.gui.setScreen(new ItemGuideScreen(guide, new ItemStack(BuiltInRegistries.ITEM.getValue(next.item()))));
                return true;
            }
        }

        return false;
    }

    @Override
    protected void init() {

        wrapped.clear();
        int textWidth = W - PAD * 2 - 14;
        int lines = 0;

        for (String line : guide.lines()) {
            List<FormattedCharSequence> parts = font.split(Component.literal(line), textWidth);
            wrapped.add(parts);
            lines += parts.size();
        }

        height2 = HEADER + 8 + 44 + 6 + lines * LINE + (guide.lines().size() - 1) * 3 + 10 + BUTTON_H + PAD;
        left = (width - W) / 2;
        top = (height - height2) / 2;
    }

    private int[] button() {
        return new int[]{left + W - PAD - BUTTON_W, top + height2 - PAD - BUTTON_H, BUTTON_W, BUTTON_H};
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, height2, HEADER, PAD);
        g.text(font, "처음 얻은 아이템", left + PAD + 2, top + 8, C_TEXT, false);

        if (!QUEUE.isEmpty()) {
            String more = "남은 안내 " + QUEUE.size();
            g.text(font, more, left + W - PAD - 2 - font.width(more), top + 8, C_SUB, false);
        }

        // 아이콘 · 이름 · 무엇에 쓰는지
        int y = top + HEADER + 8;
        box(g, left + PAD + 2, y, 40, 40, 3, C_PANEL_LIGHT, C_CARD_EDGE);
        drawBig(g, icon, left + PAD + 6, y + 4);

        int tx = left + PAD + 52;
        g.text(font, icon.getHoverName(), tx, y + 9, C_TEXT, false);
        g.text(font, guide.title(), tx, y + 23, C_SUB, false);

        // 설명 줄
        y += 44 + 6;
        int bx = left + PAD + 4;

        for (List<FormattedCharSequence> parts : wrapped) {
            g.text(font, "•", bx, y, C_GOOD, false);
            for (FormattedCharSequence part : parts) {
                g.text(font, part, bx + 10, y, C_TEXT, false);
                y += LINE;
            }
            y += 3;
        }

        int[] b = button();
        drawButton(g, font, b[0], b[1], b[2], b[3], QUEUE.isEmpty() ? "알겠어요" : "다음", BUTTON_ON,
                inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        int[] b = button();

        if (event.button() == 0 && inside(event.x(), event.y(), b[0], b[1], b[2], b[3])) {
            click();
            next();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    /** 다음 안내가 있으면 바로 그것으로, 없으면 닫는다. */
    private void next() {
        if (!openNext(minecraft)) {
            onClose();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        // 상자 창처럼 인벤토리 키(E)로도 닫힌다 — 엔터는 단추와 같다
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        if (event.key() == 257 || event.key() == 335) {
            next();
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

    int[] previewButton() {
        int[] b = button();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    String previewGuide() {
        return guide.id();
    }

    static int previewQueued() {
        return QUEUE.size();
    }

    /** 미리보기에서 "남은 안내"를 보이게 줄에 하나 세운다. */
    static void previewQueue(ItemGuides.Payload payload) {
        QUEUE.clear();
        if (payload != null) {
            QUEUE.add(payload);
        }
    }
}
