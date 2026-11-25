package kr.servermod.enchant;

import kr.servermod.gui.Sounds;
import kr.servermod.gui.StationTabs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 특별 마법 부여 창 — 서버 쪽. 상자 창({@link EnchantGui}) 대신 직접 그린 창으로(10-11 사용자: "인챈트 GUI 변경").
 * 모양은 클라이언트 {@code EnchantScreen}, 오가는 신호는 {@link EnchantWindowPayload}·{@link EnchantActionPayload}.
 * 바닐라 마법부여대 창의 옆 탭으로 연다({@link StationTabs}, 11-16 — 그 전엔 보조 손에 강화석을 들고 눌렀다).
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리(마법부여대 앞)에서
 * {@link #REACH} 안에서만. 부여는 상자 창과 같은 함수({@link EnchantGui#attempt})라 안내·소리가 같다 — 다만 상자 창과 달리
 * 성공해도 닫지 않고 창 안에 알린다(채팅은 없음). 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않는다.
 *
 * <p>도구는 가방에서 고른다(11-16) — 열 때는 주 손, 주 손이 도구가 아니면 가방의 첫 도구. 고른 것은 "몇 번 칸"으로만
 * 기억하고(아이템을 옮기지 않는다) 부여할 때 그 칸을 다시 본다.
 */
public final class EnchantWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin, int slot, boolean station) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static EnchantManager manager;

    private EnchantWindow() {
    }

    public static void init(EnchantManager enchants) {
        manager = enchants;
    }

    public static boolean open(ServerPlayer player) {
        return open(player, false);
    }

    /**
     * 새 창을 연다. 못 열면 false.
     *
     * @param station 마법부여대 창의 옆 탭으로 열었는지 — 부르는 쪽이 바닐라 창을 이미 닫았다
     */
    public static boolean open(ServerPlayer player, boolean station) {

        if (manager == null || !ServerPlayNetworking.canSend(player, EnchantWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(닫기를 보내면 마우스가 가운데로 튄다, 0.7.9)
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player, station);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true, EnchantWindowPayload.NO_RESULT));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/EnchantWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        return begin(player, false);
    }

    public static int begin(ServerPlayer player, boolean station) {

        // 갑옷의 바닐라 수선은 창이 "지금 붙은 힘"으로 보이게 특별 수선으로(1.7.0)
        NoMending.scan(player);

        // 주 손이 도구면 그것부터, 아니면 가방의 첫 도구(없으면 주 손 그대로 — 창이 "도구가 없어요")
        int slot = player.getInventory().getSelectedSlot();
        if (ToolCategory.of(player.getMainHandItem()) == null) {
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

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 부여를 누르면 결과와 함께 새 값을 보낸다. */
    public static void handle(ServerPlayer player, EnchantActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || manager == null) {
            return;
        }

        if (action.action() == EnchantActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        if (action.action() == EnchantActionPayload.BACK) {
            // 탭으로 연 창만 돌아갈 곳이 있다. 바닐라 창이 열리면 클라이언트가 우리 창을 바꿔 그린다
            if (session.station() && near(player, session) && StationTabs.back(player)) {
                SESSIONS.remove(uuid);
            } else {
                Sounds.deny(player);
            }
            return;
        }

        int result = EnchantWindowPayload.NO_RESULT;

        if (action.action() == EnchantActionPayload.SELECT && valid(player, action.slot())) {
            session = new Session(session.id(), session.level(), session.origin(), action.slot(), session.station());
            SESSIONS.put(uuid, session);
        } else if (action.action() == EnchantActionPayload.ATTEMPT && near(player, session)) {
            result = EnchantGui.attempt(player, manager, tool(player, session)).ordinal() + 1;
        } else {
            // 멀리서·조작 — 막힌 소리만(맞는 요청은 attempt 가 결과마다 소리를 낸다)
            Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session.id(), false, result));
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    private static boolean valid(ServerPlayer player, int slot) {
        return slot >= 0 && slot < player.getInventory().getContainerSize();
    }

    private static ItemStack tool(ServerPlayer player, Session session) {
        return valid(player, session.slot()) ? player.getInventory().getItem(session.slot()) : ItemStack.EMPTY;
    }

    /** 부여할 수 있는 도구가 든 가방 칸 — 칸 번호 순서(손 줄이 먼저). */
    private static List<Integer> tools(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (ToolCategory.of(inventory.getItem(slot)) != null) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static EnchantWindowPayload payload(ServerPlayer player, int session, boolean open, int result) {

        Session opened = SESSIONS.get(player.getUUID());
        boolean ours = opened != null && opened.id() == session;
        int slot = ours ? opened.slot() : player.getInventory().getSelectedSlot();

        ItemStack tool = valid(player, slot) ? player.getInventory().getItem(slot) : ItemStack.EMPTY;
        ToolCategory category = ToolCategory.of(tool);
        SpecialEnchants enchants = manager.enchants();
        SpecialEnchant current = enchants == null ? null : enchants.current(tool);

        int raw = count(player, ModItems.ENCHANT_STONE);
        int processed = count(player, ModItems.PROCESSED_ENCHANT_STONE);
        ItemStack offhand = player.getOffhandItem();
        // EnchantManager.findStone 과 같은 차례 — 보조 손 먼저, 없으면 가공된 것부터
        int next = ModItems.isEnchantStone(offhand) ? (offhand.is(ModItems.PROCESSED_ENCHANT_STONE) ? 2 : 1)
                : processed > 0 ? 2 : raw > 0 ? 1 : 0;

        return new EnchantWindowPayload(session, open, player.experienceLevel, EnchantManager.LEVEL_COST, raw, processed,
                next, category == null ? -1 : category.ordinal(), current == null ? "" : current.id(),
                current == null ? 0 : enchants.level(tool, current), result, slot, tools(player),
                ours && opened.station());
    }

    private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
        Inventory inventory = player.getInventory();
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
