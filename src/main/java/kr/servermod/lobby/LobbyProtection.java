package kr.servermod.lobby;

import kr.servermod.StartupLog;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import kr.servermod.ServerMod;
import kr.servermod.gui.GuiItems;
import kr.servermod.npc.PlaceCommands;
import kr.servermod.npc.PlaceConfig;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CopperGolemStatueBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 로비(본 월드 마을) 보호 — 마을을 두른 <b>잔디 둑의 바깥 발치까지</b>(10-21 사용자 "그 잔디로 두른 테두리도 보호해야 한다 ·
 * 테두리 끝을 따라서"). 그 전엔 바닐라 스폰 보호(스폰 둘레 네모 반지름 29)뿐이라 퀘스트 · 부지 주민 건물 · 둑이 밖이었고,
 * 안에서는 문 · 상자 · 모루 · 마법부여대까지 막혔다.
 *
 * <p>모양은 둑을 따라 줄마다 서쪽 끝 ~ 동쪽 끝({@code log_servermod/lobby_area.txt}, 10-15 백업 월드의 높이에서 뽑았다 —
 * 둑 꼭대기에서 바깥으로 내려가 땅 높이로 돌아오는 발치까지). 높이는 <b>y 45 위</b>만(11-03 사용자 "스폰 보호에 y 제한이 없어서 아래쪽 블럭이
 * 안 캐진대" — 마을 땅은 y 70 안팎, 가장 낮게 지은 낚시꾼 · 선장 물속 방 바닥이 y 50 이라 그보다 다섯 칸 아래까지. 그 밑 광산 · 동굴은 야생과 같다).
 * 바닥은 {@code /로비보호 바닥 <y>} 로 바꾼다. 옛 부지 32칸 자리도 들어간다(10-27 부지 폐지 — 그 전엔 빼고 부지 보호가 맡았다).
 * 마을 서쪽의 <b>낚시터</b>(벚나무 다리 · 발판 · 낚시꾼과 선장의 물속 방과 계단)도 지은 블록에 딱 맞춘 네모로 들어 있다(10-24 사용자).
 *
 * <p>관리자가 아니면 안에서(바닐라 스폰 보호와 같게 — 11-01 사용자):
 * <ul>
 *   <li>블록 부수기 · 놓기 · 양동이(물 붓기 · 뜨기) · 도구로 땅 바꾸기(괭이 · 삽 · 도끼 · 부싯돌 · 뼛가루 등) — 못 한다</li>
 *   <li>블록 우클릭 — 문만 된다(11-02 사용자 "문은 열리게 냅두고"). 다락문 · 울타리 문 · 버튼 · 레버 · 침대 · 책장 · 창이 열리는 블록
 *       (상자 · 제작대 · 화로 · 모루 · 마법부여대 …)은 못 한다(10-21 ~ 11-01 엔 문 · 창이 열리는 블록은 열어 줬다). 강화석 · 망치를 보조 손에
 *       든 마법부여대 · 모루 창도 못 연다(11-03 사용자 "보조손 저거도 막아둬" — 그 기능이 먼저 가로채서 {@link #denies} 를 묻는다.
 *       11-16 부터 우리 모드가 있으면 옆 탭으로 여는데, 탭은 바닐라 창이 열려야 나오니 여기서 창이 막히면 같이 막힌다)</li>
 *   <li>먹기 · 마시기 — 된다</li>
 *   <li>액자 · 그림 · 갑옷 거치대 — 못 만진다. 사람 · 주민 · 안내 주민(보이지 않는 상호작용 상자)은 상관없다</li>
 * </ul>
 * 사람 말고도: 폭발이 안의 블록을 못 깬다({@code LobbyExplosionMixin}), 엔더맨이 못 집어 가고 못 내려놓는다({@code LobbyEndermanMixin} · 11-30 {@code LobbyEndermanPlaceMixin}),
 * 밖의 물 · 용암이 흘러 들어오지 못한다 · 밖의 피스톤이 못 건드린다({@code FluidSpreadMixin} · {@code PistonLobbyMixin}).
 * 켜져 있는 동안 바닐라 스폰 보호는 끈다({@code LobbySpawnProtectionMixin}) — 이게 더 넓게 같은 걸 막고, 바닐라는 강화석 · 망치 창까지 막아서.
 *
 * <p><b>건축 허가 지역</b>(1.6.0 — 11-18 사용자 "-78 70 157 ~ -42 70 190"): 둑 안이지만 이 네모(x -78~-42 · z 157~190, 양 끝 포함,
 * 높이 전부 — 사용자가 준 두 y 가 다 70 이라 서 있던 높이로 보고 높이는 안 자름)는 야생처럼 안 지킨다. 부수기 · 놓기 · 상자 열기 다 된다.
 * 둘레 로비를 지키려고 같이 막은 것: 허가 지역에서 로비 쪽 면에 불 붙이기 · 로비로 머리가 걸치는 침대(아래 블록 우클릭),
 * 로비를 향한 디스펜서({@code LobbyDispenserMixin}), 불이 로비 블록을 태우거나 로비로 번지는 것 · 용암이 로비 옆에 불 붙이는 것
 * ({@code LobbyFireMixin} · {@code LobbyLavaMixin} — 로비 어디서나). 물 · 용암 흐름 · 피스톤 · 폭발은 원래 막던 그대로 막힌다.
 * 바꾸기 {@code /로비보호 허가 <x1> <z1> <x2> <z2>} · {@code /로비보호 허가 끄기|켜기}.
 *
 * <p>관리자 명령 {@code /로비보호 [켜기|끄기]}. 켜짐은 {@code log_servermod-places.json} 의 {@code lobby_on}(DB 초기화에도 남음).
 */
public final class LobbyProtection {

    private static final String NAME = "로비 보호";
    private static final String ON_KEY = "lobby_on";
    private static final String FLOOR_KEY = "lobby_floor";
    /** 이 높이부터 위만 지킨다 — 낚시꾼 · 선장 물속 방 바닥(y 50)보다 다섯 칸 아래(11-03). */
    public static final int DEFAULT_FLOOR = 45;

    /** 줄(z)마다 [서쪽 끝, 동쪽 끝] x 쌍들 — 한 줄에 떨어진 구역이 둘일 수 있다(마을 · 낚시터). 없으면 빈 배열. */
    private static int zMin;
    private static int[][] spans = new int[0][];

    private static boolean on = true;
    private static int floor = DEFAULT_FLOOR;

    private static final String BUILD_ON_KEY = "lobby_build_on";
    private static final String[] BUILD_KEYS = {"lobby_build_x1", "lobby_build_z1", "lobby_build_x2", "lobby_build_z2"};
    /** 건축 허가 지역 기본값 — 11-18 사용자가 준 두 모서리 그대로(x1 z1 x2 z2). */
    public static final int[] DEFAULT_BUILD = {-78, 157, -42, 190};
    private static boolean buildOn = true;
    private static int buildMinX = DEFAULT_BUILD[0];
    private static int buildMinZ = DEFAULT_BUILD[1];
    private static int buildMaxX = DEFAULT_BUILD[2];
    private static int buildMaxZ = DEFAULT_BUILD[3];

    private LobbyProtection() {
    }

    // =========================
    // 구역
    // =========================

    public static void init() {
        load();
        on = PlaceConfig.number(ON_KEY, 1) != 0;
        floor = (int) PlaceConfig.number(FLOOR_KEY, DEFAULT_FLOOR);
        buildOn = PlaceConfig.number(BUILD_ON_KEY, 1) != 0;
        int[] corners = new int[4];
        for (int i = 0; i < 4; i++) {
            corners[i] = (int) PlaceConfig.number(BUILD_KEYS[i], DEFAULT_BUILD[i]);
        }
        applyBuildZone(corners[0], corners[1], corners[2], corners[3]);
    }

    private static void load() {

        List<int[]> rows = new ArrayList<>();

        try (InputStream in = LobbyProtection.class.getResourceAsStream("/log_servermod/lobby_area.txt")) {

            if (in == null) {
                ServerMod.LOGGER.error("로비 보호 구역 파일이 없습니다 — 로비 보호가 꺼집니다.");
                return;
            }

            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;

            while ((line = reader.readLine()) != null) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\\s+");
                // 네모 서쪽x 동쪽x 북쪽z 남쪽z — 줄마다 쓰지 않고 한 번에
                if (parts[0].equals("네모")) {
                    for (int z = Integer.parseInt(parts[3]); z <= Integer.parseInt(parts[4]); z++) {
                        rows.add(new int[]{z, Integer.parseInt(parts[1]), Integer.parseInt(parts[2])});
                    }
                    continue;
                }
                rows.add(new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])});
            }
        } catch (IOException | RuntimeException e) {
            ServerMod.LOGGER.error("로비 보호 구역을 읽지 못했습니다.", e);
            return;
        }

        if (rows.isEmpty()) {
            return;
        }

        zMin = rows.stream().mapToInt(row -> row[0]).min().getAsInt();
        int zMax = rows.stream().mapToInt(row -> row[0]).max().getAsInt();
        spans = new int[zMax - zMin + 1][];
        java.util.Arrays.fill(spans, new int[0]);

        for (int[] row : rows) {
            int[] old = spans[row[0] - zMin];
            int[] grown = java.util.Arrays.copyOf(old, old.length + 2);
            grown[old.length] = row[1];
            grown[old.length + 1] = row[2];
            spans[row[0] - zMin] = grown;
        }

        StartupLog.add("로비 보호", "z " + zMin + "~" + zMax + " (" + rows.size() + "줄)");
    }

    /** 둑 안쪽 · 낚시터. */
    public static boolean inArea(int x, int z) {
        int i = z - zMin;
        if (i < 0 || i >= spans.length) {
            return false;
        }
        for (int k = 0; k < spans[i].length; k += 2) {
            if (x >= spans[i][k] && x <= spans[i][k + 1]) {
                return true;
            }
        }
        return false;
    }

    /** 이 줄(z)의 가장 동쪽 끝 x — 시험용. 줄이 없으면 Integer.MIN_VALUE. */
    public static int eastEdge(int z) {
        int i = z - zMin;
        int edge = Integer.MIN_VALUE;
        if (i >= 0 && i < spans.length) {
            for (int k = 1; k < spans[i].length; k += 2) {
                edge = Math.max(edge, spans[i][k]);
            }
        }
        return edge;
    }

    /** 이 자리를 로비 보호가 지키는지 — 켜져 있고, 본 월드이고, 둑 안이고, 바닥({@link #floor()}) 위이고, 건축 허가 지역이 아님. */
    public static boolean protects(Level level, BlockPos pos) {
        return on && level.dimension() == Level.OVERWORLD && pos.getY() >= floor && inArea(pos.getX(), pos.getZ())
                && !inBuildZone(pos.getX(), pos.getZ());
    }

    /** 건축 허가 지역(1.6.0) 안인지 — 높이는 안 본다. */
    public static boolean inBuildZone(int x, int z) {
        return buildOn && x >= buildMinX && x <= buildMaxX && z >= buildMinZ && z <= buildMaxZ;
    }

    /** 시험 · 명령용 — 두 모서리(어느 쪽이 먼저든). */
    public static void setBuildZone(int x1, int z1, int x2, int z2) {
        applyBuildZone(x1, z1, x2, z2);
        PlaceConfig.setNumber(BUILD_KEYS[0], x1);
        PlaceConfig.setNumber(BUILD_KEYS[1], z1);
        PlaceConfig.setNumber(BUILD_KEYS[2], x2);
        PlaceConfig.setNumber(BUILD_KEYS[3], z2);
    }

    private static void applyBuildZone(int x1, int z1, int x2, int z2) {
        buildMinX = Math.min(x1, x2);
        buildMaxX = Math.max(x1, x2);
        buildMinZ = Math.min(z1, z2);
        buildMaxZ = Math.max(z1, z2);
    }

    /** 시험 · 명령용. */
    public static void setBuildOn(boolean value) {
        buildOn = value;
        PlaceConfig.setNumber(BUILD_ON_KEY, value ? 1 : 0);
    }

    /** 시험용 — {x1, z1, x2, z2, 켜짐 1/0}. */
    public static int[] buildZone() {
        return new int[]{buildMinX, buildMinZ, buildMaxX, buildMaxZ, buildOn ? 1 : 0};
    }

    /**
     * 관리자가 아닌 이 사람이 이 자리 블록을 못 쓰는지 — 로비 보호보다 먼저 블록 우클릭을 가로채는 기능(강화석 마법부여대 · 망치 모루)이 묻는다.
     * true 면 그 기능은 PASS 를 돌려주고, 뒤에 건 로비 보호가 안내와 함께 막는다.
     */
    public static boolean denies(Player player, Level level, BlockPos pos) {
        return !level.isClientSide() && !isAdmin(player) && protects(level, pos);
    }

    /** 지키는 가장 낮은 높이. */
    public static int floor() {
        return floor;
    }

    /** 시험 · 명령용. */
    public static void setFloor(int value) {
        floor = value;
        PlaceConfig.setNumber(FLOOR_KEY, value);
    }

    /** 밭을 밟아도 흙으로 안 바뀌는 자리(mixin/FarmlandTrampleMixin) — 로비는 누구도(몹도). 그 밖(야생)은 바닐라 그대로. */
    public static boolean noTrample(Level level, BlockPos pos) {
        return protects(level, pos);
    }

    public static boolean isOn() {
        return on && spans.length > 0;
    }

    /** 시험 · 명령용. */
    public static void setOn(boolean value) {
        on = value;
        PlaceConfig.setNumber(ON_KEY, value ? 1 : 0);
    }

    // =========================
    // 사람이 하는 것
    // =========================

    public static void register() {

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (!protects(level, pos) || isAdmin(player)) {
                return true;
            }
            deny(player, "로비에서는 블록을 부술 수 없습니다.");
            return false;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || isAdmin(player)) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);
            BlockPos clicked = hit.getBlockPos();
            // 불 붙이기는 누른 면 앞 칸에 불이 붙는다 — 허가 지역 가장자리에서 옆 로비 칸에 불을 놓지 못하게(1.6.0)
            BlockPos placed = stack.getItem() instanceof BlockItem ? placePosition(level, hit)
                    : stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE) ? clicked.relative(hit.getDirection()) : clicked;
            // 침대는 바라보는 쪽 옆 칸에 머리가 놓인다 — 허가 지역에서 로비로 걸치지 않게(1.6.0)
            BlockPos head = stack.getItem() instanceof BedItem ? placed.relative(player.getDirection()) : placed;

            if (!protects(level, clicked) && !protects(level, placed) && !protects(level, head)) {
                return InteractionResult.PASS;
            }

            // 바닐라 스폰 보호처럼 블록은 아무것도 누를 수 없다 — 문 · 다락문 · 상자 · 제작대 · 모루 · 마법부여대 · 책장 …(11-01 사용자 "스폰에 있는
            // 마법 부여대, 다락문, 책장 등이 OP 없이도 상호작용이 됨" — 그 전엔 문 · 창이 열리는 블록은 열어 줬다). 강화석 · 망치 창도 못 연다 —
            // 이보다 먼저 건 마법부여대 · 모루 가로채기(EnchantManager · ReinforceManager)가 denies 를 보고 여기로 넘긴다(11-03).
            // 먹기는 여기서 막아도 그대로다 — 블록 우클릭 뒤 "쓰기"로 따로 온다(아래 UseItemCallback 이 먹을 것은 보내 준다)
            // 문은 열린다(11-02 사용자 "문은 열리게 냅두고, 상자 · 물 설치 · 다락문 · 책장 상호작용을 막아야") — 웅크린 채 무언가 들고 누르면
            // 문 열기가 아니라 놓기 · 쓰기라 막는다
            if (level.getBlockState(clicked).getBlock() instanceof DoorBlock && !(player.isSecondaryUseActive() && !stack.isEmpty())) {
                return InteractionResult.PASS;
            }
            boolean food = stack.has(DataComponents.CONSUMABLE);
            if (stack.getItem() instanceof BlockItem && !food) {
                deny(player, "로비에서는 블록을 놓을 수 없습니다.");
            } else if (changesBlocks(stack)) {
                deny(player, "로비에서는 할 수 없습니다.");
            } else if (reacts(level, clicked)) {
                deny(player, "로비의 블록은 쓸 수 없습니다.");
            }
            // 그 밖(빈손으로 땅 · 벽 누르기 등)은 조용히 막기만 — 눌러도 아무 일 없던 것과 같게
            resync(player, level, List.of(clicked, placed, head));
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {

            ItemStack stack = player.getItemInHand(hand);

            // 양동이 · 물 위에 놓는 블록(수련잎 등)은 블록 우클릭이 아니라 "쓰기"로 들어온다. 먹을 것(당근 · 발광 열매처럼 블록이기도 한 것)은
            // 쓰기가 먹기라 그대로
            if (level.isClientSide() || isAdmin(player) || stack.has(DataComponents.CONSUMABLE)
                    || !(stack.getItem() instanceof BucketItem || stack.getItem() instanceof BlockItem)) {
                return InteractionResult.PASS;
            }

            List<BlockPos> aimed = aimed(level, player);

            if (aimed.stream().noneMatch(pos -> protects(level, pos))) {
                return InteractionResult.PASS;
            }

            deny(player, stack.getItem() instanceof BucketItem ? "로비에서는 양동이를 쓸 수 없습니다." : "로비에서는 할 수 없습니다.");
            // 클라이언트는 서버 답을 기다리지 않고 물을 그리고 손의 양동이를 빈 양동이로 바꿔 둔다 — 막고 나서 안 되돌리면 "놓였는데
            // 회수가 안 되는" 것처럼 보였다(11-01). Fabric 도 쓰기를 막을 때 손을 되돌려 주지 않는다
            resync(player, level, aimed);
            return InteractionResult.FAIL;
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> checkEntity(player, level, entity));
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> checkEntity(player, level, entity));
    }

    /** 액자 · 그림 · 갑옷 거치대 — 로비 꾸밈이라 못 만진다. 그 밖의 엔티티(사람 · 주민 · 안내 주민 상자 · 몹)는 상관없다. */
    private static InteractionResult checkEntity(Player player, Level level, Entity entity) {

        if (level.isClientSide() || isAdmin(player) || !(entity instanceof HangingEntity || entity instanceof ArmorStand)
                || !protects(level, entity.blockPosition())) {
            return InteractionResult.PASS;
        }

        deny(player, "로비의 꾸밈은 만질 수 없습니다.");
        return InteractionResult.FAIL;
    }

    /** 블록을 바꾸는 아이템 — 도구(괭이 · 삽 · 도끼로 땅 · 나무 바꾸기) · 불 · 뼛가루 · 액자 · 갑옷 거치대 · 엔드 수정. */
    private static boolean changesBlocks(ItemStack stack) {
        return stack.has(DataComponents.TOOL) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)
                || stack.is(Items.BONE_MEAL) || stack.is(Items.END_CRYSTAL) || stack.is(Items.ARMOR_STAND)
                || stack.getItem() instanceof HangingEntityItem;
    }

    /**
     * 누르면 무언가 되는 블록 — 막을 때 안내를 띄울지만 정한다(막는 건 블록 전부). 문 · 다락문 · 울타리 문 · 버튼 · 레버 · 종 · 침대 · 엔더 상자 ·
     * 조각된 책장 · 선반 · 독서대 · 소리 블록 · 중계기 · 비교기 · 햇빛 감지기 · 화분 · 주크박스 · 케이크 · 양초 · 퇴비통 · 가마솥 · 리스폰 정박기 ·
     * 표지판 · 장식 단지 · 모닥불 · 벌통 · 구리 골렘 조각상 · 창이 열리는 블록(상자 · 제작대 · 화로 · 모루 · 마법부여대 …).
     */
    static boolean reacts(Level level, BlockPos pos) {

        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();

        return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
                || block instanceof ButtonBlock || block instanceof LeverBlock || block instanceof BellBlock
                || block instanceof BedBlock || block instanceof EnderChestBlock
                || block instanceof ChiseledBookShelfBlock || block instanceof ShelfBlock || block instanceof LecternBlock
                || block instanceof NoteBlock || block instanceof DiodeBlock || block instanceof DaylightDetectorBlock
                || block instanceof FlowerPotBlock || block instanceof JukeboxBlock || block instanceof CakeBlock
                || block instanceof CandleBlock || block instanceof ComposterBlock || block instanceof AbstractCauldronBlock
                || block instanceof RespawnAnchorBlock || block instanceof SignBlock || block instanceof DecoratedPotBlock
                || block instanceof CampfireBlock || block instanceof BeehiveBlock || block instanceof CopperGolemStatueBlock
                || state.getMenuProvider(level, pos) != null;
    }

    /**
     * 양동이 · 물 위에 놓는 블록이 건드릴 자리 — 바닐라({@code Item.getPlayerPOVHitResult})와 같은 지금 눈 · 방향으로, 물을 보는 방법
     * (지나침 · 근원만 · 아무 물 · 물만)마다 맞은 블록과 그 면 앞 칸 · 위 칸(수련잎). 예전엔 "아무 물"에 멈추는 한 줄만 봐서, 둑 밖 물을
     * 지나 둑 안 블록을 겨누면(물 양동이는 물을 지나 본다) 밖으로 알고 놓게 뒀다(11-01).
     */
    private static List<BlockPos> aimed(Level level, Player player) {

        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.calculateViewVector(player.getXRot(), player.getYRot()).scale(player.blockInteractionRange()));
        List<BlockPos> aimed = new ArrayList<>();

        for (ClipContext.Fluid fluid : ClipContext.Fluid.values()) {
            BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, fluid, player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = hit.getBlockPos();
                aimed.add(pos);
                aimed.add(pos.relative(hit.getDirection()));
                aimed.add(pos.above());
            }
        }
        return aimed;
    }

    private static boolean isAdmin(Player player) {
        return player instanceof ServerPlayer serverPlayer
                && serverPlayer.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static void deny(Player player, String message) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendOverlayMessage(GuiItems.text(message, ChatFormatting.RED));
        }
    }

    /** 잔디처럼 대체되는 블록을 누르면 그 자리에 놓인다(옛 부지 보호와 같은 이유). */
    private static BlockPos placePosition(Level level, BlockHitResult hit) {
        BlockPos clicked = hit.getBlockPos();
        return level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
    }

    /** 막은 뒤 클라이언트가 미리 그린 블록(물 · 놓은 블록) · 바뀐 손(줄어든 블록 · 빈 양동이)을 되돌린다. */
    private static void resync(Player player, Level level, Collection<BlockPos> positions) {
        if (player instanceof ServerPlayer serverPlayer) {
            for (BlockPos pos : new LinkedHashSet<>(positions)) {
                serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, pos));
            }
            serverPlayer.inventoryMenu.sendAllDataToRemote();
        }
    }

    // =========================
    // 관리자 명령
    // =========================

    public static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(PlaceCommands.admin("로비보호")
                .executes(ctx -> {
                    PlaceCommands.tell(ctx.getSource(), NAME, "정보", List.of(state()));
                    return 1;
                })
                .then(PlaceCommands.admin("켜기").executes(ctx -> {
                    setOn(true);
                    PlaceCommands.tell(ctx.getSource(), NAME, "켰습니다", List.of(state()));
                    return 1;
                }))
                .then(PlaceCommands.admin("끄기").executes(ctx -> {
                    setOn(false);
                    PlaceCommands.tell(ctx.getSource(), NAME, "껐습니다 — 바닐라 스폰 보호(server.properties)로 돌아갑니다",
                            List.of(state()));
                    return 1;
                }))
                // 이 높이부터 위만 지킨다(11-03) — 그 밑은 야생처럼 캔다
                .then(PlaceCommands.admin("바닥")
                        .then(Commands.argument("y", IntegerArgumentType.integer(-64, 320)).executes(ctx -> {
                            setFloor(IntegerArgumentType.getInteger(ctx, "y"));
                            PlaceCommands.tell(ctx.getSource(), NAME, "바닥을 바꿨습니다", List.of(state()));
                            return 1;
                        })))
                // 건축 허가 지역(1.6.0) — 두 모서리(대각선)의 x z
                .then(PlaceCommands.admin("허가")
                        .executes(ctx -> {
                            PlaceCommands.tell(ctx.getSource(), NAME, "건축 허가 지역", List.of(state()));
                            return 1;
                        })
                        .then(PlaceCommands.admin("켜기").executes(ctx -> {
                            setBuildOn(true);
                            PlaceCommands.tell(ctx.getSource(), NAME, "건축 허가 지역을 켰습니다", List.of(state()));
                            return 1;
                        }))
                        .then(PlaceCommands.admin("끄기").executes(ctx -> {
                            setBuildOn(false);
                            PlaceCommands.tell(ctx.getSource(), NAME, "건축 허가 지역을 껐습니다 — 그 자리도 다시 지킵니다", List.of(state()));
                            return 1;
                        }))
                        .then(Commands.argument("x1", IntegerArgumentType.integer())
                                .then(Commands.argument("z1", IntegerArgumentType.integer())
                                        .then(Commands.argument("x2", IntegerArgumentType.integer())
                                                .then(Commands.argument("z2", IntegerArgumentType.integer()).executes(ctx -> {
                                                    setBuildZone(IntegerArgumentType.getInteger(ctx, "x1"), IntegerArgumentType.getInteger(ctx, "z1"),
                                                            IntegerArgumentType.getInteger(ctx, "x2"), IntegerArgumentType.getInteger(ctx, "z2"));
                                                    setBuildOn(true);
                                                    PlaceCommands.tell(ctx.getSource(), NAME, "건축 허가 지역을 바꿨습니다", List.of(state()));
                                                    return 1;
                                                })))))));
    }

    private static Component state() {
        if (spans.length == 0) {
            return Component.literal("구역 파일을 못 읽어 꺼져 있음").withStyle(ChatFormatting.RED);
        }
        int minX = java.util.Arrays.stream(spans).flatMapToInt(java.util.Arrays::stream).min().getAsInt();
        int maxX = java.util.Arrays.stream(spans).flatMapToInt(java.util.Arrays::stream).max().getAsInt();
        return Component.literal((on ? "켜짐" : "꺼짐") + " · 잔디 둑 안쪽 + 낚시터 x " + minX + "~" + maxX + " · z " + zMin + "~"
                + (zMin + spans.length - 1) + " · y " + floor + " 위(그 밑은 야생) · 건축 허가 지역 "
                + (buildOn ? "x " + buildMinX + "~" + buildMaxX + " · z " + buildMinZ + "~" + buildMaxZ + "(높이 전부)" : "꺼짐"));
    }
}
