package kr.servermod.dev;

import kr.servermod.ServerMod;
import kr.servermod.story.StoryManager;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * 시험용 1장(docs/story/test/chapter_01.json — 설산 캠프 · 캠프지기 6단계)을 개발 서버 config 에 깔아 둔다.
 * 10-31 프롤로그를 모드 안에 넣어 배포하면서 시험용 1장은 모드에서 뺐다(넣으면 진짜 서버에 열린다).
 * config 에 있는 장이 모드 안 장보다 먼저라, 진짜 1장이 모드에 들어온 뒤에도 개발 서버에서는 이 시험용이 쓰인다.
 */
final class StoryFixture {

    private StoryFixture() {
    }

    static void chapterOne(StoryManager story) {
        Path source = Path.of("..", "docs", "story", "test", "chapter_01.json");
        Path target = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_01.json");
        try {
            if (Files.exists(target) && Files.mismatch(source, target) == -1) {
                return;
            }
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("시험용 1장을 깔지 못했습니다", e);
        }
        story.reload();
    }

    /** 시험용 1장을 치우고 모드 안 진짜 1장을 읽는다 — 1장 시험(11-08). config 에 있는 장이 먼저라 그대로 두면 시험용이 나온다. */
    static void realChapterOne(StoryManager story) {
        try {
            Files.deleteIfExists(FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-story").resolve("chapter_01.json"));
        } catch (IOException e) {
            throw new UncheckedIOException("시험용 1장을 치우지 못했습니다", e);
        }
        story.reload();
    }

    /** 진행을 지우고 프롤로그(0장)는 끝낸 것으로 — 프롤로그가 모드 안에 있으면 그걸 끝내야 창 「시작」이 1장을 연다. */
    static void fresh(StoryManager story, UUID uuid) {
        story.reset(uuid);
        story.finishForTest(uuid, 0);
        story.unlockForTest(uuid);
    }
}
