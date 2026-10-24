package kr.servermod.plot;

import kr.servermod.StartupLog;
import com.mojang.brigadier.CommandDispatcher;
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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 로비(본 월드 마을) 보호 — 마을을 두른 <b>잔디 둑의 바깥 발치까지</b>(10-21 사용자 "그 잔디로 두른 테두리도 보호해야 한다 ·
 * 테두리 끝을 따라서"). 그 전엔 바닐라 스폰 보호(스폰 둘레 네모 반지름 29)뿐이라 퀘스트 · 부지 주민 건물 · 둑이 밖이었고,
 * 안에서는 문 · 상자 · 모루 · 마법부여대까지 막혔다.
 *
 * <p>모양은 둑을 따라 줄마다 서쪽 끝 ~ 동쪽 끝({@code log_servermod/lobby_area.txt}, 10-15 백업 월드의 높이에서 뽑았다 —
 * 둑 꼭대기에서 바깥으로 내려가 땅 높이로 돌아오는 발치까지). 높이는 전부. <b>부지 32칸 구역은 빼고</b> 부지 보호가 맡는다.
 * 마을 서쪽의 <b>낚시터</b>(벚나무 다리 · 발판 · 낚시꾼과 선장의 물속 방과 계단)도 지은 블록에 딱 맞춘 네모로 들어 있다(10-24 사용자).
 *
 * <p>관리자가 아니면 안에서:
 * <ul>
 *   <li>블록 부수기 · 놓기 · 양동이 · 도구로 땅 바꾸기(괭이 · 삽 · 도끼 · 부싯돌 · 뼛가루 등) — 못 한다</li>
 *   <li>문 · 다락문 · 울타리 문 · 버튼 · 레버 · 종 · 침대 · 창이 열리는 블록(상자 · 제작대 · 화로 · 모루 · 마법부여대 …) — 된다
 *       (웅크린 채 블록을 들고 누르면 놓기로 보고 막는다)</li>
 *   <li>액자 · 그림 · 갑옷 거치대 — 못 만진다. 사람 · 주민 · 안내 주민(보이지 않는 상호작용 상자)은 상관없다</li>
 * </ul>
 * 사람 말고도: 폭발이 안의 블록을 못 깬다({@code LobbyExplosionMixin}), 엔더맨이 못 집어 간다({@code LobbyEndermanMixin}),
 * 밖의 물 · 용암이 흘러 들어오지 못한다 · 밖의 피스톤이 못 건드린다({@code FluidSpreadMixin} · {@code PistonStayInPlotMixin}).
 * 켜져 있는 동안 바닐라 스폰 보호는 끈다({@code LobbySpawnProtectionMixin}) — 이게 더 넓고, 바닐라는 블록 우클릭까지 막아서.
 *
 * <p>관리자 명령 {@code /로비보호 [켜기|끄기]}. 켜짐은 {@code log_servermod-places.json} 의 {@code lobby_on}(DB 초기화에도 남음).
 */
public final class LobbyProtection {

    private static final String NAME = "로비 보호";
    private static final String ON_KEY = "lobby_on";

    /** 줄(z)마다 [서쪽 끝, 동쪽 끝] x 쌍들 — 한 줄에 떨어진 구역이 둘일 수 있다(마을 · 낚시터). 없으면 빈 배열. */
    private static int zMin;
    private static int[][] spans = new int[0][];

    private static boolean on = true;
    private static PlotManager plots;

    private LobbyProtection() {
    }

    // =========================
    // 구역
    // =========================

    public static void init(PlotManager plotManager) {
        plots = plotManager;
        load();
        on = PlaceConfig.number(ON_KEY, 1) != 0;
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

    /** 둑 안쪽 · 낚시터(부지 구역 포함 — 모양만 본다). */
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

    /** 이 자리를 로비 보호가 지키는지 — 켜져 있고, 본 월드이고, 둑 안이고, 부지 구역이 아님. 높이는 보지 않는다. */
    public static boolean protects(Level level, BlockPos pos) {
        return on && level.dimension() == Level.OVERWORLD && inArea(pos.getX(), pos.getZ())
                && (plots == null || !plots.isPlotArea(pos.getX(), pos.getZ()));
    }

    /**
     * 밭을 밟아도 흙으로 안 바뀌는 자리(mixin/FarmlandTrampleMixin) — 로비는 누구도, 본 월드 부지와 부지 월드 칸은 주인만 밟아 바꾼다
     * (몹도 못 바꾼다). 그 밖(야생)은 바닐라 그대로.
     */
    public static boolean noTrample(Level level, BlockPos pos, net.minecraft.world.entity.Entity entity) {
        if (protects(level, pos)) {
            return true;
        }
        java.util.UUID owner;
        if (level.dimension() == Level.OVERWORLD && plots != null && plots.isPlotArea(pos.getX(), pos.getZ())) {
            Plot plot = plots.getPlotAt(pos.getX(), pos.getZ());
            owner = plot == null ? null : plot.getOwner();
        } else if (level.dimension() == kr.servermod.plotworld.PlotWorld.KEY) {
            owner = kr.servermod.plotworld.PlotWorld.ownerAt(pos);
        } else {
            return false;
        }
        return !(entity instanceof Player player && player.getUUID().equals(owner));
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
            deny(player, "로비에서는 블록을 부술 수 없어요.");
            return false;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {

            if (level.isClientSide() || isAdmin(player)) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);
            BlockPos clicked = hit.getBlockPos();
            BlockPos placed = stack.getItem() instanceof BlockItem ? placePosition(level, hit) : clicked;

            if (!protects(level, clicked) && !protects(level, placed)) {
                return InteractionResult.PASS;
            }

            // 문 · 상자 · 모루처럼 쓰는 블록은 된다 — 웅크린 채 무언가 들고 누르면(블록 놓기 · 아이템 쓰기) 쓰기가 아니다
            if (usable(level, clicked) && !(player.isSecondaryUseActive() && !stack.isEmpty())) {
                return InteractionResult.PASS;
            }

            // 먹을 것 · 마실 것은 블록과 상관없다 — 땅을 보며 먹어도 그대로(먹기는 블록 우클릭 뒤 "쓰기"로 따로 온다)
            if (stack.has(DataComponents.CONSUMABLE)) {
                return InteractionResult.PASS;
            }

            // 블록을 바꾸는 것만 안내한다 — 빈손 · 그 밖의 아이템은 조용히 막기만(눌러도 아무 일 없던 것과 같게)
            if (stack.getItem() instanceof BlockItem) {
                deny(player, "로비에서는 블록을 놓을 수 없어요.");
            } else if (changesBlocks(stack)) {
                deny(player, "로비에서는 할 수 없어요.");
            }
            resync(player, level, clicked, placed);
            return InteractionResult.FAIL;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {

            ItemStack stack = player.getItemInHand(hand);

            // 양동이 · 물 위에 놓는 블록(수련잎 등)은 블록 우클릭이 아니라 "쓰기"로 들어온다
            if (level.isClientSide() || isAdmin(player)
                    || !(stack.getItem() instanceof BucketItem || stack.getItem() instanceof BlockItem)) {
                return InteractionResult.PASS;
            }

            HitResult hit = player.pick(player.blockInteractionRange(), 0.0F, true);

            if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
                return InteractionResult.PASS;
            }

            BlockPos clicked = blockHit.getBlockPos();

            if (!protects(level, clicked) && !protects(level, clicked.relative(blockHit.getDirection()))) {
                return InteractionResult.PASS;
            }

            deny(player, "로비에서는 할 수 없어요.");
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

        deny(player, "로비의 꾸밈은 만질 수 없어요.");
        return InteractionResult.FAIL;
    }

    /** 블록을 바꾸는 아이템 — 도구(괭이 · 삽 · 도끼로 땅 · 나무 바꾸기) · 불 · 뼛가루 · 액자 · 갑옷 거치대 · 엔드 수정. */
    private static boolean changesBlocks(ItemStack stack) {
        return stack.has(DataComponents.TOOL) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)
                || stack.is(Items.BONE_MEAL) || stack.is(Items.END_CRYSTAL) || stack.is(Items.ARMOR_STAND)
                || stack.getItem() instanceof HangingEntityItem;
    }

    /** 눌러서 쓰는 블록 — 문 · 다락문 · 울타리 문 · 버튼 · 레버 · 종 · 침대 · 엔더 상자 · 창이 열리는 블록. */
    static boolean usable(Level level, BlockPos pos) {

        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();

        return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
                || block instanceof ButtonBlock || block instanceof LeverBlock || block instanceof BellBlock
                || block instanceof BedBlock || block instanceof EnderChestBlock
                || state.getMenuProvider(level, pos) != null;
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

    /** 부지 보호와 같은 이유 — 잔디처럼 대체되는 블록을 누르면 그 자리에 놓인다. */
    private static BlockPos placePosition(Level level, BlockHitResult hit) {
        BlockPos clicked = hit.getBlockPos();
        return level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
    }

    /** 막은 뒤 클라이언트가 미리 그린 블록 · 줄어든 손을 되돌린다. */
    private static void resync(Player player, Level level, BlockPos clicked, BlockPos other) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, clicked));
            serverPlayer.connection.send(new ClientboundBlockUpdatePacket(level, other));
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
                })));
    }

    private static Component state() {
        if (spans.length == 0) {
            return Component.literal("구역 파일을 못 읽어 꺼져 있음").withStyle(ChatFormatting.RED);
        }
        int minX = java.util.Arrays.stream(spans).flatMapToInt(java.util.Arrays::stream).min().getAsInt();
        int maxX = java.util.Arrays.stream(spans).flatMapToInt(java.util.Arrays::stream).max().getAsInt();
        return Component.literal((on ? "켜짐" : "꺼짐") + " · 잔디 둑 안쪽 + 낚시터 x " + minX + "~" + maxX + " · z " + zMin + "~"
                + (zMin + spans.length - 1) + " · 부지 32칸 제외 · 높이 전부");
    }
}
