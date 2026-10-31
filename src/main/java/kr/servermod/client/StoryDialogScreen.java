package kr.servermod.client;

import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryDialog;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static kr.servermod.client.LeafUi.*;

/**
 * 이야기 대사 상자(10-31 사용자 "DDLC 대화창처럼") — 화면 아래 상자 + 왼쪽 위 이름표, 글자가 한 자씩 나온다.
 * 누르기(아무 마우스 단추) · 스페이스 · 엔터 = 다 나왔으면 다음 줄, 나오는 중이면 한 줄 다 보이기. Esc = 남은 줄 건너뛰기.
 *
 * <ul>
 *   <li>받으면 바로 채팅 기록에 넣는다(서버가 뒤이어 보내는 "▶ 목표" 와 순서가 맞게). 상자가 떠 있는 동안 채팅 HUD 는 숨긴다
 *       ({@code ChatHideMixin}) — 같은 말이 두 번 보이지 않게.</li>
 *   <li>다른 화면이 떠 있으면(판으로 들어갈 때의 불러오기 화면 · 창) 기다렸다가 화면이 비면 띄운다. 상자가 다른 화면에 밀려 닫히면
 *       남은 줄을 다시 줄 세운다(장 끝 대사 뒤 본 월드로 돌아갈 때).</li>
 *   <li>물속에서 숨이 모자라거나 · 맞거나 · 쓰러지면 바로 닫는다(남은 말은 채팅에 있다) — 난파선 이름판은 물속에서 나온다.</li>
 * </ul>
 */
public final class StoryDialogScreen extends Screen {

    /** 한 글자에 걸리는 시간(ms) — 초당 40자. */
    private static final int CHAR_MS = 25;
    private static final int MAX_W = 480;
    /** 아래 여백 — 핫바(22) 위로 띄운다. */
    private static final int BOTTOM = 28;
    private static final int PAD = 10;
    private static final int TEXT_LINES = 3;
    private static final int NAME_H = 15;
    /** 얼굴 칸(상자 위 왼쪽) — 말하는 주민의 상반신, 오른쪽을 비스듬히 본다(10-31 사용자 "옆통수 살짝 보이게"). */
    private static final int FACE = 120;
    /** 얼굴 크기(블록 하나 = 이만큼 픽셀) · 얼굴 칸 가운데에 오는 몸 높이(발에서 블록) — 머리 꼭대기부터 허리까지 보이게. */
    private static final int FACE_SCALE = 105;
    private static final float FACE_CENTER = 1.52F;
    /** 고개 돌림 — 가짜 마우스를 얼굴 가운데에서 이만큼 오른쪽에(바닐라 인벤토리 식: 고개 = atan(x/40) x 40도, 몸은 그 절반). 25 = 약 22도. */
    private static final int FACE_TURN = 25;
    /** 숨이 이만큼(틱) 밑으로 떨어지면 닫는다 — 5초. */
    private static final int LOW_AIR = 100;
    /** 상자가 뜬 직후 · 한 줄을 다 보이게 한 직후 · 다음 줄로 넘긴 직후 이만큼(ms)은 누름을 안 받는다 — 두 번 누름이 한 줄을 건너뛰지 않게. */
    private static final int GUARD_MS = 150;

    private static final int C_BOX = 0xE8202A1C;
    private static final int C_BOX_EDGE = 0xFF9DBF7E;
    private static final int C_NAME = 0xFFE7EFD9;
    private static final int C_NAME_TEXT = 0xFF2E3A25;
    private static final int C_LINE = 0xFFF4F8EC;
    private static final int C_NARRATION = 0xFFB9C7AA;

    /** 대사 한 줄 + 말하는 주민의 직업 id(얼굴, 없으면 ""). */
    private record Said(StoryChapter.Line line, String look) {
    }

    private static final Deque<Said> PENDING = new ArrayDeque<>();

    private final List<Said> lines = new ArrayList<>();
    /** 직업마다 얼굴로 그릴 주민 하나(월드에 넣지 않는 가짜). */
    private final Map<String, Villager> faces = new HashMap<>();
    private int index;
    private long lineStart;
    private long guardUntil;
    /** 사람이 끝까지 넘겼거나 안전하게 닫았음 — 아니면(다른 화면에 밀림) 남은 줄을 다시 줄 세운다. */
    private boolean finished;
    /** 미리보기 — 글자가 이만큼 나온 채로 멈춤(-1 = 그대로 흐름). */
    int frozenChars = -1;

    private StoryDialogScreen(List<Said> lines) {
        super(Component.literal("이야기"));
        this.lines.addAll(lines);
        lineStart = System.currentTimeMillis();
        guardUntil = lineStart + GUARD_MS;
    }

    /** 지금 떠 있나 — 채팅 숨기기(ChatHideMixin)가 본다. 정적 표시가 아니라 지금 화면으로 봐서 꺼진 채 남을 일이 없다. */
    public static boolean isOpen() {
        return Minecraft.getInstance().gui.screen() instanceof StoryDialogScreen;
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryDialog.Payload.TYPE, (payload, context) -> receive(payload.lines(), payload.looks()));
        ClientTickEvents.END_CLIENT_TICK.register(StoryDialogScreen::tickPending);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PENDING.clear());
    }

    static void receive(List<StoryChapter.Line> said, List<String> looks) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Said> incoming = new ArrayList<>();
        for (int i = 0; i < said.size(); i++) {
            minecraft.gui.hud.getChat().addClientSystemMessage(StoryDialog.chat(said.get(i)));
            incoming.add(new Said(said.get(i), i < looks.size() ? looks.get(i) : ""));
        }
        if (minecraft.gui.screen() instanceof StoryDialogScreen open) {
            open.lines.addAll(incoming);
        } else {
            PENDING.addAll(incoming);
        }
    }

    private static void tickPending(Minecraft minecraft) {
        if (PENDING.isEmpty() || minecraft.gui.screen() != null || minecraft.player == null || minecraft.level == null) {
            return;
        }
        List<Said> next = new ArrayList<>(PENDING);
        PENDING.clear();
        minecraft.gui.setScreen(new StoryDialogScreen(next));
    }

    /** 미리보기({@link DevPreview})가 상자를 바로 띄울 때 — 채팅에는 안 넣는다. */
    static StoryDialogScreen preview(List<StoryChapter.Line> lines, String look, int chars) {
        StoryDialogScreen screen = new StoryDialogScreen(lines.stream().map(line -> new Said(line, look)).toList());
        screen.frozenChars = chars;
        screen.finished = true; // 다음 미리보기 화면에 밀려 닫혀도 다시 줄 세우지 않게
        return screen;
    }

    // =========================
    // 넘기기 · 닫기
    // =========================

    private Said current() {
        return lines.get(Math.min(index, lines.size() - 1));
    }

    private int shown() {
        if (frozenChars >= 0) {
            return frozenChars;
        }
        // long 으로 세고 자른다 — 한 줄 다 보이기(lineStart = 0)면 지금 시각 / 25 가 int 를 넘쳐 음수가 됐다. 그러면 글이 하나도 안 보이고
        // 늘 "나오는 중"이라 눌러도 안 넘어갔다(10-31 사용자 "대화를 빠르게 누르면 대화 자체가 사라진다")
        return (int) Math.min(Integer.MAX_VALUE, (System.currentTimeMillis() - lineStart) / CHAR_MS);
    }

    private boolean typing() {
        return shown() < current().line().text().length();
    }

    private void advance() {
        long now = System.currentTimeMillis();
        if (now < guardUntil) {
            return;
        }
        guardUntil = now + GUARD_MS;
        if (typing()) {
            lineStart = 0; // 한 줄 다 보이기
            frozenChars = -1;
            return;
        }
        click();
        index++;
        if (index >= lines.size()) {
            finished = true;
            onClose();
            return;
        }
        lineStart = now;
    }

    private void closeSafely() {
        finished = true;
        onClose();
    }

    @Override
    public void tick() {
        LocalPlayer player = minecraft.player;
        if (player == null || player.isDeadOrDying() || player.hurtTime > 0
                || (player.isUnderWater() && player.getAirSupply() < LOW_AIR)) {
            closeSafely();
        }
    }

    @Override
    public void removed() {
        // 다른 화면(불러오기 · 창)에 밀려 닫힘 — 지금 줄부터 다시 줄 세워 화면이 비면 이어서
        if (!finished && index < lines.size()) {
            List<Said> rest = new ArrayList<>(lines.subList(index, lines.size()));
            for (int i = rest.size() - 1; i >= 0; i--) {
                PENDING.addFirst(rest.get(i));
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        advance();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            advance();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            closeSafely();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // =========================
    // 그리기
    // =========================

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // 흐림 · 어둡게 하지 않는다 — 말하는 주민과 풍경이 그대로 보이게. 아래쪽만 살짝 어둡게
        int boxTop = boxTop();
        g.fillGradient(0, boxTop - 40, width, height, 0x00000000, 0x60000000);
    }

    private int boxW() {
        return Math.min(MAX_W, width - 24);
    }

    private int boxH() {
        return PAD * 2 + font.lineHeight * TEXT_LINES + (TEXT_LINES - 1) * 2;
    }

    private int boxTop() {
        return height - boxH() - BOTTOM;
    }

    /** 이 직업의 주민 얼굴 — 처음 한 번 만들어 둔다. 직업 id 가 이상하면 얼굴 없이. */
    private Villager face(String look) {
        if (look == null || look.isEmpty() || minecraft.level == null) {
            return null;
        }
        if (!faces.containsKey(look)) {
            faces.put(look, makeFace(look));
        }
        return faces.get(look);
    }

    private Villager makeFace(String look) {
        Identifier key = Identifier.tryParse(look);
        if (key == null) {
            return null;
        }
        ResourceKey<VillagerProfession> profession = ResourceKey.create(Registries.VILLAGER_PROFESSION, key);
        if (minecraft.level.registryAccess().lookupOrThrow(Registries.VILLAGER_PROFESSION).get(profession).isEmpty()) {
            return null;
        }
        Villager villager = EntityTypes.VILLAGER.create(minecraft.level, EntitySpawnReason.LOAD);
        if (villager != null) {
            villager.setId(-7000 - faces.size()); // 월드에 넣지 않아 번호가 없다 — 그리기가 번호를 찾아서 음수로(진짜 엔티티와 안 겹침)
            villager.setVillagerData(villager.getVillagerData().withProfession(minecraft.level.registryAccess(), profession));
        }
        return villager;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (lines.isEmpty()) {
            return;
        }
        StoryChapter.Line line = current().line();
        boolean narration = line.speaker() == null || line.speaker().isEmpty();
        int w = boxW();
        int left = (width - w) / 2;

        // 줄 바꿈은 다 나온 글을 기준으로 미리 정한다 — 나오는 중에 단어가 다음 줄로 튀지 않게. 긴 줄이면 상자가 위로 늘어난다
        List<String> wrapped = new ArrayList<>();
        for (FormattedText part : font.splitIgnoringLanguage(Component.literal(line.text()), w - PAD * 2 - 8)) {
            wrapped.add(part.getString());
        }
        int rows = Math.max(TEXT_LINES, wrapped.size());
        int h = PAD * 2 + font.lineHeight * rows + (rows - 1) * 2;
        int top = height - h - BOTTOM;

        // 얼굴 먼저 — 이름표 · 상자가 그 위를 덮어 허리 아래는 가려진다
        Villager face = narration ? null : face(current().look());
        if (face != null) {
            int x0 = left + 6;
            int y1 = top + 1; // 상자 윗변까지 — 이름표 옆에서 몸이 끊겨 떠 보이지 않게(상자가 덮는다)
            float middle = face.getBbHeight() / 2F;
            // 마우스가 얼굴 조금 오른쪽에 있는 것처럼 — 고개 약 20도 · 몸 약 10도만 돌아 옆통수가 살짝 보인다(10-31 사용자 "너무 틀어져 있다" — 처음엔 55도)
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y1 - FACE, x0 + FACE, y1, FACE_SCALE, FACE_CENTER - middle,
                    x0 + FACE / 2F + FACE_TURN, y1 - FACE / 2F, face);
        }

        box(g, left, top, w, h, 3, C_BOX, C_BOX_EDGE);

        if (!narration) {
            int nameW = font.width(line.speaker()) + 14;
            box(g, left + 10, top - NAME_H + 3, nameW, NAME_H, 3, C_NAME, C_BOX_EDGE);
            g.text(font, line.speaker(), left + 17, top - NAME_H + 7, C_NAME_TEXT, false);
        }

        int remaining = Math.min(shown(), line.text().length());
        int y = top + PAD + (narration ? 0 : 2);
        int color = narration ? C_NARRATION : C_LINE;
        for (int i = 0; i < wrapped.size() && remaining > 0; i++) {
            String part = wrapped.get(i);
            String visible = part.substring(0, Math.min(part.length(), remaining));
            remaining -= part.length();
            Component text = narration ? Component.literal(visible).withStyle(ChatFormatting.ITALIC) : Component.literal(visible);
            g.text(font, text, left + PAD + 2, y, color, false);
            y += font.lineHeight + 2;
        }

        // 다 나왔으면 오른쪽 아래에 깜빡이는 ▼ (마지막 줄이면 ■)
        if (!typing() && (System.currentTimeMillis() / 500) % 2 == 0) {
            String mark = index >= lines.size() - 1 ? "■" : "▼";
            g.text(font, mark, left + w - PAD - font.width(mark), top + h - PAD - font.lineHeight + 2, C_BOX_EDGE, false);
        }
    }
}
