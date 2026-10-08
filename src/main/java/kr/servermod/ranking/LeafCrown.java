package kr.servermod.ranking;

import kr.servermod.ServerMod;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.TitleCatalog;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [잎 부자] — 잎 순위 1위만 갖는 칭호(10-07 사용자, 이름은 10-08). 잎 순위판이 1분마다 순위를 읽은 뒤 부른다.
 *
 * <p>아무도 없으면 바로 1위에게, 다른 사람이 {@link #MINUTES}분 내리 1위면 그 사람에게 넘어간다 — 잔고가 엎치락뒤치락할 때
 * 칭호 알림이 쏟아지지 않게.
 */
public final class LeafCrown {

    public static final int MINUTES = 10;

    private final NameStyleManager nameStyles;

    /** 넘겨받을 사람과 내리 1위였던 분. */
    private UUID candidate;
    private int candidateMinutes;

    public LeafCrown(NameStyleManager nameStyles) {
        this.nameStyles = nameStyles;
    }

    public void update(List<RankingBoard.Row> top) {

        if (top.isEmpty()) {
            return;
        }

        UUID first = top.getFirst().uuid();
        Set<UUID> owners = nameStyles.owners(TitleCatalog.LEAF_RICH);

        if (owners.size() == 1 && owners.contains(first)) {
            candidate = null;
            return;
        }

        // 아무도 없으면 기다릴 것 없이
        if (owners.isEmpty()) {
            crown(first, owners);
            return;
        }

        if (!first.equals(candidate)) {
            candidate = first;
            candidateMinutes = 0;
        }

        if (++candidateMinutes >= MINUTES) {
            crown(first, owners);
        }
    }

    private void crown(UUID to, Set<UUID> owners) {

        for (UUID owner : owners) {
            if (!owner.equals(to)) {
                nameStyles.revoke(owner, TitleCatalog.LEAF_RICH);
            }
        }

        nameStyles.grant(to, TitleCatalog.LEAF_RICH);
        candidate = null;
        ServerMod.LOGGER.info("[잎 부자] → {}", to);
    }
}
