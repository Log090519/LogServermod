package kr.servermod.fishing;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 낚시 기록(11-30 사용자 "물고기 로그를 패치해서 넣어둘래 · 버전 올리지 말고 조용히") — 입질에 당겨 판이 열릴 때마다 한 줄,
 * 무엇이 걸렸고 어떻게 끝났는지(낚음 · 도망 · 시간 초과 · 그만둠 · 줄 걷힘 · 나감)를 남긴다. 대어가 실제로 얼마나 걸리고 얼마나
 * 낚이는지를 운영 서버의 진짜 낚시로 재 보려는 것. 플레이어에게는 아무것도 보이지 않는다(서버 쪽만, 클라이언트 그대로).
 *
 * <p>파일: 서버 폴더 {@code logs/fishing/fishing-날짜.csv}(한국 시간 하루 한 파일, 엑셀에서 한글이 안 깨지게 UTF-8 BOM). 가짜 플레이어
 * (자체 시험)는 적지 않는다. 관리자 명령 {@code /낚시기록 [일수]} 가 최근 며칠 치를 모아 보여 준다.
 */
public final class FishingLog {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    static final String HEADER = "시각,이름,UUID,월드,X,Y,Z,걸린 것,아이템,등급,결과,누름 수,걸린 시간(초),"
            + "바다의 행운,대어 사냥꾼,손맛,만선,낚시 스팟,트인 물,한 마리 더";

    /** 걸린 것의 등급 칸 — 물고기면 등급 이름, 아니면 쓰레기 · 보물. */
    static final String JUNK = "쓰레기";
    static final String TREASURE = "보물";

    /** 결과 칸. */
    public static final String CAUGHT = "낚음";
    public static final String LINES = "줄 끊김";
    public static final String TIMEOUT = "시간 초과";
    public static final String GAVE_UP = "그만둠";
    public static final String RETRIEVED = "줄 걷힘";
    public static final String LEFT = "나감";
    public static final String NO_WINDOW = "창 없음";

    /** 시험이 다른 곳에 쓰게 바꿀 수 있다. */
    private static Path dir = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("fishing");
    /** 시험용 — 가짜 플레이어도 적는다. */
    private static boolean fakeForTest;

    private FishingLog() {
    }

    /** 당길 때 낚싯대 · 찌 — 판이 열릴 때 정해진다. */
    public record Bite(int luck, int bigGame, int touch, int haul, boolean spot, boolean openWater) {

        static Bite of(boolean spot) {
            return new Bite(0, 0, 0, 0, spot, true);
        }
    }

    /** 판이 끝났다(또는 창이 없어 바로 끝남) — 한 줄. */
    static void record(ServerPlayer player, FishingHook hook, List<ItemStack> loot, FishSpecies species, boolean treasure,
                       Bite bite, String result, int presses, long elapsedMs, boolean extra) {
        if (player == null || player instanceof FakePlayer && !fakeForTest) {
            return;
        }
        try {
            ItemStack shown = species != null ? new ItemStack(species.item()) : loot.isEmpty() ? ItemStack.EMPTY : loot.getFirst();
            String name = species != null ? species.koreanName : shown.isEmpty() ? "-" : shown.getHoverName().getString();
            String grade = species != null ? species.tier.label : treasure ? TREASURE : JUNK;
            double x = hook != null ? hook.getX() : player.getX();
            double y = hook != null ? hook.getY() : player.getY();
            double z = hook != null ? hook.getZ() : player.getZ();
            LocalDateTime now = LocalDateTime.now(KST);
            String line = String.join(",",
                    TIME.format(now),
                    csv(player.getName().getString()),
                    player.getUUID().toString(),
                    (hook != null ? hook.level() : player.level()).dimension().identifier().toString(),
                    String.valueOf((int) Math.floor(x)), String.valueOf((int) Math.floor(y)), String.valueOf((int) Math.floor(z)),
                    csv(name),
                    shown.isEmpty() ? "-" : BuiltInRegistries.ITEM.getKey(shown.getItem()).toString(),
                    grade,
                    result,
                    String.valueOf(presses),
                    String.format("%.1f", Math.max(0, elapsedMs) / 1000.0),
                    String.valueOf(bite.luck()), String.valueOf(bite.bigGame()), String.valueOf(bite.touch()),
                    String.valueOf(bite.haul()),
                    bite.spot() ? "Y" : "N", bite.openWater() ? "Y" : "N", extra ? "Y" : "N");
            write(now.toLocalDate(), line);
        } catch (RuntimeException e) {
            // 기록 때문에 낚시가 멈추면 안 된다
            ServerMod.LOGGER.warn("낚시 기록을 적지 못했습니다: {}", e.toString());
        }
    }

    private static String csv(String text) {
        return text.contains(",") || text.contains("\"") ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }

    private static synchronized void write(LocalDate day, String line) {
        Path file = file(day);
        try {
            Files.createDirectories(dir);
            if (!Files.exists(file)) {
                Files.writeString(file, "﻿" + HEADER + System.lineSeparator(), StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
            Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            ServerMod.LOGGER.warn("낚시 기록을 적지 못했습니다: {}", e.toString());
        }
    }

    static Path file(LocalDate day) {
        return dir.resolve("fishing-" + DAY.format(day) + ".csv");
    }

    // =========================
    // 모아 보기 — /낚시기록 [일수]
    // =========================

    /** 며칠 치를 모은 수. */
    public record Summary(int days, int bites, int fish, int junk, int treasure, int bigHooked, int bigCaught,
                          int legendHooked, int legendCaught, int fishCaught, int players) {
    }

    /** 오늘까지 {@code days}일 치 파일을 모은다(없는 날은 건너뜀). */
    public static Summary summarize(int days) {
        int bites = 0, fish = 0, junk = 0, treasure = 0, bigHooked = 0, bigCaught = 0, legendHooked = 0, legendCaught = 0;
        int fishCaught = 0;
        Set<String> players = new HashSet<>();
        LocalDate today = LocalDate.now(KST);
        for (int d = 0; d < days; d++) {
            Path file = file(today.minusDays(d));
            if (!Files.exists(file)) {
                continue;
            }
            List<String> lines;
            try {
                lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            } catch (IOException e) {
                continue;
            }
            for (String line : lines) {
                String[] cols = split(line);
                if (cols.length < 11 || line.startsWith("﻿") || cols[0].equals("시각")) {
                    continue;
                }
                String grade = cols[9];
                boolean caught = CAUGHT.equals(cols[10]);
                bites++;
                players.add(cols[2]);
                if (JUNK.equals(grade)) {
                    junk++;
                } else if (TREASURE.equals(grade)) {
                    treasure++;
                } else {
                    fish++;
                    fishCaught += caught ? 1 : 0;
                    boolean legend = FishSpecies.Tier.LEGEND.label.equals(grade);
                    if (legend || FishSpecies.Tier.BIG.label.equals(grade)) {
                        bigHooked++;
                        bigCaught += caught ? 1 : 0;
                    }
                    if (legend) {
                        legendHooked++;
                        legendCaught += caught ? 1 : 0;
                    }
                }
            }
        }
        return new Summary(days, bites, fish, junk, treasure, bigHooked, bigCaught, legendHooked, legendCaught, fishCaught,
                players.size());
    }

    /** 쉼표로 나눈다 — 큰따옴표로 감싼 칸(이름에 쉼표)은 한 칸으로. */
    static String[] split(String line) {
        List<String> out = new java.util.ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                out.add(cell.toString());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        out.add(cell.toString());
        return out.toArray(String[]::new);
    }

    public static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("낚시기록")
                .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                .executes(ctx -> show(ctx.getSource(), 7))
                .then(Commands.argument("일수", IntegerArgumentType.integer(1, 365))
                        .executes(ctx -> show(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "일수")))));
    }

    private static int show(CommandSourceStack source, int days) {
        Summary s = summarize(days);
        source.sendSystemMessage(Component.literal("[낚시 기록] 최근 " + days + "일 · " + s.players() + "명")
                .withStyle(ChatFormatting.AQUA));
        if (s.bites() == 0) {
            source.sendSystemMessage(Component.literal("  기록이 없습니다.").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        source.sendSystemMessage(Component.literal(String.format("  입질 %,d · 물고기 %,d (%s) · 쓰레기 %,d · 보물 %,d · 물고기 낚음 %s",
                s.bites(), s.fish(), percent(s.fish(), s.bites()), s.junk(), s.treasure(), percent(s.fishCaught(), s.fish())))
                .withStyle(ChatFormatting.GRAY));
        source.sendSystemMessage(Component.literal(String.format("  대어 걸림 %,d — 입질의 %s · 물고기의 %s",
                s.bigHooked(), percent(s.bigHooked(), s.bites()), percent(s.bigHooked(), s.fish()))).withStyle(ChatFormatting.GOLD));
        source.sendSystemMessage(Component.literal(String.format("  대어 낚음 %,d — 걸린 대어의 %s (황금 잉어 걸림 %,d · 낚음 %,d)",
                s.bigCaught(), percent(s.bigCaught(), s.bigHooked()), s.legendHooked(), s.legendCaught()))
                .withStyle(ChatFormatting.GOLD));
        source.sendSystemMessage(Component.literal("  파일: logs/fishing/fishing-날짜.csv").withStyle(ChatFormatting.DARK_GRAY));
        return s.bites();
    }

    private static String percent(int part, int whole) {
        return whole == 0 ? "-" : String.format("%.2f%%", 100.0 * part / whole);
    }

    // =========================
    // 시험
    // =========================

    /** 시험용 — 기록 폴더를 바꾸고 가짜 플레이어도 적게 한다(null 이면 원래대로). */
    public static void redirectForTest(Path testDir) {
        dir = testDir != null ? testDir : FabricLoader.getInstance().getGameDir().resolve("logs").resolve("fishing");
        fakeForTest = testDir != null;
    }

    public static String[] splitForTest(String line) {
        return split(line);
    }

    public static Path todayFileForTest() {
        return file(LocalDate.now(KST));
    }
}
