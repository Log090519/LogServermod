package kr.servermod.client;

import com.mojang.blaze3d.platform.InputConstants;
import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 핫바 겨울 꾸미기 켬/끔(10-23 사용자 — "좀 구려 보임", 설정 → 조작 → 키 지정에서 직접 정하게). 기본 키는 비워 둔다(다른 키와
 * 겹치지 않게). 끈 상태는 {@code config/log_servermod-client.properties} 에 기억한다.
 *
 * <p>겨울 핫바 그림은 따로 떼어 낸 내장 리소스팩 {@code winter_hotbar}(기본 꺼짐, 11-05 사용자)에 바닐라 이름이 아니라
 * 우리 이름({@link #SPRITE})으로 들어 있고, 켜져 있을 때만 바닐라 핫바 대신 그린다({@code mixin/HotbarSpriteMixin}) —
 * 리소스를 다시 읽지 않아 키를 누르면 바로 바뀐다. 그 팩을 켜지 않아 그림이 없으면 바닐라 그대로.
 */
public final class WinterHotbar {

    static final Identifier SPRITE = Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "hud/winter_hotbar");

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve(ServerMod.MOD_ID + "-client.properties");
    private static final String KEY = "winter_hotbar";

    /** 우리 키 묶음(키 지정 화면의 한 칸). 같은 이름을 두 번 등록하면 바닐라가 예외를 던져 게임이 안 켜진다 — 키마다 이것을 같이 쓴다. */
    static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "main"));

    private static boolean on = true;
    private static KeyMapping toggle;

    private WinterHotbar() {
    }

    static void register() {

        on = load();
        toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.log_servermod.winter_hotbar",
                InputConstants.UNKNOWN.getValue(), CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            while (toggle.consumeClick()) {
                on = !on;
                save();
            }
        });
    }

    /** 믹스인이 부른다 — 바닐라 핫바 그림 대신 그릴 것. 꺼져 있거나 겨울 핫바 팩이 꺼져 그림이 없으면 바닐라 그대로. */
    public static Identifier sprite(Identifier vanilla) {

        if (!on) {
            return vanilla;
        }

        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.GUI);
        return atlas.getSprite(SPRITE) == atlas.missingSprite() ? vanilla : SPRITE;
    }

    static boolean on() {
        return on;
    }

    /** 미리보기 · 시험용. */
    static void set(boolean value) {
        on = value;
    }

    static KeyMapping previewKey() {
        return toggle;
    }

    /** 미리보기 — 키를 잠깐 H 에 묶고 진짜로 한 번 누른다(다음 틱에 바뀐다). */
    static void previewPress() {
        InputConstants.Key h = InputConstants.Type.KEYSYM.getOrCreate(72);
        toggle.setKey(h);
        KeyMapping.resetMapping();
        KeyMapping.click(h);
    }

    /** 미리보기가 끝나면 다시 키 없음으로. */
    static void previewUnbind() {
        toggle.setKey(InputConstants.UNKNOWN);
        KeyMapping.resetMapping();
    }

    private static boolean load() {

        if (!Files.exists(FILE)) {
            return true;
        }

        Properties props = new Properties();

        try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException e) {
            ServerMod.LOGGER.warn("클라이언트 설정을 읽지 못했습니다: {}", FILE, e);
        }

        return !"false".equals(props.getProperty(KEY));
    }

    private static void save() {

        Properties props = new Properties();

        try {
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                    props.load(reader);
                }
            }
            props.setProperty(KEY, Boolean.toString(on));
            try (Writer writer = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
                props.store(writer, "Log Server client settings");
            }
        } catch (IOException e) {
            ServerMod.LOGGER.warn("클라이언트 설정을 쓰지 못했습니다: {}", FILE, e);
        }
    }
}
