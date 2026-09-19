package kr.servermod.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * 상자 GUI 안에 그려지는 한 화면.
 *
 * 창({@link ChestGui})과 화면을 나눈 이유: 창을 새로 열면 클라이언트가 마우스를
 * 화면 중앙으로 되돌린다. 창 하나를 유지한 채 페이지만 갈아끼우면 커서가 그대로 있다.
 */
public interface GuiPage {

    /** 상자 위에 표시될 제목 */
    Component title();

    /**
     * 상자 줄 수 (1~6). 기본 3줄 = 27칸.
     *
     * 줄 수가 다른 화면으로 넘어갈 때는 상자 크기가 달라져서 창을 새로 열 수밖에 없고,
     * 그러면 커서가 중앙으로 튄다. 한 흐름 안의 화면들은 줄 수를 맞춰두는 게 좋다.
     */
    default int rows() {
        return 3;
    }

    /** 칸을 채운다. 페이지가 바뀌거나 갱신될 때마다 호출된다. */
    void build(ServerPlayer player, ChestGui gui);

    /**
     * 진열칸을 눌렀을 때.
     *
     * @param slot       0 ~ (줄 수 * 9 - 1)
     * @param rightClick 우클릭이면 true
     */
    void onClick(ServerPlayer player, ChestGui gui, int slot, boolean rightClick);
}
