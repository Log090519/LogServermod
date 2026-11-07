package kr.servermod.pass;

import kr.servermod.ServerMod;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * 시즌패스(겨울) 겉날개 스킨. 상점에 없는 종류다(10-05 사용자 요청).
 *
 * <p>처음엔 등에 다는 3D 판 날개였다(10-05). 11-08 사용자 "날개 스킨을 겉날개 착용할 때의 스킨으로" — 이제 겉날개를 입었을 때만
 * 보이고, 안 입으면 아무것도 안 보인다. 서버는 누가 무슨 날개를 골랐는지만 알려 주고({@link WingsPayload}), 그림을 바꾸는 건
 * 클라이언트({@code mixin/ElytraSkinMixin})다. 모델과 움직임은 바닐라 겉날개 그대로다.
 *
 * <p>그림은 {@link #texture} — 바닐라 겉날개 칸 배치(64 x 32), {@code tools/wings/draw.py} 로 뽑는다.
 * {@link #id} 는 DB 에 저장된다. 배포한 뒤로는 바꾸지 말 것.
 */
public enum WinterWings implements WinterCosmetic {

    /** 하얀 깃털, 끝이 연하늘. "눈꽃"이 오라·바람개비·왕관에 이미 있어 이름만 서리로. */
    FROST("frost", "서리 날개", Items.POWDER_SNOW_BUCKET),

    /** 흰 깃털에 군데군데 짙은 얼룩. */
    OWL("owl", "흰올빼미 날개", Items.FEATHER),

    /** 맑은 하늘색에서 짙은 파랑으로 녹아드는 얼음 결정. */
    ICE("ice", "얼음 날개", Items.BLUE_ICE),

    /** 짙은 남색 바탕에 노란 별이 박혔다. */
    NIGHT_SKY("night_sky", "밤하늘 날개", Items.LAPIS_LAZULI);

    private final String id;
    private final String displayName;
    private final Item icon;

    WinterWings(String id, String displayName, Item icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public Item icon() {
        return icon;
    }

    /** 클라이언트가 겉날개에 입힐 그림. */
    public Identifier texture() {
        return texture(id);
    }

    public static Identifier texture(String id) {
        return Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "textures/entity/wings/" + id + ".png");
    }

    /** 겉날개를 입고 있으면 고른 순간 바로 바뀌니 따로 보여 줄 게 없다. */
    @Override
    public void preview(ServerLevel level, Vec3 feet) {
    }

    public static WinterWings byId(String id) {
        for (WinterWings wings : values()) {
            if (wings.id.equals(id)) {
                return wings;
            }
        }
        return null;
    }
}
