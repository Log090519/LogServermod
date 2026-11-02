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
 *   <li>{@link #KEEP}(지도 · 일기장): 그 보상을 받은 단계를 지났으면 늘 가방에 — 접속 · 되살아남 · 판에 들어옴 · 나감 때 맞춘다</li>
 *   <li>{@link #RUN_ONLY}(채집 가위): 그 장을 스토리 모드로 하는 동안에만. 장을 끝내거나 나가면 걷는다(본 월드에서 안 닳는 가위가
 *       되지 않게)</li>
 *   <li>지도 · 일기장 우클릭 = {@link StoryBook} 창</li>
 * </ul>
 * 가질 것은 진행에서 거꾸로 셈한다({@link StoryManager#ownedStoryItems}) — 따로 적어 두지 않는다.
 */
public final class StoryItems {

    static final String OWNER_KEY = "log_servermod_owner";

    static final Set<Item> KEEP = Set.of(ModItems.STORY_MAP, ModItems.STORY_DIARY);
    static final Set<Item> RUN_ONLY = Set.of(ModItems.HARVEST_SHEARS);
    /** 판 안에서 모으고 쓰는 것(등불 기름 · 녹슨 열쇠) — 스토리 모드가 아니면 걷는다. 열쇠처럼 앞 단계 보상인데 지금 목표에 쓰면 다시 준다. */
    static final Set<Item> CONSUMABLE = Set.of(ModItems.LAMP_OIL, ModItems.RUSTY_KEY);

    private final StoryManager story;
    private final List<ItemEntity> dropped = new ArrayList<>();
    private final Set<UUID> check = new HashSet<>();

    StoryItems(StoryManager story) {
        this.story = story;
    }

    public static boolean isStory(Item item) {
        return KEEP.contains(item) || RUN_ONLY.contains(item) || CONSUMABLE.contains(item);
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
            int kind = held.is(ModItems.STORY_MAP) ? StoryBook.MAP : held.is(ModItems.STORY_DIARY) ? StoryBook.DIARY : -1;
            if (kind < 0) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer && StoryBook.open(serverPlayer, kind, story)) {
                story.onRead(serverPlayer, kind == StoryBook.MAP ? ModItems.STORY_MAP : ModItems.STORY_DIARY);
            }
            return InteractionResult.SUCCESS;
        });

        // 떨어진 건 다음 틱에 — 월드에 넣는 도중에 지우지 않는다
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof ItemEntity item && isStory(item.getItem().getItem())) {
                dropped.add(item);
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
    }

    /** 바닥의 이야기 물건을 주인 가방으로. 가방이 차 있으면 주인만 주울 수 있게 두고 사라지지 않게 한다. */
    public void giveBack(ItemEntity entity) {

        if (entity.isRemoved()) {
            return;
        }
        UUID owner = owner(entity.getItem());
        ServerPlayer player = owner == null ? null : story.mode().find(owner);
        if (player == null || !player.isAlive()) {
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
     * 가져야 할 이야기 물건을 맞춘다 — 없는 지도 · 일기장은 주고, 이제 못 쓰는 채집 가위는 걷는다.
     *
     * <p>지도 · 일기장은 <b>배낭에 넣어 둬도 가진 것</b>으로 친다(11-03 사용자 — 늘 가방 두 칸을 차지해 불편하다는 말이 잦았다. 상자에
     * 넣으면 접속할 때마다 새로 생겼다). 원정 중엔 배낭을 못 여니 그때는 배낭에서 꺼내 가방에 넣어 준다.
     */
    public void ensure(ServerPlayer player) {

        Set<Item> want = story.ownedStoryItems(player);

        if (StoryMode.active(player)) {
            for (Item item : KEEP) {
                if (count(player, item) == 0 && player.getInventory().getFreeSlot() >= 0) {
                    ItemStack taken = Backpack.take(player, item);
                    if (!taken.isEmpty()) {
                        player.getInventory().add(taken);
                    }
                }
            }
        }

        for (Item item : want) {
            if (count(player, item) == 0 && !(KEEP.contains(item) && Backpack.contains(player, item))) {
                player.getInventory().add(stack(item, 1, player));
            }
        }
        for (Item item : RUN_ONLY) {
            if (!want.contains(item)) {
                remove(player, item);
            }
        }
        if (!StoryMode.active(player)) {
            for (Item item : CONSUMABLE) {
                remove(player, item);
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
