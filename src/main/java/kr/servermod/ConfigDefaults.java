package kr.servermod;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 값 표 설정 파일(상점 가격·추가 강화·퀘스트)의 "기본값 판" — 코드의 기본값을 바꾸면 판을 올리고, 서버가 켜질 때
 * 파일의 판이 낮으면 옛 파일을 옆에 남기고 새 기본값으로 다시 쓴다.
 *
 * <p>예전에는 파일이 한 번 생기면 그 값이 계속 이겼다. 그래서 코드에서 가격을 바꿔도(09-25 판매가 20~30% 인상·
 * 제값 구간 2의 거듭제곱, 0.13.1 보호 최대 V) 파일을 지우지 않은 서버엔 반영되지 않았다 — 10-07 전체 기능 시험에서
 * 개발 서버가 밀을 옛 값(6잎·구간 120)으로 팔고 있는 걸 보고 알았다. 판이 적히지 않은 옛 파일은 0판으로 친다.
 *
 * <p>자리 설정(주민·순위판·트리 — 사용자가 게임에서 정한 값)은 여기에 넣지 않는다. 그건 코드가 덮으면 안 된다.
 */
public final class ConfigDefaults {

    public static final String KEY = "defaults_version";

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private ConfigDefaults() {
    }

    /** 파일에 적힌 기본값 판. 안 적혀 있으면(옛 파일) 0. */
    public static int versionOf(JsonObject root) {
        try {
            return root != null && root.has(KEY) ? root.get(KEY).getAsInt() : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** 옛 파일을 "이름.old-날짜" 로 옆에 남긴다 — 손으로 바꾼 값이 있었다면 거기서 되살린다. */
    public static Path backup(Path path) {
        Path old = path.resolveSibling(path.getFileName() + ".old-" + LocalDateTime.now().format(STAMP));
        try {
            Files.copy(path, old);
        } catch (IOException e) {
            ServerMod.LOGGER.error("옛 설정 파일을 남기지 못했습니다: {}", path, e);
        }
        return old;
    }
}
