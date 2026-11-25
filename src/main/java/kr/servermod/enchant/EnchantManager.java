package kr.servermod.enchant;

import kr.servermod.lobby.LobbyProtection;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Random;

/**
 * 강화석으로 도구에 특별 인챈트를 부여한다.
 *
 * 흐름은 레거시 그대로다. 보조 손에 강화석 계열을 들고 마법부여대를 우클릭하면
 * 바닐라 화면 대신 전용 화면이 열리고, 셋 중 하나를 고르면 무작위로 하나가 붙는다.
 * 확률과 비용도 손대지 않았다.
 */
public class EnchantManager {

    /** 한 번 부여할 때 드는 경험치 레벨. */
    public static final int LEVEL_COST = 10;

    /** 공용 인챈트(수선)가 나올 확률(%). 가공된 강화석이면 더 높다. 11-08 사용자 "수선 확률 2배"(2 · 5 → 4 · 10). */
    private static final int MENDING_CHANCE_PROCESSED = 10;
    private static final int MENDING_CHANCE_RAW = 4;

    private final Random random = new Random();

    private final EnchantEffects effects = new EnchantEffects(this);

    private SpecialEnchants enchants;

    public void onServerStarted(MinecraftServer server) {
        this.enchants = SpecialEnchants.load(server);
        NoMending.bind(enchants.holder(SpecialEnchant.MENDING));
    }

    public SpecialEnchants enchants() {
        return enchants;
    }

    // =========================
    // 마법부여대 가로채기
    // =========================

    public void register() {

        effects.register();

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            BlockPos pos = hit.getBlockPos();

            if (!level.getBlockState(pos).is(Blocks.ENCHANTING_TABLE)) {
                return InteractionResult.PASS;
            }

            // 우리 모드가 있으면 늘 바닐라 창 — 특별 부여는 그 창의 옆 탭으로 연다(11-16 사용자: 보조 손에 드는 대신 단추로).
            // 어느 마법부여대인지 적어 둔다(탭을 누르면 서버가 확인, 우리 창에서 돌아올 때도 쓴다)
            kr.servermod.gui.StationTabs.note(serverPlayer, pos, false);

            if (ServerPlayNetworking.canSend(serverPlayer, EnchantWindowPayload.TYPE)) {
                return InteractionResult.PASS;
            }

            // 우리 모드가 없는 클라이언트는 탭이 없으니 예전대로 — 보조 손에 강화석을 들면 상자 창. 로비(마을) 마법부여대는
            // 강화석 창도 못 연다(11-03 사용자) — 넘기면 뒤에 건 로비 보호가 안내와 함께 막는다
            if (!ModItems.isEnchantStone(player.getOffhandItem()) || LobbyProtection.denies(player, level, pos)) {
                return InteractionResult.PASS;
            }

            EnchantGui.open(serverPlayer, this);

            return InteractionResult.SUCCESS;
        });
    }

    // =========================
    // 부여
    // =========================

    public enum EnchantResult {
        SUCCESS,
        NOT_A_TOOL,
        NOT_ENOUGH_LEVELS,
        NO_STONE,
        NOT_READY
    }

    /** 세 버튼 중 무엇을 눌렀는지는 결과에 영향이 없다 — 고르는 재미만 주는 장치다. */
    public EnchantResult attempt(ServerPlayer player) {
        return attempt(player, player.getMainHandItem());
    }

    /** {@code tool} 은 그 사람 가방의 것 — 새 창은 가방에서 고른 도구를, 상자 창은 주 손을 넘긴다. */
    public EnchantResult attempt(ServerPlayer player, ItemStack tool) {

        if (enchants == null) {
            return EnchantResult.NOT_READY;
        }

        ToolCategory category = ToolCategory.of(tool);

        if (category == null) {
            return EnchantResult.NOT_A_TOOL;
        }

        if (player.experienceLevel < LEVEL_COST) {
            return EnchantResult.NOT_ENOUGH_LEVELS;
        }

        ItemStack stone = findStone(player);

        if (stone == null) {
            return EnchantResult.NO_STONE;
        }

        boolean processed = stone.is(ModItems.PROCESSED_ENCHANT_STONE);

        SpecialEnchant chosen;
        int level;

        int mendingChance = processed ? MENDING_CHANCE_PROCESSED : MENDING_CHANCE_RAW;

        if (random.nextInt(100) < mendingChance) {
            chosen = SpecialEnchant.MENDING;
            level = 1;
        } else {
            List<SpecialEnchant> candidates = SpecialEnchant.forCategory(category);
            chosen = candidates.get(random.nextInt(candidates.size()));
            level = rollLevel(processed);
        }

        // 갑옷의 바닐라 수선은 특별 수선으로 먼저 바꿔 둔다 — 그래야 새 특별 인챈트가 그것까지 덮어씌운다(1.7.0)
        NoMending.toSpecial(tool);
        enchants.apply(tool, chosen, level);

        stone.shrink(1);
        player.giveExperienceLevels(-LEVEL_COST);
        kr.servermod.tutorial.TutorialRun.reached(player, kr.servermod.tutorial.TutorialRun.Goal.ENCHANT);

        return EnchantResult.SUCCESS;
    }

    /** 보조 손 우선, 없으면 인벤토리에서 가공된 강화석 → 원본 강화석 순. */
    private static ItemStack findStone(ServerPlayer player) {

        ItemStack offHand = player.getOffhandItem();

        if (ModItems.isEnchantStone(offHand)) {
            return offHand;
        }

        ItemStack processed = findInInventory(player, ModItems.PROCESSED_ENCHANT_STONE);

        if (processed != null) {
            return processed;
        }

        return findInInventory(player, ModItems.ENCHANT_STONE);
    }

    private static ItemStack findInInventory(Player player,
                                             net.minecraft.world.item.Item item) {

        var items = player.getInventory().getNonEquipmentItems();

        for (ItemStack stack : items) {
            if (stack.is(item)) {
                return stack;
            }
        }

        return null;
    }

    /** 레벨 확률. 가공된 강화석이 더 높은 레벨을 잘 뽑는다. */
    private int rollLevel(boolean processed) {

        int roll = random.nextInt(100);

        if (processed) {
            // 65% / 30% / 5%
            return roll < 65 ? 1 : roll < 95 ? 2 : 3;
        }

        // 80% / 17% / 3%
        return roll < 80 ? 1 : roll < 97 ? 2 : 3;
    }
}
