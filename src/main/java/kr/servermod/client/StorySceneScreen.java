package kr.servermod.client;

import kr.servermod.story.StoryDialog;
import kr.servermod.story.StoryScene;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * 이야기 장면(11-10 사용자 "카메라 이동이나 페이드인 · 페이드아웃으로 연출을 더") — 서버가 보낸 컷들({@link StoryScene})을 차례로 보여 준다.
 * 컷마다 카메라가 from → to 로 움직이며(없으면 내 눈 그대로) 처음에 밝아지고 끝에 어두워진다. 카메라 컷 동안은 위아래 검은 띠 · 손과 단축바 숨김.
 * 끝나면(Esc 로 건너뛰어도 · 맞아도) 서버에 {@link StoryDialog.Done} — 서버는 그 뒤에 대사를 잇는다.
 *
 * <p>카메라 자리는 {@code mixin/CameraSceneMixin} 이 프레임마다 {@link #pose()} 를 읽어 옮긴다(카메라 주인은 그대로 나 — 내 캐릭터도 보인다).
 * hold 장면은 끝난 뒤 어두운 채로 남아 있다가 다음 화면(불러오기 · 다음 장면)에 밀려 닫힌다 — 다른 곳으로 옮기기 직전에 쓴다.
 */
public final class StorySceneScreen extends Screen {

    /** 마지막 컷이 어둡게 끝난 뒤 내 눈으로 돌아와 밝아지는 시간. */
    private static final double BACK_MS = 450;
    /** hold 장면이 어두운 채로 기다리는 가장 긴 시간 — 서버가 옮겨 주지 않아도 갇히지 않게. */
    private static final double HOLD_MS = 4000;
    private static final double TEXT_IN_MS = 700;
    private static final double TEXT_OUT_MS = 500;

    /** 카메라 자리 · 방향. */
    public record Pose(double x, double y, double z, float yaw, float pitch) {
    }

    /** 지금 컷과 그 컷 안에서 흐른 시간(ms). */
    private record Cut(StoryScene.Shot shot, double local) {
    }

    private static StoryScene.Payload pending;
    private static StorySceneScreen current;

    private final StoryScene.Scene scene;
    private final int token;
    private final double start = now();
    private final double total;
    /** 컷이 다 끝난 때(0 = 아직). */
    private double endedAt;
    private boolean finished;
    private boolean told;
    /** 장면 동안 손 · 단축바를 숨겼나(F1 과 같은 것) — 돌아올 때 원래대로. */
    private boolean hidHud;

    private StorySceneScreen(StoryScene.Payload payload) {
        super(Component.empty());
        this.scene = payload.scene();
        this.token = payload.token();
        double sum = 0;
        for (StoryScene.Shot each : scene.shots()) {
            sum += each.ms();
        }
        this.total = sum;
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryScene.Payload.TYPE, (payload, context) -> pending = payload);
        ClientTickEvents.END_CLIENT_TICK.register(StorySceneScreen::tickPending);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            pending = null;
            current = null;
        });
    }

    private static double now() {
        return System.nanoTime() / 1_000_000.0;
    }

    /** 다른 화면(대사 상자 · 불러오기)이 닫히면 띄운다. 어두운 채로 기다리는 앞 장면은 바로 잇는다(어둠 → 어둠). */
    private static void tickPending(Minecraft minecraft) {
        if (pending == null || minecraft.player == null || minecraft.level == null) {
            return;
        }
        Screen open = minecraft.gui.screen();
        if (open != null && !(open instanceof StorySceneScreen held && held.holding())) {
            return;
        }
        StoryScene.Payload next = pending;
        pending = null;
        minecraft.gui.setScreen(new StorySceneScreen(next));
    }

    // =========================
    // 믹스인이 읽는 것
    // =========================

    /** 지금 카메라가 있어야 할 자리(없으면 null = 내 눈 그대로) — 프레임마다 불린다. */
    public static Pose pose() {
        StorySceneScreen screen = current;
        if (screen == null || screen.finished) {
            return null;
        }
        Pose pose = screen.poseNow();
        screen.syncHud(pose != null);
        return pose;
    }

    /** 지금 시야 배율(1 = 보통). */
    public static float zoom() {
        StorySceneScreen screen = current;
        if (screen == null || screen.finished) {
            return 1F;
        }
        Cut cut = screen.cutAt(now() - screen.start);
        if (cut == null) {
            StoryScene.Shot last = screen.scene.shots().getLast();
            return screen.holding() && last.camera() ? last.zoomTo() : 1F;
        }
        if (!cut.shot().camera()) {
            return 1F;
        }
        return Mth.lerp(progress(cut), cut.shot().zoomFrom(), cut.shot().zoomTo());
    }

    // =========================
    // 시간 → 컷
    // =========================

    private Cut cutAt(double elapsed) {
        double from = 0;
        for (StoryScene.Shot each : scene.shots()) {
            if (elapsed < from + each.ms()) {
                return new Cut(each, Math.max(0, elapsed - from));
            }
            from += each.ms();
        }
        return null;
    }

    /** 컷 안에서의 진행(0~1) — 그 컷의 가감속을 입힌 것. */
    private static float progress(Cut cut) {
        float t = (float) Mth.clamp(cut.local() / cut.shot().ms(), 0.0, 1.0);
        return switch (cut.shot().ease()) {
            case StoryScene.EASE_IN_OUT -> t * t * (3F - 2F * t);
            case StoryScene.EASE_OUT -> 1F - (1F - t) * (1F - t);
            case StoryScene.EASE_IN -> t * t;
            default -> t;
        };
    }

    private boolean holding() {
        return scene.hold() && endedAt > 0 && !finished;
    }

    /** 지금 어두운 채로 기다리는 장면이 떠 있나 — 그 위로 뜨는 대사 상자는 바탕을 검게 칠한다(나쁜 결말 뒤 「다시 시작하시겠습니까?」, 11-27). */
    static boolean holdingNow() {
        StorySceneScreen screen = current;
        return screen != null && screen.holding() && Minecraft.getInstance().gui.screen() == screen;
    }

    private Pose poseNow() {
        Cut cut = cutAt(now() - start);
        if (cut == null) {
            // 다 끝남 — 어두운 채로 기다리는 중이면 마지막 자리 그대로(안 보이지만 튀지 않게), 아니면 내 눈으로
            StoryScene.Shot last = scene.shots().getLast();
            return scene.hold() && last.camera() ? poseOf(last, 1F) : null;
        }
        return cut.shot().camera() ? poseOf(cut.shot(), progress(cut)) : null;
    }

    private Pose poseOf(StoryScene.Shot s, float k) {
        double x = Mth.lerp(k, s.fx(), s.tx());
        double y = Mth.lerp(k, s.fy(), s.ty());
        double z = Mth.lerp(k, s.fz(), s.tz());
        if (s.look() == StoryScene.LOOK_ANGLES) {
            float turn = Mth.wrapDegrees((float) (s.bx() - s.ax()));
            return new Pose(x, y, z, (float) s.ax() + turn * k, (float) Mth.lerp(k, s.ay(), s.by()));
        }
        Vec3 target;
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (s.look() == StoryScene.LOOK_PLAYER && player != null) {
            target = player.getEyePosition();
        } else {
            target = new Vec3(Mth.lerp(k, s.ax(), s.bx()), Mth.lerp(k, s.ay(), s.by()), Mth.lerp(k, s.az(), s.bz()));
        }
        double dx = target.x - x;
        double dy = target.y - y;
        double dz = target.z - z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90F;
        float pitch = (float) -(Mth.atan2(dy, flat) * (180.0 / Math.PI));
        return new Pose(x, y, z, yaw, pitch);
    }

    /** 카메라 컷 동안만 손 · 단축바를 숨긴다(내 눈 그대로인 컷은 화면을 덮는 색이 가린다). */
    private void syncHud(boolean hide) {
        if (minecraft == null) {
            return;
        }
        if (hide && !hidHud && !minecraft.gui.hud.isHidden()) {
            minecraft.gui.hud.toggle();
            hidHud = true;
        } else if (!hide && hidHud) {
            hidHud = false;
            if (minecraft.gui.hud.isHidden()) {
                minecraft.gui.hud.toggle();
            }
        }
    }

    // =========================
    // 화면
    // =========================

    @Override
    protected void init() {
        current = this;
    }

    @Override
    public void tick() {
        LocalPlayer player = minecraft.player;
        if (player == null || player.isDeadOrDying() || (player.hurtTime > 0 && !holding())) {
            // 장면 중에 맞으면 바로 돌려준다 — 움직이지 못한 채 맞고만 있지 않게
            finish(true);
            return;
        }
        double time = now();
        if (endedAt == 0 && time - start >= total) {
            endedAt = time;
            if (scene.hold()) {
                tell();
            }
        }
        if (endedAt > 0 && time - endedAt >= (scene.hold() ? HOLD_MS : backMs())) {
            finish(true);
        }
    }

    private double backMs() {
        return scene.shots().getLast().fadeOut() > 0 ? BACK_MS : 0;
    }

    private void tell() {
        if (!told) {
            told = true;
            if (token != 0) {
                ClientPlayNetworking.send(new StoryDialog.Done(token));
            }
        }
    }

    /** 끝 — 내 눈 · 손 · 단축바를 돌려놓고 서버에 알린다(close 면 닫기까지). 몇 번 불려도 한 번만. */
    private void finish(boolean close) {
        if (finished) {
            return;
        }
        finished = true;
        if (current == this) {
            current = null;
        }
        syncHud(false);
        tell();
        if (close) {
            onClose();
        }
    }

    @Override
    public void removed() {
        // 다른 화면에 밀려 닫히거나(불러오기 · 쓰러짐 · 다음 장면) 접속이 끊겨도 시점은 꼭 돌려놓는다 — 새 화면은 그대로 둔다
        finish(false);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            finish(true);
        }
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // 흐림 · 어둡게 하지 않는다 — 장면이 그대로 보이게
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        double time = now();
        Cut cut = cutAt(time - start);
        StoryScene.Shot last = scene.shots().getLast();
        float cover;
        int color;
        if (cut != null) {
            StoryScene.Shot s = cut.shot();
            color = s.color() & 0xFFFFFF;
            if ((s.color() & StoryScene.SOLID) != 0) {
                cover = 1F; // 컷 내내 덮음 — 글씨는 그 위에
            } else if (s.fadeIn() > 0 && cut.local() < s.fadeIn()) {
                cover = (float) (1.0 - cut.local() / s.fadeIn());
            } else if (s.fadeOut() > 0 && cut.local() > s.ms() - s.fadeOut()) {
                cover = (float) ((cut.local() - (s.ms() - s.fadeOut())) / s.fadeOut());
            } else {
                cover = 0F;
            }
            if (s.camera() && scene.bars()) {
                int bar = Math.round(height * 0.11F);
                g.fill(0, 0, width, bar, 0xFF000000);
                g.fill(0, height - bar, width, height, 0xFF000000);
            }
            if (cover > 0F) {
                g.fill(0, 0, width, height, (Math.round(Mth.clamp(cover, 0F, 1F) * 255) << 24) | color);
            }
            words(g, s, cut.local());
            return;
        }
        // 컷이 다 끝남 — 어둡게 끝났으면 기다리는 장면은 그대로 어둡게, 아니면 내 눈으로 돌아와 밝아진다
        color = last.color() & 0xFFFFFF;
        double since = endedAt > 0 ? time - endedAt : 0;
        boolean dark = last.fadeOut() > 0 || (last.color() & StoryScene.SOLID) != 0;
        cover = !dark ? 0F : scene.hold() ? 1F : (float) Math.max(0.0, 1.0 - since / BACK_MS);
        if (cover > 0F) {
            g.fill(0, 0, width, height, (Math.round(Mth.clamp(cover, 0F, 1F) * 255) << 24) | color);
        }
    }

    /** 컷의 글씨 — 큰 글씨(title)는 화면 가운데 조금 아래, 작은 글씨(text)는 그 위(큰 글씨가 없으면 아래 띠 바로 위). 천천히 나타났다 사라진다. */
    private void words(GuiGraphicsExtractor g, StoryScene.Shot s, double local) {
        if (s.title().isEmpty() && s.text().isEmpty()) {
            return;
        }
        double from = Math.max(s.fadeIn(), 400);
        double until = s.ms() - s.fadeOut();
        double shown = Math.min((local - from) / TEXT_IN_MS, (until - local) / TEXT_OUT_MS);
        int alpha = Math.round((float) Mth.clamp(shown, 0.0, 1.0) * 255);
        if (alpha < 16) {
            return;
        }
        int white = (alpha << 24) | 0xFFFFFF;
        int soft = (alpha << 24) | 0xD8E4EC;
        int cx = width / 2;
        if (!s.title().isEmpty()) {
            float scale = 2.5F;
            int top = Math.round(height * 0.66F);
            // 눈밭 위 흰 글씨가 묻히지 않게 글씨 뒤를 살짝 어둡게(위아래로 스며들게)
            int shade = (Math.round(alpha * 0.45F) << 24);
            int mid = top + Math.round(font.lineHeight * scale / 2F) - 4;
            g.fillGradient(0, mid - 46, width, mid, 0x00000000, shade);
            g.fillGradient(0, mid, width, mid + 46, shade, 0x00000000);
            g.pose().pushMatrix();
            g.pose().translate(cx, top);
            g.pose().scale(scale, scale);
            g.text(font, s.title(), -font.width(s.title()) / 2, 0, white, true);
            g.pose().popMatrix();
            if (!s.text().isEmpty()) {
                g.text(font, s.text(), cx - font.width(s.text()) / 2, top - font.lineHeight - 5, soft, true);
            }
        } else {
            int bar = Math.round(height * 0.11F);
            g.text(font, s.text(), cx - font.width(s.text()) / 2, height - bar - font.lineHeight - 8, white, true);
        }
    }
}
