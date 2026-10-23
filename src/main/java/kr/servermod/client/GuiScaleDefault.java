package kr.servermod.client;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.Window;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * GUI 크기 기본값(10-23 사용자 "기본 GUI 값을 3 으로") — 새 인벤토리 창이 레시피북과 나란히 들어가게.
 * GUI 크기가 "자동"인 사람만, 처음 한 번만: 모니터 해상도에서 레시피북 + 창({@link InventoryLayout#NARROW_BELOW})이 들어가는
 * 가장 큰 값으로 바꾼다(1080p 3 · 1440p 5 · 4K 7 — 자동은 4 · 6 · 9 라 레시피북을 열면 창이 가려진다).
 * 직접 고른 값과 그 뒤에 바꾼 값은 건드리지 않는다. 한 번 봤다는 표시는 핫바 켬/끔과 같은 {@code config/log_servermod-client.properties}.
 */
public final class GuiScaleDefault {

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-client.properties");
    private static final String KEY = "gui_scale_checked";

    private GuiScaleDefault() {
    }

    static void register() {
        ClientLifecycleEvents.CLIENT_STARTED.register(GuiScaleDefault::apply);
    }

    private static void apply(Minecraft minecraft) {

        if (!InventoryLayout.enabled()) {
            return;
        }

        try {
            Properties props = load();
            if (props.getProperty(KEY) != null) {
                return;
            }

            OptionInstance<Integer> scale = minecraft.options.guiScale();
            if (scale.get() == 0) {
                Window window = minecraft.getWindow();
                Monitor monitor = window.findBestMonitor();
                int width = monitor != null ? monitor.currentMode().getWidth() : window.getWidth();
                int height = monitor != null ? monitor.currentMode().getHeight() : window.getHeight();
                int target = fittingScale(width, height);
                if (target < autoScale(width, height)) {
                    scale.set(target);
                    minecraft.options.save();
                    minecraft.resizeGui();
                    ServerMod.LOGGER.info("GUI 크기 자동 → {} ({}x{} — 새 인벤토리 창이 레시피북과 나란히 들어가게)", target, width, height);
                }
            }

            props.setProperty(KEY, "true");
            store(props);
        } catch (RuntimeException e) {
            ServerMod.LOGGER.warn("GUI 크기 기본값을 정하지 못했습니다", e);
        }
    }

    /** 바닐라 "자동"과 같은 셈 — 320×240 이 들어가는 가장 큰 배율. */
    static int autoScale(int width, int height) {
        int scale = 1;
        while (width / (scale + 1) >= 320 && height / (scale + 1) >= 240) {
            scale++;
        }
        return scale;
    }

    /** 자동 이하에서 레시피북 + 새 창이 나란히 들어가는 가장 큰 배율. */
    static int fittingScale(int width, int height) {
        int scale = autoScale(width, height);
        while (scale > 1 && width / scale < InventoryLayout.NARROW_BELOW) {
            scale--;
        }
        return scale;
    }

    private static Properties load() {

        Properties props = new Properties();

        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException e) {
                ServerMod.LOGGER.warn("클라이언트 설정을 읽지 못했습니다: {}", FILE, e);
            }
        }

        return props;
    }

    private static void store(Properties props) {

        try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
            props.store(writer, "Log Server client settings");
        } catch (IOException e) {
            ServerMod.LOGGER.warn("클라이언트 설정을 쓰지 못했습니다: {}", FILE, e);
        }
    }
}
