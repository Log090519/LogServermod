package kr.servermod.reinforce;

import kr.servermod.enchant.ModItems;
import kr.servermod.gui.ChestGui;
import kr.servermod.lobby.LobbyProtection;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * 추가 강화 — 인챈트를 바닐라 최대 레벨 너머로 올린다(효율 VI, VII …).
 *
 * <p>보조 손에 강화 망치를 들고 모루를 우클릭하면 전용 화면이 열리고, 주 손 도구의 인챈트를
 * 한 단계씩 올린다. 망치가 없으면 평소 모루 그대로다 — 강화석을 들고 마법부여대를 쓰는 것과
 * 같은 규칙이라, 서버에 "특별한 걸 들고 쓰면 전용 화면"이라는 규칙이 하나로 통일된다.
 *
 * <p>코인은 망치를 살 때 빠지고, 강화는 망치와 경험치만 쓴다. 실패하면 둘만 잃고 인챈트는
 * 그대로다(파괴·하락 없음). 상한 없는 소모처라 하드 유저의 남는 코인을 흡수하는 게 목적이다.
 *
 * <p>효과는 바닐라가 알아서 키운다 — 26.2 인챈트는 전부 레벨에 비례하는 식(linear 등)으로 정의돼
 * 있어서 최대를 넘겨도 계산이 그대로 이어진다. 모루에 합치면 최대로 깎이는 문제는
 * {@code AnvilKeepLevelMixin} 이 막는다.
 */
public class ReinforceManager {

    private final Random random = new Random();

    /** 인챈트 하나를 끝까지 올렸을 때. 업적 칭호([대장장이])가 여기 걸린다. */
    private Consumer<ServerPlayer> onMaxed = player -> {
    };

    private MinecraftServer server;
    private ReinforceConfig config;

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        this.config = ReinforceConfig.load();
    }

    public void register() {

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            if (!level.getBlockState(hit.getBlockPos()).is(BlockTags.ANVIL)) {
                return InteractionResult.PASS;
            }

            // 우리 모드가 있으면 늘 바닐라 창 — 추가 강화는 그 창의 옆 탭으로 연다(11-16 사용자: 보조 손에 드는 대신 단추로)
            kr.servermod.gui.StationTabs.note(serverPlayer, hit.getBlockPos(), true);

            if (ServerPlayNetworking.canSend(serverPlayer, ReinforceWindowPayload.TYPE)) {
                return InteractionResult.PASS;
            }

            // 우리 모드가 없는 클라이언트는 탭이 없으니 예전대로 — 보조 손에 망치를 들면 상자 창. 로비(마을) 모루는 망치 창도
            // 못 연다(11-03 사용자) — 넘기면 뒤에 건 로비 보호가 안내와 함께 막는다
            if (config == null || !player.getOffhandItem().is(ModItems.REINFORCE_HAMMER)
                    || LobbyProtection.denies(player, level, hit.getBlockPos())) {
                return InteractionResult.PASS;
            }

            ChestGui.open(serverPlayer, new ReinforceGui(this));

            return InteractionResult.SUCCESS;
        });
    }

    public void onMaxed(Consumer<ServerPlayer> listener) {
        this.onMaxed = listener;
    }

    public ReinforceConfig config() {
        return config;
    }

    // =========================
    // 무엇을 올릴 수 있나
    // =========================

    public enum State {
        /** 바닐라 최대까지 먼저 올려야 한다 — 마법부여대·모루로 되는 구간은 망치를 쓰지 않는다. */
        BELOW_VANILLA_MAX,
        UPGRADABLE,
        MAXED
    }

    /**
     * 도구에 붙은 허용 인챈트 하나.
     *
     * @param step 지금 레벨에서 한 단계 올릴 때 드는 것. 올릴 수 없는 상태면 null.
     */
    public record Entry(Holder<Enchantment> enchantment, int level, int vanillaMax, int max,
                        ReinforceConfig.Step step) {

        public State state() {
            if (level < vanillaMax) {
                return State.BELOW_VANILLA_MAX;
            }
            return level >= max ? State.MAXED : State.UPGRADABLE;
        }
    }

    /** 이 도구에 붙은 인챈트 중 허용 목록에 있는 것. 붙은 순서대로. */
    public List<Entry> entries(ItemStack tool) {

        List<Entry> entries = new ArrayList<>();

        if (config == null || tool.isEmpty()) {
            return entries;
        }

        for (var enchantment : tool.getEnchantments().entrySet()) {

            Entry entry = entry(enchantment.getKey(), enchantment.getIntValue());

            if (entry != null) {
                entries.add(entry);
            }
        }

        return entries;
    }

    /** 허용 목록에 없거나 최대가 바닐라보다 낮게 적혀 있으면 null. */
    private Entry entry(Holder<Enchantment> enchantment, int level) {

        int max = config.maxLevel(enchantment.getRegisteredName());
        int vanillaMax = enchantment.value().getMaxLevel();

        if (max <= vanillaMax) {
            return null;
        }

        boolean upgradable = level >= vanillaMax && level < max;

        return new Entry(enchantment, level, vanillaMax, max,
                upgradable ? config.step(level - vanillaMax) : null);
    }

    // =========================
    // 강화
    // =========================

    public enum Outcome {
        SUCCESS,
        FAILURE,
        NO_HAMMERS,
        NO_LEVELS,
        /** 창을 연 뒤 도구가 바뀌었거나 레벨이 달라졌다. 엉뚱한 걸 올리면 안 되므로 멈춘다. */
        CHANGED
    }

    /**
     * 주 손 도구의 {@code enchantment} 를 {@code expectedLevel} 에서 한 단계 올린다.
     *
     * <p>비용을 먼저 전부 확인하고, 둘 다 되면 그때 거둔다. 하나만 빠지고 멈추는 일이 없게.
     */
    public Outcome attempt(ServerPlayer player, Holder<Enchantment> enchantment, int expectedLevel) {
        return attempt(player, player.getMainHandItem(), enchantment, expectedLevel);
    }

    /** {@code tool} 은 그 사람 가방의 것 — 새 창은 가방에서 고른 도구를, 상자 창은 주 손을 넘긴다. */
    public Outcome attempt(ServerPlayer player, ItemStack tool, Holder<Enchantment> enchantment, int expectedLevel) {

        int level = EnchantmentHelper.getItemEnchantmentLevel(enchantment, tool);

        if (level != expectedLevel) {
            return Outcome.CHANGED;
        }

        Entry entry = entry(enchantment, level);

        if (entry == null || entry.state() != State.UPGRADABLE) {
            return Outcome.CHANGED;
        }

        ReinforceConfig.Step step = entry.step();

        if (countHammers(player) < step.hammers()) {
            return Outcome.NO_HAMMERS;
        }

        if (player.experienceLevel < step.levels()) {
            return Outcome.NO_LEVELS;
        }

        removeHammers(player, step.hammers());
        player.giveExperienceLevels(-step.levels());
        // 튜토리얼 — 성공이든 실패든 해 본 것으로
        kr.servermod.tutorial.TutorialRun.reached(player, kr.servermod.tutorial.TutorialRun.Goal.REINFORCE);

        if (random.nextInt(100) >= step.chance()) {
            return Outcome.FAILURE;
        }

        EnchantmentHelper.updateEnchantments(tool, mutable -> mutable.set(enchantment, level + 1));

        // 끝까지 올린 건 서버 전체에 알린다 — "서버 최초 효율 VII" 같은 기록거리가 된다. 튜토리얼 무대에선 안 알리고 칭호도 없다
        // (거기서 산 망치는 잎을 되돌려 공짜다)
        if (level + 1 >= entry.max() && !kr.servermod.tutorial.TutorialRun.inStage(player)) {
            announce(player, tool, enchantment, level + 1);
            onMaxed.accept(player);
        }

        return Outcome.SUCCESS;
    }

    private void announce(ServerPlayer player, ItemStack tool, Holder<Enchantment> enchantment, int level) {

        if (server == null) {
            return;
        }

        server.getPlayerList().broadcastSystemMessage(Component.empty()
                .append(Component.literal("[강화] ").withStyle(ChatFormatting.GOLD))
                .append(player.getDisplayName())
                .append(Component.literal("님이 ").withStyle(ChatFormatting.YELLOW))
                // 아이템 본래 이름 — 모루로 바꾼 이름(아무 글 50자)이 서버 전체 방송에 그대로 실리지 않게(11-16 점검)
                .append(tool.getItemName())
                .append(Component.literal("의 ").withStyle(ChatFormatting.YELLOW))
                .append(Enchantment.getFullname(enchantment, level).copy().withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" 강화에 성공했습니다!").withStyle(ChatFormatting.YELLOW)), false);
    }

    // =========================
    // 망치 세기 / 거두기 — 보조 손을 포함해 인벤토리 어디에 있든
    // =========================

    public int countHammers(ServerPlayer player) {

        Inventory inventory = player.getInventory();
        int total = 0;

        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (stack.is(ModItems.REINFORCE_HAMMER)) {
                total += stack.getCount();
            }
        }

        return total;
    }

    private void removeHammers(ServerPlayer player, int amount) {

        Inventory inventory = player.getInventory();
        int remaining = amount;

        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {

            ItemStack stack = inventory.getItem(slot);

            if (!stack.is(ModItems.REINFORCE_HAMMER)) {
                continue;
            }

            int take = Math.min(remaining, stack.getCount());

            stack.shrink(take);
            remaining -= take;
        }
    }
}
