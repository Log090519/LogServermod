package kr.servermod.enchant;

import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 특별 마법 부여 창 — 서버 쪽. 상자 창({@link EnchantGui}) 대신 직접 그린 창으로(10-11 사용자: "인챈트 GUI 변경").
 * 모양은 클라이언트 {@code EnchantScreen}, 오가는 신호는 {@link EnchantWindowPayload}·{@link EnchantActionPayload}.
 * 보조 손에 강화석을 들고 마법부여대를 누르면 연다({@link EnchantManager#register}).
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 누름은 연 자리(마법부여대 앞)에서
 * {@link #REACH} 안에서만. 부여는 상자 창과 같은 함수({@link EnchantGui#attempt})라 안내·소리가 같다 — 다만 상자 창과 달리
 * 성공해도 닫지 않고 무엇이 깃들었는지 창에 보여 준다(채팅에도 같은 줄). 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는
 * 쪽이 상자 창을 연다.
 */
public final class EnchantWindow {

    /** 연 자리에서 이만큼(블록) 안에서만 누름을 받는다 — 다른 창과 같다. */
    static final double REACH = 8.0;

    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static EnchantManager manager;

    private EnchantWindow() {
    }

    public static void init(EnchantManager enchants) {
        manager = enchants;
    }

    /** 보조 손 강화석으로 마법부여대를 눌렀을 때 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {

        if (manager == null || !ServerPlayNetworking.canSend(player, EnchantWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(닫기를 보내면 마우스가 가운데로 튄다, 0.7.9)
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true, EnchantWindowPayload.NO_RESULT));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/EnchantWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {

        Session session = new Session(nextId++, player.level().dimension(), player.position());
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

        int result = EnchantWindowPayload.NO_RESULT;

        if (action.action() == EnchantActionPayload.ATTEMPT && near(player, session)) {
            result = EnchantGui.attempt(player, manager).ordinal() + 1;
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

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static EnchantWindowPayload payload(ServerPlayer player, int session, boolean open, int result) {

        ItemStack tool = player.getMainHandItem();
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
                current == null ? 0 : enchants.level(tool, current), result);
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
