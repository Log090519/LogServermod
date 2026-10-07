package kr.servermod.npc;

import net.minecraft.server.level.ServerPlayer;

/**
 * 관리자가 자리를 정해 세우는 것 — 잎 순위판·크리스마스 트리·떠돌이 상인. 명령과 답은 {@link PlaceCommands} 가 한곳에서 만든다.
 * 자리는 늘 있다(처음엔 사용자가 정해 준 기본 자리).
 */
public interface Placeable {

    NpcPosition place();

    /** {@code 원래대로} 가 돌아갈 자리(방향 포함) — 사용자가 정해 준 좌표. */
    NpcPosition defaultPlace();

    /** 준 자리 그대로 옮긴다(블록 가운데·블록 결 맞춤은 명령 쪽에서 한다). 꺼 뒀으면 다시 켠다. */
    void move(NpcPosition at);

    /** 자리는 그대로, 방향만. 준 각도 그대로 쓴다. */
    void turn(float yaw);

    /** 이 사람이 선 곳에 세울 수 없으면 그 까닭(설치가 막힌다). 된다면 null — 부지 관리인은 부지 월드에서만. */
    default String cannotPlace(ServerPlayer player) {
        return null;
    }

    /** 크기를 바꿀 수 있는 것. */
    interface Sized {

        double scale();

        /** 범위 밖이면 끝값으로. 실제로 쓴 값을 돌려준다. */
        double resize(double wanted);

        double minScale();

        double maxScale();

        /** {@code 원래대로} 가 돌아갈 크기. */
        double defaultScale();

        /** 크기 뒤 괄호에 붙일 말 — "너비 3칸", "높이 4.5칸". */
        String sizeNote(double scale);
    }

    /** 치워 둘 수 있는 것. 설치·원래대로 하면 다시 켜진다. */
    interface Removable {

        void remove();

        boolean isOff();
    }
}
