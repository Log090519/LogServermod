package kr.servermod.mixin;

import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * 클라이언트 마네킹은 프로필이 바뀌면 스킨을 비동기로 찾고, 찾은 스킨은 {@code tick()} 에서만 입힌다. 대사 상자 얼굴
 * ({@code client.StoryDialogScreen})은 월드에 넣지 않아 틱이 돌지 않으므로 기본 스킨(알렉스)에 머물렀다(11-21 사용자
 * "한겨울 스킨이 대화창에서 알렉스로 보인다"). 틱 전체(물리 · 땅 검사)를 돌리지 않고 스킨 입히기만 따로 한다.
 */
@Mixin(ClientMannequin.class)
public interface ClientMannequinAccessor {

    @Accessor("skinLookup")
    CompletableFuture<Optional<PlayerSkin>> servermod$skinLookup();

    @Accessor("skinLookup")
    void servermod$setSkinLookup(CompletableFuture<Optional<PlayerSkin>> lookup);

    @Invoker("setSkin")
    void servermod$setSkin(PlayerSkin skin);
}
