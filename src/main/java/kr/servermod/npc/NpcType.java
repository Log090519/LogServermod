package kr.servermod.npc;

import kr.servermod.ServerMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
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
            VillagerProfession.CARTOGRAPHER, -145.5, 70.0, 156.5, -72.5F);

    private final String id;
    private final String displayName;
    private final ChatFormatting color;
    private final ResourceKey<VillagerProfession> profession;
    private final NpcPosition defaultPosition;

    NpcType(String id, String displayName, ChatFormatting color,
            ResourceKey<VillagerProfession> profession,
            double x, double y, double z, float yaw) {

        this.id = id;
        this.displayName = displayName;
        this.color = color;
        this.profession = profession;
        this.defaultPosition = new NpcPosition(x, y, z, yaw);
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
