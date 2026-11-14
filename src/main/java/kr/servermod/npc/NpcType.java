package kr.servermod.npc;

import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

/**
 * 안내 NPC 세 종류.
 *
 * <p>레거시는 Bukkit PDC 로 주민에 표식을 달았는데, 모드에는 PDC 가 없다. 대신 바닐라
 * 스코어보드 태그({@code Entity#addTag})를 쓴다. 태그는 엔티티 NBT 에 그대로 저장되므로
 * 재시작해도 남고, 클라이언트가 알 필요도 없다 — 커스텀 엔티티였다면 레지스트리 항목이
 * 늘어나 클라이언트 jar 도 같이 갈아야 했을 것이다.
 *
 * <p>기본 좌표는 레거시가 하드코딩해 두었던 자리 그대로다. 옮기고 싶으면
 * {@code /npc create <종류>} 로 서 있는 자리에 다시 세우면 된다.
 */
public enum NpcType {

    SHOP("shop", "상점", ChatFormatting.GOLD,
            VillagerProfession.LIBRARIAN, -136.5, 70.0, 151.5, -90.0F),

    QUEST("quest", "퀘스트", ChatFormatting.AQUA,
            VillagerProfession.LIBRARIAN, -106.5, 74.0, 115.5, 25.0F),

    /**
     * 대결장 문 겸 창(10-14 사용자 "PVP장 만들기") — 난투장 들어가기 · 결투 신청 · 대결장 상점. 자리는 사용자 지정
     * (10-14 "주민 위치 -84.5 70 119.5 [45.0 0.0]"). 옮길 땐 {@code /주민 대결장관리인 설치}.
     */
    PVP("pvp", "대결장 관리인", ChatFormatting.RED,
            VillagerProfession.WEAPONSMITH, -84.5, 70.0, 119.5, 45.0F),

    /**
     * 낚시꾼 — 어류 판매 · 낚시 용품 구매(10-24 사용자 "물고기 관련 기능을 -224.5 51 228.5 [172.5 0.0] 이 위치로 옮길게").
     * 어류는 일반 상점에서 빠졌다({@link kr.servermod.shop.FishingCatalog}).
     */
    FISHING("fishing", "낚시꾼", ChatFormatting.DARK_AQUA,
            VillagerProfession.FISHERMAN, -224.5, 51.0, 228.5, 172.5F),

    /**
     * 월드 이동 — 월드 2 · 3 으로(11-11 사용자 "로비 월드 입구 근처에 있는 주민에게 우클릭을 하면 월드 어디로 이동하겠냐 묻기",
     * {@link kr.servermod.travel.WorldTravel}). 자리는 사용자 지정(11-13 "월드이동 주민을 -114.5 70.0 181.5 에 배치"). 방향은
     * 사용자 "로비 월드파일로 잘 조정해서 기본 방향 잡아봐"(11-13) — 로비 사본(run/world)을 읽어 보니 주민은 광장 남쪽 끝,
     * 남쪽 입구 통로(붉은 · 흰 콘크리트 바닥 · 맹그로브 기둥, x -115~-103) 서쪽 귀퉁이에 선다. 사람은 스폰(-109, 154)에서
     * 광장 가운데 줄(x -109)을 따라 내려오니 스폰 쪽(-170, 북쪽에서 동쪽으로 조금)을 보게 했다. 옮길 땐 {@code /주민 월드이동 설치}.
     */
    WORLD("world", "월드 이동", ChatFormatting.GREEN,
            VillagerProfession.CARTOGRAPHER, -114.5, 70.0, 181.5, -170.0F);

    private final String id;
    private final String displayName;
    private final ChatFormatting color;
    private final ResourceKey<VillagerProfession> profession;
    private final NpcPosition defaultPosition;
    private final ResourceKey<Level> dimension;

    NpcType(String id, String displayName, ChatFormatting color,
            ResourceKey<VillagerProfession> profession,
            double x, double y, double z, float yaw) {
        this(id, displayName, color, profession, x, y, z, yaw, Level.OVERWORLD);
    }

    NpcType(String id, String displayName, ChatFormatting color,
            ResourceKey<VillagerProfession> profession,
            double x, double y, double z, float yaw, ResourceKey<Level> dimension) {

        this.id = id;
        this.displayName = displayName;
        this.color = color;
        this.profession = profession;
        this.defaultPosition = new NpcPosition(x, y, z, yaw);
        this.dimension = dimension;
    }

    /** 목록에 보이는 월드 이름. */
    public String worldName() {
        return dimension == Level.OVERWORLD ? "본 월드" : dimension.identifier().getPath();
    }

    /** 이 NPC 가 서는 월드(지금은 모두 본 월드 — 부지 관리인이 서던 부지 월드는 10-27 에 없앴다). */
    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public ResourceKey<VillagerProfession> profession() {
        return profession;
    }

    public NpcPosition defaultPosition() {
        return defaultPosition;
    }

    /** 주민 머리 위에 뜨는 이름. */
    public Component nameTag() {
        return Component.literal(displayName).withStyle(color);
    }

    public Component colored() {
        return Component.literal(displayName).withStyle(color);
    }

    /** 이 주민이 우리 NPC 인지 가리는 스코어보드 태그. */
    public String tag() {
        return ServerMod.MOD_ID + "_" + id + "_npc";
    }

    public static NpcType byId(String id) {

        for (NpcType type : values()) {
            if (type.id.equalsIgnoreCase(id)) {
                return type;
            }
        }

        return null;
    }
}
