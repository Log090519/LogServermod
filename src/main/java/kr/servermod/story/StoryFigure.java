package kr.servermod.story;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import kr.servermod.ServerMod;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;

/**
 * 사람 모양 이야기 인물 — 주민 대신 마네킹(플레이어 몸)에 모드가 가진 스킨을 입힌다(1.6.0 — 11-19 사용자 "한겨울의 코스튬을
 * 일부 수정해야 함. 주민이 아닌 유저의 옷차림같이"). 장 파일 주민 칸의 {@code "skin"} 이 있으면 이것으로 세운다.
 *
 * <p>스킨은 마네킹 프로필의 {@code texture} 로 준다 — 이름이 {@code log_servermod:entity/story/han_gyeoul} 이면 클라이언트가
 * 모드 jar 의 {@code assets/log_servermod/textures/entity/story/han_gyeoul.png} 를 그린다(모장 서버에 묻지 않는다). 그림은
 * {@code tools/story/skins.py}.
 */
public final class StoryFigure {

    private StoryFigure() {
    }

    /** 스킨 이름 → 마네킹 프로필(이름 없이 몸 그림만, 넓은 팔). 못 읽으면 기본 프로필. */
    public static ResolvableProfile profile(String skin) {
        JsonObject json = new JsonObject();
        json.addProperty("texture", skin);
        json.addProperty("model", "wide");
        return ResolvableProfile.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(error -> ServerMod.LOGGER.error("이야기 인물 스킨을 읽지 못했습니다: {} — {}", skin, error))
                .orElse(Mannequin.DEFAULT_PROFILE);
    }

    /** 스킨을 입힌 마네킹 — 설명 줄("NPC") 없이 · 밀리지 않게. 월드에 넣지는 않는다. */
    public static Mannequin make(Level level, String skin, EntitySpawnReason reason) {
        Mannequin figure = EntityTypes.MANNEQUIN.create(level, reason);
        if (figure == null) {
            return null;
        }
        kr.servermod.mixin.MannequinAccessor access = (kr.servermod.mixin.MannequinAccessor) figure;
        access.servermod$setProfile(profile(skin));
        access.servermod$setHideDescription(true);
        access.servermod$setImmovable(true);
        return figure;
    }
}
