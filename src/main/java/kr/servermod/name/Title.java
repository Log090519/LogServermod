package kr.servermod.name;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;

/**
 * 닉네임 앞에 붙는 칭호. {@code [농부]닉네임} 처럼 보인다.
 *
 * @param id    DB 에 적는 이름. 바꾸면 가진 사람에게서 사라진다
 * @param text  괄호 안에 보이는 글자
 * @param color 괄호까지 포함한 칭호 전체의 색. 닉네임 색과는 따로다
 * @param icon  창에 놓을 아이콘
 * @param price 상점 가격. 0 이면 살 수 없다(업적·운영자 지급)
 * @param hint  업적 칭호의 얻는 법. 운영자만 주는 칭호는 null — 창에서도 가진 사람에게만 보인다
 */
public record Title(String id, String text, int color, Item icon, long price, String hint) {

    /** 다른 모드 아이템 아이콘은 쓸 때 찾는다({@link TitleCatalog#lateIcon}). */
    @Override
    public Item icon() {
        return icon != net.minecraft.world.item.Items.AIR ? icon : TitleCatalog.lateIcon(id);
    }

    public boolean purchasable() {
        return price > 0;
    }

    public boolean achievement() {
        return price <= 0 && hint != null;
    }

    /** {@code [농부]} — 괄호까지 칭호 색이다. */
    public MutableComponent tag() {
        return Component.literal("[" + text + "]").withColor(color);
    }
}
