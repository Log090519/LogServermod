package kr.servermod;

import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.List;

/**
 * 켤 때 나오는 안내를 한눈에(10-23 사용자 "이런 거 한눈에 보이게 정리 좀") — 여기저기서 한 줄씩 찍던 걸 모아 두었다가
 * 표 하나로 찍는다. 모드 준비(초기화)와 서버 준비(월드 · DB 가 열린 뒤) 두 번. 표를 찍은 뒤에 오는 건(설정 다시 읽기 등)
 * 그냥 한 줄로 찍는다. 경고 · 오류는 여기 안 거치고 바로 찍는다.
 */
public final class StartupLog {

    private static final List<String[]> ROWS = new ArrayList<>();
    private static boolean collecting = true;

    private StartupLog() {
    }

    /** 표에 한 줄. 표를 이미 찍었으면 바로 찍는다. */
    public static synchronized void add(String label, String value) {
        if (collecting) {
            ROWS.add(new String[]{label, value});
        } else {
            ServerMod.LOGGER.info("{}: {}", label, value);
        }
    }

    /** 모은 줄을 표로 찍는다. {@code more} 면 다음 표를 위해 계속 모은다. */
    public static synchronized void flush(String title, boolean more) {

        int width = 0;
        for (String[] row : ROWS) {
            width = Math.max(width, columns(row[0]));
        }

        String version = FabricLoader.getInstance().getModContainer(ServerMod.MOD_ID)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("?");
        ServerMod.LOGGER.info("┌── Log Server {} · {} ──────────────", version, title);
        for (String[] row : ROWS) {
            ServerMod.LOGGER.info("│ {}{}  {}", row[0], " ".repeat(width - columns(row[0])), row[1]);
        }
        ServerMod.LOGGER.info("└──────────────────────────────────────");

        ROWS.clear();
        collecting = more;
    }

    /** 콘솔에서 차지하는 칸 — 한글은 두 칸. */
    private static int columns(String text) {
        int columns = 0;
        for (int i = 0; i < text.length(); i++) {
            columns += text.charAt(i) >= 0x1100 ? 2 : 1;
        }
        return columns;
    }
}
