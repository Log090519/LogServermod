package kr.servermod.client;

import kr.servermod.story.StoryDialog;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.lwjgl.glfw.GLFW;

/**
 * 이야기 속 짧은 장면(11-01 사용자 — 프롤로그 「창문 너머」): 화면이 어두워졌다가 다른 사람(서버가 세운 엔티티)의 눈으로 바뀌고,
 * 망원경을 들어 확대해 정해진 쪽을 몇 초 본 뒤 다시 어두워졌다 내 시점으로 돌아온다. 끝나면(Esc 로 건너뛰어도) 서버에
 * {@link StoryDialog.Done} — 서버는 그 뒤에 혼잣말 대사를 띄운다.
 *
 * <p>확대는 망원경과 같은 배율(시야 0.1배, {@code mixin/CameraZoomMixin}), 둘레는 바닐라 망원경 그림. 엔티티가 아직 안 왔으면
 * 어두운 채로 조금 기다리고, 끝내 안 오면 건너뛴다.
 */
public final class CutsceneScreen extends Screen {

    private static final Identifier SCOPE = Identifier.withDefaultNamespace("textures/misc/spyglass_scope.png");
    private static final long FADE_MS = 450;
    /** 망원경을 눈에 대는 데 걸리는 시간 — 둘레가 커지며 확대된다. */
    private static final long RAISE_MS = 350;
    private static final long WAIT_ENTITY_MS = 3000;
    private static final float ZOOM = 0.1F;

    private static StoryDialog.Cutscene pending;
    /** 지금 시야 배율(1 = 보통) — CameraZoomMixin 이 읽는다. */
    private static float zoom = 1F;

    private final StoryDialog.Cutscene cut;
    private final long start = System.currentTimeMillis();
    /** 남의 눈으로 바뀐 때(0 = 아직), 내 눈으로 돌아온 때. */
    private long lookedAt;
    private long backAt;
    private boolean finished;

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
                minecraft.setCameraEntity(eye);
                lookedAt = now;
            } else if (now - start > FADE_MS + WAIT_ENTITY_MS) {
                finish(true);
            }
            return;
        }
        long seen = now - lookedAt;
        zoom = seen < RAISE_MS ? 1F - (1F - ZOOM) * ease(seen / (float) RAISE_MS) : ZOOM;
        if (backAt == 0 && seen >= cut.seconds() * 1000L + FADE_MS) {
            back();
            backAt = now;
        } else if (backAt > 0 && now - backAt >= FADE_MS) {
            finish(true);
        }
    }

    private static float ease(float t) {
        return 1F - (1F - t) * (1F - t);
    }

    private void back() {
        zoom = 1F;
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
        if (lookedAt > 0 && backAt == 0) {
            // 망원경 둘레 — 눈에 대는 동안 작은 원이 커진다(바닐라처럼), 원 밖은 검게
            float raised = ease(Math.min(1F, (now - lookedAt) / (float) RAISE_MS));
            int size = Math.round(Math.min(width, height) * (0.5F + 0.625F * raised));
            int x = (width - size) / 2;
            int y = (height - size) / 2;
            g.blit(RenderPipelines.GUI_TEXTURED, SCOPE, x, y, 0F, 0F, size, size, size, size);
            g.fill(0, 0, width, y, 0xFF000000);
            g.fill(0, y + size, width, height, 0xFF000000);
            g.fill(0, y, x, y + size, 0xFF000000);
            g.fill(x + size, y, width, y + size, 0xFF000000);
        }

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
