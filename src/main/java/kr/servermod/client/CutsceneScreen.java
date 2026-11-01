package kr.servermod.client;

import kr.servermod.story.StoryDialog;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.lwjgl.glfw.GLFW;

/**
 * 이야기 속 짧은 장면(11-01 사용자 — 프롤로그 「창문 너머」): 화면이 어두워졌다가 다른 사람(서버가 세운 엔티티)의 어깨 너머 3인칭으로
 * 바뀌어(그 사람은 화면 조금 왼쪽 — 사용자 "3인칭 시점에서 사람이 조금 왼쪽에") 그 사람이 망원경을 들고 보는 쪽을 몇 초 본 뒤 다시
 * 어두워졌다 내 시점으로 돌아온다. 끝나면(Esc 로 건너뛰어도) 서버에 {@link StoryDialog.Done} — 서버는 그 뒤에 혼잣말 대사를 띄운다.
 *
 * <p>카메라는 보이지 않는 갑옷 거치대(월드에 넣지 않음)를 그 사람 뒤 · 오른쪽에 두고 같은 쪽을 보게 한다. 보는 동안 천천히 조금 확대
 * ({@code mixin/CameraZoomMixin}). 엔티티가 아직 안 왔으면 어두운 채로 조금 기다리고, 끝내 안 오면 건너뛴다.
 */
public final class CutsceneScreen extends Screen {

    private static final long FADE_MS = 450;
    private static final long WAIT_ENTITY_MS = 3000;
    /** 보는 동안 이만큼까지 천천히 확대(시야 배율). */
    private static final float ZOOM = 0.8F;
    /** 어깨 너머 카메라 — 그 사람 눈에서 뒤로 · 오른쪽으로 · 위로(칸). 오른쪽에 두면 그 사람이 화면 왼쪽에 선다. */
    private static final double BACK = 3.2;
    private static final double RIGHT = 1.3;
    private static final double UP = 0.35;

    private static StoryDialog.Cutscene pending;
    /** 지금 시야 배율(1 = 보통) — CameraZoomMixin 이 읽는다. */
    private static float zoom = 1F;

    private final StoryDialog.Cutscene cut;
    private final long start = System.currentTimeMillis();
    /** 남의 눈으로 바뀐 때(0 = 아직), 내 눈으로 돌아온 때. */
    private long lookedAt;
    private long backAt;
    private boolean finished;
    /** 장면 동안 손 · 단축바를 숨겼나(F1 과 같은 것) — 돌아올 때 원래대로. */
    private boolean hidHud;

    private CutsceneScreen(StoryDialog.Cutscene cut) {
        super(Component.empty());
        this.cut = cut;
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryDialog.Cutscene.TYPE, (payload, context) -> pending = payload);
        ClientTickEvents.END_CLIENT_TICK.register(CutsceneScreen::tickPending);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            pending = null;
            zoom = 1F;
        });
    }

    /** 미리보기({@link DevPreview}) — 서버에 알리지 않는 장면. */
    static CutsceneScreen preview(int entity, int seconds) {
        return new CutsceneScreen(new StoryDialog.Cutscene(entity, seconds, 0));
    }

    public static float zoom() {
        return zoom;
    }

    /** 대사 상자가 닫히면 띄운다. */
    private static void tickPending(Minecraft minecraft) {
        if (pending == null || minecraft.gui.screen() != null || minecraft.player == null || minecraft.level == null) {
            return;
        }
        StoryDialog.Cutscene next = pending;
        pending = null;
        minecraft.gui.setScreen(new CutsceneScreen(next));
    }

    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        if (lookedAt == 0) {
            if (now - start < FADE_MS) {
                return;
            }
            Entity eye = minecraft.level == null ? null : minecraft.level.getEntity(cut.entity());
            if (eye != null) {
                minecraft.setCameraEntity(shoulder(eye));
                if (!minecraft.gui.hud.isHidden()) {
                    minecraft.gui.hud.toggle();
                    hidHud = true;
                }
                lookedAt = now;
            } else if (now - start > FADE_MS + WAIT_ENTITY_MS) {
                finish(true);
            }
            return;
        }
        long seen = now - lookedAt;
        zoom = 1F - (1F - ZOOM) * ease(Math.min(1F, seen / (float) (cut.seconds() * 1000L + FADE_MS)));
        if (backAt == 0 && seen >= cut.seconds() * 1000L + FADE_MS) {
            back();
            backAt = now;
        } else if (backAt > 0 && now - backAt >= FADE_MS) {
            finish(true);
        }
    }

    /** 그 사람 어깨 너머의 보이지 않는 카메라 — 같은 쪽을 본다. */
    private Entity shoulder(Entity eye) {
        net.minecraft.world.entity.decoration.ArmorStand camera = net.minecraft.world.entity.EntityTypes.ARMOR_STAND.create(minecraft.level,
                net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (camera == null) {
            return eye;
        }
        float yaw = eye.getYRot();
        float pitch = eye.getXRot();
        net.minecraft.world.phys.Vec3 forward = net.minecraft.world.phys.Vec3.directionFromRotation(pitch, yaw);
        double rad = Math.toRadians(yaw);
        net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-Math.cos(rad), 0, -Math.sin(rad));
        net.minecraft.world.phys.Vec3 at = eye.getEyePosition().subtract(forward.scale(BACK)).add(right.scale(RIGHT)).add(0, UP, 0);
        camera.setInvisible(true);
        camera.snapTo(at.x, at.y - camera.getEyeHeight(), at.z, yaw, pitch);
        camera.setYHeadRot(yaw);
        return camera;
    }

    private static float ease(float t) {
        return 1F - (1F - t) * (1F - t);
    }

    private void back() {
        zoom = 1F;
        if (hidHud) {
            hidHud = false;
            if (minecraft.gui.hud.isHidden()) {
                minecraft.gui.hud.toggle();
            }
        }
        if (minecraft.player != null) {
            minecraft.setCameraEntity(minecraft.player);
        }
    }

    /** 끝 — 내 눈으로 돌려놓고 서버에 알린다(close 면 닫기까지). 몇 번 불려도 한 번만. */
    private void finish(boolean close) {
        if (finished) {
            return;
        }
        finished = true;
        back();
        if (cut.token() != 0) {
            ClientPlayNetworking.send(new StoryDialog.Done(cut.token()));
        }
        if (close) {
            onClose();
        }
    }

    @Override
    public void removed() {
        // 다른 화면에 밀려 닫히거나(쓰러짐 · 불러오기) 접속이 끊겨도 시점은 꼭 돌려놓는다 — 새 화면은 그대로 둔다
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

        long now = System.currentTimeMillis();
        // 어두워졌다 밝아지기: 처음(내 눈 → 어둠) · 남의 눈으로 바뀐 직후(어둠 → 밝음) · 끝나기 전(→ 어둠) · 돌아온 뒤(어둠 → 밝음)
        float dark;
        if (lookedAt == 0) {
            dark = Math.min(1F, (now - start) / (float) FADE_MS);
        } else if (backAt > 0) {
            dark = 1F - Math.min(1F, (now - backAt) / (float) FADE_MS);
        } else {
            long seen = now - lookedAt;
            long end = cut.seconds() * 1000L + FADE_MS;
            if (seen < FADE_MS) {
                dark = 1F - seen / (float) FADE_MS;
            } else if (seen > end - FADE_MS) {
                dark = Math.min(1F, (seen - (end - FADE_MS)) / (float) FADE_MS);
            } else {
                dark = 0F;
            }
        }
        if (dark > 0F) {
            g.fill(0, 0, width, height, Math.round(dark * 255) << 24);
        }
    }
}
