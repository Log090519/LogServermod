package kr.servermod.client;

import com.mojang.blaze3d.platform.InputConstants;
import kr.servermod.ServerMod;
import kr.servermod.quest.QuestHudPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * 퀘스트 도우미 창 — 화면 오른쪽에 떠 있는 작은 창에 오늘의 퀘스트 셋(11-11 사용자 "메이플스토리처럼 퀘스트 창이 작게 따로 나오듯이,
 * 접었다가 펼 수도 있게끔"). 1.5.0 전에는 위쪽 보스 막대에 진행 중인 하나만 떴다.
 *
 * <p>내용은 서버가 {@link QuestHudPayload} 로 보낸다(받은 적 없으면 = 다른 서버 · 혼자 월드면 안 그림). 접기는 키(기본 K, 키 지정에서
 * 바꿈)로, 접은 상태는 이 컴퓨터에 남는다. F1 로 화면을 숨기면 같이 숨는다. 색은 다른 창과 같은 {@link LeafUi} 토큰.
 *
 * <p>11-13 사용자 "크기를 조금 줄이고, Alt 를 누른 상태면 마우스 커서를 표시, 위치도 왼쪽 위로 살짝" — 너비 152 → 128 · 줄 26 → 23,
 * 기본 자리를 오른쪽 가장자리에서 16 · 조금 위로. <b>Alt 를 누르고 있는 동안</b> 커서가 나온다({@link CursorScreen} — 아무것도 안 그리는
 * 화면이라 도우미 창이 그대로 보인다): 머리 줄을 누르면 접기/펴기, 끌면 옮기고 그 자리는 이 컴퓨터에 남는다. Alt 를 떼면 닫힌다.
 */
public final class QuestHud {

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-client.properties");
    private static final String KEY = "quest_hud_folded";
    private static final String KEY_RIGHT = "quest_hud_right";
    private static final String KEY_TOP = "quest_hud_top";

    static final int WIDTH = 128;
    private static final int HEAD = 13;
    private static final int LINE = 23;
    private static final int PAD = 4;
    /** 기본 자리 — 오른쪽 가장자리에서 이만큼(전엔 6). */
    private static final int MARGIN = 16;

    /** 끌어 옮긴 자리(오른쪽 가장자리에서 · 위에서, GUI 픽셀). -1 이면 기본 자리. */
    private static int posRight = -1;
    private static int posTop = -1;

    /** 난이도 표 색 — 쉬움 · 보통 · 어려움(퀘스트 창과 같은 초록 · 노랑 · 빨강). */
    private static final int[] LEVEL = {0xFF4F9A3A, 0xFFC0901D, 0xFFC2443A};
    private static final String[] LEVEL_NAME = {"쉬움", "보통", "어려움"};

    private static volatile QuestHudPayload shown;
    private static boolean folded;
    private static KeyMapping toggle;

    private QuestHud() {
    }

    static void register() {

        Properties props = read();
        folded = "true".equals(props.getProperty(KEY));
        posRight = number(props, KEY_RIGHT);
        posTop = number(props, KEY_TOP);
        toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.log_servermod.quest_hud",
                InputConstants.KEY_K, WinterHotbar.CATEGORY));

        ClientPlayNetworking.registerGlobalReceiver(QuestHudPayload.TYPE, (payload, context) -> shown = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> shown = null);

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            while (toggle.consumeClick()) {
                folded = !folded;
                save();
            }
            // Alt 를 누르고 있으면 커서가 나온다 — 다른 창이 없고 도우미 창이 보일 때만
            if (minecraft.gui.screen() == null && minecraft.player != null && visible(minecraft) && altDown(minecraft)) {
                minecraft.gui.setScreen(new CursorScreen());
            }
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "quest_hud"),
                (graphics, delta) -> draw(graphics));
    }

    /** 미리보기({@link DevPreview})는 서버 기능이 꺼진 혼자 월드라 내용을 직접 넣는다. */
    static void preview(QuestHudPayload payload, boolean fold) {
        shown = payload;
        folded = fold;
    }

    private static boolean visible(Minecraft minecraft) {
        QuestHudPayload payload = shown;
        return payload != null && payload.show() && !minecraft.gui.hud.isHidden() && minecraft.player != null;
    }

    private static boolean altDown(Minecraft minecraft) {
        return InputConstants.isKeyDown(minecraft.getWindow(), InputConstants.KEY_LALT)
                || InputConstants.isKeyDown(minecraft.getWindow(), InputConstants.KEY_RALT);
    }

    private static int height() {
        QuestHudPayload payload = shown;
        int lines = payload == null ? 0 : payload.lines().size();
        int body = folded ? 0 : lines == 0 ? 14 : lines * LINE;
        return HEAD + body + (folded ? 0 : 2);
    }

    /** 창 왼쪽 위 자리 — 끌어 옮긴 자리가 있으면 그 자리(화면 밖으로는 안 나가게), 없으면 기본 자리. */
    private static int[] origin(int guiWidth, int guiHeight) {
        int right = posRight >= 0 ? posRight : MARGIN;
        int top = posTop >= 0 ? posTop : Math.max(40, guiHeight / 3 - 24);
        int left = Math.max(2, Math.min(guiWidth - WIDTH - 2, guiWidth - WIDTH - right));
        return new int[]{left, Math.max(2, Math.min(guiHeight - height() - 2, top))};
    }

    private static void draw(GuiGraphicsExtractor g) {

        QuestHudPayload payload = shown;
        Minecraft minecraft = Minecraft.getInstance();

        if (!visible(minecraft)) {
            return;
        }

        Font font = minecraft.font;
        List<QuestHudPayload.Line> lines = payload.lines();
        int height = height();

        int[] at = origin(g.guiWidth(), g.guiHeight());
        int left = at[0];
        int top = at[1];

        // 바탕 · 머리 줄
        LeafUi.round(g, left + 1, top + 2, WIDTH, height, 2, LeafUi.C_SHADOW);
        LeafUi.ring(g, left, top, WIDTH, height);
        LeafUi.box(g, left, top, WIDTH, height, 2, LeafUi.C_PANEL, LeafUi.C_OUTLINE);
        LeafUi.round(g, left + 1, top + 1, WIDTH - 2, HEAD - 1, 1, LeafUi.C_BUTTON);

        int done = 0;
        for (QuestHudPayload.Line line : lines) {
            if (line.state() == 3) {
                done++;
            }
        }

        g.text(font, "퀘스트", left + PAD, top + 3, LeafUi.C_WHITE, true);
        String count = done + " / " + lines.size();
        int countX = left + PAD + font.width("퀘스트") + 5;
        g.text(font, count, countX, top + 3, 0xFFE4F3D8, false);

        String key = toggle.isUnbound() ? "" : "[" + toggle.getTranslatedKeyMessage().getString() + "] " + (folded ? "펴기" : "접기");
        if (!key.isEmpty()) {
            g.text(font, key, left + WIDTH - PAD - font.width(key), top + 3, 0xFFD2E8C4, false);
        }

        if (folded) {
            return;
        }

        if (lines.isEmpty()) {
            g.text(font, "오늘 받을 퀘스트가 없습니다", left + PAD, top + HEAD + 4, LeafUi.C_SUB, false);
            return;
        }

        int y = top + HEAD + 1;

        for (int n = 0; n < lines.size(); n++) {

            QuestHudPayload.Line line = lines.get(n);

            if (n > 0) {
                g.fill(left + PAD, y, left + WIDTH - PAD, y + 1, LeafUi.C_PANEL_SHADE);
            }

            int level = Math.max(0, Math.min(2, line.difficulty()));
            String levelName = LEVEL_NAME[level];
            int chipWidth = font.width(levelName) + 6;
            boolean finished = line.state() == 3;

            LeafUi.round(g, left + PAD, y + 2, chipWidth, 10, 2, finished ? LeafUi.C_BUTTON_OFF : LEVEL[level]);
            g.text(font, levelName, left + PAD + 3, y + 3, LeafUi.C_WHITE, false);

            int titleX = left + PAD + chipWidth + 4;
            String title = fit(font, line.title(), left + WIDTH - PAD - titleX);
            g.text(font, title, titleX, y + 3, finished ? LeafUi.C_SUB : LeafUi.C_TEXT, false);

            int row = y + 13;

            switch (line.state()) {
                case 0 -> g.text(font, "수락 전", left + PAD, row, LeafUi.C_SUB, false);
                case 2 -> g.text(font, "완료! 보상 받기", left + PAD, row, LeafUi.C_GOOD, false);
                case 3 -> g.text(font, "✔ 오늘 끝", left + PAD, row, LeafUi.C_SUB, false);
                default -> progress(g, font, line, left + PAD, row, WIDTH - PAD * 2, LEVEL[level]);
            }

            y += LINE;
        }
    }

    /** 진행 중 — 막대 + "낸 수 / 목표"(납품이면 가방 수도). */
    private static void progress(GuiGraphicsExtractor g, Font font, QuestHudPayload.Line line, int x, int y, int width, int color) {

        String text = line.progress() + " / " + line.amount();
        if (line.inBag() >= 0) {
            text += " · 가방 " + line.inBag();
        }

        int textWidth = font.width(text);
        int barWidth = Math.max(20, width - textWidth - 5);
        float ratio = line.amount() <= 0 ? 0F : Math.min(1F, (float) line.progress() / line.amount());

        g.fill(x, y + 2, x + barWidth, y + 6, LeafUi.C_TRACK);
        g.fill(x, y + 2, x + Math.round(barWidth * ratio), y + 6, color);
        g.text(font, text, x + barWidth + 5, y, LeafUi.C_TEXT, false);
    }

    /** 칸에 안 들어가는 이름은 끝을 "…" 로. */
    private static String fit(Font font, String text, int width) {

        if (font.width(text) <= width) {
            return text;
        }

        String cut = text;
        while (!cut.isEmpty() && font.width(cut + "…") > width) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "…";
    }

    // =========================
    // Alt — 커서
    // =========================

    /**
     * Alt 를 누르고 있는 동안만 떠 있는, 아무것도 안 그리는 화면 — 커서가 나오고 도우미 창 머리 줄을 누르거나 끌 수 있다.
     * 게임은 멈추지 않는다. Alt 를 떼면(또는 Esc) 닫힌다.
     */
    private static final class CursorScreen extends Screen {

        private boolean dragging;
        private boolean moved;
        private double grabX;
        private double grabY;

        CursorScreen() {
            super(Component.literal("퀘스트 도우미"));
        }

        private boolean onHead(double mx, double my) {
            int[] at = origin(width, height);
            return mx >= at[0] && mx < at[0] + WIDTH && my >= at[1] && my < at[1] + HEAD;
        }

        @Override
        public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            // 흐림 · 어둡게 없음 — 게임 화면 그대로
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            if (!dragging && onHead(mouseX, mouseY)) {
                g.setTooltipForNextFrame(font, Component.literal(folded ? "누르면 펴기 · 끌면 옮기기" : "누르면 접기 · 끌면 옮기기"),
                        mouseX, mouseY);
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() == 0 && onHead(event.x(), event.y())) {
                int[] at = origin(width, height);
                dragging = true;
                moved = false;
                grabX = event.x() - at[0];
                grabY = event.y() - at[1];
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
            if (!dragging) {
                return super.mouseDragged(event, dx, dy);
            }
            int left = (int) Math.round(event.x() - grabX);
            int top = (int) Math.round(event.y() - grabY);
            int[] at = origin(width, height);
            if (moved || Math.abs(left - at[0]) + Math.abs(top - at[1]) >= 2) {
                moved = true;
                posRight = Math.max(2, Math.min(width - WIDTH - 2, width - WIDTH - left));
                posTop = Math.max(2, top);
            }
            return true;
        }

        @Override
        public boolean mouseReleased(MouseButtonEvent event) {
            if (dragging) {
                dragging = false;
                if (!moved) {
                    folded = !folded; // 안 끌고 눌렀다 뗌 = 접기/펴기
                }
                save();
                return true;
            }
            return super.mouseReleased(event);
        }

        @Override
        public void tick() {
            if (!altDown(minecraft) || !visible(minecraft)) {
                onClose();
            }
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }

    private static Properties read() {

        Properties props = new Properties();

        if (!Files.exists(FILE)) {
            return props;
        }

        try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException e) {
            ServerMod.LOGGER.warn("클라이언트 설정을 읽지 못했습니다: {}", FILE, e);
        }

        return props;
    }

    private static int number(Properties props, String key) {
        try {
            return Integer.parseInt(props.getProperty(key, "-1").trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void save() {

        Properties props = new Properties();

        try {
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                    props.load(reader);
                }
            }
            props.setProperty(KEY, Boolean.toString(folded));
            props.setProperty(KEY_RIGHT, Integer.toString(posRight));
            props.setProperty(KEY_TOP, Integer.toString(posTop));
            try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
                props.store(writer, "Log Server client settings");
            }
        } catch (IOException e) {
            ServerMod.LOGGER.warn("클라이언트 설정을 쓰지 못했습니다: {}", FILE, e);
        }
    }
}
