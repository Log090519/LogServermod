package kr.servermod.dev;

import kr.servermod.ConfigDefaults;
import kr.servermod.ServerMod;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.npc.NpcConfig;
import kr.servermod.npc.NpcPosition;
import kr.servermod.npc.NpcType;
import kr.servermod.npc.PlaceConfig;
import kr.servermod.quest.Quest;
import kr.servermod.quest.QuestCatalog;
import kr.servermod.quest.QuestConfig;
import kr.servermod.reinforce.ReinforceConfig;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * /selftest config — 진짜 서버의 설정 파일이 깨졌을 때(손으로 고치다 쉼표 하나 빠짐 · 반쯤 쓰다 꺼짐) 서버가 뜨고, 기본값으로 돌고,
 * <b>깨진 파일을 덮어쓰지 않는지</b>(운영자가 고치던 것을 잃지 않게) — 10-22 "테스트를 최대한 엄격하게". 이상한 값 하나는 그 칸만
 * 버리고 나머지는 읽는지도 본다.
 *
 * <p>개발 서버의 config 파일을 잠깐 바꿨다가 <b>반드시 원래대로 돌려놓는다</b>(없던 파일이면 지운다). 이미 돌고 있는 기능은
 * 켤 때 읽은 값을 그대로 쓰므로 시험 중에도 영향이 없다.
 */
final class ConfigRobustnessTest {

    private static final String BROKEN = "{ \"buy\": { \"minecraft:glass\": 4, ";   // 반쯤 쓰다 끊긴 파일

    private ConfigRobustnessTest() {
    }

    static int run(CommandSourceStack source) {

        Report report = new Report(source);
        Path dir = FabricLoader.getInstance().getConfigDir();

        // ---- 상점 ----
        Path shop = dir.resolve(ServerMod.MOD_ID + "-shop.json");
        withFile(report, shop, BROKEN, () -> {
            ShopConfig loaded = ShopConfig.load();
            report.check("상점 설정이 깨지면 기본값(강화 망치 " + loaded.buyPrice(ModItems.REINFORCE_HAMMER) + " · 밀 "
                            + loaded.sellPrice(Items.WHEAT) + " · 밀 제값 " + loaded.quota(Items.WHEAT) + ")",
                    loaded.buyPrice(ModItems.REINFORCE_HAMMER) == ShopCatalog.defaultBuyPrices().get(ModItems.REINFORCE_HAMMER)
                            && loaded.sellPrice(Items.WHEAT) == ShopCatalog.defaultSellPrices().get(Items.WHEAT)
                            && loaded.quota(Items.WHEAT) == ShopCatalog.defaultQuotas().get(Items.WHEAT));
            report.check("깨진 상점 설정 파일은 덮어쓰지 않는다(고치던 것을 잃지 않게)", read(shop).equals(BROKEN));
            return null;
        });
        // 판 번호는 지금 기본값 판과 같게 — 옛 판이면 로더가 (맞게) 기본값으로 다시 써서 "그 칸만 버림"을 못 본다
        withFile(report, shop, "{\"" + ConfigDefaults.KEY + "\": " + ShopConfig.DEFAULTS_VERSION
                + ", \"buy\": {\"log_servermod:reinforce_hammer\": \"많이\", \"minecraft:glass\": 7}}", () -> {
            ShopConfig loaded = ShopConfig.load();
            report.check("상점: 이상한 값(\"많이\")은 그 칸만 버리고 기본값(" + loaded.buyPrice(ModItems.REINFORCE_HAMMER)
                            + "), 옆 칸 유리 7 은 읽음(" + loaded.buyPrice(Items.GLASS) + ")",
                    loaded.buyPrice(ModItems.REINFORCE_HAMMER) == ShopCatalog.defaultBuyPrices().get(ModItems.REINFORCE_HAMMER)
                            && loaded.buyPrice(Items.GLASS) == 7);
            return null;
        });

        // ---- 퀘스트 ----
        Path quests = dir.resolve(ServerMod.MOD_ID + "-quests.json");
        withFile(report, quests, BROKEN, () -> {
            List<Quest> loaded = QuestConfig.load();
            report.check("퀘스트 설정이 깨지면 기본 퀘스트 " + loaded.size() + "개", loaded.size() == QuestCatalog.defaults().size());
            report.check("깨진 퀘스트 설정 파일은 덮어쓰지 않는다", read(quests).equals(BROKEN));
            return null;
        });

        // ---- 추가 강화 ----
        Path reinforce = dir.resolve(ServerMod.MOD_ID + "-reinforce.json");
        withFile(report, reinforce, BROKEN, () -> {
            ReinforceConfig loaded = ReinforceConfig.load();
            report.check("추가 강화 설정이 깨지면 기본값(첫 단계 " + loaded.step(0) + " · 마법 " + loaded.maxLevels().size() + "종)",
                    loaded.step(0).equals(new ReinforceConfig.Step(1, 30, 60)) && loaded.maxLevels().size() == 10);
            report.check("깨진 추가 강화 설정 파일은 덮어쓰지 않는다", read(reinforce).equals(BROKEN));
            return null;
        });
        withFile(report, reinforce, "{\"" + ConfigDefaults.KEY + "\": " + ReinforceConfig.DEFAULTS_VERSION
                + ", \"steps\": [{\"hammers\": 1, \"levels\": 30, \"chance\": 150},"
                + " {\"hammers\": 3, \"levels\": 35, \"chance\": 35}], \"max_levels\": {\"minecraft:efficiency\": 7}}", () -> {
            ReinforceConfig loaded = ReinforceConfig.load();
            report.check("추가 강화: 성공률 150% 단계는 버리고 정상 단계만(첫 단계 " + loaded.step(0) + " · 허용 "
                            + loaded.maxLevels() + ")",
                    loaded.step(0).equals(new ReinforceConfig.Step(3, 35, 35))
                            && loaded.maxLevels().equals(Map.of("minecraft:efficiency", 7)));
            return null;
        });

        // ---- 주민 · 자리 ----
        Path npc = NpcConfig.path();
        withFile(report, npc, BROKEN, () -> {
            Map<NpcType, NpcPosition> loaded = NpcConfig.load();
            report.check("주민 자리 설정이 깨져도 서버가 뜬다(읽은 자리 " + loaded.size() + "곳)", loaded != null);
            return null;
        });
        Path places = dir.resolve(ServerMod.MOD_ID + "-places.json");
        withFile(report, places, BROKEN, () -> {
            double number = PlaceConfig.number("leaf_board_scale", 0.61);
            report.check("세우는 것 자리 설정이 깨지면 숫자는 기본값(" + number + ")", number == 0.61);
            return null;
        });

        return report.finish("설정 파일 깨짐");
    }

    /** 이 내용으로 잠깐 바꿔 두고 시험한 뒤 원래대로(없던 파일이면 지운다). */
    private static void withFile(Report report, Path path, String content, Supplier<Void> test) {
        byte[] original = null;
        long started = System.currentTimeMillis() - 1000;
        try {
            if (Files.exists(path)) {
                original = Files.readAllBytes(path);
            }
            Files.writeString(path, content, StandardCharsets.UTF_8);
            test.get();
        } catch (IOException | RuntimeException e) {
            report.check(path.getFileName() + " 시험이 멈춤 — " + e, false);
        } finally {
            // 로더가 옛 판으로 보고 남긴 백업(이름.old-날짜) 중 시험 동안 생긴 것은 지운다 — 시험 찌꺼기
            try (var siblings = Files.list(path.getParent())) {
                siblings.filter(p -> p.getFileName().toString().startsWith(path.getFileName() + ".old-"))
                        .filter(p -> {
                            try {
                                return Files.getLastModifiedTime(p).toMillis() >= started;
                            } catch (IOException e) {
                                return false;
                            }
                        })
                        .forEach(p -> {
                            try {
                                Files.deleteIfExists(p);
                            } catch (IOException ignored) {
                                // 지우지 못해도 시험 결과와는 상관없다
                            }
                        });
            } catch (IOException ignored) {
                // 폴더를 못 읽어도 시험 결과와는 상관없다
            }
            try {
                if (original != null) {
                    Files.write(path, original);
                } else {
                    Files.deleteIfExists(path);
                }
            } catch (IOException e) {
                report.check(path.getFileName() + " 을 원래대로 못 돌려놓음 — " + e, false);
            }
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }
}
