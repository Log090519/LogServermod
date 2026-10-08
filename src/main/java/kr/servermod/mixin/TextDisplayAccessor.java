package kr.servermod.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 글자 표시 엔티티의 글자도 private 이다. 순위판({@code kr.servermod.ranking.RankingBoard})이 1분마다 바꾼다. */
@Mixin(Display.TextDisplay.class)
public interface TextDisplayAccessor {

    @Invoker("setText")
    void servermod$setText(Component text);

    /** 시험용 — 순위판에 지금 쓰인 글자. */
    @Invoker("getText")
    Component servermod$getText();

    /** ARGB. 기본은 0x40000000(옅은 검정). */
    @Invoker("setBackgroundColor")
    void servermod$setBackgroundColor(int argb);

    /** 그림자·비쳐 보이기·기본 바탕·정렬 비트({@code TextDisplay.FLAG_*}). */
    @Invoker("setFlags")
    void servermod$setFlags(byte flags);

    /** 한 줄 최대 너비(픽셀). 넘치면 줄이 바뀐다. */
    @Invoker("setLineWidth")
    void servermod$setLineWidth(int width);
}
