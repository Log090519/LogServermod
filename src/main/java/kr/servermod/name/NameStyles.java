package kr.servermod.name;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;
import java.util.function.Function;

/**
 * 믹스인이 꾸민 이름을 꺼내 가는 창구.
 *
 * <p>믹스인은 모드 인스턴스를 들고 있을 수 없어서 여기를 거친다. 서버와 클라이언트가
 * 이름을 얻는 곳이 다르다.
 * <ul>
 *   <li><b>서버</b> — {@link NameStyleManager} 가 DB 에서 읽어 둔 것. 채팅·입장 메시지·
 *       죽음 메시지가 전부 {@code getDisplayName} 을 거치므로 여기서 한 번에 바뀐다</li>
 *   <li><b>클라이언트</b> — 서버가 탭 목록 이름으로 보내준 것. 머리 위 이름표는 클라이언트가
 *       그리는데, 클라이언트는 DB 가 없다. 탭 목록 이름은 바닐라가 이미 모든 접속자에게
 *       나눠주는 값이라 따로 패킷을 만들 필요가 없었다</li>
 * </ul>
 *
 * <p>둘 다 비어 있으면(싱글플레이, 다른 서버) 바닐라 이름 그대로다.
 */
public final class NameStyles {

    private static volatile Function<Player, Component> serverLookup;
    private static volatile Function<UUID, Component> clientLookup;

    private NameStyles() {
    }

    static void setServerLookup(Function<Player, Component> lookup) {
        serverLookup = lookup;
    }

    public static void setClientLookup(Function<UUID, Component> lookup) {
        clientLookup = lookup;
    }

    /** 칭호·색을 입힌 닉네임. 꾸민 게 없으면 null — 그러면 바닐라 이름을 쓴다. */
    public static Component styledName(Player player) {

        if (player.level().isClientSide()) {
            Function<UUID, Component> lookup = clientLookup;
            return lookup == null ? null : lookup.apply(player.getUUID());
        }

        Function<Player, Component> lookup = serverLookup;
        return lookup == null ? null : lookup.apply(player);
    }
}
