package kr.servermod.client;

/**
 * 인벤토리 화면이 자기 레시피북에 창 폭을 알려 주는 통로 — {@code mixin/RecipeBookComponentMixin} 이 레시피북에 붙인다.
 * 0 이면 바닐라 자리(제작대 · 화로 등 다른 화면의 레시피북).
 */
public interface InventoryRecipeBook {

    void servermod$setPanelWidth(int panelWidth);
}
