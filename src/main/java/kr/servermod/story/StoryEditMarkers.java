package kr.servermod.story;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import kr.servermod.ServerMod;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.TextDisplayAccessor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 원본 땅 손보기(개발용, 11-22 사용자 "스토리 있는 형식에서 열어줘야 어디쯤인지 알지") — 원본 땅에는 장의 소품 · 3D 구조물 · 인물이 없다
 * (판 월드에만 놓인다). 손보는 동안만 그것들과 단계 이름표를 띄워 어디가 어디인지 보이게 하고, 서버가 꺼질 때(저장 전에) ·
 * {@code /원정 땅닫기} 때 모두 걷어 원본에는 사람이 고친 것만 남긴다.
 *
 * <p>표시가 있는 청크는 손보는 동안 붙잡아 둔다(멀리 가도 내려가 저장되지 않게 — 내려간 청크의 엔티티는 지울 수 없다).
 * 소품 자리는 처음 블록을 기억해 두었다가 그대로 되돌린다 — 소품과 같은 칸을 고친 것은 남지 않는다.
 */
public final class StoryEditMarkers {

    static final String TAG = ServerMod.MOD_ID + "_edit_marker";
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final Map<BlockPos, BlockState> ORIGINAL = new LinkedHashMap<>();
    private static final Set<Long> HELD = new HashSet<>();
    private static ServerLevel shown;
    private static boolean hooked;
    /** 띄우기 전 무작위 틱 빠르기 — -1 이면 바꾼 적 없음. */
    private static int tickSpeed = -1;

    private StoryEditMarkers() {
    }

    /**
     * 모드에 든 장 파일을 바로 읽는다 — 개발 게임 창의 내장 서버는 클라이언트 환경이라 서버 기능(StoryManager)이 꺼져 있다.
     * 서버 config 폴더의 고친 장 파일은 보지 않는다. 못 읽으면 null.
     */
    public static StoryChapter bundled(int number) {
        String name = String.format("/log_servermod/story/chapter_%02d.json", number);
        try (java.io.InputStream in = StoryEditMarkers.class.getResourceAsStream(name)) {
            if (in == null) {
                return null;
            }
            String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            return StoryChapter.parse(com.google.gson.JsonParser.parseString(text).getAsJsonObject());
        } catch (java.io.IOException | RuntimeException e) {
            ServerMod.LOGGER.error("손보기 표시 — 장 파일 {} 을 읽지 못했습니다", name, e);
            return null;
        }
    }

    /**
     * 줄마다 "x y z 블록상태" 인 파일대로 블록을 놓는다(손보기 뒤 원본과 다르게 남은 칸 되돌리기 — 11-22 소품 등불 · 모닥불 빛에 얇은 눈이 녹았다).
     * 놓은 칸 수.
     */
    public static int apply(ServerLevel land, java.nio.file.Path file) throws java.io.IOException {
        int count = 0;
        for (String line : java.nio.file.Files.readAllLines(file, java.nio.charset.StandardCharsets.UTF_8)) {
            String[] part = line.trim().split("\\s+", 4);
            if (part.length < 4 || part[0].startsWith("#")) {
                continue;
            }
            BlockPos pos = new BlockPos(Integer.parseInt(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]));
            land.setBlock(pos, parse(part[3]), QUIET);
            count++;
        }
        ServerMod.LOGGER.info("손보기 땅에 {}칸을 파일대로 놓았습니다 — {}", count, file);
        return count;
    }

    /** 손보기 땅에 그 장의 것들을 띄운다. notes = 덧붙일 이름표 {x, y, z, 글}. 띄운 것 수. */
    public static int show(ServerLevel land, StoryChapter chapter, List<Object[]> notes) {
        if (!hooked) {
            hooked = true;
            ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear(null));
        }
        clear(null);
        shown = land;
        // 소품 등불 · 모닥불 빛이 둘레의 얇은 눈을 녹이고 자수정이 자라지 않게 — 띄운 동안만 무작위 틱을 멈춘다(끌 때 되돌림)
        tickSpeed = land.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
        land.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 0, land.getServer());
        int count = 0;

        for (StoryChapter.Prop prop : chapter.props()) {
            if (prop.world() != Expedition.KEY) {
                continue;
            }
            hold(land, prop.pos());
            ORIGINAL.putIfAbsent(prop.pos().immutable(), land.getBlockState(prop.pos()));
            land.setBlock(prop.pos(), parse(prop.block()), QUIET);
            count++;
        }

        for (StoryChapter.Model model : chapter.models()) {
            hold(land, BlockPos.containing(model.x(), model.y(), model.z()));
        }
        count += new StoryModels().keep(land, chapter, true);

        for (StoryChapter.Npc npc : chapter.npcs().values()) {
            if (npc.world() != Expedition.KEY) {
                continue;
            }
            hold(land, npc.blockPos());
            LivingEntity body = body(land, npc);
            if (body != null) {
                land.addFreshEntity(body);
                count++;
            }
        }

        StoryChapter.Warp camp = chapter.camp();
        if (camp != null && camp.world() == Expedition.KEY) {
            count += label(land, camp.x(), camp.y() + 2.2, camp.z(), "캠프 — 장에 들어오면 여기로", ChatFormatting.AQUA);
        }
        for (StoryChapter.Place place : chapter.places().values()) {
            if (place.world() == Expedition.KEY) {
                count += label(land, place.x(), place.y() + 3.2, place.z(),
                        place.name() + " — 도착 표시 (반지름 " + (int) place.radius() + ")", ChatFormatting.GREEN);
            }
        }
        List<StoryChapter.Step> steps = chapter.steps();
        for (int i = 0; i < steps.size(); i++) {
            StoryChapter.Step step = steps.get(i);
            String head = (i + 1) + "단계 · ";
            StoryChapter.Objective goal = step.objective();
            if (step.spawn() != null) {
                BlockPos at = step.spawn().pos();
                count += label(land, at.getX() + 0.5, at.getY() + 4.5, at.getZ() + 0.5, head + "전투 — " + goal.count() + "마리가 여기서 반지름 "
                        + step.spawn().radius() + "칸 안의 땅에 나옴", ChatFormatting.RED);
            }
            if (goal == null || goal.world() != Expedition.KEY) {
                continue;
            }
            if ("inspect".equals(goal.type()) && goal.pos() != null) {
                count += label(land, goal.pos().getX() + 0.5, goal.pos().getY() + 1.8, goal.pos().getZ() + 0.5, head + "조사", ChatFormatting.YELLOW);
            }
            if ("inspect_all".equals(goal.type()) && goal.spots() != null) {
                for (StoryChapter.Spot spot : goal.spots()) {
                    BlockPos at = spot.at().getFirst();
                    count += label(land, at.getX() + 0.5, at.getY() + 1.8, at.getZ() + 0.5, head + "짐 조사", ChatFormatting.YELLOW);
                }
            }
        }
        for (Object[] note : notes) {
            count += label(land, (double) note[0], (double) note[1], (double) note[2], (String) note[3], ChatFormatting.LIGHT_PURPLE);
        }
        ServerMod.LOGGER.info("손보기 땅에 {}장 표시 {}개를 띄웠습니다 — 끌 때 걷습니다", chapter.number(), count);
        return count;
    }

    /** 표시를 걷는다 — level 이 null 이면 띄운 곳 아무 데나, 아니면 그 월드일 때만. */
    public static void clear(ServerLevel level) {
        if (shown == null || (level != null && level != shown)) {
            return;
        }
        ServerLevel land = shown;
        shown = null;
        int blocks = ORIGINAL.size();
        ORIGINAL.forEach((pos, state) -> land.setBlock(pos, state, QUIET));
        ORIGINAL.clear();
        List<Entity> marks = new ArrayList<>();
        for (Entity entity : land.getAllEntities()) {
            if (entity.entityTags().contains(TAG) || entity.entityTags().contains(StoryModels.TAG)) {
                marks.add(entity);
            }
        }
        marks.forEach(Entity::discard);
        for (long key : HELD) {
            land.setChunkForced((int) (key >> 32), (int) key, false);
        }
        HELD.clear();
        if (tickSpeed >= 0) {
            land.getGameRules().set(GameRules.RANDOM_TICK_SPEED, tickSpeed, land.getServer());
            tickSpeed = -1;
        }
        ServerMod.LOGGER.info("손보기 표시를 걷었습니다 — 소품 {}칸 되돌림 · 표시 {}개 지움", blocks, marks.size());
    }

    private static void hold(ServerLevel land, BlockPos pos) {
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        if (HELD.add(((long) cx << 32) | (cz & 0xFFFFFFFFL))) {
            land.setChunkForced(cx, cz, true);
            land.getChunk(cx, cz);
        }
    }

    private static BlockState parse(String text) {
        String full = text.contains(":") && text.indexOf(':') < (text.contains("[") ? text.indexOf('[') : text.length()) ? text : "minecraft:" + text;
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, full, false).blockState();
        } catch (CommandSyntaxException e) {
            ServerMod.LOGGER.error("손보기 표시 — 소품 블록을 읽지 못했습니다: {}", text);
            return net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState();
        }
    }

    private static LivingEntity body(ServerLevel land, StoryChapter.Npc npc) {
        LivingEntity body;
        if (npc.skin() != null) {
            Mannequin figure = StoryFigure.make(land, npc.skin(), EntitySpawnReason.COMMAND);
            body = figure;
        } else {
            Villager villager = EntityTypes.VILLAGER.create(land, EntitySpawnReason.COMMAND);
            if (villager != null) {
                villager.setNoAi(true);
            }
            body = villager;
        }
        if (body == null) {
            return null;
        }
        body.snapTo(npc.x(), npc.y(), npc.z(), npc.yaw(), npc.pitch());
        body.setYHeadRot(npc.yaw());
        body.setYBodyRot(npc.yaw());
        body.setInvulnerable(true);
        body.setSilent(true);
        String when = npc.fromStep() < 0 && npc.toStep() < 0 ? ""
                : " (" + (npc.fromStep() < 0 ? 1 : npc.fromStep() + 1) + "~" + (npc.toStep() < 0 ? "끝" : (npc.toStep() + 1) + "단계") + ")";
        body.setCustomName(Component.literal(npc.name() + when).withStyle(ChatFormatting.GOLD));
        body.setCustomNameVisible(true);
        body.addTag(TAG);
        return body;
    }

    private static int label(ServerLevel land, double x, double y, double z, String text, ChatFormatting color) {
        Display.TextDisplay display = EntityTypes.TEXT_DISPLAY.create(land, EntitySpawnReason.COMMAND);
        if (display == null) {
            return 0;
        }
        hold(land, BlockPos.containing(x, y, z));
        display.setPos(x, y, z);
        TextDisplayAccessor access = (TextDisplayAccessor) display;
        access.servermod$setText(Component.literal(text).withStyle(color));
        access.servermod$setBackgroundColor(0xA0000000);
        access.servermod$setFlags(Display.TextDisplay.FLAG_SEE_THROUGH);
        access.servermod$setLineWidth(220);
        DisplayAccessor shape = (DisplayAccessor) display;
        shape.servermod$setBillboardConstraints(Display.BillboardConstraints.CENTER);
        shape.servermod$setViewRange(6F);
        shape.servermod$setBrightnessOverride(Brightness.FULL_BRIGHT);
        display.addTag(TAG);
        land.addFreshEntity(display);
        return 1;
    }
}
