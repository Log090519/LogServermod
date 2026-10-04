package kr.servermod.pass;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/** 시즌패스(겨울) 효과 하나 — 발자국 · 오라 · 입장 연출이 같은 모양으로 창에 놓인다. */
public interface WinterCosmetic {

    /** DB 에 저장되는 이름. 배포한 뒤로는 바꾸지 말 것. */
    String id();

    String displayName();

    Item icon();

    /** 설정 창에서 골랐을 때 바로 보여주는 한 번. */
    void preview(ServerLevel level, Vec3 feet);
}
