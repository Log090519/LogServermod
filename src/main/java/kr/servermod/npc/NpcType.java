package kr.servermod.npc;

import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import kr.servermod.plotworld.PlotWorld;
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

    PLOT("plot", "부지", ChatFormatting.DARK_GREEN,
            VillagerProfession.CARTOGRAPHER, -145.5, 70.0, 156.5, -72.5F),

    /**
     * 본 월드 쪽 문 — 우클릭하면 부지 월드의 부지 관리인 앞으로 간다. 자리는 사용자 지정(09-27).
     * 1차 부지 NPC 와 따로 둔 이유: 1차(본 월드 32칸)와 2차(부지 월드)를 나눠 보이게(사용자 결정).
     */
    PLOT_TRAVEL("plot_travel", "부지 이동", ChatFormatting.GREEN,
            VillagerProfession.CLERIC, -111.5, 72.0, 158.5, -142.5F),

    /** 부지 월드 쪽 문 겸 관리 창. "돌아가기"는 부지 이동 주민 앞으로. 자리는 사용자 지정(09-27, 광장 북서쪽 모서리). */
    PLOT_WORLD("plot_world", "부지 관리인", ChatFormatting.GREEN,
            VillagerProfession.CARTOGRAPHER, 1.5, 65.0, 1.5, -45.0F, PlotWorld.KEY),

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
            VillagerProfession.FISHERMAN, -224.5, 51.0, 228.5, 172.5F);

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
        return dimension == Level.OVERWORLD ? "본 월드" : "부지 월드";
    }

    /** 이 NPC 가 서는 월드. 부지 관리인만 부지 월드고 나머지는 본 월드다. */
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
