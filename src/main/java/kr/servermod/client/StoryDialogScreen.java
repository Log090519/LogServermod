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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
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
 * 묻는 줄(서버가 options 를 보냄 — 프롤로그 어부 [수락 / 거절])은 다 나오면 상자 위 가운데에 단추가 뜨고, 단추(또는 숫자 1 · 2)로만 넘어간다.
 * 고르면 서버의 다음 대사를 상자를 연 채로 잠깐 기다린다(닫혔다 다시 뜨며 깜빡이지 않게).
 *
 * <ul>
 *   <li>채팅 기록에는 안 넣는다(10-31 밤 사용자 "이거 이제 없애고"). 상자가 떠 있는 동안 채팅 HUD 는 숨긴다({@code ChatHideMixin}).</li>
 *   <li>서버가 번호(token)를 붙인 묶음은 다 넘기면(Esc · 안전 닫기 포함) 그 번호를 돌려준다 — 서버는 그 뒤에 다음 자리로 옮긴다.</li>
 *   <li>다른 화면이 떠 있으면(판으로 들어갈 때의 불러오기 화면 · 창) 기다렸다가 화면이 비면 띄운다. 상자가 다른 화면에 밀려 닫히면
 *       남은 줄을 다시 줄 세운다(장 끝 대사 뒤 본 월드로 돌아갈 때).</li>
 *   <li>물속에서 숨이 모자라거나 · 맞거나 · 쓰러지면 바로 닫는다(남은 말은 채팅에 있다) — 난파선 이름판은 물속에서 나온다.</li>
 * </ul>
 */
public final class StoryDialogScreen extends Screen {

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
    /** 상자가 처음 뜬 직후엔 더 길게 — 싸우다 누르던 단추 · 키가 첫 줄을 넘기지 않게(11-11 사용자 "전투 뒤 원하지 않아도 대화가 넘어간다"). */
    private static final int OPEN_GUARD_MS = 600;
    /** 같은 키가 떼지 않은 채 이 안에(ms) 또 오면 누르고 있는 것(운영체제의 키 반복) — 넘기지 않는다. */
    private static final int REPEAT_MS = 700;
    /** 맞아서 접은 뒤 이만큼(ms) 지나고 더 안 맞으면 남은 줄을 이어서 띄운다. */
    private static final int HURT_PAUSE_MS = 1200;
    private static long resumeAt;
    /** 고른 뒤 서버의 다음 대사를 기다리는 시간(ms) — 안 오면(거절 · 끝) 닫는다. */
    private static final int WAIT_MS = 1500;
    private static final int CHOICE_W = 150;
    private static final int CHOICE_H = 20;
    private static final int CHOICE_GAP = 6;

    private static final int C_BOX = 0xE8202A1C;
    private static final int C_BOX_EDGE = 0xFF9DBF7E;
    private static final int C_NAME = 0xFFE7EFD9;
    private static final int C_NAME_TEXT = 0xFF2E3A25;
    private static final int C_LINE = 0xFFF4F8EC;
    private static final int C_NARRATION = 0xFFB9C7AA;
    /** 혼잣말(장 파일 말하는 사람 "나") 글씨 — 연한 하늘색 기울임(11-27 사용자 "대사마다 혼자 생각하는 걸 적어뒀으면"). */
    private static final int C_THOUGHT = 0xFFC4DCEE;
    /** 장 파일에서 혼잣말을 뜻하는 말하는 사람 — 이름표엔 내 이름, 얼굴 칸엔 내 모습, 목소리 소리는 없음. */
    public static final String THOUGHT = "나";

    /** 대사 한 줄 + 말하는 주민의 직업 id(얼굴, 없으면 "") + 이 줄 뒤에 고르는 단추(묻는 줄만). */
    private record Said(StoryChapter.Line line, String look, List<String> options, int token) {

        Said(StoryChapter.Line line, String look) {
            this(line, look, List.of(), 0);
        }
    }

    private static final Deque<Said> PENDING = new ArrayDeque<>();

    private final List<Said> lines = new ArrayList<>();
    /** 직업마다 얼굴로 그릴 주민 하나(월드에 넣지 않는 가짜). */
    private final Map<String, LivingEntity> faces = new HashMap<>();
    private int index;
    private long lineStart;
    private long guardUntil;
    /** 골라서 서버의 다음 대사를 기다리는 중 — 이때까지(ms). 0 = 아님. */
    private long waitUntil;
    /** 마지막으로 그린 상자 윗변 — 긴 줄이면 상자가 위로 늘어나서 단추 자리를 여기에 맞춘다. */
    private int drawnTop;
    /** 사람이 끝까지 넘겼거나 안전하게 닫았음 — 아니면(다른 화면에 밀림) 남은 줄을 다시 줄 세운다. */
    private boolean finished;
    /** 미리보기 — 글자가 이만큼 나온 채로 멈춤(-1 = 그대로 흐름). */
    int frozenChars = -1;
    /** 어두운 장면 위로 떴다 — 바탕을 검게 칠한다. */
    private boolean dark;

    private StoryDialogScreen(List<Said> lines) {
        super(Component.literal("이야기"));
        this.lines.addAll(lines);
        lineStart = System.currentTimeMillis();
        guardUntil = lineStart + OPEN_GUARD_MS;
    }

    /** 넘기는 키마다 마지막으로 눌린 때 — 떼면 지운다. 누른 채 있으면 반복해서 와도 한 번만 친다. */
    private final Map<Integer, Long> held = new HashMap<>();

    /** 지금 떠 있나 — 채팅 숨기기(ChatHideMixin)가 본다. 정적 표시가 아니라 지금 화면으로 봐서 꺼진 채 남을 일이 없다. */
    public static boolean isOpen() {
        return Minecraft.getInstance().gui.screen() instanceof StoryDialogScreen;
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryDialog.Payload.TYPE,
                (payload, context) -> receive(payload.lines(), payload.looks(), payload.options(), payload.token()));
        ClientTickEvents.END_CLIENT_TICK.register(StoryDialogScreen::tickPending);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> PENDING.clear());
    }

    static void receive(List<StoryChapter.Line> said, List<String> looks, List<String> options, int token) {
        Minecraft minecraft = Minecraft.getInstance();
        List<Said> incoming = new ArrayList<>();
        for (int i = 0; i < said.size(); i++) {
            boolean last = i == said.size() - 1;
            incoming.add(new Said(said.get(i), i < looks.size() ? looks.get(i) : "", last ? options : List.of(), last ? token : 0));
        }
        if (minecraft.gui.screen() instanceof StoryDialogScreen open) {
            open.lines.addAll(incoming);
            if (open.waitUntil > 0 && open.index < open.lines.size()) {
                // 고른 뒤 기다리던 다음 대사가 왔다 — 이어서
                open.waitUntil = 0;
                open.lineStart = System.currentTimeMillis();
                open.guardUntil = open.lineStart + GUARD_MS;
            }
        } else {
            PENDING.addAll(incoming);
        }
    }

    private static void tickPending(Minecraft minecraft) {
        // 어두운 채로 기다리는 장면 위로는 바로 띄운다 — 바탕을 검게(어둠 속에서 묻기)
        boolean overDark = StorySceneScreen.holdingNow();
        if (PENDING.isEmpty() || (minecraft.gui.screen() != null && !overDark) || minecraft.player == null || minecraft.level == null) {
            return;
        }
        // 맞아서 접어 둔 대사 — 더 안 맞을 때까지 기다렸다 이어서
        if (System.currentTimeMillis() < resumeAt || minecraft.player.hurtTime > 0) {
            return;
        }
        List<Said> next = new ArrayList<>(PENDING);
        PENDING.clear();
        StoryDialogScreen screen = new StoryDialogScreen(next);
        screen.dark = overDark;
        minecraft.gui.setScreen(screen);
    }

    /** 미리보기({@link DevPreview})가 상자를 바로 띄울 때 — 채팅에는 안 넣는다. options 가 있으면 마지막 줄이 묻는 줄. */
    static StoryDialogScreen preview(List<StoryChapter.Line> lines, String look, int chars, List<String> options) {
        List<Said> said = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            said.add(new Said(lines.get(i), look, i == lines.size() - 1 ? options : List.of(), 0));
        }
        StoryDialogScreen screen = new StoryDialogScreen(said);
        screen.frozenChars = chars;
        screen.finished = true; // 다음 미리보기 화면에 밀려 닫혀도 다시 줄 세우지 않게
        return screen;
    }

    static StoryDialogScreen preview(List<StoryChapter.Line> lines, String look, int chars) {
        return preview(lines, look, chars, List.of());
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
        // 한 줄 다 보이기(lineStart = 0) — 예전엔 지금 시각 / 25 가 int 를 넘쳐 음수가 돼 글이 하나도 안 보이고 늘 "나오는 중"이라
        // 눌러도 안 넘어갔다(10-31 사용자 "대화를 빠르게 누르면 대화 자체가 사라진다")
        if (lineStart == 0) {
            return Integer.MAX_VALUE;
        }
        long elapsed = System.currentTimeMillis() - lineStart;
        int[] at = schedule();
        int n = 0;
        while (n < at.length && at[n] <= elapsed) {
            n++;
        }
        return n == at.length ? Integer.MAX_VALUE : n;
    }

    // =========================
    // 목소리 · 말 빠르기(11-27 사용자 "한겨울 등 NPC가 말할 때 특정 소리가 나게 하고, 대사도 그 템포를 따라가면 좋은 연출이 될 수 있을 것
    // 같음. ex) 언더테일의 대사 출력") — 말하는 줄은 한 글자마다 짧은 소리가 나고, 쉼표 · 마침표 · 말줄임표에서 쉬었다 간다. 해설은 소리 없이 조금 빠르게
    // =========================

    /** 말하는 줄의 한 글자(ms). */
    private static final int VOICE_MS = 45;
    /** 해설 한 글자(ms). */
    private static final int NARRATION_MS = 28;
    /** 소리 사이 최소 간격(ms) — 겹쳐서 웅웅거리지 않게. */
    private static final int BLIP_GAP_MS = 40;

    /** 줄마다 글자가 나오는 시각(ms, 줄 시작부터) — 지금 줄 것만 들고 있다. */
    private int[] times = new int[0];
    private int timesFor = -1;
    /** 소리를 낸 글자 수(지금 줄). */
    private int voicedUpTo;
    private int voicedFor = -1;
    private long lastBlip;

    private int[] schedule() {
        if (timesFor == index && times.length == current().line().text().length()) {
            return times;
        }
        StoryChapter.Line line = current().line();
        boolean narration = line.speaker() == null || line.speaker().isEmpty() || THOUGHT.equals(line.speaker());
        String text = line.text();
        int[] at = new int[text.length()];
        int t = 0;
        for (int i = 0; i < text.length(); i++) {
            at[i] = t;
            t += delayAfter(text.charAt(i), narration);
        }
        times = at;
        timesFor = index;
        return at;
    }

    /** 이 글자가 나온 뒤 다음 글자까지(ms). */
    private static int delayAfter(char c, boolean narration) {
        int base = narration ? NARRATION_MS : VOICE_MS;
        return switch (c) {
            case ' ' -> narration ? base / 2 : 25;
            case ',' -> narration ? 90 : 170;
            case '.', '!', '?' -> narration ? 160 : 280;
            case '…' -> narration ? 160 : 260;
            case '「', '」', '\'', '"' -> base / 2;
            default -> base;
        };
    }

    /** 말하는 사람의 목소리 높이 — 한겨울은 낮고 짧게, 검은 두건은 더 낮게. 해설은 소리 없음(0). */
    private static float voicePitch(String speaker) {
        if (speaker == null || speaker.isEmpty() || THOUGHT.equals(speaker)) {
            return 0F;
        }
        if (speaker.contains("한겨울")) {
            return 0.7F;
        }
        if (speaker.contains("두건") || speaker.contains("까마귀")) {
            return 0.5F;
        }
        return 0.95F + (Math.floorMod(speaker.hashCode(), 4)) * 0.08F;
    }

    /** 그릴 때마다 — 새로 나온 글자가 있으면 목소리 한 번. */
    private void voice() {
        if (frozenChars >= 0 || lines.isEmpty() || index >= lines.size()) {
            return;
        }
        String text = current().line().text();
        if (voicedFor != index) {
            voicedFor = index;
            voicedUpTo = 0;
        }
        int n = Math.min(shown(), text.length());
        if (lineStart == 0) {
            voicedUpTo = text.length(); // 한 줄 다 보이기 — 소리 없이
            return;
        }
        boolean voiced = false;
        for (int i = voicedUpTo; i < n; i++) {
            voiced |= Character.isLetterOrDigit(text.charAt(i));
        }
        voicedUpTo = Math.max(voicedUpTo, n);
        float pitch = voicePitch(current().line().speaker());
        long now = System.currentTimeMillis();
        if (voiced && pitch > 0 && now - lastBlip >= BLIP_GAP_MS) {
            lastBlip = now;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(),
                    pitch * (0.97F + (float) Math.random() * 0.06F), 0.35F));
        }
    }

    private boolean typing() {
        return shown() < current().line().text().length();
    }

    /** 지금 단추를 골라야 하나 — 묻는 줄이 다 나왔고 아직 안 골랐음. */
    private boolean choosing() {
        return waitUntil == 0 && index < lines.size() && !current().options().isEmpty() && !typing();
    }

    /** 단추 i 의 자리 {x, y, 너비, 높이} — 상자 위 가운데, 위에서부터 차례로. */
    private int[] choiceRect(int i, int boxTop) {
        int count = current().options().size();
        int x = (width - CHOICE_W) / 2;
        int y = boxTop - NAME_H - 16 - (count - i) * (CHOICE_H + CHOICE_GAP);
        return new int[]{x, y, CHOICE_W, CHOICE_H};
    }

    private void choose(int i) {
        long now = System.currentTimeMillis();
        if (now < guardUntil) {
            return;
        }
        click();
        send(new StoryDialog.Answer(i));
        Said asked = current();
        lines.set(index, new Said(asked.line(), asked.look())); // 단추는 한 번만
        doneWith(asked);
        index++;
        guardUntil = now + GUARD_MS;
        if (index < lines.size()) {
            lineStart = now;
        } else {
            waitUntil = now + WAIT_MS; // 마지막 줄을 그대로 보이며 서버의 다음 대사를 기다린다
        }
    }

    private void advance() {
        long now = System.currentTimeMillis();
        if (now < guardUntil || choosing() || waitUntil > 0) {
            return;
        }
        guardUntil = now + GUARD_MS;
        if (typing()) {
            lineStart = 0; // 한 줄 다 보이기
            frozenChars = -1;
            return;
        }
        click();
        doneWith(current());
        index++;
        if (index >= lines.size()) {
            finished = true;
            onClose();
            return;
        }
        lineStart = now;
    }

    private void closeSafely() {
        // 안 읽고 닫아도 다 읽은 것으로 — 서버가 다음 자리로 옮기는 걸 기다리지 않게
        for (int i = index; i < lines.size(); i++) {
            doneWith(lines.get(i));
        }
        finished = true;
        onClose();
    }

    /** 이 줄이 서버가 번호를 붙인 묶음의 끝이면 다 읽었다고 알린다(미리보기는 번호 없음). */
    private static void doneWith(Said said) {
        if (said.token() != 0) {
            send(new StoryDialog.Done(said.token()));
        }
    }

    /**
     * 개발 확인용 — {@code -Dservermod.autodialog=<ms>} 면 그 간격으로 저절로 넘기고(묻는 줄은 첫 단추) 키를 누르지 않아도 된다(11-11).
     * 운영체제 키 입력 흉내는 앞에 있는 아무 창에 들어가서 쓰지 않는다. 진짜 플레이에선 0(꺼짐). 쓰는 중인 줄은 한 번에 다 보이고 다음 번에 넘어간다.
     */
    private static final long AUTO_MS = Long.getLong("servermod.autodialog", 0L);
    private long autoAt;

    @Override
    public void tick() {
        if (AUTO_MS > 0) {
            long now = System.currentTimeMillis();
            if (autoAt == 0) {
                autoAt = now + AUTO_MS;
            } else if (now >= autoAt) {
                autoAt = now + AUTO_MS;
                if (choosing()) {
                    choose(0);
                } else {
                    advance();
                }
            }
        }
        LocalPlayer player = minecraft.player;
        if (player != null && !player.isDeadOrDying() && player.hurtTime > 0 && waitUntil == 0) {
            // 맞음 — 예전엔 남은 대사를 다 읽은 것으로 치고 닫았다(전투 끝 대사가 날아오던 화살 한 발에 통째로 넘어감, 11-11 사용자).
            // 이제는 접어만 두고(removed 가 남은 줄을 다시 줄 세운다) 더 안 맞으면 이어서 띄운다
            resumeAt = System.currentTimeMillis() + HURT_PAUSE_MS;
            onClose();
            return;
        }
        if (player == null || player.isDeadOrDying()
                || (player.isUnderWater() && player.getAirSupply() < LOW_AIR)
                || (waitUntil > 0 && System.currentTimeMillis() > waitUntil)) {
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
        if (choosing()) {
            for (int i = 0; i < current().options().size(); i++) {
                int[] r = choiceRect(i, drawnTop);
                if (event.x() >= r[0] && event.x() < r[0] + r[2] && event.y() >= r[1] && event.y() < r[1] + r[3]) {
                    choose(i);
                    return true;
                }
            }
            return true;
        }
        advance();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (choosing() && key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + current().options().size()) {
            choose(key - GLFW.GLFW_KEY_1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            // 뛰느라 스페이스를 누른 채 상자가 뜨면 키 반복이 줄줄이 와서 대사가 다 넘어갔다 — 뗐다가 다시 눌러야 넘어간다
            long now = System.currentTimeMillis();
            Long last = held.put(key, now);
            if (last == null || now - last >= REPEAT_MS) {
                advance();
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            closeSafely();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        held.remove(event.key());
        return super.keyReleased(event);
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

    /** 이 직업의 주민 얼굴(사람 모양 인물이면 그 스킨) — 처음 한 번 만들어 둔다. 직업 id 가 이상하면 얼굴 없이. */
    private LivingEntity face(String look) {
        if (look == null || look.isEmpty() || minecraft.level == null) {
            return null;
        }
        if (!faces.containsKey(look)) {
            faces.put(look, makeFace(look));
        }
        return faces.get(look);
    }

    /**
     * 사람 모양 얼굴의 스킨 입히기 — 클라이언트 마네킹은 찾은 스킨을 {@code tick()} 에서만 입는데, 얼굴은 월드 밖이라 틱이 없어
     * 기본 스킨(알렉스)에 머물렀다(11-21 사용자 "한겨울 스킨이 대화창에서 알렉스로"). 스킨 찾기가 끝났으면 여기서 입힌다.
     */
    private static void wearSkin(LivingEntity face) {
        if (!(face instanceof net.minecraft.client.entity.ClientMannequin)) {
            return;
        }
        kr.servermod.mixin.ClientMannequinAccessor access = (kr.servermod.mixin.ClientMannequinAccessor) face;
        java.util.concurrent.CompletableFuture<java.util.Optional<net.minecraft.world.entity.player.PlayerSkin>> lookup = access.servermod$skinLookup();
        if (lookup == null || !lookup.isDone()) {
            return;
        }
        access.servermod$setSkinLookup(null);
        if (!lookup.isCompletedExceptionally()) {
            lookup.join().ifPresent(access::servermod$setSkin);
        }
    }

    private LivingEntity makeFace(String look) {
        if (look.startsWith(kr.servermod.story.StoryManager.SKIN_LOOK)) {
            net.minecraft.world.entity.decoration.Mannequin figure = kr.servermod.story.StoryFigure.make(minecraft.level,
                    look.substring(kr.servermod.story.StoryManager.SKIN_LOOK.length()), EntitySpawnReason.LOAD);
            if (figure != null) {
                figure.setId(-7000 - faces.size()); // 주민 얼굴과 같은 까닭으로 음수 번호
            }
            return figure;
        }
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

        if (dark) {
            g.fill(0, 0, width, height, 0xFF000000);
        }
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (lines.isEmpty()) {
            return;
        }
        voice();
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
        boolean thought = THOUGHT.equals(line.speaker());
        LivingEntity face = narration ? null : thought ? minecraft.player : face(current().look());
        if (face != null) {
            wearSkin(face);
            int x0 = left + 6;
            int y1 = top + 1; // 상자 윗변까지 — 이름표 옆에서 몸이 끊겨 떠 보이지 않게(상자가 덮는다)
            float middle = face.getBbHeight() / 2F;
            // 마우스가 얼굴 조금 오른쪽에 있는 것처럼 — 고개 약 20도 · 몸 약 10도만 돌아 옆통수가 살짝 보인다(10-31 사용자 "너무 틀어져 있다" — 처음엔 55도)
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y1 - FACE, x0 + FACE, y1, FACE_SCALE, FACE_CENTER - middle,
                    x0 + FACE / 2F + FACE_TURN, y1 - FACE / 2F, face);
        }

        box(g, left, top, w, h, 3, C_BOX, C_BOX_EDGE);

        if (!narration) {
            String name = thought && minecraft.player != null ? minecraft.player.getName().getString() : line.speaker();
            int nameW = font.width(name) + 14;
            box(g, left + 10, top - NAME_H + 3, nameW, NAME_H, 3, C_NAME, C_BOX_EDGE);
            g.text(font, name, left + 17, top - NAME_H + 7, C_NAME_TEXT, false);
        }

        int remaining = Math.min(shown(), line.text().length());
        int y = top + PAD + (narration ? 0 : 2);
        int color = narration ? C_NARRATION : thought ? C_THOUGHT : C_LINE;
        for (int i = 0; i < wrapped.size() && remaining > 0; i++) {
            String part = wrapped.get(i);
            String visible = part.substring(0, Math.min(part.length(), remaining));
            remaining -= part.length();
            Component text = narration || thought ? Component.literal(visible).withStyle(ChatFormatting.ITALIC) : Component.literal(visible);
            g.text(font, text, left + PAD + 2, y, color, false);
            y += font.lineHeight + 2;
        }

        // 묻는 줄이 다 나왔으면 상자 위 가운데에 고르는 단추
        drawnTop = top;
        if (choosing()) {
            List<String> options = current().options();
            for (int i = 0; i < options.size(); i++) {
                int[] r = choiceRect(i, drawnTop);
                boolean hover = mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3];
                box(g, r[0], r[1], r[2], r[3], 3, hover ? C_NAME : C_BOX, C_BOX_EDGE);
                centered(g, font, options.get(i), r[0] + r[2] / 2, r[1] + (r[3] - font.lineHeight) / 2 + 1, hover ? C_NAME_TEXT : C_LINE);
            }
            return;
        }

        // 다 나왔으면 오른쪽 아래에 깜빡이는 ▼ (마지막 줄이면 ■). 골라서 기다리는 중엔 없음
        if (!typing() && waitUntil == 0 && (System.currentTimeMillis() / 500) % 2 == 0) {
            String mark = index >= lines.size() - 1 ? "■" : "▼";
            g.text(font, mark, left + w - PAD - font.width(mark), top + h - PAD - font.lineHeight + 2, C_BOX_EDGE, false);
        }
    }
}
