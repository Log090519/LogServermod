package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.cosmetic.ModParticles;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.SpecialEnchants;
import kr.servermod.name.NameStyles;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * 클라이언트에서만 도는 것들.
 *
 * <p>비눗방울 파티클 그리기, 시즌패스 등 날개, 머리 위 이름표의 칭호·이름 색, 겨울 창 꾸미기 리소스팩, 그리고 특별 인챈트 툴팁. 특별 인챈트를 진짜 인챈트로 등록하면서 바닐라가 이름만
 * 그리게 됐는데(바닐라는 인챈트 설명이라는 개념이 없다), 무슨 효과인지 알 방법이
 * 부여 화면의 목록밖에 없어서 툴팁에 설명 줄을 끼워 넣는다.
 */
public class ServerModClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {

        // 비눗방울 막대가 뿌리는 파티클을 어떻게 그릴지
        ParticleProviderRegistry.getInstance().register(ModParticles.SOAP_BUBBLE, SoapBubbleParticle.Provider::new);
        // 시즌패스 발도장 — 상점 발자국처럼 발목에서 피어오르는 발자국 그림(10-11). 크기는 반 너비(블록) — 하트쯤
        ParticleProviderRegistry.getInstance().register(ModParticles.FOOTPRINT_SNOW_BOOT,
                sprites -> new FootprintParticle.Provider(sprites, 0.2f));
        ParticleProviderRegistry.getInstance().register(ModParticles.FOOTPRINT_FOX_PAW,
                sprites -> new FootprintParticle.Provider(sprites, 0.15f));
        ParticleProviderRegistry.getInstance().register(ModParticles.FOOTPRINT_PENGUIN,
                sprites -> new FootprintParticle.Provider(sprites, 0.16f));
        ParticleProviderRegistry.getInstance().register(ModParticles.FOOTPRINT_REINDEER,
                sprites -> new FootprintParticle.Provider(sprites, 0.16f));

        // 시즌패스 등 날개 — 플레이어를 그릴 때 등에 얹는다. 누가 무슨 날개인지는 서버가 알려 준다
        ModelLayerRegistry.registerModelLayer(WingsModel.LAYER, WingsModel::createLayer);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new WingsLayer(avatar, context.getModelSet()));
            }
        });
        WingsClient.register();
        DevPreview.register();

        // 인벤토리 화면 레시피북 단추 옆의 시즌패스 · 발자국 부적 단추(우리 서버에서만)
        InventoryButtons.register();
        // 발자국 창 — 인벤토리의 발자국 단추를 누르면 서버가 연다(10-11)
        FootstepScreen.register();
        // 특별 마법 부여 창 — 보조 손 강화석으로 마법부여대를 누르면 서버가 연다(10-11)
        EnchantScreen.register();
        // 시즌패스 창(겨울 꾸미기 포함) — 인벤토리의 시즌패스 단추를 누르면 서버가 연다(10-11)
        SeasonPassScreen.register();
        // 귀환 주문서 · 떠돌이 상인 · 크리스마스 트리 창(10-12)
        ReturnScrollScreen.register();
        TraderScreen.register();
        // 선장 창 — 승선 · 하선(10-24)
        VoyageScreen.register();
        StoryScreen.register();
        // 이야기 물건 창 — 지도 · 일기장 우클릭(10-29)
        StoryBookScreen.register();
        // 이야기 대사 상자 — DDLC 같은 아래쪽 대화창(10-31)
        StoryDialogScreen.register();
        CutsceneScreen.register();
        // 채팅의 움직이는 시간 줄(10-24 — /선장 정보의 승선 마감)
        LiveChat.register();
        // 처음 들어오면 뜨는 튜토리얼 창(10-22)
        TutorialScreen.register();
        // 처음 들어오면 "튜토리얼 시작 / 건너뛰기"(11-04)
        TutorialOfferScreen.register();
        // 인벤토리 새 창(A안) · 갑옷 칸 옆 장식품 칸 눈 단추(10-23)
        InventoryLayout.register();
        GuiScaleDefault.register();
        TreeScreen.register();
        // 대결장 창(10-14)
        PvpScreen.register();
        // 인벤토리 화면 위에 내 잎(서버가 알려 준 값, 우리 서버에서만)
        CoinsHud.register();
        // 전용 상점 창 — 상점 주민을 누르면 서버가 연다(10-09, /칭호 는 10-11 부터 관리자만)
        ShopScreen.register();
        // 퀘스트 창 — 퀘스트 주민을 누르면 서버가 연다(10-10)
        QuestScreen.register();
        // 추가 강화 창 — 보조 손 망치로 모루를 누르면 서버가 연다(10-10)
        ReinforceScreen.register();

        // 창 꾸미기 — 바닐라 창 그림을 우리 창과 같은 잎 색으로 다시 칠하고(1.1.0) 눈·호랑가시·전구(tools/wintergui, 아이디어 3),
        // 인벤토리 새 창(A안)도 이 팩이 켜져 있을 때만(11-04 사용자 "인벤토리도 기본으로 되돌릴 수 있게" — 표시 그림
        // inventory/new_layout, InventoryLayout.enabled). 기본으로 켜지고 리소스팩 목록에서 끄면 바닐라 창 · 바닐라 인벤토리.
        // 서버 리소스팩과 달리 접속할 때 받기 창이 안 뜬다. 시즌 1(겨울)이 끝나면 겨울 장식 그림만 빼고 팩은 남길 것 —
        // 팩 등록을 지우면 인벤토리도 바닐라로 돌아간다
        FabricLoader.getInstance().getModContainer(ServerMod.MOD_ID).ifPresent(mod -> ResourceLoader.registerBuiltinPack(
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "winter_gui"), mod,
                Component.literal("Log Server 창 꾸미기"), PackActivationType.DEFAULT_ENABLED));
        // 겨울 핫바는 창 꾸미기와 따로 — 기본 꺼짐, 리소스팩 목록에서 켠 사람만(11-05 사용자 "그거만 따로 빼서 기본 미적용").
        // 켠 뒤에는 키 지정에서 고른 키로도 바로 켬/끔(10-23, 기본 키 없음)
        FabricLoader.getInstance().getModContainer(ServerMod.MOD_ID).ifPresent(mod -> ResourceLoader.registerBuiltinPack(
                Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "winter_hotbar"), mod,
                Component.literal("Log Server 겨울 핫바"), PackActivationType.NORMAL));
        WinterHotbar.register();

        // 머리 위 이름표에 칭호·이름 색. 서버가 탭 목록 이름으로 보내준 걸 그대로 쓴다
        // (서버에서 꾸미는 법은 NameStyleManager, 왜 탭 목록인지는 NameStyles 주석).
        NameStyles.setClientLookup(uuid -> {

            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection == null ? null : connection.getPlayerInfo(uuid);

            return info == null ? null : info.getTabListDisplayName();
        });

        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {

            for (SpecialEnchant enchant : SpecialEnchant.values()) {

                if (SpecialEnchants.levelOnStack(stack, enchant) <= 0) {
                    continue;
                }

                Component description = Component.literal("  " + enchant.description())
                        .withStyle(ChatFormatting.DARK_GRAY);

                int at = lineAfterEnchantName(lines, enchant.displayName());

                if (at < 0) {
                    lines.add(description);
                } else {
                    lines.add(at, description);
                }

                // 특별 인챈트는 한 번에 하나만 붙는다
                return;
            }
        });
    }

    /**
     * 인챈트 이름 줄 바로 다음 자리를 찾는다. 못 찾으면 -1.
     *
     * 툴팁은 이름 → 인챈트 목록 → 설명 순으로 쌓이는데 목록의 정확한 위치를 알 방법이
     * 없어서, 우리 인챈트 이름(앞에 ✦ 가 붙는다)이 들어간 줄을 직접 찾는다.
     */
    private static int lineAfterEnchantName(List<Component> lines, String displayName) {

        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).getString().contains(displayName)) {
                return i + 1;
            }
        }

        return -1;
    }
}
