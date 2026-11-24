package kr.servermod.dev;

import com.mojang.serialization.DataResult;
import kr.servermod.cosmetic.CosmeticSlots;
import kr.servermod.cosmetic.CosmeticSlots.CosmeticSlot;
import kr.servermod.cosmetic.CosmeticSlots.Part;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.pass.WinterHead;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * /selftest cosmetic — 갑옷 칸 옆 장식품 칸(10-23, {@link CosmeticSlots}). 가짜 플레이어의 진짜 인벤토리 메뉴로 누르고 옮겨 본다.
 * 장식품만 들어가는지, 남의 귀속 물건이 막히는지, Shift+클릭 넣기 · 빼기, 눈 단추, 저장 형태, 죽어도 남는지, 시즌패스
 * "다시 꺼내기" 복사 막기, 남의 것 정리까지.
 */
final class CosmeticSlotTest {

    private CosmeticSlotTest() {
    }

    static int run(CommandSourceStack source, SeasonPassManager pass) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        UUID id = UUID.randomUUID();
        Bot bot = new Bot(level, id);
        InventoryMenu menu = bot.inventoryMenu;

        // ---- 칸 ----
        boolean slots = menu.slots.size() == CosmeticSlots.FIRST_MENU_SLOT + Part.values().length;
        for (Part part : Part.values()) {
            Slot slot = menu.slots.get(CosmeticSlots.FIRST_MENU_SLOT + part.ordinal());
            slots &= slot instanceof CosmeticSlot cosmetic && cosmetic.part() == part;
        }
        report.check("인벤토리 메뉴 " + menu.slots.size() + "칸 — 46~49 가 장식품 칸(머리 · 몸 · 다리 · 발)", slots);

        Slot head = menu.slots.get(CosmeticSlots.FIRST_MENU_SLOT);
        Slot chest = menu.slots.get(CosmeticSlots.FIRST_MENU_SLOT + 1);

        // ---- 들어가는 것 ----
        report.check("머리 장식품 칸: 왕관 · 귀 · 프로펠러 모자 O, 네더라이트 투구 · 가죽 조끼 · 흙 X",
                head.mayPlace(new ItemStack(ModItems.CROWN)) && head.mayPlace(new ItemStack(ModItems.CAT_EARS))
                        && head.mayPlace(new ItemStack(ModItems.PROPELLER_HAT))
                        && !head.mayPlace(new ItemStack(Items.NETHERITE_HELMET))
                        && !head.mayPlace(new ItemStack(Items.LEATHER_CHESTPLATE)) && !head.mayPlace(new ItemStack(Items.DIRT)));
        report.check("몸 장식품 칸엔 아직 들어가는 게 없음(머리 장식 · 가죽 조끼 X)",
                !chest.mayPlace(new ItemStack(ModItems.CROWN)) && !chest.mayPlace(new ItemStack(Items.LEATHER_CHESTPLATE)));

        Bot other = new Bot(level, UUID.randomUUID());
        ItemStack mine = WinterHead.SANTA_HAT.stackFor(bot);
        ItemStack theirs = WinterHead.SANTA_HAT.stackFor(other);
        report.check("시즌패스 산타 모자: 내 것 O · 남에게 귀속된 것 X", head.mayPlace(mine) && !head.mayPlace(theirs));
        report.check("한 칸에 하나씩", head.getMaxStackSize() == 1);

        // ---- Shift+클릭 ----
        bot.getInventory().setItem(10, new ItemStack(ModItems.CROWN));
        menu.clicked(10, 0, ContainerInput.QUICK_MOVE, bot);
        report.check("가방의 왕관을 Shift+클릭 → 머리 장식품 칸으로",
                CosmeticSlots.data(bot).item(Part.HEAD).is(ModItems.CROWN) && bot.getInventory().getItem(10).isEmpty());

        bot.getInventory().setItem(11, new ItemStack(ModItems.PROPELLER_HAT));
        menu.clicked(11, 0, ContainerInput.QUICK_MOVE, bot);
        report.check("장식품 칸이 차 있으면 바닐라대로 투구 칸으로",
                bot.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.PROPELLER_HAT)
                        && CosmeticSlots.data(bot).item(Part.HEAD).is(ModItems.CROWN));

        menu.clicked(CosmeticSlots.FIRST_MENU_SLOT, 0, ContainerInput.QUICK_MOVE, bot);
        report.check("장식품 칸을 Shift+클릭 → 가방으로",
                CosmeticSlots.data(bot).item(Part.HEAD).isEmpty() && bot.getInventory().countItem(ModItems.CROWN) == 1);

        bot.getInventory().setItem(12, new ItemStack(Items.NETHERITE_HELMET));
        bot.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        menu.clicked(12, 0, ContainerInput.QUICK_MOVE, bot);
        report.check("투구는 Shift+클릭해도 장식품 칸이 아니라 투구 칸으로",
                bot.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET) && CosmeticSlots.data(bot).item(Part.HEAD).isEmpty());

        // ---- 손으로 놓기 ----
        bot.getInventory().removeItem(bot.getInventory().findSlotMatchingItem(new ItemStack(ModItems.CROWN)), 1);
        menu.setCarried(new ItemStack(ModItems.CROWN));
        menu.clicked(CosmeticSlots.FIRST_MENU_SLOT, 0, ContainerInput.PICKUP, bot);
        report.check("왕관을 들고 장식품 칸을 누르면 들어감",
                CosmeticSlots.data(bot).item(Part.HEAD).is(ModItems.CROWN) && menu.getCarried().isEmpty());

        menu.setCarried(new ItemStack(Items.DIAMOND_HELMET));
        menu.clicked(CosmeticSlots.FIRST_MENU_SLOT, 0, ContainerInput.PICKUP, bot);
        report.check("투구를 들고 눌러도 안 바뀜(왕관 그대로, 투구는 손에)",
                CosmeticSlots.data(bot).item(Part.HEAD).is(ModItems.CROWN) && menu.getCarried().is(Items.DIAMOND_HELMET));
        menu.setCarried(ItemStack.EMPTY);

        menu.setCarried(theirs.copy());
        menu.clicked(CosmeticSlots.FIRST_MENU_SLOT + 1, 0, ContainerInput.PICKUP, bot);
        report.check("남의 산타 모자는 빈 칸에도 안 들어감", CosmeticSlots.data(bot).item(Part.CHEST).isEmpty());
        menu.setCarried(ItemStack.EMPTY);

        // ---- 눈 단추 ----
        boolean before = CosmeticSlots.data(bot).showsCosmetic(Part.HEAD);
        CosmeticSlots.toggle(bot, Part.HEAD);
        boolean armor = CosmeticSlots.data(bot).armorShown(Part.HEAD) && !CosmeticSlots.data(bot).showsCosmetic(Part.HEAD);
        CosmeticSlots.toggle(bot, Part.HEAD);
        report.check("눈 단추: 처음엔 장식품 보이기 → 누르면 갑옷 보이기 → 다시 장식품",
                before && armor && CosmeticSlots.data(bot).showsCosmetic(Part.HEAD));

        // ---- 저장 형태 ----
        CosmeticSlots.toggle(bot, Part.FEET);
        CosmeticSlots.Data saved = CosmeticSlots.data(bot);
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, source.getServer().registryAccess());
        DataResult<CosmeticSlots.Data> back = CosmeticSlots.Data.CODEC.encodeStart(ops, saved)
                .flatMap(tag -> CosmeticSlots.Data.CODEC.parse(ops, tag));
        CosmeticSlots.Data loaded = back.result().orElse(null);
        report.check("저장했다 읽어도 같음(왕관 · 발 갑옷 보이기)", loaded != null
                && loaded.item(Part.HEAD).is(ModItems.CROWN) && loaded.items().size() == 4 && loaded.hidden() == saved.hidden());
        CosmeticSlots.toggle(bot, Part.FEET);

        // ---- 죽어도 남음 — Fabric 은 "다시 태어난 뒤" 이벤트에서 첨부를 옮긴다(copyOnDeath) ----
        Bot respawned = new Bot(level, id);
        respawned.restoreFrom(bot, false);
        ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(bot, respawned, false);
        report.check("죽고 다시 태어나도 장식품 칸 그대로", CosmeticSlots.data(respawned).item(Part.HEAD).is(ModItems.CROWN));

        // ---- 시즌패스: 장식품 칸에 둔 것도 "가진 것" ----
        // 받는 순간 가방에 하나 들어온다 — 그걸 장식품 칸으로 옮긴다
        WinterCosmetics cosmetics = pass.cosmetics();
        menu.clicked(CosmeticSlots.FIRST_MENU_SLOT, 0, ContainerInput.QUICK_MOVE, bot);
        cosmetics.unlock(bot, WinterCosmetics.Kind.HEAD, WinterHead.SANTA_HAT.id());
        int given = -1;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            if (bot.getInventory().getItem(i).is(ModItems.SANTA_HAT)) {
                given = i;
            }
        }
        // 가방 칸 번호 → 메뉴 칸 번호(핫바 0~8 은 메뉴 36~44)
        menu.clicked(given < 9 ? InventoryMenu.USE_ROW_SLOT_START + given : given, 0, ContainerInput.QUICK_MOVE, bot);
        int count = WinterCosmetics.countItem(bot, WinterHead.SANTA_HAT);
        WinterCosmetics.TakeOut again = cosmetics.takeOut(bot, WinterHead.SANTA_HAT);
        report.check("받은 산타 모자를 장식품 칸에 두면 \"이미 가짐\" — 다시 꺼내기로 하나 더 안 생김(가진 수 " + count
                        + " · 꺼내기 " + again + ")",
                CosmeticSlots.data(bot).item(Part.HEAD).is(ModItems.SANTA_HAT) && bot.getInventory().countItem(ModItems.SANTA_HAT) == 0
                        && count == 1 && again == WinterCosmetics.TakeOut.ALREADY_HAVE);

        // ---- 남의 것 정리(명령어 등으로 들어온 것) ----
        Bot stranger = new Bot(level, UUID.randomUUID());
        stranger.inventoryMenu.slots.get(CosmeticSlots.FIRST_MENU_SLOT).set(mine.copy());
        int removed = cosmetics.checkItems(stranger);
        report.check("남의 장식품 칸에 들어간 내 산타 모자는 사라짐", removed == 1
                && CosmeticSlots.data(stranger).item(Part.HEAD).isEmpty());
        report.check("주인 장식품 칸의 것은 그대로", cosmetics.checkItems(bot) == 0
                && CosmeticSlots.data(bot).item(Part.HEAD).is(ModItems.SANTA_HAT));

        // ---- 1.7.0 겨울 옷: 몸통 · 다리 · 발 칸 ----
        cosmetics.unlock(bot, WinterCosmetics.Kind.TOP, kr.servermod.pass.WinterCloth.SANTA_COAT.id());
        cosmetics.unlock(bot, WinterCosmetics.Kind.SHOES, kr.servermod.pass.WinterCloth.ICE_SKATES.id());
        ItemStack coat = ItemStack.EMPTY;
        ItemStack skates = ItemStack.EMPTY;
        for (int i = 0; i < bot.getInventory().getContainerSize(); i++) {
            ItemStack each = bot.getInventory().getItem(i);
            if (each.is(ModItems.SANTA_COAT)) {
                coat = each;
            } else if (each.is(ModItems.ICE_SKATES)) {
                skates = each;
            }
        }
        report.check("겨울 옷은 제 부위 칸에만 — 코트는 몸통, 스케이트는 발, 머리 · 다리 칸엔 안 들어감",
                !coat.isEmpty() && !skates.isEmpty()
                        && CosmeticSlots.accepts(bot, Part.CHEST, coat) && !CosmeticSlots.accepts(bot, Part.HEAD, coat)
                        && CosmeticSlots.accepts(bot, Part.FEET, skates) && !CosmeticSlots.accepts(bot, Part.LEGS, skates)
                        && CosmeticSlots.accepts(bot, Part.LEGS, new ItemStack(ModItems.CANDY_LEGGINGS)));
        report.check("남의 겨울 옷은 내 칸에 안 들어감(귀속)", !CosmeticSlots.accepts(stranger, Part.CHEST, coat));

        return report.finish("장식품 칸");
    }

    /**
     * /selftest cosmeticduo — 진짜 클라이언트 둘 시험({@code client/DevPreview} cosmeticA · cosmeticB). 접속한 순서대로 A · B 를
     * 스폰 근처에 3칸 떨어져 마주 보게 세우고, 둘 다 네더라이트 투구를 씌우고 가방 첫 칸(9번)에 왕관을 준다. 장식품 칸은 비우고
     * 눈 단추는 처음(장식품 보이기)으로.
     */
    static int openDuo(CommandSourceStack source) {

        Report report = new Report(source);
        var players = source.getServer().getPlayerList().getPlayers();
        ServerLevel level = source.getServer().overworld();
        var spawn = level.getRespawnData().pos();
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, spawn.getX(), spawn.getZ());

        for (int i = 0; i < players.size(); i++) {
            var player = players.get(i);
            player.setAttached(CosmeticSlots.DATA, CosmeticSlots.Data.EMPTY);
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            player.getInventory().setItem(9, new ItemStack(ModItems.CROWN));
            // A 는 남쪽(+Z)을, B 는 북쪽을 본다
            player.teleportTo(level, spawn.getX() + 0.5, y, spawn.getZ() + 0.5 + i * 3, java.util.Set.of(), i == 0 ? 0 : 180, 0, true);
        }

        report.check("진짜 클라이언트 " + players.size() + "명 — 투구 · 가방 9번 왕관 · 장식품 칸 비움 · 마주 보게", players.size() == 2);
        return report.finish("장식품 칸 둘");
    }
}
