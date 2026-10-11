package kr.servermod.reinforce;

import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 추가 강화 창 — 서버 쪽. 상자 창({@link ReinforceGui}) 대신 직접 그린 창으로(10-10 사용자: "우리가 바꾼 듯이 직접 만들어서").
 * 모양은 클라이언트 {@code ReinforceScreen}, 오가는 신호는 {@link ReinforceWindowPayload}·{@link ReinforceActionPayload}.
 *
 * <p>상점·퀘스트 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리(모루 앞)에서
 * {@link #REACH} 안에서만. 강화는 상자 창과 같은 함수({@link ReinforceGui#attempt})라 안내·소리·전체 알림이 같다.
 * 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class ReinforceWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 상점·퀘스트 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static ReinforceManager manager;

    private ReinforceWindow() {
    }

    public static void init(ReinforceManager reinforce) {
        manager = reinforce;
    }

    /** 보조 손 망치로 모루를 눌렀을 때 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {

        if (manager == null || manager.config() == null
                || !ServerPlayNetworking.canSend(player, ReinforceWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다 — 우리 창(직접 그린 창)이나 인벤토리에서 넘어올 때 닫기를 보내면 클라이언트가
        // 지금 창을 한 번 닫으며 마우스를 잡았다 놓아 가운데로 튄다(10-11 사용자: "마우스가 가운데로 온다")
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true, ReinforceWindowPayload.NO_RESULT));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/ReinforceWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {

        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);

        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 강화를 누르면 결과와 함께 새 값을 보낸다. */
    public static void handle(ServerPlayer player, ReinforceActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || manager == null || manager.config() == null) {
            return;
        }

        if (action.action() == ReinforceActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        int result = ReinforceWindowPayload.NO_RESULT;
        Holder<Enchantment> enchantment = action.action() == ReinforceActionPayload.ATTEMPT && near(player, session)
                ? enchantment(player, action.enchantment()) : null;

        if (enchantment != null) {
            result = ReinforceGui.attempt(player, manager, enchantment, action.level()).ordinal() + 1;
        } else {
            // 멀리서·모르는 인챈트·조작 — 막힌 소리만(맞는 요청은 attempt 가 결과마다 소리를 낸다)
            Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session.id(), false, result));
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    private static Holder<Enchantment> enchantment(ServerPlayer player, Identifier id) {
        return player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .get(ResourceKey.create(Registries.ENCHANTMENT, id)).map(holder -> (Holder<Enchantment>) holder)
                .orElse(null);
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static ReinforceWindowPayload payload(ServerPlayer player, int session, boolean open, int result) {

        List<ReinforceWindowPayload.Entry> entries = new ArrayList<>();

        for (ReinforceManager.Entry entry : manager.entries(player.getMainHandItem())) {
            ReinforceConfig.Step step = entry.step();
            entries.add(new ReinforceWindowPayload.Entry(
                    entry.enchantment().unwrapKey().map(ResourceKey::identifier).orElseThrow(),
                    entry.level(), entry.vanillaMax(), entry.max(), entry.state().ordinal(),
                    step == null ? 0 : step.hammers(), step == null ? 0 : step.levels(), step == null ? 0 : step.chance()));
        }

        List<ReinforceWindowPayload.Allowed> allowed = new ArrayList<>();
        for (Map.Entry<String, Integer> each : manager.config().maxLevels().entrySet()) {
            Identifier id = Identifier.tryParse(each.getKey());
            if (id != null) {
                allowed.add(new ReinforceWindowPayload.Allowed(id, each.getValue()));
            }
        }

        return new ReinforceWindowPayload(session, open, manager.countHammers(player), player.experienceLevel, result,
                entries, allowed);
    }
}
