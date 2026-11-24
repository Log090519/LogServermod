package kr.servermod.cosmetic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.enchant.ModItems;
import kr.servermod.pass.WinterItem;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 갑옷 칸 옆 장식품 칸(10-23 사용자 — "갑옷을 입은 채로 장식품을 따로", "장식품 칸엔 장식품만", 부위마다 보일 것을 고른다).
 *
 * <p>인벤토리 메뉴 끝(46~49번)에 칸 넷을 붙인다({@code mixin/InventoryMenuCosmeticMixin}). 내용과 "부위마다 갑옷을 보일지"는
 * 플레이어에 붙인 Fabric 첨부({@link #DATA})에 — 저장되고, 죽어도 남고(장식품만 들어가서 갑옷 보관함이 될 일이 없다), 주변
 * 모두에게 보내져 남의 화면에서도 장식품이 보인다({@code mixin/HumanoidCosmeticRenderMixin}). 서버의 칸은 첨부를 직접
 * 읽고 쓰고, 클라이언트의 칸은 서버가 메뉴로 보내 주는 값만 받는 빈 상자다.
 *
 * <p>들어가는 것: 그 부위의 우리 장식품만({@link #partOf}). 머리는 상점 모자 · 고리 · 왕관 · 귀와 시즌패스 머리 장식, 몸 · 다리 · 발은
 * 1.7.0 시즌패스 겨울 옷이다. 새 장식품은 {@link Part#items} 에 넣는다. 남에게 귀속된 시즌패스 물건은 안 들어간다.
 */
public final class CosmeticSlots {

    /** 메뉴에서 첫 장식품 칸 번호 — 바닐라 인벤토리 메뉴는 0~45. */
    public static final int FIRST_MENU_SLOT = 46;

    /** 칸 자리(인벤토리 새 창 A안, 창 왼쪽 위 기준 · 아이템 그림 자리) — 갑옷 칸 바로 오른쪽. 서버에선 쓰지 않는다. */
    public static final int SLOT_X = 29;
    public static final int SLOT_Y = 8;
    public static final int SLOT_STEP = 20;

    /** 부위 — 순서가 칸 순서(위에서 아래)이고 {@link Data#hidden} 의 비트 순서다. 배포 뒤 순서를 바꾸지 말 것. */
    public enum Part {
        HEAD(EquipmentSlot.HEAD, List.of(ModItems.PROPELLER_HAT, ModItems.HALO, ModItems.CROWN, ModItems.CAT_EARS,
                ModItems.RABBIT_EARS, ModItems.FOX_EARS, ModItems.SANTA_HAT, ModItems.POMPOM_BEANIE,
                ModItems.REINDEER_HEADBAND, ModItems.SNOWFLAKE_CROWN)),
        // 1.7.0 시즌패스 겨울 옷(kr.servermod.pass.WinterCloth) — 갑옷 모양이 있어 그 부위 갑옷 대신 그린다
        CHEST(EquipmentSlot.CHEST, List.of(ModItems.SANTA_COAT, ModItems.CHRISTMAS_SWEATER, ModItems.FROST_VEST)),
        LEGS(EquipmentSlot.LEGS, List.of(ModItems.SANTA_PANTS, ModItems.CANDY_LEGGINGS, ModItems.SKI_PANTS)),
        FEET(EquipmentSlot.FEET, List.of(ModItems.SANTA_BOOTS, ModItems.POMPOM_BOOTS, ModItems.REINDEER_BOOTS,
                ModItems.ICE_SKATES));

        private final EquipmentSlot slot;
        private final List<Item> items;

        Part(EquipmentSlot slot, List<Item> items) {
            this.slot = slot;
            this.items = items;
        }

        public EquipmentSlot slot() {
            return slot;
        }

        public List<Item> items() {
            return items;
        }
    }

    /**
     * 장식품 칸 넷과 "갑옷을 보일 부위"(비트, 기본 0 = 장식품이 있으면 장식품을 보인다).
     *
     * @param items  부위 순서대로 넷(빈 칸은 {@link ItemStack#EMPTY})
     * @param hidden 장식품 대신 갑옷을 보일 부위 비트
     */
    public record Data(List<ItemStack> items, int hidden) {

        public static final Data EMPTY = new Data(List.of(), 0);

        public static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemStack.OPTIONAL_CODEC.listOf().fieldOf("items").forGetter(Data::items),
                Codec.INT.optionalFieldOf("hidden", 0).forGetter(Data::hidden)).apply(instance, Data::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
                ItemStack.OPTIONAL_LIST_STREAM_CODEC, Data::items, ByteBufCodecs.VAR_INT, Data::hidden, Data::new);

        public Data {
            // 늘 넷 — 옛 저장본 · 잘못된 값도 넷으로 맞춘다
            List<ItemStack> fixed = new ArrayList<>(Part.values().length);
            for (int i = 0; i < Part.values().length; i++) {
                fixed.add(i < items.size() && items.get(i) != null ? items.get(i) : ItemStack.EMPTY);
            }
            items = List.copyOf(fixed);
        }

        public ItemStack item(Part part) {
            return items.get(part.ordinal());
        }

        /** 이 부위에 장식품을 보이는지(장식품이 있고 갑옷 보이기로 바꾸지 않았다). */
        public boolean showsCosmetic(Part part) {
            return !item(part).isEmpty() && (hidden & (1 << part.ordinal())) == 0;
        }

        public boolean armorShown(Part part) {
            return (hidden & (1 << part.ordinal())) != 0;
        }

        Data with(int index, ItemStack stack) {
            List<ItemStack> next = new ArrayList<>(items);
            next.set(index, stack);
            return new Data(next, hidden);
        }

        Data toggled(Part part) {
            return new Data(items, hidden ^ (1 << part.ordinal()));
        }
    }

    /** 저장 · 죽어도 남음 · 주변 모두에게 보냄. {@link #init} 에서 등록된다(모드가 켜질 때). */
    public static final AttachmentType<Data> DATA = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "cosmetic_slots"),
            builder -> builder.persistent(Data.CODEC).copyOnDeath().syncWith(Data.STREAM_CODEC, AttachmentSyncPredicate.all()));

    private CosmeticSlots() {
    }

    /** 첨부는 이 클래스를 읽는 순간 등록된다 — 모드가 켜질 때 부른다(플레이어를 읽기 전에, 서버 · 클라이언트 둘 다). */
    public static void init() {
        java.util.Objects.requireNonNull(DATA);
    }

    /** 눈 단추(장식품 / 갑옷 보이기) 신호를 받는다 — 공용 초기화에서(혼자 하는 월드의 내장 서버도 받게). */
    public static void registerReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(TogglePayload.TYPE, (payload, context) -> {
            if (payload.part() >= 0 && payload.part() < Part.values().length) {
                toggle(context.player(), Part.values()[payload.part()]);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(ShownPayload.TYPE, (payload, context) -> {
            if (payload.shown()) {
                HIDDEN.remove(context.player().getUUID());
            } else {
                HIDDEN.add(context.player().getUUID());
            }
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> HIDDEN.remove(handler.getPlayer().getUUID()));
    }

    /**
     * 화면에 장식품 칸이 없는 사람(창 꾸미기 리소스팩을 꺼서 바닐라 인벤토리인 사람, 11-04) — Shift+클릭으로 안 보이는 칸에 넣지 않는다.
     * 클라이언트가 인벤토리를 열 때 알린다({@link ShownPayload}). 서버에서만 쓴다.
     */
    private static final java.util.Set<java.util.UUID> HIDDEN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 이 사람 화면에 장식품 칸이 보이는지 — 클라이언트는 자기 창 상태, 서버는 받은 신호(못 받았으면 보인다고 친다). */
    public static boolean slotsShown(Player player) {
        return player.level().isClientSide() ? clientShown.getAsBoolean() : !HIDDEN.contains(player.getUUID());
    }

    public static Data data(Player player) {
        return player.getAttachedOrElse(DATA, Data.EMPTY);
    }

    public static void toggle(Player player, Part part) {
        player.setAttached(DATA, data(player).toggled(part));
    }

    /** 이 아이템이 장식품 칸 어느 부위에 들어가는지. 장식품이 아니면 null. */
    public static Part partOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        for (Part part : Part.values()) {
            if (part.items.contains(stack.getItem())) {
                return part;
            }
        }
        return null;
    }

    /** 이 사람이 이 부위 장식품 칸에 넣을 수 있는지 — 그 부위 장식품이고, 남에게 귀속된 시즌패스 물건이 아니다. */
    public static boolean accepts(Player player, Part part, ItemStack stack) {
        if (partOf(stack) != part) {
            return false;
        }
        UUID owner = WinterItem.owner(stack);
        return owner == null || player == null || owner.equals(player.getUUID());
    }

    /** 칸 상자 — 서버는 첨부를 읽고 쓰고, 클라이언트는 메뉴가 보내 주는 값을 담아 두기만 한다. */
    public static Container container(Player player) {
        if (player == null || player.level().isClientSide()) {
            return new ClientContainer();
        }
        return new AttachedContainer(player);
    }

    /**
     * 클라이언트 칸 상자 — 서버가 메뉴로 보내 주는 값을 받아 두기만 한다. 이름이 있는 건 창작 인벤토리가 이 칸들을 알아보고
     * 화면 밖으로 빼게 하려고({@code mixin/CreativeInventoryCosmeticMixin}).
     */
    public static final class ClientContainer extends SimpleContainer {

        private ClientContainer() {
            super(Part.values().length);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    /**
     * 클라이언트에서 장식품 칸을 보일지 — 접속한 서버가 눈 단추 신호를 받는(우리 모드가 있는) 곳일 때만. 클라이언트가 켜질 때
     * 채운다({@code client/InventoryLayout}). 공용 코드라 클라이언트 전용 클래스를 직접 부르지 않으려고 이렇게 넘겨받는다.
     */
    public static java.util.function.BooleanSupplier clientSupported = () -> true;

    /** 클라이언트 창에 장식품 칸을 그리는지 — 인벤토리 새 창이 꺼져 바닐라 창이면 false(11-04, 창 꾸미기 리소스팩을 끄면). 클라이언트가 바꿔 끼운다. */
    public static java.util.function.BooleanSupplier clientShown = () -> true;

    /** 서버 칸 — 첨부를 그대로 읽고, 바꿀 때마다 새 값으로 다시 붙인다(그래야 저장 · 주변에 보내기가 된다). */
    private static final class AttachedContainer implements Container {

        private final Player player;

        private AttachedContainer(Player player) {
            this.player = player;
        }

        private List<ItemStack> items() {
            return data(player).items();
        }

        @Override
        public int getContainerSize() {
            return Part.values().length;
        }

        @Override
        public boolean isEmpty() {
            return items().stream().allMatch(ItemStack::isEmpty);
        }

        @Override
        public ItemStack getItem(int index) {
            return index >= 0 && index < getContainerSize() ? items().get(index) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int index, int count) {
            ItemStack stack = getItem(index);
            if (stack.isEmpty() || count <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack taken = stack.copyWithCount(Math.min(count, stack.getCount()));
            ItemStack left = stack.copyWithCount(stack.getCount() - taken.getCount());
            setItem(index, left.isEmpty() ? ItemStack.EMPTY : left);
            return taken;
        }

        @Override
        public ItemStack removeItemNoUpdate(int index) {
            ItemStack stack = getItem(index);
            setItem(index, ItemStack.EMPTY);
            return stack;
        }

        @Override
        public void setItem(int index, ItemStack stack) {
            if (index >= 0 && index < getContainerSize()) {
                player.setAttached(DATA, data(player).with(index, stack.isEmpty() ? ItemStack.EMPTY : stack));
            }
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            // 칸의 아이템을 제자리에서 고쳤을 수도 있다 — 같은 내용으로 다시 붙여 저장 · 보내기
            player.setAttached(DATA, new Data(new ArrayList<>(items()), data(player).hidden()));
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }

        @Override
        public void clearContent() {
            player.setAttached(DATA, new Data(List.of(), data(player).hidden()));
        }
    }

    /** 이 사람 장식품 칸에서 조건에 맞는 아이템 개수(시즌패스 "다시 꺼내기"가 이미 가진 걸 알게). */
    public static int count(Player player, java.util.function.Predicate<ItemStack> filter) {
        int count = 0;
        for (ItemStack stack : data(player).items()) {
            if (!stack.isEmpty() && filter.test(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** 장식품 칸에서 조건에 맞는 것을 지운다(남에게 귀속된 것 정리). 지운 개수. */
    public static int removeIf(ServerPlayer player, java.util.function.Predicate<ItemStack> filter) {
        Data data = data(player);
        int removed = 0;
        Data next = data;
        for (int i = 0; i < data.items().size(); i++) {
            ItemStack stack = data.items().get(i);
            if (!stack.isEmpty() && filter.test(stack)) {
                removed += stack.getCount();
                next = next.with(i, ItemStack.EMPTY);
            }
        }
        if (removed > 0) {
            player.setAttached(DATA, next);
        }
        return removed;
    }

    /** 클라이언트 → 서버: 이 부위 장식품 / 갑옷 보이기를 바꿔 달라. */
    public record TogglePayload(int part) implements CustomPacketPayload {

        public static final Type<TogglePayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "cosmetic_toggle"));

        public static final StreamCodec<ByteBuf, TogglePayload> CODEC =
                ByteBufCodecs.VAR_INT.map(TogglePayload::new, TogglePayload::part);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 내 인벤토리 화면에 장식품 칸이 보이는지(바닐라 창이면 false). 인벤토리를 열 때 바뀌었으면 보낸다. */
    public record ShownPayload(boolean shown) implements CustomPacketPayload {

        public static final Type<ShownPayload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "cosmetic_shown"));

        public static final StreamCodec<ByteBuf, ShownPayload> CODEC =
                ByteBufCodecs.BOOL.map(ShownPayload::new, ShownPayload::shown);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 칸 하나 — 그 부위 장식품만, 하나씩. */
    public static final class CosmeticSlot extends net.minecraft.world.inventory.Slot {

        private final Part part;
        private final Player owner;

        public CosmeticSlot(Container container, Part part, Player owner, int x, int y) {
            super(container, part.ordinal(), x, y);
            this.part = part;
            this.owner = owner;
        }

        public Part part() {
            return part;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return !lockedInPlot() && accepts(owner, part, stack);
        }

        /** 시즌패스 부지(1.5.0)에선 잠근다 — 장식품 칸은 본 월드와 같은 칸이라 부지 물건을 넣으면 새어 나간다. 낀 것은 그대로 보인다. */
        @Override
        public boolean mayPickup(Player player) {
            return !lockedInPlot() && super.mayPickup(player);
        }

        /**
         * 부지와 튜토리얼 무대(11-16)에선 잠근다. 무대는 나올 때 가방과 잎을 들어가기 전으로 되돌리는데 장식품 칸은 가방이 아니라
         * 그대로 남는다 — 무대 상점에서 왕관(50만 잎)을 사서 여기 끼우고 나오면 잎은 돌아오고 왕관은 남았다(/튜토리얼 로 아무 때나 됨).
         */
        private boolean lockedInPlot() {
            return owner != null && (kr.servermod.plot.PlotWorld.inWorld(owner.level())
                    || kr.servermod.tutorial.TutorialStage.inWorld(owner.level()));
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        /**
         * 클라이언트에서 칸을 숨기는 때 — 우리 모드가 없는 서버에 붙었을 때(눌러도 받을 곳이 없다) · 인벤토리가 바닐라 창일 때
         * (창 꾸미기 리소스팩을 꺼서, 11-04 — 바닐라 창엔 둘 자리가 없다. 이미 낀 장식품은 그대로 보인다).
         */
        @Override
        public boolean isActive() {
            return owner == null || !owner.level().isClientSide() || clientSupported.getAsBoolean() && clientShown.getAsBoolean();
        }
    }
}
