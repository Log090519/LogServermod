package kr.servermod.gui;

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

    /** 창 화면을 넘겼다 — 아주 작게. */
    public static void click(ServerPlayer player) {
        play(player, SoundEvents.UI_BUTTON_CLICK, 0.25f, 1.0f);
    }

    /** NPC 에게 말을 걸었다. NPC 주민은 조용히 해 둬서(setSilent) 대신 낸다. */
    public static void greet(ServerPlayer player) {
        play(player, SoundEvents.VILLAGER_AMBIENT, 0.5f, 1.0f);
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

    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        play(player, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), volume, pitch);
    }

    private static void play(ServerPlayer player, Holder<SoundEvent> sound, float volume, float pitch) {
        player.connection.send(new ClientboundSoundPacket(sound, SoundSource.UI,
                player.getX(), player.getEyeY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
    }
}
