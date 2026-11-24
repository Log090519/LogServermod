package kr.servermod.npc;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import kr.servermod.ServerMod;
import kr.servermod.gui.Sounds;
import kr.servermod.pvp.PvpWindow;
import kr.servermod.quest.QuestGui;
import kr.servermod.quest.QuestManager;
import kr.servermod.quest.QuestWindow;
import kr.servermod.shop.ShopGui;
import kr.servermod.shop.ShopWindow;
import kr.servermod.shop.ShopManager;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 상점·퀘스트·부지를 열어주는 안내 주민 세 명.
 *
 * <p>레거시와 달리 좌표가 설정 파일에 있고({@link NpcConfig}), 서버가 뜰 때와 5초마다
 * "있어야 할 자리에 있는지"를 확인한다. 밀려났으면 제자리로 돌려놓고, 사라졌으면 다시
 * 세운다. 주민 자체는 바닐라 주민이라 클라이언트가 따로 알 것이 없다.
 */
public class NpcManager {

    /** 자리 점검 주기. 매 틱 돌 이유가 없다. */
    private static final int CHECK_INTERVAL_TICKS = 100;

    /**
     * 몇 번 연속으로 안 보여야 새로 세울지.
     *
     * <p>청크가 막 열린 순간에는 블록은 있어도 엔티티가 아직 안 올라와 있다. 한 번
     * 못 찾았다고 바로 세우면 재시작할 때마다, 플레이어가 그 근처에 갈 때마다 주민이
     * 하나씩 늘어난다. 실제로 그랬다.
     */
    private static final int MISSING_BEFORE_SPAWN = 2;

    private final ShopManager shop;
    private final QuestManager quests;

    private Map<NpcType, NpcPosition> positions;

    /** 종류별로 연속 몇 번 안 보였는지. */
    private final Map<NpcType, Integer> missingStreak = new EnumMap<>(NpcType.class);

    private MinecraftServer server;
    private int sinceLastCheck;

    public NpcManager(ShopManager shop, QuestManager quests) {

        this.shop = shop;
        this.quests = quests;
    }

    /**
     * 본 월드 밖의 NPC(부지 관리인)는 그 청크를 늘 열어둔다.
     *
     * <p>부지 월드엔 보통 아무도 없어서 청크가 닫혀 있다. 닫혀 있으면 자리 점검이 건너뛰어져
     * 관리인이 첫 방문자가 온 뒤 10초쯤 지나서야 서고, {@code /npc list} 도 "없음"이라 했다.
     * 한 청크라 부담은 없다. 본 월드 NPC 는 마을이라 사람이 늘 오가서 그대로 둔다.
     */
    private void keepLoaded(NpcType type, NpcPosition position, boolean forced) {

        if (type.dimension() == net.minecraft.world.level.Level.OVERWORLD || position == null) {
            return;
        }

        ServerLevel level = level(type);

        if (level != null) {
            BlockPos pos = position.blockPos();
            level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, forced);
        }
    }

    /** 지금 서 있는 자리(설정). 서버가 뜨기 전이면 null. */
    public NpcPosition position(NpcType type) {
        return positions == null ? null : positions.get(type);
    }

    /** NPC 가 서는 월드. 부지 월드가 안 읽혔으면 null. */
    private ServerLevel level(NpcType type) {
        return server.getLevel(type.dimension());
    }

    // =========================
    // 수명주기
    // =========================

    public void onServerStarted(MinecraftServer server) {

        this.server = server;
        this.positions = NpcConfig.load();

        for (NpcType type : NpcType.values()) {
            keepLoaded(type, positions.get(type), true);
        }

        for (NpcType type : NpcType.values()) {
            // 서버가 막 떴을 땐 청크가 안 열려 있으므로 직접 연다 (레거시도 그랬다).
            // 다만 이때는 엔티티가 아직 안 올라와 있어서, 여기서 바로 세우지는 않는다.
            ensure(type, true);
        }
    }

    public void tick() {

        if (server == null || ++sinceLastCheck < CHECK_INTERVAL_TICKS) {
            return;
        }

        sinceLastCheck = 0;

        for (NpcType type : NpcType.values()) {
            // 여기서는 청크를 억지로 열지 않는다 — 아무도 없는 곳을 계속 로드할 이유가 없다
            ensure(type, false);
        }

        removeRetired(server.overworld());
    }

    /** 10-27 부지 폐지로 없앤 주민(부지 · 부지 이동)의 표식 — 월드에 남아 있으면 그냥 주민이 되니 보이는 대로 치운다. */
    private static final List<String> RETIRED_TAGS = List.of(
            ServerMod.MOD_ID + "_plot_npc", ServerMod.MOD_ID + "_plot_travel_npc");

    private static void removeRetired(ServerLevel level) {
        level.getEntities(EntityTypeTest.forClass(Villager.class),
                villager -> villager.entityTags().stream().anyMatch(RETIRED_TAGS::contains)).forEach(villager -> {
            ServerMod.LOGGER.info("없앤 주민을 치웠습니다: {} ({})", villager.entityTags(), villager.blockPosition().toShortString());
            villager.discard();
        });
    }

    public void register() {

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {

            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            if (!(entity instanceof Villager villager)) {
                return InteractionResult.PASS;
            }

            NpcType type = typeOf(villager);

            if (type == null) {
                return InteractionResult.PASS;
            }

            // 양손 모두 들어오므로 한쪽만 처리한다. 그래도 둘 다 막아야
            // 바닐라 거래 화면이나 이름표가 끼어들지 않는다.
            if (hand == InteractionHand.MAIN_HAND) {
                NpcPosition home = position(type);
                NpcLook.face(villager, serverPlayer, home == null ? villager.getYRot() : home.yaw()); // 말 건 사람 쪽을 보고 연다(11-13) · 2초 뒤 제자리 방향(11-18)
                open(serverPlayer, type);
            }

            return InteractionResult.SUCCESS;
        });
    }

    private void open(ServerPlayer player, NpcType type) {

        Sounds.greet(player);

        switch (type) {
            // 우리 모드가 있으면 직접 그린 창(상점 10-09 · 퀘스트 10-10), 아니면 예전 상자 창
            case SHOP -> {
                if (!ShopWindow.open(player)) {
                    ShopGui.open(player, shop);
                }
            }
            case QUEST -> {
                if (!QuestWindow.open(player)) {
                    QuestGui.open(player, quests);
                }
            }
            case FISHING -> {
                if (!ShopWindow.openFishing(player)) {
                    player.sendSystemMessage(Component.literal("낚시꾼 창은 서버 모드팩으로 접속해야 열 수 있습니다.")
                            .withStyle(ChatFormatting.RED));
                }
            }
            case WORLD -> {
                if (!kr.servermod.travel.WorldTravel.open(player)) {
                    player.sendSystemMessage(Component.literal("월드 이동은 서버 모드팩으로 접속해야 쓸 수 있습니다.")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
            case PVP -> {
                // 대결장(10-14) — 상자 창이 없어서 새 창을 못 열면 안내만
                if (!PvpWindow.open(player)) {
                    player.sendSystemMessage(Component.literal("대결장은 서버 모드팩으로 접속해야 쓸 수 있습니다")
                            .withStyle(ChatFormatting.GRAY));
                }
            }
        }
    }

    private static NpcType typeOf(Villager villager) {

        var tags = villager.entityTags();

        if (tags.isEmpty()) {
            return null;
        }

        for (NpcType type : NpcType.values()) {
            if (tags.contains(type.tag())) {
                return type;
            }
        }

        return null;
    }

    // =========================
    // 자리 맞추기
    // =========================

    /**
     * NPC 하나를 있어야 할 상태로 만든다.
     *
     * @param loadChunk 청크가 닫혀 있으면 열어서라도 확인할지. 서버 기동 때만 true.
     */
    private void ensure(NpcType type, boolean loadChunk) {

        ServerLevel level = level(type);
        NpcPosition position = positions.get(type);

        if (level == null || position == null) {
            return;
        }

        BlockPos blockPos = position.blockPos();

        if (loadChunk) {
            level.getChunkAt(blockPos);
        } else if (!level.isLoaded(blockPos)) {
            return;
        }

        List<Villager> found = find(level, type);

        if (found.isEmpty()) {

            // 청크가 방금 열렸다면 엔티티가 아직 안 올라왔을 수 있다. 한 주기 더 본다.
            if (missingStreak.merge(type, 1, Integer::sum) < MISSING_BEFORE_SPAWN) {
                return;
            }

            missingStreak.put(type, 0);

            spawn(level, type, position);
            ServerMod.LOGGER.info("{} NPC 를 {} 에 세웠습니다.",
                    type.displayName(), position.describe());
            return;
        }

        missingStreak.put(type, 0);

        Villager npc = found.getFirst();

        // 어쩌다 둘 이상 생겼으면 하나만 남긴다
        for (int i = 1; i < found.size(); i++) {
            found.get(i).discard();
        }

        if (position.isFarFrom(npc.getX(), npc.getY(), npc.getZ())) {
            npc.snapTo(position.x(), position.y(), position.z(), position.yaw(), 0.0F);
            npc.setYHeadRot(position.yaw());
        } else if (!NpcLook.busy(npc) && (Math.abs(net.minecraft.util.Mth.wrapDegrees(npc.getYHeadRot() - position.yaw())) > 1F
                || Math.abs(npc.getXRot()) > 1F)) {
            // 누군가를 돌아본 채 굳어 있으면(1.6.0 전에 돌아본 채 저장된 주민 · 돌아가는 중에 청크가 닫힌 주민) 제자리 방향으로(11-18)
            npc.setYRot(position.yaw());
            npc.setYBodyRot(position.yaw());
            npc.setYHeadRot(position.yaw());
            npc.setXRot(0.0F);
        }
    }

    /** 로드된 청크 안에서 해당 태그가 붙은 주민을 전부 찾는다. */
    private static List<Villager> find(ServerLevel level, NpcType type) {

        return new ArrayList<>(level.getEntities(
                EntityTypeTest.forClass(Villager.class),
                villager -> villager.entityTags().contains(type.tag())));
    }

    private static void spawn(ServerLevel level, NpcType type, NpcPosition position) {

        Villager villager = EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND);

        if (villager == null) {
            ServerMod.LOGGER.error("{} NPC 를 만들지 못했습니다.", type.displayName());
            return;
        }

        villager.snapTo(position.x(), position.y(), position.z(), position.yaw(), 0.0F);
        villager.setYHeadRot(position.yaw());

        villager.setVillagerData(villager.getVillagerData()
                .withProfession(level.registryAccess(), type.profession()));

        // 직업을 확정해두지 않으면 일자리 블록을 찾아 스스로 바꾸려 든다
        villager.setVillagerDataFinalized(true);

        villager.setNoAi(true);
        villager.setInvulnerable(true);
        villager.setSilent(true);
        villager.setPersistenceRequired();

        villager.setCustomName(type.nameTag());
        villager.setCustomNameVisible(true);

        villager.addTag(type.tag());

        level.addFreshEntity(villager);
    }

    // =========================
    // 명령용
    // =========================

    /**
     * 자리 명령 한 벌({@link PlaceCommands} — 순위판·트리·떠돌이 상인과 같다)에 넘길 것. 종류마다 하나.
     * 치우기는 없다 — 상점·퀘스트·부지 창을 여는 문이라 늘 서 있어야 한다.
     */
    public Placeable placeable(NpcType type) {

        return new Placeable() {

            @Override
            public NpcPosition place() {
                return positions.get(type);
            }

            @Override
            public NpcPosition defaultPlace() {
                return type.defaultPosition();
            }

            @Override
            public void move(NpcPosition at) {
                NpcManager.this.move(type, at);
            }

            @Override
            public void turn(float yaw) {
                NpcPosition at = positions.get(type);
                NpcManager.this.move(type, new NpcPosition(at.x(), at.y(), at.z(), yaw));
            }

            @Override
            public String cannotPlace(ServerPlayer player) {
                return player.level().dimension() == type.dimension() ? null
                        : type.displayName() + " 주민은 " + type.worldName() + "에서만 세울 수 있습니다";
            }
        };
    }

    /** 그 자리에 다시 세운다. 기존 것은 치우고 좌표는 설정에 저장한다. */
    public void move(NpcType type, NpcPosition position) {

        ServerLevel level = level(type);

        if (level == null) {
            return;
        }

        remove(type);

        keepLoaded(type, positions.get(type), false);
        keepLoaded(type, position, true);

        missingStreak.put(type, 0);
        positions.put(type, position);
        NpcConfig.save(positions);

        spawn(level, type, position);
    }

    /** 실제로 지운 수를 돌려준다. 좌표 설정은 그대로 둔다. */
    public int remove(NpcType type) {

        ServerLevel level = level(type);

        if (level == null) {
            return 0;
        }

        NpcPosition position = positions.get(type);

        if (position != null) {
            level.getChunkAt(position.blockPos());
        }

        List<Villager> found = find(level, type);

        for (Villager villager : found) {
            villager.discard();
        }

        return found.size();
    }

    /** 설정에 적힌 자리. */
    public NpcPosition positionOf(NpcType type) {
        return positions.get(type);
    }

    /** 지금 월드에 실제로 서 있는지 (청크가 닫혀 있으면 열어서 확인한다). */
    public boolean isPresent(NpcType type) {

        ServerLevel level = level(type);

        if (level == null) {
            return false;
        }

        NpcPosition position = positions.get(type);

        if (position != null) {
            level.getChunkAt(position.blockPos());
        }

        return !find(level, type).isEmpty();
    }

    /** 설정 파일을 다시 읽고 세 명을 전부 맞춘다. */
    public void reload() {

        for (NpcType type : NpcType.values()) {
            keepLoaded(type, positions.get(type), false);
        }

        positions = NpcConfig.load();

        for (NpcType type : NpcType.values()) {
            keepLoaded(type, positions.get(type), true);
        }

        for (NpcType type : NpcType.values()) {
            ensure(type, true);
        }
    }
}
