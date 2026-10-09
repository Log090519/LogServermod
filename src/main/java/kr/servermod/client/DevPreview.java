package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.ranking.RankingBoard;
import kr.servermod.enchant.ModItems;
import kr.servermod.event.ChristmasTree;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.npc.NpcPosition;
import kr.servermod.pass.SnowmanWand;
import kr.servermod.pass.WinterWings;
import kr.servermod.shop.SellActionPayload;
import kr.servermod.shop.SellLedger;
import kr.servermod.shop.SellScreenPayload;
import kr.servermod.shop.ShopCatalog;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 개발용 — 꾸미기가 실제로 어떻게 보이는지 사람 손 없이 찍어 본다.
 *
 * <pre>
 * JAVA_TOOL_OPTIONS=-Dservermod.preview=wings ./gradlew runClient --args="--quickPlaySingleplayer wingtest"
 * </pre>
 *
 * <ul>
 *   <li>{@code wings} — 날개 넷을 차례로 달고 3인칭 뒷모습·앞모습({@code wings_<id>_back/front.png})</li>
 *   <li>{@code held} — 하늘 위 눈 발판으로 옮겨 손에 드는 것 셋을 앞·뒤·1인칭·왼손으로, 눈사람 지팡이로 돌 위에
 *       눈사람을 세워 솟은 모습·녹는 모습, 눈 위에 세워 안 녹는 모습, 마지막에 가방 화면
 *       ({@code held_*.png}, {@code snowman_*.png}), 생존 인벤토리의 시즌패스 단추와 레시피북을 연 모습({@code pass_button*.png})</li>
 *   <li>{@code board} — C자 받침대에 끼운 잎 순위판(예시 10명)을 앞·비스듬히({@code board_front/side.png})</li>
 *   <li>{@code tree} — 크리스마스 트리 0~5단계 정면, 5단계 비스듬히·가까이·밤({@code tree_*.png})</li>
 *   <li>{@code head} — 머리 장식 넷을 마네킹 넷에 씌워 한 줄로, 하나씩 앞·옆·뒤·비스듬히, 밤(빛나는 왕관·코),
 *       내 머리에 쓴 3인칭, 가방 아이콘({@code head_*.png})</li>
 *   <li>{@code gui} — 겨울 창 꾸미기: 핫바, 6줄·3줄 상자, 화로, 제작대, 인벤토리(위에 내 잎 칸)({@code gui_*.png})</li>
 *   <li>{@code shop} — 전용 판매 창: 농작물·줄에 마우스·수량 고르기·어류·요리(스크롤)·광물(잎 들어옴)({@code shop_*.png})</li>
 *   <li>{@code shoplive} — 개발 서버에 접속해 진짜로 판다: 서버가 창을 열면({@code /selftest sellopen}) 당근 1개 → 전부 →
 *       "상점 처음으로"를 누르고 잎·가진 수가 창에 보인 값대로 바뀌는지 로그 {@code [shoplive]} 에({@code live_*.png})</li>
 * </ul>
 *
 * 스크린샷은 {@code run/screenshots/} 에 쌓이고, 다 찍으면 게임을 끈다. 혼자 하는 월드라 서버 기능(날개 알림·
 * 지팡이)은 꺼져 있다 — 날개는 {@link WingsClient#of} 가 여기 값을 대신 쓰고, 눈사람은 여기서 직접 세운다.
 * 이 속성이 없으면(평소) 아무 일도 없다.
 */
final class DevPreview {

    static final String MODE = System.getProperty("servermod.preview");

    /** 지금 모두에게 씌울 날개 id. 날개 미리보기 중이 아니면 null. */
    static String wings;

    /** 한 장면: 시작할 때 할 일, 길이, {@code shotAt} 틱째에 찍을 파일(없으면 안 찍음). */
    private record Step(int ticks, CameraType camera, float pitch, String shot, int shotAt, Consumer<Minecraft> start) {

        /** 보통은 끝나기 10틱 전에 찍는다 — 보간·애니메이션이 자리 잡을 시간. */
        Step(int ticks, CameraType camera, float pitch, String shot, Consumer<Minecraft> start) {
            this(ticks, camera, pitch, shot, ticks - 10, start);
        }
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static final SnowmanWand SNOWMEN = new SnowmanWand();

    private static int step;
    private static int ticks;

    private DevPreview() {
    }

    static void register() {

        if (MODE == null) {
            return;
        }

        if (MODE.equals("wings")) {
            wingSteps();
        } else if (MODE.equals("board")) {
            boardSteps();
        } else if (MODE.equals("boards")) {
            boardsSteps();
        } else if (MODE.equals("tree")) {
            treeSteps();
        } else if (MODE.equals("head")) {
            headSteps();
        } else if (MODE.equals("gui")) {
            guiSteps();
        } else if (MODE.equals("shop")) {
            shopSteps();
        } else if (MODE.equals("shoplive")) {
            // 진짜 서버에 접속해 누르는 시험 — 장면 목록 대신 따로 돈다
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::shopLive);
            return;
        } else if (MODE.equals("held")) {
            heldSteps();
            // 진짜 서버처럼 등록한다 — 안 그러면 지난 미리보기가 남긴 눈사람이 월드에 저장된 채 다시 나와
            // 새 눈사람과 겹쳐 찍힌다(10-05, 떨어진 눈사람 위에 옛 눈사람이 떠 있는 것처럼 보였다)
            SNOWMEN.register();
            ServerTickEvents.END_SERVER_TICK.register(server -> SNOWMEN.tick());
        }

        ClientTickEvents.END_CLIENT_TICK.register(DevPreview::tick);
    }

    private static void tick(Minecraft minecraft) {

        if (minecraft.player == null || minecraft.level == null) {
            return;
        }

        // 튜토리얼 안내(WASD) 말풍선이 사진을 가린다
        minecraft.getTutorial().setStep(TutorialSteps.NONE);
        minecraft.gui.toastManager().clear();

        if (step >= STEPS.size()) {
            wings = null;
            minecraft.stop();
            return;
        }

        Step now = STEPS.get(step);

        if (ticks == 0 && now.start() != null) {
            now.start().accept(minecraft);
        }

        minecraft.options.setCameraType(now.camera());
        minecraft.player.setXRot(now.pitch());

        if (now.shot() != null && ticks == now.shotAt()) {
            Screenshot.grab(minecraft.gameDirectory, now.shot(), minecraft.gameRenderer.mainRenderTarget(), 1,
                    message -> {
                    });
        }

        if (++ticks >= now.ticks()) {
            ticks = 0;
            step++;
        }
    }

    // =========================
    // 날개
    // =========================

    private static void wingSteps() {
        for (WinterWings each : WinterWings.values()) {
            // 시선은 수평으로 — 내려다보면 날개가 판 옆면만 보인다
            STEPS.add(new Step(40, CameraType.THIRD_PERSON_BACK, 0, "wings_" + each.id() + "_back.png",
                    minecraft -> wings = each.id()));
            STEPS.add(new Step(40, CameraType.THIRD_PERSON_FRONT, 0, "wings_" + each.id() + "_front.png", null));
        }
    }

    // =========================
    // 손에 드는 것
    // =========================

    private static void heldSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        Item[] items = {ModItems.CANDY_CANE, ModItems.SNOWFLAKE_PINWHEEL, ModItems.SNOWMAN_WAND};
        String[] names = {"candy_cane", "snowflake_pinwheel", "snowman_wand"};

        for (int i = 0; i < items.length; i++) {
            Item item = items[i];
            STEPS.add(new Step(40, CameraType.THIRD_PERSON_FRONT, 0, "held_" + names[i] + "_front.png",
                    minecraft -> onServer(minecraft, player -> {
                        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    })));
            STEPS.add(new Step(30, CameraType.THIRD_PERSON_BACK, 0, "held_" + names[i] + "_back.png", null));
            STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "held_" + names[i] + "_first.png", null));
            // 왼손 — 오른손의 거울상이어야 한다(10-05 왼손 바람개비가 화면 가운데를 가렸다)
            STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "held_" + names[i] + "_offhand.png",
                    minecraft -> onServer(minecraft, player -> {
                        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item));
                    })));
        }

        // 눈사람: 앞(남쪽) 2칸 돌 바닥을 내려다보고(서버가 시선을 받을 시간) → 세운다 → 고개를 들어 본다 → 녹을 때까지
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 39, null, minecraft -> onServer(minecraft, player -> {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.SNOWMAN_WAND));
        })));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 39, null,
                minecraft -> onServer(minecraft, SNOWMEN::summon)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 20, "snowman_grown.png", null));
        STEPS.add(new Step(40, CameraType.THIRD_PERSON_FRONT, 10, "snowman_side.png", null));
        // 세운 지 200틱에 다 녹는다(녹기 시작 184) — 192 쯤 한 장
        STEPS.add(new Step(97, CameraType.FIRST_PERSON, 20, null, null));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 20, "snowman_melting.png", null));

        // 눈 위(서쪽 2칸, 눈 블록) — 같은 200틱이 지나도 서 있어야 한다
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 39, null, minecraft -> minecraft.player.setYRot(90)));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 39, null,
                minecraft -> onServer(minecraft, SNOWMEN::summon)));
        STEPS.add(new Step(230, CameraType.FIRST_PERSON, 20, "snowman_on_snow.png", null));

        // 떨어지기: 그 눈사람 둘레를 3칸 깊이 구덩이로 파고(바닥 돌) 눈사람 밑 눈 블록만 남긴 뒤, 그것마저 치운다.
        // 공중에 뜨지 않고 떨어져, 돌에 닿으면 찌그러져야 한다(10-05 사용자)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 60, null, minecraft -> onServer(minecraft, player -> {
            BlockPos center = player.blockPosition().below();
            for (int dx = -3; dx <= -1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx != -2 || dz != 0) {
                        player.level().setBlockAndUpdate(center.offset(dx, 0, dz), Blocks.AIR.defaultBlockState());
                    }
                    player.level().setBlockAndUpdate(center.offset(dx, -1, dz), Blocks.AIR.defaultBlockState());
                    player.level().setBlockAndUpdate(center.offset(dx, -2, dz), Blocks.AIR.defaultBlockState());
                    player.level().setBlockAndUpdate(center.offset(dx, -3, dz), Blocks.STONE.defaultBlockState());
                }
            }
        })));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 60, "snowman_pit.png", null));
        STEPS.add(new Step(6, CameraType.FIRST_PERSON, 60, "snowman_falling.png", 5, minecraft -> onServer(minecraft,
                player -> player.level().setBlockAndUpdate(player.blockPosition().below().offset(-2, 0, 0),
                        Blocks.AIR.defaultBlockState()))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 60, "snowman_squashed.png", 8, null));

        // 시즌패스 단추 — 생존 인벤토리에서(창작 모드면 창작 화면으로 바뀌어 레시피북 단추가 없다).
        // 레시피북을 열어 인벤토리가 옆으로 밀려도 단추가 따라붙는지까지
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            var server = player.level().getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    "gamemode survival " + player.getName().getString());
        })));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_button.png",
                minecraft -> minecraft.gui.setScreen(new InventoryScreen(minecraft.player))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_button_book.png", minecraft -> {
            for (AbstractWidget widget : Screens.getWidgets(minecraft.gui.screen())) {
                if (widget instanceof ImageButton recipeBook) {
                    recipeBook.onPress(new MouseButtonEvent(recipeBook.getX(), recipeBook.getY(), new MouseButtonInfo(0, 0)));
                    break;
                }
            }
        }));

        // 가방 화면 — 칸에 놓인 아이콘
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "held_gui.png", minecraft -> {
            onServer(minecraft, player -> {
                for (int i = 0; i < items.length; i++) {
                    player.getInventory().setItem(i, new ItemStack(items[i]));
                }
            });
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));
    }

    // =========================
    // 잎 순위판
    // =========================

    private static RankingBoard.Board board;

    private static void boardSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        // 앞(남쪽) 5칸에 이쪽(북쪽, 방향 180)을 보게 세운다 — 지난 미리보기가 남긴 것은 먼저 치운다. 화면 아래 칸·하트는 숨긴다
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, -10, "board_front.png", minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> spawnSampleBoard(player, RankingBoard.LEAF));
        }));

        // 왼쪽 앞에서 비스듬히 — 옆에서 본 C 자와 글자가 받침대 안에 들어앉았는지
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, -8, "board_side.png", minecraft -> {
            onServer(minecraft, player -> player.teleportTo(player.getX() - 4, player.getY(), player.getZ() + 1));
            minecraft.player.setYRot(-45);
        }));

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                if (board != null) {
                    board.text().discard();
                    board.stand().discard();
                }
            });
        }));
    }

    /** 순위판 넷(잎 · 시즌 랭킹 셋, 10-08)을 하나씩 앞에 세워 찍는다 — 모양은 같고 제목·색·단위만 다르다. */
    private static void boardsSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        for (RankingBoard.Kind kind : List.of(RankingBoard.LEAF, RankingBoard.QUESTS, RankingBoard.ADVANCEMENTS,
                RankingBoard.DONATIONS)) {
            STEPS.add(new Step(40, CameraType.FIRST_PERSON, -10, "boards_" + kind.key() + ".png", minecraft -> {
                hideHud(minecraft, true);
                onServer(minecraft, player -> spawnSampleBoard(player, kind));
            }));
        }

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                if (board != null) {
                    board.text().discard();
                    board.stand().discard();
                }
            });
        }));
    }

    // =========================
    // 크리스마스 트리
    // =========================

    private static Display.ItemDisplay tree;
    /** 발판 가운데(buildStage 가 옮긴 자리). 카메라는 여기서부터 발판(가로 -4~4, 앞뒤 -4~6) 안에서만 움직인다. */
    private static double stageX;
    private static double stageY;
    private static double stageZ;

    private static void treeSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            // 지난 촬영에서 발판 밖으로 떨어져 죽은 채 저장됐으면 사진이 전부 사망 화면이다(10-07) — 살리고 창작으로
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            onServer(minecraft, player -> {
                var server = player.level().getServer();
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "gamemode creative " + player.getName().getString());
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        // 앞(남쪽) 5칸에 이쪽(북쪽, 방향 180)을 보게 세우고, 뒤로 3칸 물러나 8칸에서 본다
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, -6, null, minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                ServerLevel level = player.level();
                level.getEntitiesOfClass(Display.class, player.getBoundingBox().inflate(48),
                        each -> each.entityTags().contains(ChristmasTree.TAG)).forEach(Entity::discard);
                stageX = player.getX();
                stageY = player.getY();
                stageZ = player.getZ();
                tree = ChristmasTree.spawnTree(level, new NpcPosition(stageX, stageY, stageZ + 5, 180),
                        ChristmasTree.DEFAULT_SCALE, 0);
                player.teleportTo(stageX, stageY, stageZ - 3);
            });
            minecraft.player.setYRot(0);
        }));

        for (int stage = 0; stage < ChristmasTree.STAGES.length; stage++) {
            int shown = stage;
            STEPS.add(new Step(30, CameraType.FIRST_PERSON, -6, "tree_" + stage + ".png", minecraft -> onServer(minecraft,
                    player -> ((ItemDisplayAccessor) tree).servermod$setItemStack(ChristmasTree.model(shown)))));
        }

        // 왼쪽 앞(발판 끝)에서 비스듬히 — 12갈래 가지와 구슬 줄
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, -8, "tree_side.png", minecraft -> {
            onServer(minecraft, player -> player.teleportTo(stageX - 4, stageY, stageZ));
            minecraft.player.setYRot(-38.7F);
        }));

        // 가까이(4칸) 올려다보기 — 장식 하나하나
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, -22, "tree_close.png", minecraft -> {
            onServer(minecraft, player -> player.teleportTo(stageX, stageY, stageZ + 1));
            minecraft.player.setYRot(0);
        }));

        // 밤 — 전구와 별이 스스로 빛나는지
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, -6, "tree_night.png", minecraft -> onServer(minecraft, player -> {
            player.teleportTo(stageX, stageY, stageZ - 3);
            var server = player.level().getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    "time set midnight");
        })));

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                if (tree != null) {
                    tree.discard();
                }
                player.teleportTo(stageX, stageY, stageZ);
                var server = player.level().getServer();
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "time set noon");
            });
        }));
    }

    // =========================
    // 머리 장식
    // =========================

    private static final String PREVIEW_TAG = "log_servermod_preview";
    private static final Item[] HEADS = {ModItems.SANTA_HAT, ModItems.POMPOM_BEANIE, ModItems.REINDEER_HEADBAND,
            ModItems.SNOWFLAKE_CROWN};
    private static final String[] HEAD_NAMES = {"santa_hat", "pompom_beanie", "reindeer_headband", "snowflake_crown"};
    /** 마네킹 사이 간격(칸) — 발판 가로 -4~4 안에 넷. */
    private static final double HEAD_GAP = 1.6;
    /** 마네킹 줄은 발판 가운데에서 앞(남쪽) 3칸. */
    private static final double HEAD_ROW = 3;

    private static double headX(int index) {
        return stageX + (index - (HEADS.length - 1) / 2.0) * HEAD_GAP;
    }

    private static void headSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            onServer(minecraft, player -> command(player, "gamemode creative " + player.getName().getString()));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        // 앞 3칸에 마네킹 넷 — 이쪽(북쪽)을 보게, 하나씩 머리 장식을 씌운다
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 8, "head_row.png", minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                ServerLevel level = player.level();
                level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(48),
                        each -> each.entityTags().contains(PREVIEW_TAG)).forEach(Entity::discard);
                stageX = player.getX();
                stageY = player.getY();
                stageZ = player.getZ();
                for (int i = 0; i < HEADS.length; i++) {
                    Mannequin mannequin = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
                    mannequin.snapTo(headX(i), stageY, stageZ + HEAD_ROW, 180, 0);
                    mannequin.setYHeadRot(180);
                    mannequin.setYBodyRot(180);
                    mannequin.setItemSlot(EquipmentSlot.HEAD, new ItemStack(HEADS[i]));
                    mannequin.addTag(PREVIEW_TAG);
                    level.addFreshEntity(mannequin);
                }
                player.teleportTo(stageX, stageY, stageZ - 1);
            });
            minecraft.player.setYRot(0);
        }));

        // 하나씩 가까이 — 앞(1.5칸), 왼쪽 옆, 뒤, 왼쪽 앞 비스듬히. 눈높이가 마네킹 머리보다 조금 낮아 살짝 올려다본다
        for (int i = 0; i < HEADS.length; i++) {
            int index = i;
            String name = HEAD_NAMES[i];
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, -6, "head_" + name + "_front.png",
                    minecraft -> lookAt(minecraft, headX(index), stageZ + HEAD_ROW - 1.5, 0)));
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, -6, "head_" + name + "_side.png",
                    minecraft -> lookAt(minecraft, headX(index) - 1.5, stageZ + HEAD_ROW, -90)));
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, -6, "head_" + name + "_back.png",
                    minecraft -> lookAt(minecraft, headX(index), stageZ + HEAD_ROW + 1.5, 180)));
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 12, "head_" + name + "_angle.png",
                    minecraft -> lookAt(minecraft, headX(index) - 1.1, stageZ + HEAD_ROW - 1.1, -45)));
        }

        // 밤 — 눈꽃 왕관과 루돌프 코가 스스로 빛나는지
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 4, "head_night.png", minecraft -> {
            lookAt(minecraft, stageX, stageZ - 0.5, 0);
            onServer(minecraft, player -> command(player, "time set midnight"));
        }));

        // 내 머리에 쓴 모습(3인칭 앞) — 진짜 플레이어 모델
        for (int i = 0; i < HEADS.length; i++) {
            Item head = HEADS[i];
            STEPS.add(new Step(30, CameraType.THIRD_PERSON_FRONT, 0, "head_" + HEAD_NAMES[i] + "_worn.png", minecraft -> {
                lookAt(minecraft, stageX, stageZ - 2, 180);
                onServer(minecraft, player -> {
                    command(player, "time set noon");
                    player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(head));
                });
            }));
        }

        // 가방 화면 — 칸에 놓인 아이콘(생존이어야 생존 인벤토리가 뜬다)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode survival " + player.getName().getString());
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            for (int i = 0; i < HEADS.length; i++) {
                player.getInventory().setItem(i, new ItemStack(HEADS[i]));
            }
        })));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "head_gui.png",
                minecraft -> minecraft.gui.setScreen(new InventoryScreen(minecraft.player))));

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(48),
                        each -> each.entityTags().contains(PREVIEW_TAG)).forEach(Entity::discard);
                for (int i = 0; i < HEADS.length; i++) {
                    player.getInventory().setItem(i, ItemStack.EMPTY);
                }
                player.teleportTo(stageX, stageY, stageZ);
                command(player, "gamemode creative " + player.getName().getString());
            });
        }));
    }

    // =========================
    // 겨울 창 꾸미기
    // =========================

    private static void guiSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            // 인벤토리 위 내 잎 — 혼자 월드엔 서버가 안 알려 줘서 직접
            CoinsHud.preview(14_000);
            onServer(minecraft, player -> {
                command(player, "gamemode survival " + player.getName().getString());
                Item[] hotbar = {Items.DIAMOND_SWORD, Items.IRON_PICKAXE, ModItems.CANDY_CANE, Items.BREAD,
                        Items.TORCH, ModItems.SANTA_HAT, Items.OAK_LOG, Items.COOKED_BEEF, Items.SNOWBALL};
                for (int i = 0; i < hotbar.length; i++) {
                    player.getInventory().setItem(i, new ItemStack(hotbar[i], i == 4 || i == 6 ? 32 : 1));
                }
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 10, "gui_hud.png", null));

        // 서버 창은 거의 다 6줄 상자 — 칸을 조금 채워 실제처럼
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_chest6.png", minecraft -> onServer(minecraft, player -> {
            SimpleContainer box = new SimpleContainer(54);
            Item[] sample = {Items.SNOWBALL, Items.SPRUCE_SAPLING, Items.CAKE, Items.GOLD_INGOT, Items.EMERALD,
                    ModItems.SNOWFLAKE_CROWN, ModItems.POMPOM_BEANIE, ModItems.SNOWMAN_WAND};
            for (int i = 0; i < sample.length; i++) {
                box.setItem(10 + i, new ItemStack(sample[i]));
            }
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.sixRows(id, inventory, box),
                    Component.literal("겨울 꾸미기")));
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_chest3.png", minecraft -> onServer(minecraft,
                player -> player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory), Component.literal("상자"))))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_furnace.png", minecraft -> onServer(minecraft,
                player -> player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new FurnaceMenu(id, inventory), Component.literal("화로"))))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_crafting.png", minecraft -> onServer(minecraft,
                player -> player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CraftingMenu(id, inventory), Component.literal("제작"))))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_inventory.png", minecraft -> {
            minecraft.player.closeContainer();
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> {
                for (int i = 0; i < 9; i++) {
                    player.getInventory().setItem(i, ItemStack.EMPTY);
                }
                command(player, "gamemode creative " + player.getName().getString());
            });
        }));
    }

    /** 발판 위 그 자리로 옮겨 그쪽을 본다(바닐라 방향 각도 — 0 이 남쪽). */
    private static void lookAt(Minecraft minecraft, double x, double z, float yaw) {
        onServer(minecraft, player -> player.teleportTo(x, stageY, z));
        minecraft.player.setYRot(yaw);
    }

    private static void command(ServerPlayer player, String command) {
        var server = player.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }

    /** F1 처럼 화면 아래 칸·하트를 숨긴다(26.x 는 옵션이 아니라 Hud 가 들고 있다). */
    private static void hideHud(Minecraft minecraft, boolean hide) {
        if (minecraft.gui.hud.isHidden() != hide) {
            minecraft.gui.hud.toggle();
        }
    }

    private static void spawnSampleBoard(ServerPlayer player, RankingBoard.Kind kind) {

        ServerLevel level = player.level();
        List<RankingBoard.Kind> kinds = List.of(RankingBoard.LEAF, RankingBoard.QUESTS, RankingBoard.ADVANCEMENTS,
                RankingBoard.DONATIONS);
        level.getEntitiesOfClass(Display.class, player.getBoundingBox().inflate(48),
                each -> kinds.stream().anyMatch(any -> each.entityTags().contains(any.tag())
                        || each.entityTags().contains(any.standTag())))
                .forEach(Entity::discard);

        String[] names = {"Sunny_Farmer", "Steve", "BlockBuilder", "Alex", "LongestName_1234",
                "Moonlight99", "Kim", "Pickaxe_Pro", "Tomato_King", "Leafy"};
        long[] amounts = kind == RankingBoard.QUESTS ? new long[]{87, 64, 51, 40, 33, 25, 18, 12, 7, 3}
                : kind == RankingBoard.ADVANCEMENTS ? new long[]{92, 77, 63, 55, 41, 38, 26, 19, 11, 6}
                : kind == RankingBoard.DONATIONS
                ? new long[]{520_000, 310_000, 150_000, 98_000, 60_000, 41_000, 20_000, 12_000, 5_000, 1_000}
                : new long[]{1_284_500, 903_120, 512_000, 288_340, 150_000, 98_760, 41_200, 12_850, 7_300, 3_200};
        List<RankingBoard.Row> sample = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            sample.add(new RankingBoard.Row(UUID.randomUUID(), names[i], amounts[i]));
        }
        board = RankingBoard.spawnAt(level, kind,
                new NpcPosition(player.getX(), player.getY(), player.getZ() + 3, 180),
                RankingBoard.DEFAULT_SCALE, RankingBoard.render(kind, sample));
    }

    /** 하늘(지금 자리 위 y 200)에 눈 발판을 깔고 옮긴다 — 뒤가 하늘이라 사진이 깔끔하다. */
    private static void buildStage(Minecraft minecraft) {
        onServer(minecraft, player -> {
            ServerLevel level = player.level();
            BlockPos center = BlockPos.containing(player.getX(), 200, player.getZ());
            for (int dx = -4; dx <= 4; dx++) {
                for (int dz = -4; dz <= 6; dz++) {
                    level.setBlockAndUpdate(center.offset(dx, 0, dz), Blocks.SNOW_BLOCK.defaultBlockState());
                    for (int dy = 1; dy <= 4; dy++) {
                        level.setBlockAndUpdate(center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            // 남쪽 2칸만 돌 — 거기 세운 눈사람은 녹고, 나머지(눈)에 세운 건 안 녹는다
            level.setBlockAndUpdate(center.offset(0, 0, 2), Blocks.STONE.defaultBlockState());
            player.teleportTo(center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5);
            player.setYRot(0);
            player.setYHeadRot(0);
            // 해 질 녘이면 색이 어둡게 찍힌다
            var server = level.getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    "time set noon");
        });
        minecraft.player.setYRot(0);
    }

    // =========================
    // 전용 판매 창
    // =========================

    /**
     * 혼자 월드라 서버가 창 내용을 안 보내 준다 — 기본 값표로 예시를 만들어 창을 직접 연다.
     * 책갈피·줄·바깥 누르기는 진짜 {@code mouseClicked} 로 해서 누르기 처리도 같이 본다.
     */
    private static void shopSteps() {

        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "shop_crops.png", minecraft -> {
            onServer(minecraft, player -> command(player, "time set noon"));
            minecraft.gui.setScreen(new SellShopScreen(samplePayload()));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_tooltip.png",
                minecraft -> hover(shop(minecraft).previewRow(1))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_popup.png", minecraft -> {
            SellShopScreen screen = shop(minecraft);
            press(screen, screen.previewRow(1));
            hover(screen.previewOption(2));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_fish.png", minecraft -> {
            SellShopScreen screen = shop(minecraft);
            // 바깥을 누르면 수량 고르기만 닫힌다
            press(screen, new int[]{2, 2});
            press(screen, screen.previewTab(3));
            hover(new int[]{-1, -1});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_meals.png", minecraft -> {
            SellShopScreen screen = shop(minecraft);
            press(screen, screen.previewTab(4));
            screen.previewScroll(70);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_ores_gain.png", minecraft -> {
            SellShopScreen screen = shop(minecraft);
            press(screen, screen.previewTab(0));
            screen.previewGain(1_920);
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    private static int livePhase;
    private static int liveTicks;
    private static long liveCoins;
    private static int liveHeld;
    private static long liveQuote;

    /**
     * 진짜 서버에서 판매 창 — 서버가 창을 열어 주면 당근 1개 팔기 → 전부 팔기 → "상점 처음으로"를 진짜로 누르고,
     * 잎·가진 수가 창에 보였던 값대로 바뀌는지 적는다. 신호가 오가는 길(등록·열기·바꿔 그리기·팔기)을 한 번에 본다.
     */
    private static void shopLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        Screen screen = minecraft.gui.screen();

        switch (livePhase) {
            case 0 -> {
                if (screen instanceof SellShopScreen) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    live(false, "3분 안에 판매 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen instanceof SellShopScreen shop) {
                    shot(minecraft, "live_open.png");
                    live(shop.previewEntry(Items.CARROT) != null && shop.previewEntry(Items.CARROT).held() >= 300,
                            "서버가 연 판매 창에 당근 " + shop.previewEntry(Items.CARROT).held() + "개 · 잎 "
                                    + shop.previewCoins());
                    remember(shop, 0);
                    press(shop, shop.previewRow(1));
                    press(shop, shop.previewOption(0));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 30 && screen instanceof SellShopScreen shop) {
                    shot(minecraft, "live_sold_one.png");
                    check(shop, 1);
                    remember(shop, 3);
                    press(shop, shop.previewRow(1));
                    press(shop, shop.previewOption(3));
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 30 && screen instanceof SellShopScreen shop) {
                    shot(minecraft, "live_sold_all.png");
                    check(shop, liveHeld);
                    press(shop, shop.previewBack());
                    nextLive();
                }
            }
            case 4 -> {
                if (liveTicks == 30) {
                    shot(minecraft, "live_back.png");
                    String title = screen == null ? "없음" : screen.getTitle().getString();
                    live(screen != null && !(screen instanceof SellShopScreen) && title.equals("상점"),
                            "\"상점 처음으로\" → 상점 첫 화면(" + title + ")");
                    nextLive();
                }
            }
            case 5 -> {
                if (liveTicks == 10) {
                    ServerMod.LOGGER.info("[shoplive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void nextLive() {
        livePhase++;
        liveTicks = 0;
    }

    /** 누르기 전 값 — 잎, 당근 가진 수, 누를 수량 단추의 받을 잎. */
    private static void remember(SellShopScreen shop, int option) {
        SellScreenPayload.Entry carrot = shop.previewEntry(Items.CARROT);
        liveCoins = shop.previewCoins();
        liveHeld = carrot.held();
        liveQuote = carrot.quotes()[option];
    }

    private static void check(SellShopScreen shop, int sold) {
        SellScreenPayload.Entry carrot = shop.previewEntry(Items.CARROT);
        long got = shop.previewCoins() - liveCoins;
        live(carrot.held() == liveHeld - sold && got == liveQuote, "당근 " + sold + "개 팔기: 가진 수 " + liveHeld + " → "
                + carrot.held() + " · 잎 +" + got + "(창에 보인 값 " + liveQuote + ")");
    }

    private static void live(boolean ok, String text) {
        ServerMod.LOGGER.info("[shoplive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    private static void shot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1, message -> {
        });
    }

    private static SellShopScreen shop(Minecraft minecraft) {
        return (SellShopScreen) minecraft.gui.screen();
    }

    private static void hover(int[] point) {
        SellShopScreen.previewMouseX = point[0];
        SellShopScreen.previewMouseY = point[1];
    }

    private static void press(SellShopScreen screen, int[] point) {
        screen.mouseClicked(new MouseButtonEvent(point[0], point[1], new MouseButtonInfo(0, 0)), false);
    }

    /** 기본 값표 + 줄마다 다른 모습(없음 · 제값 · 70% · 40% · 깊은 구간 …) — 카테고리 안 순서로 돌린다. */
    private static SellScreenPayload samplePayload() {

        Map<Item, Long> prices = ShopCatalog.defaultSellPrices();
        Map<Item, Integer> quotas = ShopCatalog.defaultQuotas();
        List<List<Item>> categories = List.of(ShopCatalog.ORES, ShopCatalog.CROPS, ShopCatalog.WILD,
                ShopCatalog.FISH, ShopCatalog.MEALS, ShopCatalog.TREATS);

        int[] held = {0, 230, 64, 12, 640, 5, 31};
        double[] soldRatio = {0, 0.3, 1.4, 2.5, 9, 0.9, 0};
        List<SellScreenPayload.Entry> entries = new ArrayList<>();

        for (int c = 0; c < categories.size(); c++) {

            List<Item> items = categories.get(c);

            for (int k = 0; k < items.size(); k++) {

                Item item = items.get(k);
                long base = prices.getOrDefault(item, 0L);

                if (base <= 0) {
                    continue;
                }

                int quota = quotas.getOrDefault(item, 0);
                int have = held[k % held.length];
                int sold = (int) (quota * soldRatio[k % soldRatio.length]);
                int percent = SellLedger.percentAt(quota, sold);
                long[] quotes = new long[SellScreenPayload.AMOUNTS.length];
                int[] after = new int[quotes.length];

                for (int i = 0; i < quotes.length; i++) {
                    int amount = Math.max(0, SellScreenPayload.AMOUNTS[i] == SellActionPayload.ALL
                            ? have : SellScreenPayload.AMOUNTS[i]);
                    quotes[i] = SellLedger.revenueCents(base, quota, sold, amount) / 100;
                    after[i] = SellLedger.percentAt(quota, sold + amount);
                }

                String ingredients = ShopCatalog.ingredients(item);
                String group = ShopCatalog.groupName(item);

                entries.add(new SellScreenPayload.Entry(BuiltInRegistries.ITEM.getKey(item), c, base, quota, sold,
                        percent, SellLedger.unitPrice(base, percent), have, ingredients == null ? "" : ingredients,
                        group == null ? "" : group, quotes, after));
            }
        }

        return new SellScreenPayload(0, true, 123_456, entries);
    }

    private static void onServer(Minecraft minecraft, Consumer<ServerPlayer> action) {

        IntegratedServer server = minecraft.getSingleplayerServer();

        if (server == null || minecraft.player == null) {
            return;
        }

        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(minecraft.player.getUUID());
            if (player != null) {
                action.accept(player);
            }
        });
    }
}
