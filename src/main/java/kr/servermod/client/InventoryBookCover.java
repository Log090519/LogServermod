package kr.servermod.client;

/**
 * 좁은 화면에서 레시피북이 인벤토리를 덮고 있는지 — {@code mixin/AbstractRecipeBookScreenMixin} 이 인벤토리 화면에 붙인다.
 * 그때 바닐라는 인벤토리 바탕만 그리고 칸은 숨기는데, 새 창은 레시피북보다 훨씬 넓어 빈 칸 테두리가 양옆으로 삐져나온다 — 그래서
 * 새 창은 아예 안 그린다(레시피북만 보인다).
 */
public interface InventoryBookCover {

    boolean servermod$bookCovers();
}
