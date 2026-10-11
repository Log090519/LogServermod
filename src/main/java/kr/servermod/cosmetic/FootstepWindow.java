package kr.servermod.cosmetic;

import kr.servermod.gui.Sounds;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterFootstep;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * 발자국 창 — 서버 쪽. 상자 창({@link FootstepGui}) 대신 직접 그린 창으로(10-11 사용자: 남은 상자 창도 새 창으로).
 * 모양은 클라이언트 {@code FootstepScreen}, 오가는 신호는 {@link FootstepWindowPayload}·{@link FootstepActionPayload}.
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 고르기·켜고 끄기는 상자 창과 같은
 * 함수라 안내·소리·파티클이 같다. 인벤토리 단추로 어디서나 여는 창이라 "연 자리 근처" 조건은 없다.
 * 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class FootstepWindow {

    private static final Map<UUID, Integer> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static FootstepManager manager;
    private static LongSupplier price = () -> 0L;

    private FootstepWindow() {
    }

    /** @param charmPrice 상점의 발자국 값 — 안 샀을 때 창에 보여 준다 */
    public static void init(FootstepManager footsteps, LongSupplier charmPrice) {
        manager = footsteps;
        price = charmPrice;
    }

    /** 인벤토리 발자국 단추 · 옛 부적 우클릭 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {

        if (manager == null || !ServerPlayNetworking.canSend(player, FootstepWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(인벤토리에서 넘어올 때 닫기를 보내면 마우스가 가운데로 튄다).
        // 소리는 인벤토리 단추를 누른 클라이언트가 낸다
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/FootstepWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        int session = nextId++;
        SESSIONS.put(player.getUUID(), session);
        return session;
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 무엇을 누르든 끝나면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, FootstepActionPayload action) {

        UUID uuid = player.getUUID();
        Integer session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session != action.session() || manager == null) {
            return;
        }

        if (action.action() == FootstepActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        FootstepEffect[] effects = FootstepEffect.values();
        WinterFootstep[] steps = WinterFootstep.values();
        int index = action.index();

        switch (action.action()) {
            case FootstepActionPayload.TOGGLE -> FootstepGui.toggle(player, manager);
            case FootstepActionPayload.EFFECT -> {
                if (index >= 0 && index < effects.length) {
                    FootstepGui.chooseEffect(player, manager, effects[index]);
                } else {
                    Sounds.deny(player);
                }
            }
            case FootstepActionPayload.SEASON -> {
                if (index >= 0 && index < steps.length) {
                    FootstepGui.chooseSeason(player, manager, steps[index]);
                } else {
                    Sounds.deny(player);
                }
            }
            default -> Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session, false));
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static FootstepWindowPayload payload(ServerPlayer player, int session, boolean open) {

        boolean owned = FootstepManager.owns(player);
        String selected = "";

        if (owned) {
            WinterFootstep season = manager.seasonFor(player);
            selected = season != null ? season.id() : manager.effect(player).id();
        }

        int seasonOwned = 0;
        WinterFootstep[] steps = WinterFootstep.values();
        for (int i = 0; i < steps.length; i++) {
            if (WinterCosmetics.ownsFootstep(player, steps[i])) {
                seasonOwned |= 1 << i;
            }
        }

        return new FootstepWindowPayload(session, open, owned, manager.enabled(player), selected, seasonOwned,
                price.getAsLong());
    }
}
