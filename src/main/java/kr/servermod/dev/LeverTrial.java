package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.mixin.BlockDisplayAccessor;
import kr.servermod.story.Difficulty;
import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import kr.servermod.story.StoryMode;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * 레버 작동 시험(10-30 사용자 "작동을 어케 확인해야하나") — 개발용 게임에서 프롤로그 두 사람 판을 열고 가짜 동료와 같이 들어간다.
 * 동료는 첫 번째는 일부러 안 당겨서(혼자 젖힌 레버가 3초 뒤 제자리로) 보여 주고, 그다음부터는 사람이 당기면 1초 뒤 다른 레버를 당긴다.
 * 바탕화면 「레버 작동 시험」 → tools/story/lever_test.bat → lever_test.sh(개발 서버 + 접속하는 개발 게임) → {@code selftest levertrial}.
 * 혼자 하는 월드의 내장 서버에서는 서버 기능(스토리 판)이 꺼져 있어서 안 된다 — 개발 서버에 접속해야 한다.
 * 장 파일 초안은 읽고 바로 지운다(시험 서버 config 에 안 남게).
 */
public final class LeverTrial {

    private static final Vec3 HOLD = new Vec3(-44.5, 48, -88.5);

    private static ServerPlayer player;
    private static Bot partner;
    private static ServerLevel land;
    private static StoryChapter.LeverPair pair;
    private static int stage;
    private static int pullAt = -1;
    private static int ticks;
    private static boolean registered;

    private LeverTrial() {
    }

    public static void start(ServerPlayer who) {

        StoryManager story = StoryManager.current();
        MinecraftServer server = who.level().getServer();
        Path draft = Path.of("..", "docs", "story", "chapter_00.json");
        Path file = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_00.json");
        try {
            Files.createDirectories(file.getParent());
            Files.copy(draft, file);
            story.reload();
        } catch (IOException e) {
            say(who, "장 파일 초안을 못 읽었어요 — " + e.getMessage());
            return;
        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                ServerMod.LOGGER.error("[레버 시험] 시험 0장을 못 지웠습니다", e);
            }
        }
        StoryChapter prologue = story.chapter(0);
        if (prologue == null || prologue.leverPairs().isEmpty()) {
            say(who, "프롤로그 장 파일에 레버가 없어요.");
            return;
        }

        StoryMode mode = story.mode();
        UUID id = UUID.randomUUID();
        Bot outside = new Bot(server.overworld(), id, "LeverPal");
        mode.standIn(outside);
        StoryMode.Run run = mode.enter(List.of(who, outside), 0, Difficulty.NORMAL, true);
        if (run == null) {
            say(who, "두 사람 판에 못 들어갔어요.");
            return;
        }
        land = run.level();
        partner = new Bot(land, id, "LeverPal");
        mode.standIn(partner);
        player = who;
        pair = prologue.leverPairs().getFirst();
        stage = 0;
        pullAt = -1;

        who.teleport(new TeleportTransition(land, HOLD, Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
        String name = who.getName().getString();
        for (String effect : List.of("water_breathing", "night_vision")) {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    "effect give " + name + " minecraft:" + effect + " infinite 0 true");
        }
        say(who, "두 사람 판이에요(물속 숨 · 밤눈 켜 둠). 레버는 문 앞 천장과 복도 끝 천장에 하나씩 — 아무거나 당겨 보세요.");
        say(who, "이번엔 일부러 안 당길게요. 3초쯤 뒤에 레버가 제자리로 돌아오는지 보세요.");

        if (!registered) {
            registered = true;
            ServerTickEvents.END_SERVER_TICK.register(s -> tick());
        }
    }

    private static void tick() {

        ticks++;
        if (player == null || player.isRemoved() || player.level() != land) {
            return;
        }
        BlockPos a = pair.levers().getFirst();
        BlockPos b = pair.levers().get(1);
        boolean litA = lit(a);
        boolean litB = lit(b);
        if (land.getBlockState(pair.door()).getValue(DoorBlock.OPEN)) {
            if (stage < 3) {
                stage = 3;
                say(player, "철컥 — 문이 열렸어요! 두 레버는 젖힌 채로 남아요. 시험 끝, 게임을 그냥 닫으시면 됩니다.");
            }
            return;
        }
        if (stage == 0 && (litA || litB)) {
            stage = 1;
        } else if (stage == 1 && !litA && !litB) {
            stage = 2;
            say(player, "돌아왔죠? 이제 같이 당겨요. 아무 레버나 당기면 제가 1초 뒤에 다른 쪽을 당길게요.");
        } else if (stage == 2 && pullAt < 0 && (litA ^ litB)) {
            pullAt = ticks + 20;
        } else if (stage == 2 && pullAt >= 0 && ticks >= pullAt) {
            pullAt = -1;
            StoryManager.current().pullLever(partner, litA ? b : a);
        }
    }

    /** 그 칸의 레버 모양 표시가 젖혀져 있나. */
    private static boolean lit(BlockPos pos) {
        return land.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(pos).inflate(0.5)).stream()
                .filter(look -> look.blockPosition().equals(pos))
                .map(look -> ((BlockDisplayAccessor) look).servermod$getBlockState())
                .anyMatch(state -> state.hasProperty(BlockStateProperties.POWERED) && state.getValue(BlockStateProperties.POWERED));
    }

    private static void say(ServerPlayer to, String text) {
        to.sendSystemMessage(Component.literal("시험 동료: " + text).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
