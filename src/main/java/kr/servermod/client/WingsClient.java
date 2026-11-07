package kr.servermod.client;

import kr.servermod.pass.WinterWings;
import kr.servermod.pass.WingsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 누가 무슨 겉날개 스킨을 골랐는지 — 서버가 {@link WingsPayload} 로 알려 준 그대로 들고 있다.
 * 겉날개를 그릴 때마다 {@code mixin/ElytraSkinMixin} 이 여기서 찾는다.
 */
public final class WingsClient {

    private static final Map<UUID, String> WINGS = new ConcurrentHashMap<>();

    private WingsClient() {
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(WingsPayload.TYPE, (payload, context) -> {
            if (payload.wings().isEmpty()) {
                WINGS.remove(payload.player());
            } else {
                WINGS.put(payload.player(), payload.wings());
            }
        });

        // 다른 서버로 옮겨 갔을 때 남의 날개가 남지 않게
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WINGS.clear());
    }

    /** 고른 날개 id. 없으면 null. */
    static String of(UUID player) {

        // 개발용 미리보기 중이면 모두에게 그 날개를
        if (DevPreview.wings != null) {
            return DevPreview.wings;
        }

        return WINGS.get(player);
    }

    /**
     * 이 사람의 겉날개에 입힐 그림. 없으면 null(바닐라 그대로).
     *
     * <p>렌더 상태에는 플레이어 UUID 가 없고 엔티티 번호({@code state.id})만 있어서, 월드에서 그 엔티티를 찾아 UUID 로 바꾼다.
     */
    public static Identifier elytraSkin(HumanoidRenderState state) {

        ClientLevel level = Minecraft.getInstance().level;

        if (level == null || !(state instanceof AvatarRenderState avatar)
                || !(level.getEntity(avatar.id) instanceof Player player)) {
            return null;
        }

        String wings = of(player.getUUID());

        // 없어진 날개 id 가 오면 그림이 없어 보라색 체크무늬가 된다 — 바닐라 그대로
        return wings == null || WinterWings.byId(wings) == null ? null : WinterWings.texture(wings);
    }
}
