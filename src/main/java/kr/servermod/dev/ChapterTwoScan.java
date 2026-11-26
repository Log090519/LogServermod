package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.story.Difficulty;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;

/**
 * /selftest storyscan — 2장 자리 고르기(개발용, 11-24). 설산 판 월드를 열어 네모 안의 칸마다 땅 높이 · 맨 위 블록과
 * 땅속 빈 곳(동굴)을 {@code run/story_scan.csv} 에 적는다. 그림은 {@code tools/story/scan_map.py}.
 *
 * <p>줄 = x,z,높이,맨 위 블록,동굴 위,동굴 아래,동굴 칸 수(땅 밑 60칸 안 · 하늘이 안 보이는 빈 칸).
 */
final class ChapterTwoScan {

    /** 훑을 네모 — 1장 마지막 캠프(-1620, 1788) 둘레와 그 북쪽 · 1장 길(남쪽 1980 까지). */
    static final int X0 = -1780, X1 = -1460, Z0 = 1580, Z1 = 1990, STEP = 2;

    private ChapterTwoScan() {
    }

    /**
     * /selftest storybox — {@code run/story_box_in.txt} 의 줄마다 "x0 y0 z0 x1 y1 z1" 상자 안 블록을 전부 {@code run/story_box.txt} 에 적는다.
     * 층(y)마다 z 줄 · x 칸, 칸은 블록 번호 한 글자(맨 아래 표). 걸어갈 길 찾기는 {@code tools/story/box_path.py}.
     */
    static int box(CommandSourceStack source, StoryManager story, CoinManager coins) {
        List<int[]> boxes = new java.util.ArrayList<>();
        try {
            for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of("story_box_in.txt"))) {
                String[] t = line.trim().split("\\s+");
                if (t.length == 6) {
                    int[] b = new int[6];
                    for (int i = 0; i < 6; i++) {
                        b[i] = Integer.parseInt(t[i]);
                    }
                    boxes.add(b);
                }
            }
        } catch (java.io.IOException e) {
            kr.servermod.ServerMod.LOGGER.warn("[selftest] story_box_in.txt 못 읽음", e);
            return 0;
        }
        ServerLevel snow = open(source, story, coins);
        if (snow == null) {
            return 0;
        }
        for (int[] b : boxes) {
            for (int cx = b[0] >> 4; cx <= b[3] >> 4; cx++) {
                for (int cz = b[2] >> 4; cz <= b[5] >> 4; cz++) {
                    snow.setChunkForced(cx, cz, true);
                }
            }
        }
        SelfTest.later(160, () -> {
            String glyphs = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
            java.util.Map<String, Character> palette = new java.util.LinkedHashMap<>();
            palette.put("air", '.');
            StringBuilder out = new StringBuilder();
            for (int[] b : boxes) {
                out.append("box ").append(b[0]).append(' ').append(b[1]).append(' ').append(b[2]).append(' ')
                        .append(b[3]).append(' ').append(b[4]).append(' ').append(b[5]).append('\n');
                for (int y = b[1]; y <= b[4]; y++) {
                    out.append("y ").append(y).append('\n');
                    for (int z = b[2]; z <= b[5]; z++) {
                        for (int x = b[0]; x <= b[3]; x++) {
                            BlockState s = snow.getBlockState(new BlockPos(x, y, z));
                            String name = s.isAir() ? "air" : BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                            Character c = palette.get(name);
                            if (c == null) {
                                c = palette.size() - 1 < glyphs.length() ? glyphs.charAt(palette.size() - 1) : '?';
                                palette.put(name, c);
                            }
                            out.append(c);
                        }
                        out.append('\n');
                    }
                }
            }
            out.append("palette");
            palette.forEach((name, c) -> out.append(' ').append(c).append('=').append(name));
            out.append('\n');
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of("story_box.txt"), out.toString());
            } catch (java.io.IOException e) {
                kr.servermod.ServerMod.LOGGER.warn("[selftest] story_box.txt 못 씀", e);
            }
            kr.servermod.ServerMod.LOGGER.info("[selftest] 끝: 상자 {} 개 블록 적음", boxes.size());
        });
        return 1;
    }

    /**
     * 2장 판을 열어 설산 판 월드를 준다(아무도 안 보는 봇 하나로) — 동굴 · 용암 무대 채우기와 2장 소품이 들어간 땅(11-26, 한겨울 걷는 길 찾기).
     * 전에는 1장 판이었다.
     */
    private static ServerLevel open(CommandSourceStack source, StoryManager story, CoinManager coins) {
        StoryFixture.realChapterOne(story);
        story.forceOpen(2);
        UUID id = UUID.randomUUID();
        Bot bot = new Bot(source.getServer().overworld(), id, "BoxBot");
        coins.createPlayer(id, "BoxBot");
        StoryFixture.fresh(story, id);
        story.finishForTest(id, 1);
        StoryMode.Run run = story.mode().enter(List.of(bot), 2, Difficulty.NORMAL, false);
        return run == null ? null : run.level();
    }

    static int run(CommandSourceStack source, StoryManager story, CoinManager coins) {
        StoryFixture.realChapterOne(story);
        story.forceOpen(1);
        UUID id = UUID.randomUUID();
        Bot bot = new Bot(source.getServer().overworld(), id, "ScanBot");
        coins.createPlayer(id, "ScanBot");
        StoryFixture.fresh(story, id);
        StoryMode.Run run = story.mode().enter(List.of(bot), 1, Difficulty.NORMAL, false);
        if (run == null || run.level() == null) {
            kr.servermod.ServerMod.LOGGER.warn("[selftest] storyscan: 판 월드를 못 열었음");
            return 0;
        }
        ServerLevel snow = run.level();
        for (int cx = X0 >> 4; cx <= X1 >> 4; cx++) {
            for (int cz = Z0 >> 4; cz <= Z1 >> 4; cz++) {
                snow.setChunkForced(cx, cz, true);
            }
        }
        SelfTest.later(200, () -> {
            StringBuilder out = new StringBuilder("x,z,top,block,cave_top,cave_bottom,cave_cells\n");
            int caves = 0;
            for (int x = X0; x <= X1; x += STEP) {
                for (int z = Z0; z <= Z1; z += STEP) {
                    int y = 300;
                    while (y > -60 && snow.getBlockState(new BlockPos(x, y, z)).isAir()) {
                        y--;
                    }
                    BlockState top = snow.getBlockState(new BlockPos(x, y, z));
                    String name = BuiltInRegistries.BLOCK.getKey(top.getBlock()).getPath();
                    // 땅 밑 60칸 — 맨 위 단단한 칸 아래로 처음 나오는 빈 칸 덩어리(3칸 이상)
                    int caveTop = 0, caveBottom = 0, cells = 0;
                    boolean solidSeen = false;
                    int run3 = 0;
                    for (int d = y - 1; d > y - 60 && d > -60; d--) {
                        BlockState s = snow.getBlockState(new BlockPos(x, d, z));
                        boolean open = s.isAir() || s.is(net.minecraft.world.level.block.Blocks.CAVE_AIR);
                        if (!open) {
                            solidSeen = true;
                            if (run3 >= 3 && caveTop == 0) {
                                caveTop = d + run3;
                                caveBottom = d + 1;
                            }
                            run3 = 0;
                            continue;
                        }
                        if (solidSeen) {
                            run3++;
                            cells++;
                        }
                    }
                    if (caveTop != 0) {
                        caves++;
                    }
                    out.append(x).append(',').append(z).append(',').append(y).append(',').append(name).append(',')
                            .append(caveTop).append(',').append(caveBottom).append(',').append(cells).append('\n');
                }
            }
            try {
                java.nio.file.Files.writeString(java.nio.file.Path.of("story_scan.csv"), out.toString());
            } catch (java.io.IOException e) {
                kr.servermod.ServerMod.LOGGER.warn("[selftest] story_scan.csv 못 씀", e);
            }
            kr.servermod.ServerMod.LOGGER.info("[selftest] 끝: 설산 훑기 · 동굴 있는 칸 {}", caves);
            story.mode().exit(bot, StoryMode.Reason.LEFT);
        });
        return 1;
    }
}
