package kr.servermod.dev;

import kr.servermod.backpack.Backpack;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Managers;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.tutorial.TutorialRun;
import kr.servermod.tutorial.TutorialStage;
import kr.servermod.tutorial.TutorialStage.Station;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

import static kr.servermod.dev.SelfTest.count;

/**
 * /selftest tutorialrun — 튜토리얼 무대(11-04): 무대 · 정거장 주민, 시작하면 맡기고 연습 물건, 단계가 차례대로만 넘어감, 끝나면
 * 물건 · 잎 · 경험치 · 게임 모드 · 자리가 그대로 돌아옴, 무대 안에서 각 시스템이 "없던 일"로 굴러감(판매 장부 · 해금 구매 · 발전 과제 점수 ·
 * 쓰러짐), 연습용 배낭, 귀환 주문서로 끝, 도중에 나갔다 들어오면 돌려받음. 가짜 플레이어는 다른 월드로 실제로 안 가서 무대 안 시험은
 * 무대 월드에 만든 같은 사람(같은 UUID)으로 한다.
 */
final class TutorialRunTest {

    private TutorialRunTest() {
    }

    static int run(CommandSourceStack source, Managers m) {

        Report report = new Report(source);
        TutorialRun run = TutorialRun.instance();
        ServerLevel overworld = source.getServer().overworld();
        ServerLevel stage = source.getServer().getLevel(TutorialStage.KEY);

        report.check("무대 월드가 있고 지어져 있음", stage != null && TutorialStage.built(stage) && run != null);
        if (stage == null || run == null) {
            return report.finish("튜토리얼 무대");
        }

        // 가짜 플레이어는 청크를 깨우지 못해서 정거장 청크를 붙잡아 엔티티가 돌게 한 뒤(몇 틱 뒤) 이어서 본다
        // 주민은 정거장 북쪽(z −2.5)이라 바로 북쪽 청크(z −1)도 — 사람이 지나가면 둘 다 깨어난다
        for (Station station : Station.values()) {
            BlockPos at = BlockPos.containing(TutorialStage.stationSpot(station));
            stage.setChunkForced(at.getX() >> 4, 0, true);
            stage.setChunkForced(at.getX() >> 4, -1, true);
        }
        SelfTest.later(40, () -> flow(report, source, m, run, overworld, stage));
        return report.finish("튜토리얼 무대(준비)");
    }

    private static void flow(Report report, CommandSourceStack source, Managers m, TutorialRun run, ServerLevel overworld,
                             ServerLevel stage) {

        TutorialStage.ensureNpcs(stage);
        TutorialStage.ensureNpcs(stage);
        boolean npcs = true;
        for (Station station : Station.values()) {
            npcs &= npc(stage, station) != null;
        }
        StringBuilder state = new StringBuilder();
        for (Station station : Station.values()) {
            BlockPos at = BlockPos.containing(TutorialStage.stationSpot(station));
            state.append(station.ordinal()).append(stage.isPositionEntityTicking(at) ? "T" : "-")
                    .append(stage.getEntities(EntityTypeTest.forClass(Villager.class), v -> TutorialStage.stationOf(v) == station).size())
                    .append(' ');
        }
        report.check("정거장 주민 일곱 · 이름표로 정거장을 앎 [" + state.toString().trim() + "]", npcs && Station.values().length == 7);

        // ---- 시작 · 맡기기
        BlockPos spot = new BlockPos(5000, 101, 5160);
        overworld.getChunk(spot);
        Bot player = ShopTest.fresh(overworld, m.coins(), 1_234, spot);
        UUID id = player.getUUID();
        player.getInventory().setItem(3, new ItemStack(Items.DIRT, 5));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        player.setExperienceLevels(7);
        player.setGameMode(GameType.SURVIVAL);

        boolean started = run.start(player);
        ItemStack sword = player.getInventory().getItem(0);
        Holder<Enchantment> sharpness = overworld.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SHARPNESS);
        report.check("시작 → 맡김 · 연습 물건(날카로움 V 철 검 · 당근 16 · 망치 · 주문서 · 왼손 강화석) · 40레벨 · 모험 모드 · 무대로",
                started && run.hasStash(id) && run.step(player) == 0 && sword.is(Items.IRON_SWORD)
                        && EnchantmentHelper.getItemEnchantmentLevel(sharpness, sword) == 5
                        && count(player, Items.CARROT) == 16 && count(player, ModItems.REINFORCE_HAMMER) == 1
                        && count(player, ModItems.RETURN_SCROLL) == 1 && player.getOffhandItem().is(ModItems.ENCHANT_STONE)
                        && count(player, Items.DIRT) == 0 && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                        && player.experienceLevel == 40 && player.gameMode() == GameType.ADVENTURE
                        && player.teleports.getLast().newLevel() == stage);
        report.check("튜토리얼 중엔 다시 시작 못 함", !run.start(player));

        // ---- 무대 안의 같은 사람(가짜 플레이어는 월드를 못 옮겨서) — 단계는 차례대로만
        Bot in = new Bot(stage, id);
        Vec3 at = TutorialStage.startSpot();
        in.setPos(at.x, at.y, at.z);
        copyKit(player, in);

        TutorialRun.reached(in, TutorialRun.Goal.SELL);
        boolean order = run.step(in) == 0;
        talk(in, stage, Station.QUEST);
        order &= run.step(in) == 0;
        talk(in, stage, Station.SHOP);
        report.check("차례가 아닌 일은 넘어가지 않음 · 상점 주민에게 말 걸면 다음(판매)", order && run.step(in) == 1);

        long coinsBefore = m.coins().getCoins(id);
        m.shop().sell(in, Items.CARROT, 16);
        report.check("무대에서 당근 팔기 → 다음(구매) · 잎은 들어오지만 오늘 판매량엔 안 셈",
                run.step(in) == 2 && m.coins().getCoins(id) > coinsBefore && m.shop().soldToday(in, Items.CARROT) == 0);

        report.check("무대에선 해금(배낭 · 발자국) 못 삼", m.shop().buy(in, ModItems.BACKPACK, 1) < 0
                && m.shop().buy(in, ModItems.FOOTSTEP_CHARM, 1) < 0 && !Backpack.owns(in));
        m.shop().buy(in, Items.GLASS, 1);
        report.check("유리 하나 사기 → 다음(퀘스트 주민)", run.step(in) == 3);

        talk(in, stage, Station.QUEST);
        talk(in, stage, Station.SMITH);
        report.check("퀘스트 주민 → 대장장이 → 특별 마법 부여 단계", run.step(in) == 5);

        in.setItemInHand(InteractionHand.MAIN_HAND, in.getInventory().getItem(0));
        boolean enchanted = m.enchanting().attempt(in) == kr.servermod.enchant.EnchantManager.EnchantResult.SUCCESS;
        report.check("강화석으로 특별 마법 부여(10레벨) → 다음(추가 강화)", enchanted && run.step(in) == 6 && in.experienceLevel == 30);

        m.reinforce().attempt(in, sharpness, 5);
        report.check("추가 강화 한 번(성공이든 실패든) → 다음(시즌패스 안내원) · 망치 · 30레벨 씀",
                run.step(in) == 7 && count(in, ModItems.REINFORCE_HAMMER) == 0 && in.experienceLevel == 0);

        talk(in, stage, Station.BUTTONS);
        TutorialRun.reached(in, TutorialRun.Goal.PASS);
        Backpack.open(in);
        boolean practice = in.containerMenu instanceof ChestMenu chest && chest.getContainer().getContainerSize() == Backpack.SIZE;
        in.closeContainer();
        report.check("시즌패스 창 → 배낭 단추 = 연습용 배낭(진짜 배낭 아님) → 다음(대결장 관리인)",
                practice && run.step(in) == 10 && !Backpack.owns(in));

        int pointsBefore = m.pass().points(in);
        var advancement = source.getServer().getAdvancements().getAllAdvancements().stream()
                .filter(holder -> holder.value().display().isPresent()).findFirst().orElseThrow();
        m.pass().onAdvancement(in, advancement);
        boolean dead = ServerLivingEntityEvents.ALLOW_DEATH.invoker().allowDeath(in, stage.damageSources().generic(), 100F);
        report.check("무대에선 발전 과제 시즌패스 점수 없음 · 쓰러지지 않고 정거장으로",
                m.pass().points(in) == pointsBefore && !dead && in.getHealth() == in.getMaxHealth());

        talk(in, stage, Station.PVP);
        talk(in, stage, Station.EXIT);
        report.check("대결장 관리인 → 귀환 안내원 → 마지막 단계(귀환 주문서)", run.step(in) == LAST_STEP);

        // ---- 귀환 주문서 → 끝, 맡긴 그대로(무대에서 번 잎은 없던 일)
        SelfTest.online(in, true);
        in.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.RETURN_SCROLL));
        in.gameMode.useItem(in, stage, in.getMainHandItem(), InteractionHand.MAIN_HAND);
        boolean noWindow = in.containerMenu == in.inventoryMenu;

        SelfTest.later(70, () -> {
            report.check("무대에선 귀환 주문서가 창 없이 3초 뒤 → 튜토리얼 끝 · 맡긴 그대로(흙 5 · 투구 · 잎 1,234 · 7레벨 · 서바이벌 · 원래 자리)",
                    noWindow && run.step(in) == -1 && !run.hasStash(id) && count(in, Items.DIRT) == 5
                            && in.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET) && count(in, Items.CARROT) == 0
                            && count(in, ModItems.RETURN_SCROLL) == 0 && m.coins().getCoins(id) == 1_234
                            && in.experienceLevel == 7 && in.gameMode() == GameType.SURVIVAL
                            && in.teleports.getLast().newLevel() == overworld
                            && in.teleports.getLast().position().distanceTo(Vec3.atBottomCenterOf(spot)) < 1.5);
            SelfTest.online(in, false);

            // ---- 도중에 나갔다 들어오면 돌려받음
            Bot leaver = ShopTest.fresh(overworld, m.coins(), 50, spot);
            leaver.getInventory().setItem(5, new ItemStack(Items.EMERALD, 3));
            leaver.setHealth(7F);
            leaver.getFoodData().setFoodLevel(5);
            leaver.setOnGround(true);
            // /튜토리얼 로 연다(11-12) — 불이 붙어 있으면 안 열림(비상 탈출 막기), 끄면 열림 · 체력 · 배고픔을 가득 채움
            leaver.setRemainingFireTicks(100);
            boolean burning = kr.servermod.tutorial.WelcomeTutorial.stage(leaver);
            leaver.setRemainingFireTicks(0);
            boolean opened = kr.servermod.tutorial.WelcomeTutorial.stage(leaver);
            report.check("/튜토리얼 — 불붙은 채로는 안 열림 · 꺼지면 무대로 · 체력 · 배고픔 가득",
                    !burning && opened && run.hasStash(leaver.getUUID()) && leaver.getHealth() == leaver.getMaxHealth()
                            && leaver.getFoodData().getFoodLevel() == 20);
            // 무대에선 장식품 칸이 잠기고 칭호를 못 산다(11-16) — 나올 때 잎이 돌아오니, 안 막으면 왕관 · 칭호가 공짜가 된다
            boolean slotsLocked = true;
            int cosmeticSlots = 0;
            // 가짜 플레이어는 보내도 월드가 안 바뀌어서, 무대 월드에 선 봇으로 본다
            Bot inside = new Bot(source.getServer().getLevel(TutorialStage.KEY), java.util.UUID.randomUUID(), "StageShopper");
            kr.servermod.name.Title forSale = kr.servermod.name.TitleCatalog.SHOP.getFirst();
            m.coins().createPlayer(inside.getUUID(), "StageShopper");
            m.coins().addCoins(inside.getUUID(), forSale.price());
            for (net.minecraft.world.inventory.Slot slot : inside.inventoryMenu.slots) {
                if (slot instanceof kr.servermod.cosmetic.CosmeticSlots.CosmeticSlot cosmetic) {
                    cosmeticSlots++;
                    if (cosmetic.part() == kr.servermod.cosmetic.CosmeticSlots.Part.HEAD) {
                        slotsLocked &= !slot.mayPlace(new ItemStack(kr.servermod.enchant.ModItems.CROWN));
                    }
                    slotsLocked &= !slot.mayPickup(inside);
                }
            }
            kr.servermod.name.NameStyleManager.Result bought = m.styles().buy(inside, forSale);
            report.check("무대에선 장식품 칸 " + cosmeticSlots + "개가 잠김 · 칭호를 못 삼(" + bought + ", 잎 그대로)",
                    cosmeticSlots > 0 && slotsLocked && bought == kr.servermod.name.NameStyleManager.Result.FAILED
                            && !m.styles().owns(inside, forSale) && m.coins().getCoins(inside.getUUID()) == forSale.price());
            inside.discard();
            // 무대에서 잎이 오간 것(11-16): 상점에서 30 을 쓰고(되돌려받음) · 무대에 있는 동안 999 를 받고(그대로 남음) ·
            // 다른 데 20 을 씀(진짜로 쓴 것) → 나오면 50 + 999 − 20
            // 무대 밖에서 사고판 것은 안 적는다(11-16 — 무대를 빠져나간 채 진짜 상점에서 산 값을 나올 때 돌려받으면 안 된다).
            // 가짜 플레이어는 월드가 안 바뀌니, 무대 안의 그 사람은 같은 UUID 로 무대 월드에 세운 봇으로 본다
            m.coins().removeCoins(leaver.getUUID(), 30);
            TutorialRun.traded(leaver, 30);
            boolean outsideIgnored = run.refundForTest(leaver.getUUID()) == 0;
            Bot leaverInStage = new Bot(source.getServer().getLevel(TutorialStage.KEY), leaver.getUUID(), "StageLeaver");
            TutorialRun.traded(leaverInStage, 30);
            leaverInStage.discard();
            m.coins().addCoins(leaver.getUUID(), 999);
            m.coins().removeCoins(leaver.getUUID(), 20);
            boolean noted = outsideIgnored && run.refundForTest(leaver.getUUID()) == 30;
            run.forget(leaver.getUUID());
            run.onJoin(leaver);
            report.check("도중에 끊기고 다시 들어오면 맡긴 것을 돌려받음(에메랄드 3 · 체력 7 · 배고픔 5) · 잎은 무대 상점에서 쓴 30 만 되돌림(받은 999 는 남고 다른 데 쓴 20 은 쓴 것 → "
                    + m.coins().getCoins(leaver.getUUID()) + ")", !run.hasStash(leaver.getUUID())
                    && count(leaver, Items.EMERALD) == 3 && count(leaver, Items.CARROT) == 0
                    && noted && run.refundForTest(leaver.getUUID()) == 0
                    && m.coins().getCoins(leaver.getUUID()) == 50 + 999 - 20 && run.step(leaver) == -1
                    && leaver.getHealth() == 7F && leaver.getFoodData().getFoodLevel() == 5);
            for (Station station : Station.values()) {
                BlockPos chunk = BlockPos.containing(TutorialStage.stationSpot(station));
                stage.setChunkForced(chunk.getX() >> 4, 0, false);
                stage.setChunkForced(chunk.getX() >> 4, -1, false);
            }
            report.finish("튜토리얼 무대(3초 뒤 확인)");
        });
    }

    /** 마지막 단계(귀환 주문서) 번호 — 13단계. */
    private static final int LAST_STEP = 12;

    private static void copyKit(Bot from, Bot to) {
        for (int i = 0; i < from.getInventory().getContainerSize(); i++) {
            to.getInventory().setItem(i, from.getInventory().getItem(i).copy());
        }
        to.setExperienceLevels(from.experienceLevel);
        to.setGameMode(from.gameMode());
    }

    private static void talk(Bot bot, ServerLevel stage, Station station) {
        Villager villager = npc(stage, station);
        if (villager != null) {
            UseEntityCallback.EVENT.invoker().interact(bot, stage, InteractionHand.MAIN_HAND, villager, null);
        }
    }

    private static Villager npc(ServerLevel stage, Station station) {
        return stage.getEntities(EntityTypeTest.forClass(Villager.class), villager -> TutorialStage.stationOf(villager) == station)
                .stream().findFirst().orElse(null);
    }
}
