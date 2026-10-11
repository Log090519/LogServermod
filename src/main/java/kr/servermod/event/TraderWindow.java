package kr.servermod.event;

import kr.servermod.ServerMod;
import kr.servermod.pass.SeasonPass;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/**
 * 떠돌이 상인 창 — 서버 쪽. 상자 창({@link TraderEventGui}) 대신 직접 그린 창으로(10-12 사용자: 남은 상자 창 "싹다").
 * 모양은 클라이언트 {@code TraderScreen}. 오늘의 부탁(바닐라 도전 과제 하나)을 이름 · 설명 · 아이콘 그대로 보여 준다.
 *
 * <p>깨는 순간 보상이 들어오니 누를 단추가 없다 — 그래서 창 번호도 누름 신호도 없이 열 때 한 번 보낸다. 자정까지 남은
 * 시간은 클라이언트가 받은 뒤로 흐른 만큼 빼서 센다. 우리 모드가 없는 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는
 * 쪽이 상자 창을 연다.
 */
public final class TraderWindow {

    private TraderWindow() {
    }

    /** 상인을 눌렀을 때 — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). 인사 소리는 부르는 쪽이 낸다. */
    public static boolean open(ServerPlayer player, TraderEvent event) {

        if (!ServerPlayNetworking.canSend(player, Payload.TYPE)) {
            return false;
        }

        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        ServerPlayNetworking.send(player, payload(player, event));

        return true;
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static Payload payload(ServerPlayer player, TraderEvent event) {

        AdvancementHolder holder = event.challenge();

        if (holder == null) {
            return new Payload(false, Component.empty(), Component.empty(), BuiltInRegistries.ITEM.getKey(Items.BARRIER),
                    0, event.doneCount(), Payload.TODO, TraderEvent.REWARD, SeasonPass.EVENT_POINTS);
        }

        DisplayInfo display = TraderEvent.display(holder);
        int status = event.hasDone(player) ? Payload.DONE
                : TraderEvent.doneBefore(player, holder) ? Payload.DONE_BEFORE : Payload.TODO;

        return new Payload(true, display.getTitle(), display.getDescription(),
                BuiltInRegistries.ITEM.getKey(display.getIcon().create().getItem()), event.msLeft(), event.doneCount(),
                status, TraderEvent.REWARD, SeasonPass.EVENT_POINTS);
    }

    /**
     * 서버 → 클라이언트: 떠돌이 상인 창. 이름 · 설명은 바닐라 번역 그대로(클라이언트 언어로) 보이게 글 조각째 보낸다.
     *
     * @param active    상인이 와 있는지(아니면 "떠났어요"만)
     * @param msLeft    자정까지 남은 시간
     * @param status    {@link #TODO} 아직 · {@link #DONE} 오늘 해냄 · {@link #DONE_BEFORE} 예전에 깬 것이라 못 함
     */
    public record Payload(boolean active, Component title, Component description, Identifier icon, long msLeft,
                          int doneCount, int status, long reward, int points) implements CustomPacketPayload {

        public static final int TODO = 0;
        public static final int DONE = 1;
        public static final int DONE_BEFORE = 2;

        public static final Type<Payload> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "trader_window"));

        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of(
                (buf, payload) -> payload.write(buf), Payload::read);

        private void write(RegistryFriendlyByteBuf buf) {
            ByteBufCodecs.BOOL.encode(buf, active);
            ComponentSerialization.STREAM_CODEC.encode(buf, title);
            ComponentSerialization.STREAM_CODEC.encode(buf, description);
            Identifier.STREAM_CODEC.encode(buf, icon);
            ByteBufCodecs.VAR_LONG.encode(buf, msLeft);
            ByteBufCodecs.VAR_INT.encode(buf, doneCount);
            ByteBufCodecs.VAR_INT.encode(buf, status);
            ByteBufCodecs.VAR_LONG.encode(buf, reward);
            ByteBufCodecs.VAR_INT.encode(buf, points);
        }

        private static Payload read(RegistryFriendlyByteBuf buf) {
            return new Payload(ByteBufCodecs.BOOL.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
                    ComponentSerialization.STREAM_CODEC.decode(buf), Identifier.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf));
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
