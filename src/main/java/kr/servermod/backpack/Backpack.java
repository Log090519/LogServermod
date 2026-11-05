package kr.servermod.backpack;

import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * 배낭(11-03 테스터 요청 "배낭 필요 — 상점에서 팔고 시즌패스나 발자국처럼 단추로") — 27칸 보관함.
 *
 * <p>발자국처럼 <b>사람에게 붙는 해금</b>이다. 상점에서 사면 생기고, 인벤토리 화면의 배낭 단추({@code client/InventoryButtons}
 * → {@link OpenBackpackPayload})로 연다. 단추는 산 사람에게만 보인다({@link BackpackOwnedPayload}).
 *
 * <p>내용물은 DB 가 아니라 <b>플레이어 저장 데이터</b>에 붙인다(Fabric 데이터 붙이기 · 죽어도 남음). 인벤토리와 같은 파일에
 * 같은 때 저장되니, 서버가 갑자기 꺼져도 "배낭에서 꺼낸 것이 배낭에도 가방에도 있는" 복사나 둘 다에서 사라지는 일이 없다 —
 * 따로 저장하면 둘의 저장 시점이 어긋난다. 엔더 상자와 같은 방식이다. 붙어 있으면 산 것이다.
 *
 * <p>대결장 월드(지급 장비가 배낭으로 새어 나간다) · 스토리 모드(원정에 물건을 들고 들어가거나 가지고 나온다)에서는 못 연다.
 */
public final class Backpack {

    public static final int SIZE = 27;

    public static final Component TITLE = Component.literal("배낭");

    /** 대결장 월드에서 열려 할 때. */
    public static final String ARENA_DENIED = "대결장에서는 배낭을 열 수 없어요";

    public static final AttachmentType<ItemContainerContents> CONTENTS = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "backpack"),
            builder -> builder.persistent(ItemContainerContents.CODEC).copyOnDeath());

    private Backpack() {
    }

    /** 모드 초기화 때 — 붙이기 종류는 플레이어 데이터를 읽기 전에 등록돼 있어야 한다. 단추 신호도 여기서 받는다. */
    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(OpenBackpackPayload.TYPE, (payload, context) -> open(context.player()));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.getPlayer()));
    }

    public static boolean owns(ServerPlayer player) {
        return player.hasAttached(CONTENTS);
    }

    /** 산 순간 — 빈 배낭을 붙이고 단추를 띄운다. 이미 있으면 false. */
    public static boolean unlock(ServerPlayer player) {
        if (owns(player)) {
            return false;
        }
        player.setAttached(CONTENTS, ItemContainerContents.EMPTY);
        sync(player);
        return true;
    }

    /** 지금 배낭에 든 것(복사본) — 관리자 인벤토리 보기 · 시험이 본다. */
    public static NonNullList<ItemStack> items(ServerPlayer player) {
        NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ItemContainerContents contents = player.getAttached(CONTENTS);
        if (contents != null) {
            contents.copyInto(items);
        }
        return items;
    }

    public static boolean contains(ServerPlayer player, net.minecraft.world.item.Item item) {
        return items(player).stream().anyMatch(stack -> stack.is(item));
    }

    /**
     * 배낭에서 이 아이템 한 칸을 꺼낸다(없으면 빈 것) — 원정에 들어갈 때 배낭에 넣어 둔 지도 · 일기장을 꺼내 주는 데 쓴다.
     * 배낭이 열려 있으면 먼저 닫는다 — 열린 창이 든 것을 따로 들고 있다가 닫힐 때 덮어쓴다.
     */
    public static ItemStack take(ServerPlayer player, net.minecraft.world.item.Item item) {
        if (player.containerMenu instanceof ChestMenu chest && chest.getContainer() instanceof Box) {
            player.closeContainer();
        }
        NonNullList<ItemStack> items = items(player);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).is(item)) {
                ItemStack taken = items.get(i);
                items.set(i, ItemStack.EMPTY);
                player.setAttached(CONTENTS, ItemContainerContents.fromItems(items));
                return taken;
            }
        }
        return ItemStack.EMPTY;
    }

    public static void open(ServerPlayer player) {

        // 튜토리얼 무대 — 진짜 배낭 대신 빈 연습용(연습 물건이 진짜 배낭으로 새지 않게, 닫으면 사라짐)
        if (kr.servermod.tutorial.TutorialRun.inStage(player)) {
            player.openMenu(new SimpleMenuProvider((id, inventory, user) -> ChestMenu.threeRows(id, inventory,
                    new SimpleContainer(SIZE)), Component.literal("배낭 (연습용)")));
            kr.servermod.tutorial.TutorialRun.reached(player, kr.servermod.tutorial.TutorialRun.Goal.BACKPACK);
            return;
        }

        if (!owns(player)) {
            return;
        }

        if (kr.servermod.pvp.PvpArena.inWorld(player.level())) {
            player.sendOverlayMessage(Component.literal(ARENA_DENIED).withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        // 시즌패스 부지(1.5.0) — 배낭은 본 월드 보관함이라 부지 물건이 새는 길
        if (kr.servermod.plot.PlotManager.busy(player)) {
            player.sendOverlayMessage(Component.literal("부지에서는 배낭을 열 수 없어요").withStyle(ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        if (kr.servermod.story.StoryMode.active(player)) {
            kr.servermod.story.StoryMode.deny(player);
            Sounds.deny(player);
            return;
        }

        Box box = new Box(player);
        player.openMenu(new SimpleMenuProvider((id, inventory, user) -> ChestMenu.threeRows(id, inventory, box), TITLE));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6f, 1.0f);
    }

    /** 단추를 띄울지 알린다 — 샀거나 튜토리얼 중(연습용 배낭). 튜토리얼이 시작 · 끝날 때도 부른다. */
    public static void sync(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, BackpackOwnedPayload.TYPE)) {
            ServerPlayNetworking.send(player, new BackpackOwnedPayload(owns(player) || kr.servermod.tutorial.TutorialRun.active(player)));
        }
    }

    /** 열려 있는 배낭 — 칸이 바뀔 때마다 그대로 플레이어 데이터에 적는다(메모리 안이라 싸다, 디스크엔 플레이어 저장 때). */
    private static final class Box extends SimpleContainer {

        private final ServerPlayer owner;
        private boolean loading = true;

        private Box(ServerPlayer owner) {
            super(SIZE);
            this.owner = owner;
            NonNullList<ItemStack> saved = items(owner);
            for (int i = 0; i < SIZE; i++) {
                setItem(i, saved.get(i));
            }
            loading = false;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (!loading) {
                owner.setAttached(CONTENTS, ItemContainerContents.fromItems(getItems()));
            }
        }

        @Override
        public void stopOpen(ContainerUser user) {
            super.stopOpen(user);
            owner.setAttached(CONTENTS, ItemContainerContents.fromItems(getItems()));
        }
    }
}
