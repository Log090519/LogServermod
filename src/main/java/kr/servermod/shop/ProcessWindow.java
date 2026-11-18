package kr.servermod.shop;

import kr.servermod.enchant.ModItems;
import kr.servermod.gui.Sounds;
import kr.servermod.gui.StationTabs;
import kr.servermod.reinforce.ReinforceWindow;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 강화석 가공 창 — 서버 쪽(1.6.0 — 11-19 사용자 "가공은 강화 특별 인챈트처럼 모루로 이전"). 상점 창의 「가공」을 빼고
 * 모루 창 옆 탭 셋째(모루 · 추가 강화 · 가공)로 옮겼다. 모양은 클라이언트 {@code ProcessScreen}.
 *
 * <p>추가 강화 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리(모루 앞)에서
 * {@link #REACH} 안에서만. 가공 자체는 상점 때와 같은 함수({@link ShopGui#process})라 값 · 소리 · 안내가 같다.
 * 우리 모드가 없는 클라이언트면 열지 않는다(그런 클라이언트는 상점의 상자 창 「가공」을 그대로 쓴다).
 */
public final class ProcessWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static ShopManager shop;

    private ProcessWindow() {
    }

    public static void init(ShopManager manager) {
        shop = manager;
    }

    /** 새 창을 연다(모루 옆 탭에서 — 부르는 쪽이 바닐라 창을 이미 닫았다). 못 열면 false. */
    public static boolean open(ServerPlayer player) {

        if (shop == null || !ServerPlayNetworking.canSend(player, ProcessWindowPayload.TYPE)) {
            return false;
        }

        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/ProcessWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);
        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. */
    public static void handle(ServerPlayer player, ProcessActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        if (session == null || session.id() != action.session() || shop == null) {
            return;
        }

        switch (action.action()) {
            case ProcessActionPayload.CLOSE -> SESSIONS.remove(uuid);
            case ProcessActionPayload.BACK -> {
                // 바닐라 모루 창이 열리면 클라이언트가 우리 창을 바꿔 그린다
                if (near(player, session) && StationTabs.back(player)) {
                    SESSIONS.remove(uuid);
                } else {
                    Sounds.deny(player);
                }
            }
            case ProcessActionPayload.REINFORCE -> {
                if (near(player, session) && ReinforceWindow.open(player, true)) {
                    SESSIONS.remove(uuid);
                } else {
                    Sounds.deny(player);
                }
            }
            case ProcessActionPayload.PROCESS -> {
                if (near(player, session)) {
                    ShopGui.process(player, shop);
                } else {
                    Sounds.deny(player);
                }
                ServerPlayNetworking.send(player, payload(player, session.id(), false));
            }
            default -> Sounds.deny(player);
        }
    }

    /** 이 사람의 지금 창 번호 — 없으면 -1(시험). */
    public static int sessionOf(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? -1 : session.id();
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static ProcessWindowPayload payload(ServerPlayer player, int session, boolean open) {
        return new ProcessWindowPayload(session, open, shop.countItems(player, ModItems.ENCHANT_STONE),
                shop.countItems(player, ModItems.PROCESSED_ENCHANT_STONE), shop.coins(player), ShopManager.PROCESS_COST);
    }
}
