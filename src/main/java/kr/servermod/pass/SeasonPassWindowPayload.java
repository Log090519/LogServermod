package kr.servermod.pass;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * 서버 → 클라이언트: 시즌패스 창에 그릴 것(10-11 사용자: "시즌패스 창 작업하자" — 상자 창 대신 직접 그린 창).
 *
 * <p>{@code open} 이면 창을 새로 열고, 아니면 열려 있는 창의 내용만 바꾼다(누른 뒤마다). 보상 표({@link SeasonPass})와
 * 겨울 꾸미기 목록({@link WinterCosmetics.Kind})은 공용 코드라 클라이언트가 직접 읽고, 여기엔 사람마다 다른 것만 담는다.
 * 겨울 꾸미기는 같은 창의 다른 화면이라 함께 보낸다.
 *
 * @param points      시즌 점수(단계는 {@link SeasonPass#tierOf(int)})
 * @param premium     유료 줄이 열렸는지
 * @param claimedFree 받은 무료 칸 — n단계가 비트 n-1 · {@code claimedPaid} 유료 칸
 * @param playLeft    다음 플레이 점수까지 남은 초
 * @param owned       겨울 꾸미기 종류({@link WinterCosmetics.Kind} 순서)마다 가진 것 — 그 종류 목록 순서대로 비트
 * @param chosen      종류마다 켠 것의 순서(없으면 -1)
 * @param bag         종류마다 가방에 있는 것(손에 드는 것 · 머리 장식만) — 목록 순서대로 비트
 */
public record SeasonPassWindowPayload(int session, boolean open, int points, boolean premium, long claimedFree,
                                      long claimedPaid, int playLeft, List<Integer> owned, List<Integer> chosen,
                                      List<Integer> bag) implements CustomPacketPayload {

    public static final Type<SeasonPassWindowPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "season_pass_window"));

    public static final StreamCodec<ByteBuf, SeasonPassWindowPayload> CODEC = StreamCodec.of(
            (buf, payload) -> payload.write(buf), SeasonPassWindowPayload::read);

    /** 겨울 꾸미기 화면의 줄 — 발도장은 발자국 창의 "시즌패스" 줄에서 고른다(10-10). 상자 창과 같은 차례. */
    public static List<WinterCosmetics.Kind> kinds() {
        List<WinterCosmetics.Kind> kinds = new ArrayList<>();
        for (WinterCosmetics.Kind kind : WinterCosmetics.Kind.values()) {
            if (kind != WinterCosmetics.Kind.FOOTSTEP) {
                kinds.add(kind);
            }
        }
        return kinds;
    }

    private void write(ByteBuf buf) {
        ByteBufCodecs.VAR_INT.encode(buf, session);
        ByteBufCodecs.BOOL.encode(buf, open);
        ByteBufCodecs.VAR_INT.encode(buf, points);
        ByteBufCodecs.BOOL.encode(buf, premium);
        ByteBufCodecs.VAR_LONG.encode(buf, claimedFree);   // 1.7.0 40단계 — int 비트(32)로는 모자란다
        ByteBufCodecs.VAR_LONG.encode(buf, claimedPaid);
        ByteBufCodecs.VAR_INT.encode(buf, playLeft);
        writeInts(buf, owned);
        writeInts(buf, chosen);
        writeInts(buf, bag);
    }

    private static SeasonPassWindowPayload read(ByteBuf buf) {
        return new SeasonPassWindowPayload(ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf), ByteBufCodecs.BOOL.decode(buf), ByteBufCodecs.VAR_LONG.decode(buf),
                ByteBufCodecs.VAR_LONG.decode(buf), ByteBufCodecs.VAR_INT.decode(buf), readInts(buf), readInts(buf),
                readInts(buf));
    }

    private static void writeInts(ByteBuf buf, List<Integer> values) {
        ByteBufCodecs.VAR_INT.encode(buf, values.size());
        for (int value : values) {
            ByteBufCodecs.VAR_INT.encode(buf, value);
        }
    }

    private static List<Integer> readInts(ByteBuf buf) {
        int size = ByteBufCodecs.VAR_INT.decode(buf);
        List<Integer> values = new ArrayList<>(Math.min(size, 16));
        for (int i = 0; i < size; i++) {
            values.add(ByteBufCodecs.VAR_INT.decode(buf));
        }
        return values;
    }

    /** 이 단계의 무료(paid=false)·유료 칸을 받았는지. */
    public boolean claimed(int tier, boolean paid) {
        return ((paid ? claimedPaid : claimedFree) & (1L << (tier - 1))) != 0;
    }

    /** 이 종류의 목록 순서 index 를 가졌는지. */
    public boolean owns(WinterCosmetics.Kind kind, int index) {
        return (owned.get(kind.ordinal()) & (1 << index)) != 0;
    }

    /** 이 종류에 켠 것의 목록 순서. 없으면 -1. */
    public int chosen(WinterCosmetics.Kind kind) {
        return chosen.get(kind.ordinal());
    }

    /** 손에 드는 것 · 머리 장식이 가방에 있는지. */
    public boolean inBag(WinterCosmetics.Kind kind, int index) {
        return (bag.get(kind.ordinal()) & (1 << index)) != 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
