package kr.servermod.fishing;

import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import kr.servermod.enchant.FishingEffects;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 낚시 판정 판(1.7.0) — 서버 쪽. 찌가 잠겼을 때(입질) 줄을 당기면 바닐라처럼 바로 낚지 않고 판정 창을 띄운다
 * ({@code client/FishingScreen}). 판이 끝날 때까지 찌는 물속에 잠긴 채 멈춰 있다({@code mixin/FishingGameMixin}).
 *
 * <ul>
 *   <li>무엇이 걸렸는지는 당길 때 정한다 — 바닐라 낚시 표(물고기 · 쓰레기 · 보물)를 그대로 굴리고, 물고기 몫은
 *       {@link FishTable} 로 다시 뽑는다(대어 3~7%). 판정 난이도는 그 물고기 등급({@link FishingDuel#forTier}).</li>
 *   <li>클라이언트는 누른 시각만 보낸다. 서버가 그 시각으로 다시 판정해 정확 · 좋음 · 놓침을 센다({@link FishingDuel.Progress}).
 *       시각이 서버 시계와 너무 어긋나면(미래 · 3초 넘게 지난 것) 버린다.</li>
 *   <li>낚으면 바닐라처럼 물고기가 찌에서 날아오고 경험치 · 통계 · 발전 과제가 따라온다. 대어는 서버 전체에 알린다.</li>
 *   <li>도망가면(놓침으로 줄이 다 끊김 · 시간 초과 · 창을 닫음 · 줄이 걷힘) 아무것도 없다. 낚싯대 내구도도 안 준다.</li>
 * </ul>
 */
public final class FishingGame {

    /** 판 하나. */
    static final class Session {
        final int id;
        final UUID player;
        final FishingHook hook;
        final List<ItemStack> loot;
        final FishSpecies species;
        final FishingDuel duel;
        final FishingDuel.Progress progress;
        final long startedAt;
        final boolean spot;
        /** 낚시 기록(11-30)용 — 판을 연 사람 · 당길 때 낚싯대와 찌. */
        final ServerPlayer owner;
        final FishingLog.Bite bite;

        Session(int id, ServerPlayer owner, FishingHook hook, List<ItemStack> loot, FishSpecies species, FishingDuel duel,
                long startedAt, FishingLog.Bite bite) {
            this.id = id;
            this.owner = owner;
            this.player = owner.getUUID();
            this.hook = hook;
            this.loot = loot;
            this.species = species;
            this.duel = duel;
            this.progress = new FishingDuel.Progress(duel);
            this.startedAt = startedAt;
            this.spot = bite.spot();
            this.bite = bite;
        }
    }

    /** 서버 시계보다 이만큼 앞선 누름은 버린다(시계 오차). */
    static final long AHEAD_MS = 300;
    /** 이만큼 넘게 지난 누름도 버린다(렉 여유). */
    static final long LATE_MS = 3_000;
    /** 클라이언트가 시간 초과를 알리지 않아도 서버가 끝내는 여유. */
    static final long TIMEOUT_GRACE_MS = 1_500;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<FishingHook, Session> BY_HOOK = new IdentityHashMap<>();
    private static int nextId = 1;
    private static MinecraftServer server;

    /** 시험이 시계를 대신 정할 때(평소 null). */
    static java.util.function.LongSupplier clock;
    /** 시험이 「만선」 주사위(0 ~ 1)를 대신 정할 때(평소 null). */
    static java.util.function.DoubleSupplier haulRoll;

    private FishingGame() {
    }

    public static void onServerStarted(MinecraftServer started) {
        server = started;
        SESSIONS.clear();
        BY_HOOK.clear();
    }

    static long now() {
        return clock != null ? clock.getAsLong() : System.currentTimeMillis();
    }

    /** 이 찌가 판 중인지 — 믹스인이 입질을 멈춰 둔다. */
    public static boolean fighting(FishingHook hook) {
        return BY_HOOK.containsKey(hook);
    }

    /** 이 사람이 판 중인지. */
    public static boolean fighting(ServerPlayer player) {
        return SESSIONS.containsKey(player.getUUID());
    }

    // =========================
    // 시작 — 입질에 당겼다
    // =========================

    /**
     * 입질 중에 줄을 당겼다(믹스인, 서버). 판을 열었으면 true — 바닐라 낚기는 건너뛴다.
     *
     * @param luck 낚싯대의 바다의 행운 몫(바닐라 {@code FishingHook.luck})
     */
    public static boolean begin(FishingHook hook, ItemStack rod, int luck) {

        if (server == null || !(hook.getPlayerOwner() instanceof ServerPlayer player) || !(hook.level() instanceof ServerLevel level)) {
            // 서버 기능이 꺼진 곳(혼자 하는 월드 — ServerMod 는 전용 서버에서만 켠다)은 누름을 받을 곳이 없다. 바닐라처럼 바로 낚는다
            return false;
        }
        if (SESSIONS.containsKey(player.getUUID())) {
            return true;
        }

        boolean spot = FishingSpots.inSpot(hook);
        List<ItemStack> loot = roll(level, hook, rod, luck, player.getLuck(), spot);
        FishSpecies species = headline(loot);
        long seed = level.getRandom().nextLong();
        FishingDuel duel = species != null ? FishingDuel.forTier(species.tier, seed)
                : treasure(loot) ? FishingDuel.treasure(seed) : FishingDuel.forTier(null, seed);
        // 낚싯대 특별 인챈트 「손맛」 — 판정 구역을 넓힌 판을 창에 보내고 그 판으로 다시 판정한다(1.7.0)
        duel = duel.widened(FishingEffects.touchScale(rod));

        FishingLog.Bite bite = new FishingLog.Bite(luck,
                kr.servermod.enchant.SpecialEnchants.levelOnStack(rod, kr.servermod.enchant.SpecialEnchant.BIG_GAME),
                kr.servermod.enchant.SpecialEnchants.levelOnStack(rod, kr.servermod.enchant.SpecialEnchant.FINE_TOUCH),
                kr.servermod.enchant.SpecialEnchants.levelOnStack(rod, kr.servermod.enchant.SpecialEnchant.FULL_HAUL),
                spot, hook.isOpenWaterFishing());
        return start(player, hook, loot, species, duel, bite);
    }

    /** 판을 연다 — 시험은 걸린 것을 정해 여기부터 부른다. */
    static boolean start(ServerPlayer player, FishingHook hook, List<ItemStack> loot, FishSpecies species,
                         FishingDuel duel, boolean spot) {
        return start(player, hook, loot, species, duel, FishingLog.Bite.of(spot));
    }

    static boolean start(ServerPlayer player, FishingHook hook, List<ItemStack> loot, FishSpecies species,
                         FishingDuel duel, FishingLog.Bite bite) {

        if (!ServerPlayNetworking.canSend(player, Start.TYPE) && clock == null) {
            // 판정 창이 없는 클라이언트(옛 모드) — 바닐라처럼 바로 주면 판정을 건너뛰는 길이 된다. 도망간 것으로
            player.sendOverlayMessage(Component.literal("모드를 업데이트해야 낚시를 할 수 있습니다").withStyle(ChatFormatting.RED));
            FishingLog.record(player, hook, loot, species, treasure(loot), bite, FishingLog.NO_WINDOW, 0, 0, false);
            hook.discard();
            return true;
        }

        Session session = new Session(nextId++, player, hook, loot, species, duel, now(), bite);
        SESSIONS.put(player.getUUID(), session);
        BY_HOOK.put(hook, session);

        int kind = species == null ? -1 : species.tier.ordinal();
        if (ServerPlayNetworking.canSend(player, Start.TYPE)) {
            ServerPlayNetworking.send(player, new Start(session.id, kind, duel));
        }
        // 찌가 크게 출렁 — 걸렸다
        hook.level().playSound(null, hook.getX(), hook.getY(), hook.getZ(), SoundEvents.FISHING_BOBBER_SPLASH,
                SoundSource.NEUTRAL, 0.6f, 0.8f);
        if (species != null && species.tier.big()) {
            hook.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE,
                    SoundSource.PLAYERS, 0.25f, 1.6f);
        }
        return true;
    }

    /** 바닐라 낚시 표를 굴리고 물고기 몫을 새 물고기로 바꾼다. */
    static List<ItemStack> roll(ServerLevel level, FishingHook hook, ItemStack rod, int luck, float playerLuck, boolean spot) {

        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, hook.position())
                .withParameter(LootContextParams.TOOL, rod)
                .withParameter(LootContextParams.THIS_ENTITY, hook)
                .withLuck(luck + playerLuck)
                .create(LootContextParamSets.FISHING);
        LootTable table = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING);
        List<ItemStack> loot = new ArrayList<>(table.getRandomItems(params));

        FishTable.Water water = FishTable.water(level, hook.blockPosition());
        RandomSource random = level.getRandom();
        if (FishingSpots.bigOnly(hook)) {
            // 시험용 대어 스팟(개발 서버) — 쓰레기 · 보물 없이 대어 하나
            return new ArrayList<>(List.of(new ItemStack(FishTable.rollBig(water, random).item())));
        }
        for (int i = 0; i < loot.size(); i++) {
            ItemStack stack = loot.get(i);
            if (isFishPoolCatch(stack)) {
                loot.set(i, new ItemStack(FishTable.roll(water, luck, spot, FishingEffects.bigScale(rod), random).item(),
                        stack.getCount()));
            }
        }
        return loot;
    }

    /** 물고기 몫에서 나온 것 — 새 물고기 표(일반) 또는 혹시 남은 바닐라 물고기. */
    static boolean isFishPoolCatch(ItemStack stack) {
        FishSpecies species = FishSpecies.of(stack.getItem());
        return (species != null && !species.tier.big())
                || stack.is(Items.COD) || stack.is(Items.SALMON) || stack.is(Items.TROPICAL_FISH) || stack.is(Items.PUFFERFISH);
    }

    /** 걸린 것 중 판정 등급을 정할 물고기(없으면 null — 쓰레기 · 보물). */
    static FishSpecies headline(List<ItemStack> loot) {
        FishSpecies best = null;
        for (ItemStack stack : loot) {
            FishSpecies species = FishSpecies.of(stack.getItem());
            if (species != null && (best == null || species.tier.ordinal() > best.tier.ordinal())) {
                best = species;
            }
        }
        return best;
    }

    private static boolean treasure(List<ItemStack> loot) {
        for (ItemStack stack : loot) {
            if (stack.isEnchanted() || stack.has(DataComponents.STORED_ENCHANTMENTS) || stack.is(Items.NAME_TAG)
                    || stack.is(Items.SADDLE) || stack.is(Items.NAUTILUS_SHELL)) {
                return true;
            }
        }
        return false;
    }

    // =========================
    // 누름
    // =========================

    /** 클라이언트가 누른 것(서버 스레드). */
    public static void handle(ServerPlayer player, Press press) {

        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.id != press.session()) {
            return;
        }

        if (press.giveUp()) {
            session.progress.escape();
            finish(player, session, FishingLog.GAVE_UP);
            return;
        }

        press(player, session, press.ms());
    }

    /** ms 에 누름 — 시험도 여기로 부른다. 받아들였으면 그 판정(버렸으면 null). */
    static FishingDuel.Judgment press(ServerPlayer player, Session session, long ms) {

        long elapsed = now() - session.startedAt;
        if (ms > elapsed + AHEAD_MS || ms < elapsed - LATE_MS) {
            return null;
        }

        FishingDuel.Judgment judgment = session.progress.press(ms);
        if (judgment == null && session.progress.state() == FishingDuel.Progress.State.PLAYING) {
            return null;
        }

        if (judgment != null) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    judgment == FishingDuel.Judgment.PERFECT ? SoundEvents.NOTE_BLOCK_BELL.value() : SoundEvents.NOTE_BLOCK_BASS.value(),
                    SoundSource.PLAYERS, 0.5f, judgment == FishingDuel.Judgment.PERFECT
                            ? 1.0f + 0.2f * session.progress.streak() : 0.7f);
        }

        if (session.progress.state() != FishingDuel.Progress.State.PLAYING) {
            finish(player, session, session.progress.state() == FishingDuel.Progress.State.CAUGHT ? FishingLog.CAUGHT
                    : session.progress.lines() <= 0 ? FishingLog.LINES : FishingLog.TIMEOUT);
        } else {
            send(player, session, judgment);
        }
        return judgment;
    }

    // =========================
    // 매 틱 — 줄이 걷혔는지 · 시간이 다 됐는지
    // =========================

    public static void tick() {

        if (SESSIONS.isEmpty() || server == null) {
            return;
        }

        long now = now();
        Iterator<Session> it = new ArrayList<>(SESSIONS.values()).iterator();
        while (it.hasNext()) {
            Session session = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(session.player);
            if (player == null && session.owner instanceof net.fabricmc.fabric.api.entity.FakePlayer && !session.owner.isRemoved()) {
                // 자체 시험의 가짜 플레이어는 접속 목록에 없다 — 나간 것으로 치지 않는다
                player = session.owner;
            }
            if (player == null) {
                forget(session);
                log(session, FishingLog.LEFT, false);
                if (!session.hook.isRemoved()) {
                    session.hook.discard();
                }
                continue;
            }
            if (session.hook.isRemoved() || now - session.startedAt > session.duel.timeoutMs() + TIMEOUT_GRACE_MS) {
                // 줄이 걷혔다(낚싯대를 놓음 · 멀어짐 · 죽음) 또는 시간이 다 됐다
                session.progress.escape();
                finish(player, session, session.hook.isRemoved() ? FishingLog.RETRIEVED : FishingLog.TIMEOUT);
            }
        }
    }

    private static void forget(Session session) {
        SESSIONS.remove(session.player);
        BY_HOOK.remove(session.hook);
    }

    // =========================
    // 끝
    // =========================

    private static void finish(ServerPlayer player, Session session, String result) {

        forget(session);
        boolean caught = session.progress.state() == FishingDuel.Progress.State.CAUGHT;

        // 기록은 찌가 걷히기 전에(찌 자리) — 한 마리 더(만선)는 낚았을 때 정해진다
        boolean extra = caught && deliver(player, session);
        log(session, caught ? FishingLog.CAUGHT : result, extra);

        if (!caught) {
            player.sendOverlayMessage(Component.literal(session.species != null && session.species.tier.big()
                    ? "대어가 줄을 끊고 달아났습니다…" : "물고기가 도망갔습니다").withStyle(ChatFormatting.GRAY));
            if (!session.hook.isRemoved()) {
                session.hook.level().playSound(null, session.hook.getX(), session.hook.getY(), session.hook.getZ(),
                        SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.4f, 1.4f);
            }
        }

        if (!session.hook.isRemoved()) {
            session.hook.discard();
        }
        send(player, session, session.progress.last());
    }

    /** 낚았다 — 바닐라 {@code FishingHook.retrieve} 처럼 찌에서 날아오게, 경험치 · 통계 · 발전 과제. */
    private static boolean deliver(ServerPlayer player, Session session) {

        FishingHook hook = session.hook;
        ServerLevel level = (ServerLevel) player.level();
        InteractionHand hand = player.getMainHandItem().is(Items.FISHING_ROD) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack rod = player.getItemInHand(hand);

        if (!hook.isRemoved() && hook.level() == level && !(player instanceof net.fabricmc.fabric.api.entity.FakePlayer)) {
            CriteriaTriggers.FISHING_ROD_HOOKED.trigger(player, rod, hook, session.loot);
        }

        // 낚싯대 특별 인챈트 「만선」 — 낮은 확률로 같은 물고기가 한 마리 더(대어는 빼고, 1.7.0)
        List<ItemStack> catches = new ArrayList<>(session.loot);
        boolean haul = session.species != null && !session.species.tier.big()
                && (haulRoll != null ? haulRoll.getAsDouble() : level.getRandom().nextDouble()) < FishingEffects.haulChance(rod);
        if (haul) {
            catches.add(new ItemStack(session.species.item()));
        }

        double fromX = hook.isRemoved() ? player.getX() : hook.getX();
        double fromY = hook.isRemoved() ? player.getY() : hook.getY();
        double fromZ = hook.isRemoved() ? player.getZ() : hook.getZ();

        for (ItemStack stack : catches) {
            ItemEntity item = new ItemEntity(level, fromX, fromY, fromZ, stack.copy());
            double dx = player.getX() - fromX;
            double dy = player.getY() - fromY;
            double dz = player.getZ() - fromZ;
            item.setDeltaMovement(dx * 0.1, dy * 0.1 + Math.sqrt(Math.sqrt(dx * dx + dy * dy + dz * dz)) * 0.08, dz * 0.1);
            level.addFreshEntity(item);
            if (stack.is(ItemTags.FISHES)) {
                player.awardStat(Stats.FISH_CAUGHT, 1);
            }
        }

        boolean big = session.species != null && session.species.tier.big();
        int xp = big ? 15 + level.getRandom().nextInt(10) : 1 + level.getRandom().nextInt(6);
        level.addFreshEntity(new ExperienceOrb(level, player.getX(), player.getY() + 0.5, player.getZ() + 0.5, xp));

        if (!rod.isEmpty()) {
            rod.hurtAndBreak(big ? 2 : 1, player, hand);
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE,
                SoundSource.NEUTRAL, 1.0f, 0.4f / (level.getRandom().nextFloat() * 0.4f + 0.8f));

        if (session.spot) {
            FishingSpots.onCatch(hook);
        }

        if (session.species != null) {
            player.sendOverlayMessage(Component.literal(session.species.koreanName + object(session.species.koreanName)
                            + (haul ? " 두 마리 낚았습니다! (만선)" : " 낚았습니다!"))
                    .withStyle(style -> style.withColor(session.species.color)));
        }

        if (big) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE,
                    SoundSource.PLAYERS, 0.7f, 1.0f);
            MutableComponent notice = Component.literal("[대어] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                    .append(Component.literal(player.getName().getString() + "님이 ").withStyle(ChatFormatting.WHITE))
                    .append(FishItems.name(session.species))
                    .append(Component.literal(object(session.species.koreanName) + " 낚았습니다!").withStyle(ChatFormatting.WHITE));
            server.getPlayerList().broadcastSystemMessage(notice, false);
            ServerMod.LOGGER.info("[낚시] {} 대어 {}", player.getName().getString(), session.species.koreanName);
        }
        return haul;
    }

    /** 낚시 기록(11-30) — 판 하나가 끝났다. */
    private static void log(Session session, String result, boolean extra) {
        FishingLog.record(session.owner, session.hook, session.loot, session.species, treasure(session.loot), session.bite,
                result, session.progress.round(), now() - session.startedAt, extra);
    }

    /** 받침이 있으면 "을", 없으면 "를". */
    static String object(String word) {
        return kr.servermod.Josa.eulReul(word);
    }

    private static void send(ServerPlayer player, Session session, FishingDuel.Judgment judgment) {
        if (!ServerPlayNetworking.canSend(player, Result.TYPE)) {
            return;
        }
        ItemStack shown = session.species != null ? new ItemStack(session.species.item())
                : session.loot.isEmpty() ? ItemStack.EMPTY : session.loot.getFirst();
        ServerPlayNetworking.send(player, new Result(session.id, session.progress.round(),
                judgment == null ? -1 : judgment.ordinal(), session.progress.streak(), session.progress.lines(),
                session.progress.state().ordinal(), BuiltInRegistries.ITEM.getKey(shown.getItem())));
    }

    // =========================
    // 시험용
    // =========================

    static Session sessionOf(ServerPlayer player) {
        return SESSIONS.get(player.getUUID());
    }

    /** 시험용 — 서버 시계를 정한다(null 이면 진짜 시계). 정해 둔 동안은 창이 없는 가짜 플레이어도 판을 연다. */
    public static void clockForTest(java.util.function.LongSupplier testClock) {
        clock = testClock;
    }

    /** 시험용 — 「만선」 주사위를 정한다(null 이면 진짜 주사위). */
    public static void haulRollForTest(java.util.function.DoubleSupplier roll) {
        haulRoll = roll;
    }

    /** 시험용 — 지금 판의 판정(손맛으로 넓어졌는지 본다) · 걸린 물고기. 판이 없으면 null. */
    public static FishingDuel duelForTest(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? null : session.duel;
    }

    public static FishSpecies speciesForTest(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? null : session.species;
    }

    /** 시험용 — 걸린 것을 정해 판을 연다. */
    public static boolean startForTest(ServerPlayer player, FishingHook hook, List<ItemStack> loot, FishSpecies species,
                                       FishingDuel duel, boolean spot) {
        return start(player, hook, loot, species, duel, spot);
    }

    /** 시험용 — 판을 연 뒤 ms 에 누름(판이 없거나 버린 누름은 null). */
    public static FishingDuel.Judgment pressForTest(ServerPlayer player, long ms) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? null : press(player, session, ms);
    }

    /** 시험용 — 지금 판 번호(없으면 -1). 「그만둠」 신호를 보낼 때. */
    public static int sessionIdForTest(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? -1 : session.id;
    }

    /** 시험용 — 지금 판(없으면 null). */
    public static FishingDuel.Progress progressForTest(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null ? null : session.progress;
    }

    /** 시험용 — 이 찌로 낚시 표를 굴린 결과(물고기 몫은 새 물고기로). */
    public static List<ItemStack> rollForTest(ServerLevel level, FishingHook hook, int luck, boolean spot) {
        return roll(level, hook, new ItemStack(Items.FISHING_ROD), luck, 0, spot);
    }

    /** 시험용 — 낚싯대를 정해서(대어 사냥꾼 등, {@code dev/BigFishOddsTest}). */
    public static List<ItemStack> rollForTest(ServerLevel level, FishingHook hook, ItemStack rod, int luck, boolean spot) {
        return roll(level, hook, rod, luck, 0, spot);
    }

    // =========================
    // 신호
    // =========================

    /**
     * 서버 → 클라이언트: 판을 연다.
     *
     * @param tier 걸린 물고기 등급({@link FishSpecies.Tier#ordinal}, 쓰레기 · 보물은 -1) — 창 제목("대어다!")만 바꾼다
     */
    public record Start(int session, int tier, FishingDuel duel) implements CustomPacketPayload {

        public static final Type<Start> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "fishing_start"));

        public static final StreamCodec<ByteBuf, Start> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Start::session,
                ByteBufCodecs.INT, Start::tier,
                FishingDuel.CODEC, Start::duel,
                Start::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** 클라이언트 → 서버: 판을 연 뒤 ms 에 눌렀다(giveUp 이면 그만둠). */
    public record Press(int session, long ms, boolean giveUp) implements CustomPacketPayload {

        public static final Type<Press> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "fishing_press"));

        public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Press::session,
                ByteBufCodecs.VAR_LONG, Press::ms,
                ByteBufCodecs.BOOL, Press::giveUp,
                Press::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * 서버 → 클라이언트: 서버가 센 판 — 누를 때마다 · 끝날 때.
     *
     * @param judgment {@link FishingDuel.Judgment#ordinal}(-1 이면 없음)
     * @param state    {@link FishingDuel.Progress.State#ordinal}
     * @param item     걸린 것(낚았을 때 창에 보여 준다)
     */
    public record Result(int session, int round, int judgment, int streak, int lines, int state, Identifier item)
            implements CustomPacketPayload {

        public static final Type<Result> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "fishing_result"));

        public static final StreamCodec<ByteBuf, Result> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Result::session,
                ByteBufCodecs.VAR_INT, Result::round,
                ByteBufCodecs.INT, Result::judgment,
                ByteBufCodecs.VAR_INT, Result::streak,
                ByteBufCodecs.VAR_INT, Result::lines,
                ByteBufCodecs.VAR_INT, Result::state,
                Identifier.STREAM_CODEC, Result::item,
                Result::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
