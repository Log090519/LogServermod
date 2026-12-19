package kr.servermod.story;

import kr.servermod.backpack.Backpack;
import kr.servermod.enchant.ModItems;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 원정 이야기 물건(10-29 프롤로그 — 사용자: "지도와 일기장은 버리거나 잃어버릴 수 없는 이야기 물건").
 *
 * <ul>
 *   <li>받은 사람을 아이템에 적는다. 버리면(바닥에 떨어지면) 다음 틱에 주인 가방으로 돌아간다 — 주인이 없거나 죽어 있으면 지우고,
 *       {@link #ensure} 가 다시 준다</li>
 *   <li>{@link #KEEP}(지도 · 일기장): 그 보상을 받은 단계를 지났으면 스토리 모드 동안 늘 가방에 — 접속 · 되살아남 · 판에 들어옴 때 맞춘다</li>
 *   <li>{@link #RUN_ONLY}(채집 가위): 그 장을 스토리 모드로 하는 동안에만. 장을 끝내면 걷는다</li>
 *   <li><b>원정 물건은 본 월드로 안 나온다</b>(11-05 사용자 "왜 본월드로 갖고오게 하는거야, 없애 걍"). 스토리 모드가 아니면 이야기 물건과
 *       원정 땅에 저절로 떨어져 주운 것({@link #RUN_KEY} — 켈프 · 말린 켈프 등)을 가방 · 배낭 · 엔더 상자에서 걷는다. 상자에 넣어 둔 것은
 *       닿을 수 없어서 꺼내는 순간 걷는다({@link #SWEEP_TICKS}). 원정에 들고 들어간 내 물건과 장의 보상(망원경 · 잎)은 그대로</li>
 *   <li>지도 · 일기장 우클릭 = {@link StoryBook} 창</li>
 * </ul>
 * 가질 것은 진행에서 거꾸로 셈한다({@link StoryManager#ownedStoryItems}) — 따로 적어 두지 않는다.
 */
public final class StoryItems {

    static final String OWNER_KEY = "log_servermod_owner";
    /** 원정 땅에서 생긴 물건 표시. 사람이 버린 것(던진 사람이 있음)은 원래 자기 물건이라 안 붙는다. */
    static final String RUN_KEY = "log_servermod_expedition";
    /** 본 월드 사람의 가방을 훑는 간격 — 상자에서 옛 지도를 꺼낸 것도 곧 사라지게. */
    private static final int SWEEP_TICKS = 40;

    static final Set<Item> KEEP = Set.of(ModItems.STORY_MAP, ModItems.STORY_DIARY, ModItems.STORY_ATTACK_MAP);
    static final Set<Item> RUN_ONLY = Set.of(ModItems.HARVEST_SHEARS);
    /** 판 안에서 모으고 쓰는 것(등불 기름 · 녹슨 열쇠) — 스토리 모드가 아니면 걷는다. 열쇠처럼 앞 단계 보상인데 지금 목표에 쓰면 다시 준다. */
    static final Set<Item> CONSUMABLE = Set.of(ModItems.LAMP_OIL, ModItems.RUSTY_KEY, ModItems.STAR_RING);

    private final StoryManager story;
    private final List<ItemEntity> dropped = new ArrayList<>();
    private final Set<UUID> check = new HashSet<>();

    StoryItems(StoryManager story) {
        this.story = story;
    }

    public static boolean isStory(Item item) {
        return KEEP.contains(item) || RUN_ONLY.contains(item) || CONSUMABLE.contains(item);
    }

    /** 본 월드로 못 나가는 것 — 이야기 물건이거나 원정 땅에서 생긴 것. */
    static boolean isRunItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (isStory(stack.getItem())) {
            return true;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().contains(RUN_KEY);
    }

    /** 이 사람 것으로 적은 새 이야기 물건. */
    public static ItemStack stack(Item item, int count, ServerPlayer owner) {
        ItemStack stack = new ItemStack(item, count);
        CompoundTag tag = new CompoundTag();
        tag.putString(OWNER_KEY, owner.getUUID().toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    /** 적힌 주인. 없으면(관리자가 /give 로 만든 것 등) null. */
    public static UUID owner(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        try {
            return data.copyTag().getString(OWNER_KEY).map(UUID::fromString).orElse(null);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    void register() {

        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack held = player.getItemInHand(hand);
            int kind = held.is(ModItems.STORY_MAP) ? StoryBook.MAP : held.is(ModItems.STORY_DIARY) ? StoryBook.DIARY
                    : held.is(ModItems.STORY_ATTACK_MAP) ? StoryBook.ATTACK : -1;
            if (kind < 0) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer && StoryBook.open(serverPlayer, kind, story)) {
                story.onRead(serverPlayer, held.getItem());
            }
            return InteractionResult.SUCCESS;
        });

        // 떨어진 건 다음 틱에 — 월드에 넣는 도중에 지우지 않는다
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (!(entity instanceof ItemEntity item)) {
                return;
            }
            if (isStory(item.getItem().getItem())) {
                dropped.add(item);
            } else if (Expedition.isRun(level.dimension()) && item.getOwner() == null) {
                CustomData.update(DataComponents.CUSTOM_DATA, item.getItem(), tag -> tag.putBoolean(RUN_KEY, true));
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((old, fresh, alive) -> check.add(fresh.getUUID()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> check.add(handler.getPlayer().getUUID()));
    }

    void tick(MinecraftServer server) {

        if (!dropped.isEmpty()) {
            for (ItemEntity entity : List.copyOf(dropped)) {
                giveBack(entity);
            }
            dropped.clear();
        }

        if (!check.isEmpty()) {
            for (UUID id : List.copyOf(check)) {
                ServerPlayer player = story.mode().find(id);
                if (player != null && player.isAlive()) {
                    ensure(player);
                }
            }
            check.clear();
        }

        if (server.getTickCount() % SWEEP_TICKS == 0) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!StoryMode.active(player)) {
                    stripHeld(player);
                }
            }
        }
    }

    /** 바닥의 이야기 물건을 주인 가방으로(원정 중일 때만). 가방이 차 있으면 주인만 주울 수 있게 두고 사라지지 않게 한다. */
    public void giveBack(ItemEntity entity) {

        if (entity.isRemoved()) {
            return;
        }
        UUID owner = owner(entity.getItem());
        ServerPlayer player = owner == null ? null : story.mode().find(owner);
        if (player == null || !player.isAlive() || !StoryMode.active(player)) {
            entity.discard();
            return;
        }
        ItemStack stack = entity.getItem().copy();
        player.getInventory().add(stack);
        if (stack.isEmpty()) {
            entity.discard();
        } else {
            entity.setItem(stack);
            entity.setTarget(owner);
            entity.setNoPickUpDelay();
            entity.setUnlimitedLifetime();
        }
    }

    /**
     * 가져야 할 이야기 물건을 맞춘다 — 원정 중이면 없는 지도 · 일기장은 주고 이제 못 쓰는 채집 가위는 걷는다. 원정 밖이면 모두 걷는다.
     */
    public void ensure(ServerPlayer player) {

        if (!StoryMode.active(player)) {
            strip(player);
            return;
        }

        java.util.Map<Item, Integer> want = story.ownedStoryItems(player);
        for (java.util.Map.Entry<Item, Integer> entry : want.entrySet()) {
            Item item = entry.getKey();
            int missing = entry.getValue() - count(player, item);
            int maxStack = Math.max(1, item.getDefaultMaxStackSize());
            while (missing > 0) {
                int give = Math.min(missing, maxStack);
                player.getInventory().add(stack(item, give, player));
                missing -= give;
            }
        }
        for (Item item : RUN_ONLY) {
            if (!want.containsKey(item)) {
                remove(player, item);
            }
        }
    }

    /** 가방 · 손에 든 것에서 원정 물건을 걷는다. */
    private static void stripHeld(ServerPlayer player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (isRunItem(player.getInventory().getItem(i))) {
                player.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
        if (isRunItem(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }

    /** 배낭 · 엔더 상자까지 — 접속 · 되살아남 · 원정에서 나올 때. */
    private static void strip(ServerPlayer player) {
        stripHeld(player);
        Backpack.removeIf(player, StoryItems::isRunItem);
        PlayerEnderChestContainer ender = player.getEnderChestInventory();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            if (isRunItem(ender.getItem(i))) {
                ender.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    static int count(ServerPlayer player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void remove(ServerPlayer player, Item item) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(item)) {
                player.getInventory().setItem(i, ItemStack.EMPTY);
            }
        }
    }
}
