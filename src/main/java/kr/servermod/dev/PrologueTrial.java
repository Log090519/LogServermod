package kr.servermod.dev;

import kr.servermod.story.StoryChapter;
import kr.servermod.story.StoryManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * 프롤로그 직접 해 보기(10-31) — 접속한 사람의 원정 진행을 지우고 프롤로그를 열어 둔 채(11-01 전이라도) 어부 앞에 세운다.
 * 개발 월드에는 원정 기지가 없어서 어부 발밑에만 판자 한 칸을 깐다. tools/story/prologue_test.bat → lever_test.sh(CMD=selftest prologuetrial).
 */
final class PrologueTrial {

    private PrologueTrial() {
    }

    static void start(ServerPlayer who, StoryManager story) {

        StoryChapter prologue = story.chapter(0);
        StoryChapter.Npc rumor = prologue == null ? null : prologue.npcs().get("rumor");
        if (rumor == null) {
            who.sendSystemMessage(Component.literal("프롤로그 장 · 어부가 없어요").withStyle(ChatFormatting.RED));
            return;
        }
        story.reset(who.getUUID());
        story.forceOpen(0);
        story.unlockForTest(who.getUUID()); // 개발 계정은 다이아몬드 갑옷 도전 과제가 없다

        ServerLevel overworld = who.level().getServer().overworld();
        BlockPos under = rumor.blockPos().below();
        if (overworld.getBlockState(under).isAir()) {
            overworld.setBlockAndUpdate(under, Blocks.SPRUCE_PLANKS.defaultBlockState());
        }
        story.keepNpcsAndProps();

        who.setGameMode(GameType.SURVIVAL);
        // 어부는 남쪽(+z)을 본다 — 그 앞 3칸에서 북쪽을 보고 선다
        who.teleport(new TeleportTransition(overworld, new Vec3(rumor.x(), rumor.y(), rumor.z() + 3), Vec3.ZERO, 180F, 0F,
                TeleportTransition.DO_NOTHING));
        who.sendSystemMessage(Component.literal("프롤로그 시험: 진행을 지우고 프롤로그를 열어 뒀어요. 앞의 어부에게 말을 걸어 보세요.")
                .withStyle(ChatFormatting.GRAY));
    }
}
