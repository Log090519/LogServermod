package kr.servermod.reinforce;

import kr.servermod.gui.Sounds;
import kr.servermod.gui.StationTabs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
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
 * 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않는다. 바닐라 모루 창의 옆 탭으로 연다({@link StationTabs}, 11-16 —
 * 그 전엔 보조 손에 망치를 들고 눌렀다).
 *
 * <p>도구는 가방에서 고른다(11-16) — 열 때는 주 손, 주 손에 강화할 인챈트가 없으면 가방에서 그런 것이 붙은 첫 칸(입은 갑옷 포함).
 * 고른 것은 "몇 번 칸"으로만 기억하고(아이템을 옮기지 않는다) 강화할 때 그 칸을 다시 본다.
 */
public final class ReinforceWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 상점·퀘스트 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin, int slot, boolean station) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static ReinforceManager manager;

    private ReinforceWindow() {
    }

    public static void init(ReinforceManager reinforce) {
        manager = reinforce;
    }

    public static boolean open(ServerPlayer player) {
        return open(player, false);
    }

    /**
     * 새 창을 연다. 못 열면 false.
     *
     * @param station 모루 창의 옆 탭으로 열었는지 — 부르는 쪽이 바닐라 창을 이미 닫았다
     */
    public static boolean open(ServerPlayer player, boolean station) {

        if (manager == null || manager.config() == null
                || !ServerPlayNetworking.canSend(player, ReinforceWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다 — 우리 창(직접 그린 창)이나 인벤토리에서 넘어올 때 닫기를 보내면 클라이언트가
        // 지금 창을 한 번 닫으며 마우스를 잡았다 놓아 가운데로 튄다(10-11 사용자: "마우스가 가운데로 온다")
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player, station);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true, ReinforceWindowPayload.NO_RESULT));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/ReinforceWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        return begin(player, false);
    }

    public static int begin(ServerPlayer player, boolean station) {

        // 주 손에 강화할 것이 있으면 그것부터, 아니면 가방에서 그런 것이 붙은 첫 칸(없으면 주 손 그대로)
        int slot = player.getInventory().getSelectedSlot();
        if (manager.entries(player.getMainHandItem()).isEmpty()) {
            List<Integer> tools = tools(player);
            if (!tools.isEmpty()) {
                slot = tools.get(0);
            }
        }

        Session session = new Session(nextId++, player.level().dimension(), player.position(), slot, station);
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

        if (action.action() == ReinforceActionPayload.BACK) {
            // 탭으로 연 창만 돌아갈 곳이 있다. 바닐라 창이 열리면 클라이언트가 우리 창을 바꿔 그린다
            if (session.station() && near(player, session) && StationTabs.back(player)) {
                SESSIONS.remove(uuid);
            } else {
                Sounds.deny(player);
            }
            return;
        }

        if (action.action() == ReinforceActionPayload.PROCESS_TAB) {
            // 모루 셋째 탭 — 강화석 가공 창으로(1.6.0)
            if (session.station() && near(player, session) && kr.servermod.shop.ProcessWindow.open(player)) {
                SESSIONS.remove(uuid);
            } else {
                Sounds.deny(player);
            }
            return;
        }

        int result = ReinforceWindowPayload.NO_RESULT;
        Holder<Enchantment> enchantment = action.action() == ReinforceActionPayload.ATTEMPT && near(player, session)
                ? enchantment(player, action.enchantment()) : null;

        if (action.action() == ReinforceActionPayload.SELECT && valid(player, action.level())) {
            session = new Session(session.id(), session.level(), session.origin(), action.level(), session.station());
            SESSIONS.put(uuid, session);
        } else if (enchantment != null) {
            result = ReinforceGui.attempt(player, manager, tool(player, session.slot()), enchantment, action.level())
                    .ordinal() + 1;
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

    private static boolean valid(ServerPlayer player, int slot) {
        return slot >= 0 && slot < player.getInventory().getContainerSize();
    }

    private static ItemStack tool(ServerPlayer player, int slot) {
        return valid(player, slot) ? player.getInventory().getItem(slot) : ItemStack.EMPTY;
    }

    /** 강화할 수 있는 인챈트가 붙은 것이 든 가방 칸 — 칸 번호 순서(손 줄이 먼저, 입은 갑옷 · 보조 손은 뒤). */
    private static List<Integer> tools(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!manager.entries(inventory.getItem(slot)).isEmpty()) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static ReinforceWindowPayload payload(ServerPlayer player, int session, boolean open, int result) {

        Session opened = SESSIONS.get(player.getUUID());
        boolean ours = opened != null && opened.id() == session;
        int slot = ours ? opened.slot() : player.getInventory().getSelectedSlot();

        List<ReinforceWindowPayload.Entry> entries = new ArrayList<>();

        for (ReinforceManager.Entry entry : manager.entries(tool(player, slot))) {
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
                entries, allowed, slot, tools(player), ours && opened.station());
    }
}
