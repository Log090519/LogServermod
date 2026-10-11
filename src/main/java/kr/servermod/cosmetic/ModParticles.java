package kr.servermod.cosmetic;

import kr.servermod.ServerMod;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/**
 * 모드가 추가하는 파티클.
 *
 * <p>서버는 "이 종류를 여기 뿌려라"만 보내고, 모양과 움직임은 클라이언트가 정한다. 그래서
 * 종류는 양쪽에 등록하고(여기, init 은 모드 초기화 첫머리에서 양쪽 다 부른다), 그리는 쪽은
 * 클라이언트에만 있다({@code kr.servermod.client.SoapBubbleParticle}).
 */
public final class ModParticles {

    /**
     * 비눗방울. 바닐라 bubble 은 물 밖에 나오면 그 틱에 지워져서(BubbleParticle.tick 이 물인지
     * 확인한다) 공중에 띄울 수가 없었다. 같은 그림으로 공중을 떠다니는 파티클을 따로 만들었다.
     */
    public static final SimpleParticleType SOAP_BUBBLE = Registry.register(
            BuiltInRegistries.PARTICLE_TYPE,
            Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "soap_bubble"),
            FabricParticleTypes.simple());

    /**
     * 시즌패스 발도장 — 상점 발자국처럼 발목에서 피어오르는 발자국 그림(10-11 사용자: 먼지 알갱이 발도장이 "퀄리티가
     * 개판", "상점에서 쓸 수 있는 거처럼"). 종류마다 그림이 달라 넷이다. 서버는 수를 0 으로 보내 y 속도 부호로 왼발을
     * 알린다({@code WinterFootstep#stamp}), 그리는 쪽은 {@code kr.servermod.client.FootprintParticle}.
     */
    public static final SimpleParticleType FOOTPRINT_SNOW_BOOT = footprint("snow_boot");
    public static final SimpleParticleType FOOTPRINT_FOX_PAW = footprint("fox_paw");
    public static final SimpleParticleType FOOTPRINT_PENGUIN = footprint("penguin");
    public static final SimpleParticleType FOOTPRINT_REINDEER = footprint("reindeer");

    private ModParticles() {
    }

    private static SimpleParticleType footprint(String id) {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE,
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "footprint_" + id), FabricParticleTypes.simple());
    }

    /** 정적 필드 초기화를 강제해 등록을 일으킨다. */
    public static void init() {
    }
}
