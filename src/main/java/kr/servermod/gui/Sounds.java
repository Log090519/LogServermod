package kr.servermod.gui;

import kr.servermod.ServerMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 창·상점·퀘스트 같은 우리 기능의 효과음 모음.
 *
 * <p>처음엔 폭죽·강화·귀환서 몇 곳에만 소리가 있었고 나머지(상점, 퀘스트, 부지, 이름 꾸미기 …)는
 * 조용했다(10-04 사용자 지적). 소리를 기능마다 따로 고르면 같은 "샀다"가 곳마다 다르게 들리므로,
 * 뜻별로 하나씩 정해 여기서만 고른다.
 *
 * <p>전부 <b>누른 사람에게만</b> 들린다(소리 패킷을 그 사람에게만 보낸다). 상점에서 누가 뭘 살 때마다
 * 옆 사람에게 딸깍 소리가 들리면 시끄럽다. 남도 들어야 하는 소리(폭죽, 강화 성공)는 각 기능이 직접 낸다.
 */
public final class Sounds {

    private Sounds() {
    }

    /** 창 단추 누름을 처리하는 중인지(겹칠 수 있어 깊이로 센다). 서버 스레드에서만 만진다. */
    private static int actionDepth;

    /** 누름 처리 중이라 막은 딸깍 수 — 시험이 본다. */
    private static int blockedClicks;

    /**
     * 클라이언트가 창 단추를 눌러 보낸 신호를 처리한다 — <b>그동안 {@link #click} 은 내지 않는다</b>(10-22). 단추를 누른 순간
     * 클라이언트가 이미 딸깍을 내서, 서버까지 내면 두 번 들린다(대결장 창 베타 제보). 창마다 조심하는 대신 신호를 받는 곳에서
     * 한 번에 막는다. 다른 소리(거절 · 구매 · 딩 …)는 그대로 — 뜻이 달라서 겹쳐도 된다.
     */
    public static void duringAction(Runnable handler) {
        actionDepth++;
        try {
            handler.run();
        } finally {
            actionDepth--;
        }
    }

    public static int blockedClicks() {
        return blockedClicks;
    }

    /** 창 화면을 넘겼다 — 아주 작게. 창 단추 누름 처리 중이면 내지 않는다({@link #duringAction}). */
    public static void click(ServerPlayer player) {
        if (actionDepth > 0) {
            blockedClicks++;
            // 개발 서버에선 어디서 냈는지 남긴다 — 시험이 이 줄을 찾는다
            if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
                ServerMod.LOGGER.warn("[sound] 단추 처리 중 서버 딸깍 — 막음: {}", caller());
            }
            return;
        }
        play(player, SoundEvents.UI_BUTTON_CLICK, 0.25f, 1.0f);
    }

    /** Sounds 밖에서 부른 첫 자리(클래스.메서드:줄). */
    private static String caller() {
        return StackWalker.getInstance().walk(frames -> frames
                .filter(frame -> !frame.getClassName().equals(Sounds.class.getName()))
                .findFirst()
                .map(frame -> frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber())
                .orElse("?"));
    }

    /** NPC 에게 말을 걸었다. NPC 주민은 조용히 해 둬서(setSilent) 대신 낸다. */
    public static void greet(ServerPlayer player) {
        play(player, SoundEvents.VILLAGER_AMBIENT, 0.5f, 1.0f);
    }

    /** 크리스마스 트리를 눌렀다 — 딸랑 종소리(10-10 주민 소리가 나서 "트리에서 주민 소리 남"). */
    public static void jingle(ServerPlayer player) {
        play(player, SoundEvents.NOTE_BLOCK_CHIME, 0.6f, 1.2f);
    }

    /** 물건을 샀다 — 손에 들어오는 소리. */
    public static void buy(ServerPlayer player) {
        play(player, SoundEvents.ITEM_PICKUP, 0.7f, 1.0f);
    }

    /** 비싼 걸 샀다(구매 확인을 거친 코스메틱·이름 꾸미기·부지). */
    public static void bigBuy(ServerPlayer player) {
        play(player, SoundEvents.PLAYER_LEVELUP, 0.5f, 1.4f);
    }

    /** 팔았다 — 코인이 들어오는 소리. */
    public static void sell(ServerPlayer player) {
        play(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
    }

    /** 안 된다 — 코인 부족, 이미 가짐, 조건 안 맞음. */
    public static void deny(ServerPlayer player) {
        play(player, SoundEvents.VILLAGER_NO, 0.6f, 1.0f);
    }

    /** 고르거나 바꿔 꼈다(이름 색·칭호, 부적 파티클, 경매 등록). */
    public static void select(ServerPlayer player) {
        play(player, SoundEvents.AMETHYST_BLOCK_CHIME, 0.9f, 1.2f);
    }

    /** 알림 — 퀘스트 목표 달성, 경매 입찰. 눈을 돌리게 하는 짧은 종소리. */
    public static void ding(ServerPlayer player) {
        play(player, SoundEvents.NOTE_BLOCK_BELL, 0.6f, 1.5f);
    }

    /** 큰 일을 해냈다 — 퀘스트 보상, 경매 낙찰, 업적 칭호. */
    public static void achievement(ServerPlayer player) {
        play(player, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.0f);
    }

    /** 무언가를 만들거나 가공했다(강화석 가공). */
    public static void craft(ServerPlayer player) {
        play(player, SoundEvents.SMITHING_TABLE_USE, 0.7f, 1.0f);
    }

    /** 마법을 걸었다(강화석 부여). */
    public static void enchant(ServerPlayer player) {
        play(player, SoundEvents.ENCHANTMENT_TABLE_USE, 0.8f, 1.0f);
    }

    /** 하던 것이 취소됐다(귀환서 시전 중 움직임·피격). */
    public static void cancel(ServerPlayer player) {
        play(player, SoundEvents.BEACON_DEACTIVATE, 0.6f, 1.5f);
    }

    /**
     * 안내 문구 색으로 소리를 정한다 — 빨간 안내는 "안 된다" 소리. 강화석 부여·퀘스트·경매 창은
     * 모든 안내가 한 함수({@code tell})를 지나서, 거기서 이걸 부르면 실패 소리가 빠짐없이 붙는다.
     */
    public static void forMessage(ServerPlayer player, ChatFormatting color) {
        if (color == ChatFormatting.RED) {
            deny(player);
        }
    }

    /** 그 사람에게만 머리 위에서 — 이야기 단계 넘김 소리 등(11-10 사용자 "띵 소리가 한쪽에서만"). */
    public static void toPlayer(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        play(player, sound, volume, pitch);
    }

    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        play(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), volume, pitch);
    }

    /**
     * 머리 위 이만큼에서 낸다.
     *
     * <p>처음엔 눈 위치에서 냈는데 소리가 한쪽 귀로만 들렸다(10-04 사용자 지적). 소리 패킷은 자리를
     * 1/8 블록 단위로 잘라 보내서, 귀와 같은 높이에 0.1 블록쯤 옆으로 밀린 소리가 되고 — 그만큼 가까우면
     * 방향이 완전히 옆이라 한쪽으로 쏠린다. 바닐라 창 소리는 클라이언트가 "위치 없는 소리"로 내지만
     * 서버는 그렇게 보낼 수 없다. 위로 띄우면 잘린 오차가 있어도 거의 정면(위)에서 오는 소리가 된다.
     */
    private static final double ABOVE = 2.0;

    /** 위로 띄운 만큼 작아지는 걸 메운다 — 소리는 16 블록에 걸쳐 고르게 줄어든다. */
    private static final float DISTANCE_GAIN = 16.0f / (16.0f - (float) ABOVE);

    private static void play(ServerPlayer player, Holder<SoundEvent> sound, float volume, float pitch) {
        player.connection.send(new ClientboundSoundPacket(sound, SoundSource.UI,
                eighth(player.getX()), player.getEyeY() + ABOVE, eighth(player.getZ()),
                volume * DISTANCE_GAIN, pitch, player.getRandom().nextLong()));
    }

    /** 패킷이 자르는 단위(1/8)에 미리 맞춘다 — 버림 대신 반올림이라 오차가 절반이 된다. */
    private static double eighth(double value) {
        return Math.round(value * 8.0) / 8.0;
    }
}
