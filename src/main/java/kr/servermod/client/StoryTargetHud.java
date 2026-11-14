package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.story.StoryTarget;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;

/**
 * 목표 화살표(11-11 사용자 "퀘스트 위치를 화살표로 띄워주는 것") — 화면 위 가운데(목표 막대 바로 아래)에 목표 쪽을 가리키는 화살표와
 * 남은 거리. 보는 방향을 기준으로 돈다(위 = 정면). 가까이(3칸 안) 오면 숨는다. 대사 상자 · 장면 · 다른 창이 떠 있으면 안 그린다.
 */
public final class StoryTargetHud {

    private static final int TOP = 26;
    private static final int C_ARROW = 0xFFFFD75A;
    private static final int C_EDGE = 0xFF5A3F0C;
    private static final double HIDE_WITHIN = 3.0;

    private static volatile StoryTarget.Payload target = StoryTarget.Payload.NONE;

    private StoryTargetHud() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(StoryTarget.Payload.TYPE, (payload, context) -> target = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> target = StoryTarget.Payload.NONE);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_target"),
                (graphics, delta) -> draw(graphics));
    }

    private static void draw(GuiGraphicsExtractor g) {
        StoryTarget.Payload to = target;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!to.shown() || player == null || minecraft.gui.hud.isHidden() || minecraft.gui.screen() != null) {
            return;
        }
        double dx = to.x() - player.getX();
        double dz = to.z() - player.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        double dy = to.y() - player.getY();
        if (flat < HIDE_WITHIN && Math.abs(dy) < 4) {
            return;
        }
        // 마인크래프트의 방향 값: 0 = 남(+z), 90 = 서(-x). 화면에서는 시계 방향이 오른쪽
        float bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float turn = (float) Math.toRadians(bearing - player.getYRot());

        int cx = g.guiWidth() / 2;
        int cy = TOP + 9;

        g.pose().pushMatrix();
        g.pose().translate(cx, cy);
        g.pose().rotate(turn);
        arrow(g, 1, C_EDGE);
        arrow(g, 0, C_ARROW);
        g.pose().popMatrix();

        Font font = minecraft.font;
        String far = Math.round(flat) + "m" + (dy > 4 ? " ▲" : dy < -4 ? " ▼" : "");
        g.text(font, far, cx - font.width(far) / 2, cy + 12, 0xFFFFF2C4, true);
    }

    /** 위를 가리키는 화살표 — 머리(세모) + 꼬리(막대). grow 만큼 사방으로 키워 테두리를 만든다. */
    private static void arrow(GuiGraphicsExtractor g, int grow, int color) {
        for (int row = 0; row < 7; row++) {
            g.fill(-row - 1 - grow, -8 + row - grow, row + 1 + grow, -7 + row + grow, color);
        }
        g.fill(-2 - grow, -1 - grow, 2 + grow, 7 + grow, color);
    }
}
