package kr.servermod.client;

import kr.servermod.fishing.FishSpecies;
import kr.servermod.fishing.FishingDuel;
import kr.servermod.fishing.FishingGame;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 낚시 판정 창(1.7.0, 서버 쪽 {@link FishingGame}). 입질에 줄을 당기면 열린다 — 화면 아래쪽 막대 위를 물고기 그림자가 왔다 갔다
 * 하고, 금빛 <b>판정선</b>에 겹칠 때 누르면(클릭 · 스페이스 · 사용 키) "정확". 정확을 정해진 수만큼 연속으로 띄우면 낚는다.
 * 세상은 흐리지 않는다 — 찌가 잠긴 물이 그대로 보이게.
 *
 * <pre>
 *   [ 입질!                         줄 ▮▮▮   연속 ●●○ ]
 *   [ ~~~~~~~~~~[░▓|▓░]~~~~~~~~~~ &lt;물고기 ~~~~~~~~ ]
 *   [ ━━━━━━━━━━━━━━━━━━━━ 남은 시간                 ]
 *   [        좌, 우클릭 또는 스페이스로 당기기          ]
 * </pre>
 *
 * 판정은 서버가 누른 시각으로 다시 한다 — 여기 보이는 판정은 같은 식으로 먼저 그린 것이고, 끝(낚음 · 도망)은 서버가 정한다.
 * 모양 확인은 {@link DevPreview} 의 {@code fishing}.
 */
public final class FishingScreen extends Screen {

    static final int W = 236;
    static final int H = 82;
    private static final int HEADER = 20;
    private static final int PAD = 7;
    private static final int BAR_H = 16;
    /** 끝난 뒤 결과를 보여 주는 시간. */
    private static final long END_MS = 1_500;

    private static final int C_WATER_TOP = 0xFF3D86A8;
    private static final int C_WATER_BOTTOM = 0xFF1D4E6B;
    private static final int C_WATER_EDGE = 0xFF143448;
    private static final int C_WAVE = 0x50FFFFFF;
    private static final int C_GOOD_ZONE = 0x7096E08A;
    private static final int C_PERFECT_ZONE = 0xE0F2C94C;
    private static final int C_LINE = 0xFFFFFFFF;
    private static final int C_FISH = 0xFF0C2230;
    private static final int C_STREAK = 0xFFF2C94C;
    private static final int C_ROPE = 0xFF5BA8D8;
    private static final int C_ROPE_LOST = 0xFF9AA5A0;

    private final int session;
    private final int tier;
    private final FishingDuel duel;
    private final FishingDuel.Progress local;
    private final long startNanos = System.nanoTime();

    /** 서버가 센 연속 · 줄(서버 값이 오면 그걸 보여 준다). */
    private int streak;
    private int lines;
    /** 서버가 정한 끝(-1 이면 아직) · 그때 시각 · 걸린 것. */
    private int endState = -1;
    private long endAt;
    private ItemStack caught = ItemStack.EMPTY;

    private int left;
    private int top;

    /** 떠오르는 판정 글자. */
    private record Pop(String text, int color, double at, long ms) {
    }

    private final List<Pop> pops = new ArrayList<>();

    /** 미리보기가 시각을 정할 때(평소 -1). */
    static long previewMs = -1;

    FishingScreen(FishingGame.Start start) {
        super(Component.literal("낚시"));
        this.session = start.session();
        this.tier = start.tier();
        this.duel = start.duel();
        this.local = new FishingDuel.Progress(duel);
        this.lines = duel.lines();
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(FishingGame.Start.TYPE,
                (payload, context) -> Minecraft.getInstance().gui.setScreen(new FishingScreen(payload)));
        ClientPlayNetworking.registerGlobalReceiver(FishingGame.Result.TYPE, (payload, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof FishingScreen screen) {
                screen.accept(payload);
            }
        });
    }

    long ms() {
        return previewMs >= 0 ? previewMs : (System.nanoTime() - startNanos) / 1_000_000L;
    }

    /** 서버가 센 것. */
    void accept(FishingGame.Result result) {
        if (result.session() != session) {
            return;
        }
        streak = result.streak();
        lines = result.lines();
        if (result.state() != FishingDuel.Progress.State.PLAYING.ordinal() && endState < 0) {
            endState = result.state();
            endAt = ms();
            Item item = BuiltInRegistries.ITEM.getValue(result.item());
            caught = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                    endState == FishingDuel.Progress.State.CAUGHT.ordinal() ? SoundEvents.PLAYER_LEVELUP : SoundEvents.FISHING_BOBBER_SPLASH,
                    endState == FishingDuel.Progress.State.CAUGHT.ordinal() ? 1.4f : 0.8f, 0.6f));
        }
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(height / 2 - 10, height - H - 62);
    }

    // =========================
    // 누르기
    // =========================

    private void press() {
        if (endState >= 0) {
            return;
        }
        long ms = ms();
        int round = local.round();
        FishingDuel.Judgment judgment = local.press(ms);
        if (judgment == null) {
            return;
        }
        LeafUi.send(new FishingGame.Press(session, ms, false));
        double at = duel.line(round, ms);
        int color = switch (judgment) {
            case PERFECT -> C_STREAK;
            case GOOD -> 0xFFA8E890;
            case MISS -> 0xFFFF6A5A;
        };
        pops.add(new Pop(judgment.label + (judgment == FishingDuel.Judgment.PERFECT ? "!" : ""), color, at, ms));
        // 서버 값이 오기 전에 먼저 보여 준다
        streak = local.streak();
        lines = local.lines();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                judgment == FishingDuel.Judgment.PERFECT ? SoundEvents.NOTE_BLOCK_BELL.value() : SoundEvents.NOTE_BLOCK_BASS.value(),
                judgment == FishingDuel.Judgment.PERFECT ? 1.0f + 0.2f * local.streak() : 0.7f, 0.6f));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        press();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_SPACE || minecraft.options.keyUse.matches(event)
                || minecraft.options.keyAttack.matches(event) || minecraft.options.keyJump.matches(event)) {
            press();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        long ms = ms();
        // 서버가 끝을 알려 주지 않아도(끊김) 시간이 한참 지나면 닫는다
        if (endState >= 0 ? ms - endAt > END_MS : ms > duel.timeoutMs() + 4_000) {
            onClose();
        }
    }

    /** 판 중에 닫으면(ESC) 그만둔 것으로 — 서버가 도망 처리한다. */
    @Override
    public void removed() {
        if (endState < 0) {
            LeafUi.send(new FishingGame.Press(session, ms(), true));
        }
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // 흐리지 않는다 — 찌가 잠긴 물이 보이게
    }

    // =========================
    // 그리기
    // =========================

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);
        long ms = ms();

        panel(g, left, top, W, H, HEADER, PAD);
        g.text(font, title(), left + PAD + 2, top + 7, titleColor(), false);

        // 오른쪽 머리: 줄 ▮▮▮ · 연속 ●●○
        int x = left + W - PAD - 2;
        for (int i = duel.required() - 1; i >= 0; i--) {
            x -= 8;
            round(g, x, top + 7, 7, 7, 2, i < streak ? C_STREAK : C_TRACK);
        }
        x -= font.width("연속") + 3;
        g.text(font, "연속", x, top + 7, C_SUB, false);
        x -= 10;
        for (int i = duel.lines() - 1; i >= 0; i--) {
            x -= 5;
            g.fill(x, top + 6, x + 3, top + 15, i < lines ? C_ROPE : C_ROPE_LOST);
        }
        x -= font.width("줄") + 3;
        g.text(font, "줄", x, top + 7, C_SUB, false);

        int bx = left + 10;
        int by = top + HEADER + 9;
        int bw = W - 20;
        bar(g, bx, by, bw, ms);
        timer(g, bx, by + BAR_H + 5, bw, ms);

        if (endState >= 0) {
            end(g);
        } else {
            centered(g, font, "좌, 우클릭 또는 스페이스로 당기기", left + W / 2, top + H - 13, C_SUB);
        }
    }

    private String title() {
        if (tier == FishSpecies.Tier.LEGEND.ordinal()) {
            return "전설의 대어다!";
        }
        if (tier == FishSpecies.Tier.BIG.ordinal()) {
            return "대어다! 놓치지 마세요";
        }
        return "입질!";
    }

    private int titleColor() {
        return tier >= FishSpecies.Tier.BIG.ordinal() ? 0xFFC0700A : C_TEXT;
    }

    /** 물 막대 · 판정 구역 · 판정선 · 물고기 그림자 · 떠오르는 판정 글자. */
    private void bar(GuiGraphicsExtractor g, int bx, int by, int bw, long ms) {

        round(g, bx - 1, by - 1, bw + 2, BAR_H + 2, 2, C_WATER_EDGE);
        g.fillGradient(bx, by, bx + bw, by + BAR_H, C_WATER_TOP, C_WATER_BOTTOM);
        // 잔물결 — 천천히 흐른다
        for (int i = 0; i < 9; i++) {
            int wx = bx + (int) ((i * 37 + ms / 40) % bw);
            int wy = by + 3 + (i * 5) % (BAR_H - 6);
            g.fill(wx, wy, Math.min(bx + bw, wx + 4), wy + 1, C_WAVE);
        }

        if (endState < 0) {
            int round = local.round();
            double line = duel.line(round, ms);
            int lx = bx + (int) Math.round(line * bw);
            int good = Math.max(2, (int) Math.round(duel.good() * bw));
            int perfect = Math.max(1, (int) Math.round(duel.perfect() * bw));
            g.fill(Math.max(bx, lx - good), by, Math.min(bx + bw, lx + good), by + BAR_H, C_GOOD_ZONE);
            g.fill(Math.max(bx, lx - perfect), by, Math.min(bx + bw, lx + perfect), by + BAR_H, C_PERFECT_ZONE);
            g.fill(lx - 1, by - 3, lx + 1, by + BAR_H + 3, C_LINE);

            double fish = duel.fish(ms);
            boolean right = duel.fish(ms + 15) >= fish;
            fish(g, bx + (int) Math.round(fish * bw), by + BAR_H / 2, right);
        }

        // 판정 글자
        for (Pop pop : pops) {
            long age = ms - pop.ms();
            if (age < 0 || age > 700) {
                continue;
            }
            // 막대 · 남은 시간 아래 빈 줄에 — 판정선이 있던 자리 밑에서 살짝 떠오르며 사라진다
            int alpha = (int) (255 * (1 - age / 700.0));
            int tw = font.width(pop.text());
            int px = Math.max(bx + tw / 2, Math.min(bx + bw - tw / 2, bx + (int) Math.round(pop.at() * bw)));
            int py = by + BAR_H + 14 - (int) (age / 200);
            g.text(font, pop.text(), px - tw / 2, py, (Math.max(8, alpha) << 24) | (pop.color() & 0xFFFFFF), true);
        }
    }

    /** 물고기 그림자 — 가는 쪽을 본다. cx 가 몸 가운데. */
    private static void fish(GuiGraphicsExtractor g, int cx, int cy, boolean right) {
        int dir = right ? 1 : -1;
        // 몸(가운데가 두꺼운 타원)
        int[][] rows = {{-4, 4}, {-5, 5}, {-5, 5}, {-4, 4}};
        for (int i = 0; i < rows.length; i++) {
            int y = cy - 2 + i;
            g.fill(cx + rows[i][0], y, cx + rows[i][1] + 1, y + 1, C_FISH);
        }
        g.fill(cx - 3, cy - 3, cx + 4, cy - 2, C_FISH);
        g.fill(cx - 3, cy + 2, cx + 4, cy + 3, C_FISH);
        // 꼬리(가는 쪽 반대)
        int tx = cx - dir * 6;
        g.fill(Math.min(tx, tx - dir), cy - 1, Math.max(tx, tx - dir) + 1, cy + 1, C_FISH);
        g.fill(Math.min(tx - dir, tx - dir * 2), cy - 3, Math.max(tx - dir, tx - dir * 2) + 1, cy - 1, C_FISH);
        g.fill(Math.min(tx - dir, tx - dir * 2), cy + 1, Math.max(tx - dir, tx - dir * 2) + 1, cy + 3, C_FISH);
        // 눈
        g.fill(cx + dir * 3, cy - 1, cx + dir * 3 + 1, cy, 0xFFE8F4F8);
    }

    /** 남은 시간 — 줄어드는 가는 막대(초록 → 빨강). */
    private void timer(GuiGraphicsExtractor g, int bx, int by, int bw, long ms) {
        double left = endState >= 0 ? 0 : Math.max(0, 1 - ms / (double) duel.timeoutMs());
        g.fill(bx, by, bx + bw, by + 3, C_TRACK);
        int color = left > 0.5 ? C_GOOD : left > 0.25 ? C_OK : C_BAD;
        g.fill(bx, by, bx + (int) Math.round(bw * left), by + 3, color);
    }

    /** 끝 — 낚았으면 물고기 그림과 이름, 도망갔으면 그 말. */
    private void end(GuiGraphicsExtractor g) {
        boolean caught = endState == FishingDuel.Progress.State.CAUGHT.ordinal();
        int cx = left + W / 2;
        int by = top + HEADER + 9;
        g.fill(left + 10, by, left + W - 10, by + BAR_H, 0x90000000);
        if (caught && !this.caught.isEmpty()) {
            String name = this.caught.getHoverName().getString();
            String text = name + josa(name) + " 낚았다!";
            int tw = font.width(text) + 20;
            g.item(this.caught, cx - tw / 2, by);
            g.text(font, text, cx - tw / 2 + 20, by + 4, C_WHITE, true);
        } else {
            centered(g, font, caught ? "낚았다!" : "도망갔다…", cx, by + 4, caught ? C_WHITE : 0xFFFFB0A8);
        }
        // 낚았을 땐 아래 줄을 비운다(11-23 사용자 "물고기가 날아와요는 삭제")
        if (!caught) {
            centered(g, font, "다시 던져 보세요", cx, top + H - 13, C_SUB);
        }
    }

    private static String josa(String word) {
        char last = word.charAt(word.length() - 1);
        if (last < 0xAC00 || last > 0xD7A3) {
            return "를";
        }
        return (last - 0xAC00) % 28 == 0 ? "를" : "을";
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    /** 미리보기 — 판정 글자 하나를 ms 에 띄운 것처럼. */
    void previewPop(FishingDuel.Judgment judgment, double at, long ms) {
        int color = judgment == FishingDuel.Judgment.PERFECT ? C_STREAK : judgment == FishingDuel.Judgment.GOOD ? 0xFFA8E890 : 0xFFFF6A5A;
        pops.add(new Pop(judgment.label + (judgment == FishingDuel.Judgment.PERFECT ? "!" : ""), color, at, ms));
    }

    /** 미리보기 — 연속 · 줄을 정한다. */
    void previewState(int streak, int lines) {
        this.streak = streak;
        this.lines = lines;
    }

    FishingDuel duel() {
        return duel;
    }

    FishingDuel.Progress local() {
        return local;
    }

    /** 미리보기 · 진짜 접속 시험 — 지금 누른다. */
    void previewPress() {
        press();
    }

    boolean ended() {
        return endState >= 0;
    }

    int endState() {
        return endState;
    }
}
