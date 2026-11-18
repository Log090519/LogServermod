package kr.servermod.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 마네킹의 설명 줄(기본 "NPC") 숨기기 · 밀리지 않기가 private 이다. 프롤로그 「창문 너머」의 검은 두건
 * ({@code kr.servermod.story.StoryManager#watcher})은 이름 · 설명 없이 잠깐 서 있다 사라져야 한다.
 */
@Mixin(Mannequin.class)
public interface MannequinAccessor {

    @Invoker("setHideDescription")
    void servermod$setHideDescription(boolean hide);

    @Invoker("setImmovable")
    void servermod$setImmovable(boolean immovable);

    /** 사람 모양 이야기 인물의 스킨({@code kr.servermod.story.StoryFigure}, 1.6.0 한겨울). */
    @Invoker("setProfile")
    void servermod$setProfile(net.minecraft.world.item.component.ResolvableProfile profile);
}
