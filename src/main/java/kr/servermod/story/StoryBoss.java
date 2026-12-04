package kr.servermod.story;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 이야기 싸움의 우두머리(6장 「별우물」 까마귀, 12-04) — 장 파일 싸움 {@code "boss"}({@link StoryChapter.Boss}).
 * 그 싸움에서 처음 불러낸 몹 하나에 이름 · 큰 체력 · 덜 밀림을 주고, 둘레 사람에게 위쪽 체력 막대를 보인다.
 * 쓰러지면 그 판 월드에서는 다시 우두머리를 만들지 않는다(남은 수는 졸개로 채운다).
 */
public final class StoryBoss {

    /** 우두머리 몹 표시. */
    public static final String TAG = "log_servermod_story_boss";
    /** 막대가 보이는 거리(칸). */
    static final double RANGE = 48;

    private static final Map<UUID, Running> RUNNING = new HashMap<>();
    /** 우두머리가 쓰러진 판 월드. */
    private static final Set<ServerLevel> DOWN = Collections.newSetFromMap(new WeakHashMap<>());

    private record Running(Mob mob, ServerBossEvent bar) {
    }

    private StoryBoss() {
    }

    /** 이 판 월드에 우두머리를 새로 세워야 하나 — 살아 있는 우두머리가 없고 아직 쓰러진 적도 없을 때. */
    public static boolean wanted(ServerLevel level) {
        if (DOWN.contains(level)) {
            return false;
        }
        return RUNNING.values().stream().noneMatch(r -> r.mob.level() == level && r.mob.isAlive());
    }

    /** 몹을 우두머리로. */
    public static void make(Mob mob, StoryChapter.Boss boss) {
        mob.addTag(TAG);
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) {
            health.setBaseValue(boss.health());
        }
        mob.setHealth((float) boss.health());
        AttributeInstance knock = mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (knock != null) {
            knock.setBaseValue(0.6);
        }
        Component name = Component.literal(boss.name()).withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD);
        mob.setCustomName(name);
        mob.setCustomNameVisible(true);
        ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), name, BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
        RUNNING.put(mob.getUUID(), new Running(mob, bar));
    }

    /** 우두머리가 쓰러졌다(onKill) — 그 판에서는 다시 안 세운다. */
    static void died(Mob mob) {
        if (mob.level() instanceof ServerLevel level && mob.entityTags().contains(TAG)) {
            DOWN.add(level);
        }
    }

    /** 매 틱 — 막대 채움 · 가까운 사람에게만 보이기. 죽거나 사라진 우두머리의 막대는 걷는다. */
    static void tick() {
        Iterator<Running> it = RUNNING.values().iterator();
        while (it.hasNext()) {
            Running r = it.next();
            if (!r.mob.isAlive() || r.mob.isRemoved()) {
                if (r.mob.isDeadOrDying()) {
                    died(r.mob);
                }
                r.bar.removeAllPlayers();
                it.remove();
                continue;
            }
            r.bar.setProgress(Math.clamp(r.mob.getHealth() / r.mob.getMaxHealth(), 0F, 1F));
            if (!(r.mob.level() instanceof ServerLevel level)) {
                continue;
            }
            for (ServerPlayer player : level.players()) {
                boolean near = player.distanceToSqr(r.mob) <= RANGE * RANGE;
                if (near && !r.bar.getPlayers().contains(player)) {
                    r.bar.addPlayer(player);
                } else if (!near && r.bar.getPlayers().contains(player)) {
                    r.bar.removePlayer(player);
                }
            }
            r.bar.getPlayers().stream().filter(p -> p.level() != r.mob.level()).toList().forEach(r.bar::removePlayer);
        }
    }

    /** 판이 닫혔다. */
    public static void forget(ServerLevel level) {
        DOWN.remove(level);
        RUNNING.values().removeIf(r -> {
            if (r.mob.level() == level) {
                r.bar.removeAllPlayers();
                return true;
            }
            return false;
        });
    }

    /** 시험용. */
    public static int runningForTest() {
        return RUNNING.size();
    }

    public static boolean downForTest(ServerLevel level) {
        return DOWN.contains(level);
    }

    public static void resetForTest() {
        RUNNING.values().forEach(r -> r.bar.removeAllPlayers());
        RUNNING.clear();
        DOWN.clear();
    }

    /** 시험용 — 막대가 보이는 사람 수. */
    public static int viewersForTest(Mob mob) {
        Running r = RUNNING.get(mob.getUUID());
        return r == null ? -1 : r.bar.getPlayers().size();
    }

    public static float progressForTest(Mob mob) {
        Running r = RUNNING.get(mob.getUUID());
        return r == null ? -1 : r.bar.getProgress();
    }

    public static void tickNowForTest() {
        tick();
    }
}
