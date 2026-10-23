package kr.servermod.client;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.Window;
import kr.servermod.ServerMod;
import kr.servermod.mixin.OptionInstanceAccessor;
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
 *
 * <p>값은 바닐라 {@code set} 을 거치지 않고 바로 넣는다 — {@code set} 은 지금 창 크기로 깎는데, 막 켜졌을 땐 창이 작아(854×480)
 * 3 이 2 로 저장됐다(0.9.9). 실제 배율은 늘 그렇듯 바닐라가 창 크기에 맞게 정한다. 0.9.9 가 2 로 깎아 넣은 사람은 한 번 고쳐 준다.
 */
public final class GuiScaleDefault {

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-client.properties");
    private static final String KEY = "gui_scale_default";
    /** 0.9.9 표시 — 이게 있고 값이 2 면 창 크기에 깎인 값이다. */
    private static final String OLD_KEY = "gui_scale_checked";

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
            Window window = minecraft.getWindow();
            Monitor monitor = window.findBestMonitor();
            int width = monitor != null ? monitor.currentMode().getWidth() : window.getWidth();
            int height = monitor != null ? monitor.currentMode().getHeight() : window.getHeight();
            int target = fittingScale(width, height);
            int now = scale.get();
            boolean clipped = props.getProperty(OLD_KEY) != null && now == 2 && target > 2;

            if ((now == 0 && target < autoScale(width, height)) || clipped) {
                ((OptionInstanceAccessor) (Object) scale).servermod$setValue(target);
                minecraft.options.save();
                minecraft.resizeGui();
                ServerMod.LOGGER.info("GUI 크기 {} → {} ({}x{} — 새 인벤토리 창이 레시피북과 나란히 들어가게)",
                        now == 0 ? "자동" : now, target, width, height);
            }

            props.remove(OLD_KEY);
            props.setProperty(KEY, Integer.toString(scale.get()));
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
