package kr.servermod.client;

import kr.servermod.pass.WingsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 누가 무슨 등 날개를 달았는지 — 서버가 {@link WingsPayload} 로 알려 준 그대로 들고 있다.
 * {@link WingsLayer} 가 플레이어를 그릴 때마다 여기서 찾는다.
 */
final class WingsClient {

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

    /** 단 날개 id. 없으면 null. */
    static String of(UUID player) {

        // 개발용 미리보기 중이면 모두에게 그 날개를
        if (WingsPreview.current != null) {
            return WingsPreview.current;
        }

        return WINGS.get(player);
    }
}
