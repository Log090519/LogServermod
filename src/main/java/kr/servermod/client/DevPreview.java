package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.cosmetic.FootstepEffect;
import kr.servermod.cosmetic.FootstepWindowPayload;
import kr.servermod.enchant.EnchantWindowPayload;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.pass.SeasonPass;
import kr.servermod.pass.SeasonPassWindowPayload;
import kr.servermod.consumable.ReturnScrollWindow;
import kr.servermod.event.TraderWindow;
import kr.servermod.event.TreeWindow;
import kr.servermod.pvp.PvpArena;
import kr.servermod.pvp.PvpManager;
import kr.servermod.pvp.PvpWindow;
import kr.servermod.pass.WinterFootstep;
import kr.servermod.pass.WinterCosmetics;
import kr.servermod.ranking.RankingBoard;
import kr.servermod.enchant.ModItems;
import kr.servermod.quest.QuestWindowPayload;
import kr.servermod.reinforce.ReinforceWindowPayload;
import kr.servermod.event.ChristmasTree;
import kr.servermod.mixin.AbstractContainerScreenAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import kr.servermod.npc.NpcPosition;
import kr.servermod.pass.SnowmanWand;
import kr.servermod.pass.WinterWings;
import kr.servermod.name.NameColor;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.shop.SellLedger;
import kr.servermod.shop.ShopActionPayload;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.shop.ShopWindowPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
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
 *   <li>{@code wings} — 겉날개를 입고 스킨 넷을 차례로 — 뒷모습 · 앞모습 · 활공({@code wings_<id>_back/front/glide.png}), 맨 앞은
 *       스킨 없는 바닐라({@code wings_plain.png}), 맨 뒤는 벗은 모습({@code wings_off.png} — 등에 아무것도 없어야 한다)</li>
 *   <li>{@code held} — 하늘 위 눈 발판으로 옮겨 손에 드는 것 셋을 앞·뒤·1인칭·왼손으로, 눈사람 지팡이로 돌 위에
 *       눈사람을 세워 솟은 모습·녹는 모습, 눈 위에 세워 안 녹는 모습, 마지막에 가방 화면
 *       ({@code held_*.png}, {@code snowman_*.png}), 생존 인벤토리의 시즌패스 단추와 레시피북을 연 모습({@code pass_button*.png})</li>
 *   <li>{@code board} — C자 받침대에 끼운 잎 순위판(예시 10명)을 앞·비스듬히({@code board_front/side.png})</li>
 *   <li>{@code tree} — 크리스마스 트리 0~5단계 정면, 5단계 비스듬히·가까이·밤({@code tree_*.png})</li>
 *   <li>{@code head} — 머리 장식 넷을 마네킹 넷에 씌워 한 줄로, 하나씩 앞·옆·뒤·비스듬히, 밤(빛나는 왕관·코),
 *       내 머리에 쓴 3인칭, 가방 아이콘({@code head_*.png})</li>
 *   <li>{@code gui} — 겨울 창 꾸미기(잎 색 바닐라 창): 핫바, 6줄·3줄 상자, 화로, 제작대, 양조대 · 모루 · 마법부여대 … 바닐라 창 하나씩,
 *       냄비(Farmer's Delight), 인벤토리(위에 내 잎 칸)({@code gui_*.png})</li>
 *   <li>{@code shop} — 전용 상점 창: 판매·수량 고르기, 구매·수량·색 블록·16색 고르기·특수 아이템·구매 확인, 가공,
 *       이름 꾸미기 색·구매 확인·칭호, {@code /칭호} 로 연 창, 들어온 잎({@code shop_*.png})</li>
 *   <li>{@code shoplive} — 개발 서버에 접속해 진짜로 누른다: 서버가 창을 열면({@code /selftest shopopen}) 당근 1개 팔기 →
 *       유리 16개 사기 → 가공 → 칭호 사기 → 닫기, 잎·가진 수가 창에 보인 값대로 바뀌는지 로그 {@code [shoplive]} 에({@code live_*.png})</li>
 * </ul>
 *
 * 스크린샷은 {@code run/screenshots/} 에 쌓이고, 다 찍으면 게임을 끈다. 혼자 하는 월드라 서버 기능(날개 알림·
 * 지팡이)은 꺼져 있다 — 날개는 {@link WingsClient#of} 가 여기 값을 대신 쓰고, 눈사람은 여기서 직접 세운다.
 * 이 속성이 없으면(평소) 아무 일도 없다.
 */
final class DevPreview {

    static final String MODE = System.getProperty("servermod.preview");

    /**
     * 혼자 하는 월드에서 찍는 미리보기인지 — 서버 기능이 꺼져 있어 우리 서버 신호를 못 받으니 단추 등을 그냥 띄운다.
     * 진짜 접속 시험({@code ...live})은 진짜 서버라 실제 규칙대로 둔다(그래야 "안 사면 발자국 단추 없음"을 볼 수 있다).
     */
    static boolean staticPreview() {
        return MODE != null && !MODE.endsWith("live");
    }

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

    /** 녹화 중인 장면 이름(null 이면 안 함)과 그 장면의 프레임 번호. */
    private static String recording;
    private static int recordFrame;
    private static int recordTicks;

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
        } else if (MODE.equals("site")) {
            siteSteps();
        } else if (MODE.equals("quest")) {
            questSteps();
        } else if (MODE.equals("reinforce")) {
            reinforceSteps();
        } else if (MODE.equals("footstep")) {
            footstepSteps();
        } else if (MODE.equals("enchant")) {
            enchantSteps();
        } else if (MODE.equals("pass")) {
            passSteps();
        } else if (MODE.equals("smallwindows")) {
            smallWindowSteps();
        } else if (MODE.equals("apology")) {
            apologySteps();
        } else if (MODE.equals("check160")) {
            check160Steps();
        } else if (MODE.equals("packboot")) {
            packBootSteps();
        } else if (MODE.equals("slots")) {
            slotSteps();
        } else if (MODE.equals("tutorial")) {
            tutorialSteps();
        } else if (MODE.equals("footprint")) {
            footprintSteps();
        } else if (MODE.equals("tree")) {
            treeSteps();
        } else if (MODE.equals("clothes")) {
            clothesSteps();
        } else if (MODE.equals("head")) {
            headSteps();
        } else if (MODE.equals("gui")) {
            guiSteps();
        } else if (MODE.equals("parkour")) {
            parkourSteps();
        } else if (MODE.equals("story")) {
            storySteps();
        } else if (MODE.equals("voyage")) {
            voyageSteps();
        } else if (MODE.equals("fishing")) {
            fishingSteps();
        } else if (MODE.equals("bigfish")) {
            bigFishSteps();
        } else if (MODE.equals("skinsrec")) {
            skinRecordSteps();
            kr.servermod.cosmetic.WeaponSkin.register();
        } else if (MODE.equals("skins")) {
            skinSteps();
            // 때릴 때 · 화살 꼬리 효과는 서버 쪽 — 혼자 하는 월드의 내장 서버에도 이 장면에서만 건다
            kr.servermod.cosmetic.WeaponSkin.register();
        } else if (MODE.equals("hotbar")) {
            hotbarSteps();
        } else if (MODE.equals("inventory")) {
            inventorySteps();
        } else if (MODE.equals("storybook")) {
            storyBookSteps();
        } else if (MODE.equals("storywindow")) {
            storyWindowSteps();
        } else if (MODE.equals("storydialog")) {
            storyDialogSteps();
        } else if (MODE.equals("watcher")) {
            watcherSteps();
        } else if (MODE.equals("ch4stage")) {
            chapterFourStageSteps();
        } else if (MODE.equals("ch5stage")) {
            chapterFiveStageSteps();
        } else if (MODE.equals("ch6stage")) {
            chapterSixStageSteps();
        } else if (MODE.equals("prologueland")) {
            prologueLandSteps();
        } else if (MODE.equals("editland")) {
            // 원본 땅을 직접 손보러 들어간다(10-30 사용자 "그 위치로 이동좀 시켜줄래") — 한 번 보내 주고 그 뒤로는 손대지 않는다(게임도 안 끈다)
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::editLand);
            return;
        } else if (MODE.equals("invmock")) {
            // 인벤토리 새 창 시안 A(가로) · B(위아래) — 10-23
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "invmock_a.png",
                    minecraft -> minecraft.gui.setScreen(new InventoryMockScreen(true))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "invmock_b.png",
                    minecraft -> minecraft.gui.setScreen(new InventoryMockScreen(false))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "invmock_vanilla.png", minecraft -> minecraft.gui.setScreen(
                    new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player))));
            STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
        } else if (MODE.equals("pvp")) {
            pvpSteps();
        } else if (MODE.equals("pvpsite")) {
            pvpSiteSteps();
        } else if (MODE.equals("themes")) {
            themeSteps();
        } else if (MODE.equals("shop")) {
            shopSteps();
        } else if (MODE.equals("shoplive")) {
            // 진짜 서버에 접속해 누르는 시험 — 장면 목록 대신 따로 돈다
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::shopLive);
            return;
        } else if (MODE.equals("questlive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::questLive);
            return;
        } else if (MODE.equals("reinforcelive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::reinforceLive);
            return;
        } else if (MODE.equals("footsteplive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::footstepLive);
            return;
        } else if (MODE.equals("footprintlive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::footprintLive);
            return;
        } else if (MODE.equals("duoA")) {
            // 진짜 클라이언트 둘(10-15) — 방장
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::duoA);
            return;
        } else if (MODE.equals("duoB")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::duoB);
            return;
        } else if (MODE.equals("pvplive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::pvpLive);
            return;
        } else if (MODE.equals("storylive")) {
            // 원정 이야기(10-28) — 서버가 selftest storyopen 으로 진행시키는 동안 채팅이 올 때마다 찍는다
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::storyLive);
            return;
        } else if (MODE.equals("tutoriallive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::tutorialLive);
            return;
        } else if (MODE.equals("cosmeticA")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::cosmeticA);
            return;
        } else if (MODE.equals("cosmeticB")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::cosmeticB);
            return;
        } else if (MODE.equals("wildfly")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::wildFly);
            HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "wildfly_frames"),
                    (graphics, delta) -> wildFrame());
            return;
        } else if (MODE.equals("smalllive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::smallLive);
            return;
        } else if (MODE.equals("passlive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::passLive);
            return;
        } else if (MODE.equals("tablive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::tabLive);
            return;
        } else if (MODE.equals("enchantlive")) {
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::enchantLive);
            ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
                if (!overlay) {
                    LIVE_CHAT.add(message.getString());
                }
            });
            return;
        } else if (MODE.equals("gearlive")) {
            // 방어구 특별 인챈트(1.7.0, 11-25) — 서버 /selftest gearopen 이 사다리 앞에 세우고 입힌다
            ClientTickEvents.END_CLIENT_TICK.register(DevPreview::gearLive);
            return;
        } else if (MODE.equals("stations")) {
            stationSteps();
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

        if (MODE.equals("titleshot")) {
            titleShot(minecraft);
            return;
        }

        if (minecraft.player == null || minecraft.level == null) {
            return;
        }

        // 튜토리얼 안내(WASD) 말풍선이 사진을 가린다
        minecraft.getTutorial().setStep(TutorialSteps.NONE);
        minecraft.gui.toastManager().clear();

        if (step >= STEPS.size()) {
            // 작업대 둘러보기는 차려 놓고 손을 뗀다(시점 고정 · 게임 끄기 없이 사용자가 직접 연다)
            if (MODE.equals("stations")) {
                return;
            }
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

        // 녹화 중이면 2틱(0.1초)마다 반 크기로 한 장 — tools/weaponskins/record.py 가 움직이는 그림으로 잇는다
        if (recording != null && (recordTicks++ & 1) == 0) {
            Screenshot.grab(minecraft.gameDirectory, String.format("rec_%s_%04d.png", recording, recordFrame++),
                    minecraft.gameRenderer.mainRenderTarget(), 2, message -> {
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

        // 활공하면 앞으로 밀려 나므로 끝날 때마다 처음 자리로 — 벽에 카메라가 끼면 뒷모습이 안 찍힌다
        double[] home = new double[3];

        // 겉날개는 서버 쪽 플레이어에게 입혀야 장비로 보인다 — 활공도 서버가 켠다
        STEPS.add(new Step(40, CameraType.THIRD_PERSON_BACK, 0, "wings_plain.png", minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode survival " + player.getName().getString());
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
            home[0] = player.getX();
            home[1] = player.getY();
            home[2] = player.getZ();
        })));

        for (WinterWings each : WinterWings.values()) {
            STEPS.add(new Step(30, CameraType.THIRD_PERSON_BACK, 0, "wings_" + each.id() + "_back.png",
                    minecraft -> wings = each.id()));
            STEPS.add(new Step(30, CameraType.THIRD_PERSON_FRONT, 0, "wings_" + each.id() + "_front.png", null));
            // 높이 띄워 활공 — 땅에 닿으면 풀린다
            STEPS.add(new Step(30, CameraType.THIRD_PERSON_BACK, 0, "wings_" + each.id() + "_glide.png", 20,
                    minecraft -> onServer(minecraft, player -> {
                        player.teleportTo(player.getX(), player.getY() + 40, player.getZ());
                        player.startFallFlying();
                    })));
            STEPS.add(new Step(30, CameraType.THIRD_PERSON_BACK, 0, null, minecraft -> onServer(minecraft, player -> {
                player.stopFallFlying();
                player.teleportTo(home[0], home[1], home[2]);
                player.setDeltaMovement(Vec3.ZERO);
                player.resetFallDistance();
            })));
        }

        // 벗으면 고른 날개가 있어도 등에 아무것도 없어야 한다
        STEPS.add(new Step(30, CameraType.THIRD_PERSON_BACK, 0, "wings_off.png", minecraft -> onServer(minecraft, player ->
                player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY))));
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

        // 발자국 단추를 눌러 창이 열리는 것은 혼자 하는 월드에선 못 본다(서버 기능이 꺼져 있다) — footsteplive 에서

        // 가방 화면 — 칸에 놓인 아이콘
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "held_gui.png", minecraft -> {
            onServer(minecraft, player -> {
                for (int i = 0; i < items.length; i++) {
                    player.getInventory().setItem(i, new ItemStack(items[i]));
                }
            });
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));

        // 창작 화면의 시즌패스 · 발자국 단추 — 레시피북 단추가 없어 창 오른쪽 바깥에 세로로(10-10)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> {
                var server = player.level().getServer();
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "gamemode creative " + player.getName().getString());
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_button_creative.png",
                minecraft -> minecraft.gui.setScreen(new CreativeModeInventoryScreen(minecraft.player,
                        minecraft.player.connection.enabledFeatures(), false))));
    }

    // =========================
    // 무기 겉모습 · 대결장 트로피 시안(10-24)
    // =========================

    private static final kr.servermod.cosmetic.WeaponSkin[] SKINS = kr.servermod.cosmetic.WeaponSkin.values();

    /** 다이아 검 · 활에 겉모습 모델만 바꿔 입힌다(null 이면 바닐라). */
    private static ItemStack skinned(kr.servermod.cosmetic.WeaponSkin skin, boolean bow) {
        ItemStack weapon = new ItemStack(bow ? Items.BOW : Items.DIAMOND_SWORD);
        if (skin != null) {
            weapon.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, skin.model(bow));
        }
        return weapon;
    }

    /** 화로 · 용광로 · 훈연기 — 재료 · 연료를 넣고 불 · 진행 화살표를 반쯤 채워 연다. */
    private static void openFurnace(ServerPlayer player, String title, FurnaceLike menu) {
        SimpleContainer slots = new SimpleContainer(3);
        slots.setItem(0, new ItemStack(Items.RAW_IRON, 12));
        slots.setItem(1, new ItemStack(Items.COAL, 5));
        net.minecraft.world.inventory.SimpleContainerData data = new net.minecraft.world.inventory.SimpleContainerData(4);
        data.set(0, 100);
        data.set(1, 200);
        data.set(2, 100);
        data.set(3, 200);
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> menu.create(id, inventory, slots, data), Component.translatable(title)));
    }

    private interface FurnaceLike {
        net.minecraft.world.inventory.AbstractContainerMenu create(int id, net.minecraft.world.entity.player.Inventory inventory,
                                                                    net.minecraft.world.Container slots, net.minecraft.world.inventory.ContainerData data);
    }

    /** 다음 장면에 지울 것 — 미리보기 표식. */
    private static void clearPreview(ServerPlayer player) {
        player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(48),
                each -> each.entityTags().contains(PREVIEW_TAG)).forEach(Entity::discard);
    }

    private static void record(String clip) {
        recording = clip;
        recordFrame = 0;
        recordTicks = 0;
    }

    /**
     * 무기 겉모습 녹화(10-24 사용자 "녹화도 해서 보여 줄 수 있나") — 0.1초마다 찍어 잇는다({@code rec_<장면>_####.png}).
     * 검: 1인칭으로 들고 빛이 한 번 지나갈 때까지(64틱) → 앞 돼지를 두 번 때린다. 활: 1인칭으로 진짜로 당겼다 쏜다
     * (쓰기 키를 누른 채로 25틱 → 떼기, 창작이라 화살 없이). 가방: 아이콘이 움직이는 모습.
     */
    private static void skinRecordSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            onServer(minecraft, player -> command(player, "gamemode creative " + player.getName().getString()));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 15, null, minecraft -> {
            buildStage(minecraft);
            minecraft.gui.hud.getChat().clearMessages(false);
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 15, null, minecraft -> onServer(minecraft, player -> {
            ServerLevel level = player.level();
            clearPreview(player);
            player.getInventory().clearContent();
            stageX = player.getX();
            stageY = player.getY();
            stageZ = player.getZ();
            net.minecraft.world.entity.animal.pig.Pig pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
            pig.snapTo(stageX, stageY, stageZ + 2.2, 180, 0);
            pig.setNoAi(true);
            pig.addTag(PREVIEW_TAG);
            level.addFreshEntity(pig);
        })));

        // 검
        for (kr.servermod.cosmetic.WeaponSkin skin : SKINS) {
            STEPS.add(new Step(64, CameraType.FIRST_PERSON, 15, null, minecraft -> {
                if (recording == null) {
                    record("swords");
                }
                minecraft.gui.hud.getChat().clearMessages(false);
                onServer(minecraft, player -> player.setItemInHand(InteractionHand.MAIN_HAND, skinned(skin, false)));
            }));
            for (int hit = 0; hit < 2; hit++) {
                STEPS.add(new Step(20, CameraType.FIRST_PERSON, 15, null, minecraft -> {
                    minecraft.player.swing(InteractionHand.MAIN_HAND);
                    onServer(minecraft, player -> player.level().getEntitiesOfClass(
                            net.minecraft.world.entity.animal.pig.Pig.class, player.getBoundingBox().inflate(6),
                            each -> each.entityTags().contains(PREVIEW_TAG)).forEach(pig -> {
                                player.resetAttackStrengthTicker();
                                player.attack(pig);
                                pig.setHealth(pig.getMaxHealth());
                            }));
                }));
            }
        }
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 15, null, minecraft -> recording = null));

        // 활 — 1인칭(당기는 그림이 눈앞에), 쓰기 키를 누른 채 당겼다가 뗀다. 3인칭 뒤는 몸에 가려 활이 안 보였다
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, -3, null, minecraft -> onServer(minecraft, player -> {
            clearPreview(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        })));
        for (kr.servermod.cosmetic.WeaponSkin skin : SKINS) {
            STEPS.add(new Step(12, CameraType.FIRST_PERSON, -3, null, minecraft -> {
                if (recording == null) {
                    record("bows");
                }
                minecraft.gui.hud.getChat().clearMessages(false);
                onServer(minecraft, player -> player.setItemInHand(InteractionHand.MAIN_HAND, skinned(skin, true)));
            }));
            STEPS.add(new Step(26, CameraType.FIRST_PERSON, -3, null, minecraft -> minecraft.options.keyUse.setDown(true)));
            STEPS.add(new Step(40, CameraType.FIRST_PERSON, -3, null, minecraft -> minecraft.options.keyUse.setDown(false)));
        }
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> recording = null));

        // 가방 — 아이콘이 움직이는 모습(빛 한 바퀴 64틱)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode survival " + player.getName().getString());
            player.getInventory().clearContent();
            for (int i = 0; i < SKINS.length; i++) {
                player.getInventory().setItem(9 + i, skinned(SKINS[i], false));
                player.getInventory().setItem(i, skinned(SKINS[i], true));
            }
        })));
        STEPS.add(new Step(70, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.hud.getChat().clearMessages(false);
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
            record("gui");
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            recording = null;
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> {
                clearPreview(player);
                player.getInventory().clearContent();
                command(player, "gamemode creative " + player.getName().getString());
            });
        }));
    }

    /**
     * 무기 겉모습(검 · 활 넷) — 1인칭으로 하나씩 들고, 가방에 나란히, 돼지를 때려 터지는 효과, 옆으로 지나가는 화살 꼬리,
     * 그리고 트로피 셋(은 · 금 · 동, 가운데가 금)을 눈 발판에 세워 줄 · 금 가까이({@code skin_*.png} · {@code trophy_*.png}).
     * 움직이는 그림은 한 장으로는 안 보여서 1인칭을 몇 틱 간격으로 두 장씩.
     */
    private static void skinSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            minecraft.gui.hud.getChat().clearMessages(false);
            onServer(minecraft, player -> command(player, "gamemode creative " + player.getName().getString()));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        for (boolean bow : new boolean[]{false, true}) {
            for (kr.servermod.cosmetic.WeaponSkin skin : SKINS) {
                String name = skin.id() + (bow ? "_bow" : "_sword");
                STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "skin_" + name + "_first.png", minecraft -> {
                    minecraft.gui.hud.getChat().clearMessages(false);
                    onServer(minecraft, player -> {
                        player.setItemInHand(InteractionHand.MAIN_HAND, skinned(skin, bow));
                        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    });
                }));
                // 빛이 지나가는 중간(10틱 뒤)
                STEPS.add(new Step(8, CameraType.FIRST_PERSON, 0, "skin_" + name + "_first_b.png", 6, null));
            }
        }

        // 가방 — 윗줄 검 넷, 아랫줄(핫바) 활 넷(가방은 생존이어야 뜬다)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode survival " + player.getName().getString());
            player.getInventory().clearContent();
            for (int i = 0; i < SKINS.length; i++) {
                player.getInventory().setItem(9 + i, skinned(SKINS[i], false));
                player.getInventory().setItem(i, skinned(SKINS[i], true));
            }
            player.getInventory().setItem(9 + SKINS.length, skinned(null, false));
            player.getInventory().setItem(SKINS.length, skinned(null, true));
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "skin_gui.png", minecraft -> {
            minecraft.gui.hud.getChat().clearMessages(false);
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));

        // 때릴 때 — 앞 2칸 돼지(움직이지 않게)를 그 검으로 때리고 4틱 뒤에 찍는다(벚꽃잎이 오래 떠 있어 장면 사이를 길게)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 15, null, minecraft -> {
            minecraft.gui.setScreen(null);
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode creative " + player.getName().getString());
                player.getInventory().clearContent();
                clearPreview(player);
                stageX = player.getX();
                stageY = player.getY();
                stageZ = player.getZ();
            });
            minecraft.player.setYRot(0);
        }));
        for (kr.servermod.cosmetic.WeaponSkin skin : SKINS) {
            STEPS.add(new Step(70, CameraType.FIRST_PERSON, 15, "skin_hit_" + skin.id() + ".png", 5, minecraft ->
                    onServer(minecraft, player -> {
                        ServerLevel level = player.level();
                        clearPreview(player);
                        net.minecraft.world.entity.animal.pig.Pig pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
                        pig.snapTo(stageX, stageY, stageZ + 2.2, 180, 0);
                        pig.setNoAi(true);
                        pig.addTag(PREVIEW_TAG);
                        level.addFreshEntity(pig);
                        player.setItemInHand(InteractionHand.MAIN_HAND, skinned(skin, false));
                        player.resetAttackStrengthTicker();
                        player.attack(pig);
                    })));
        }

        // 화살 꼬리 — 오른쪽에서 왼쪽으로 앞을 가로지르는 화살(그 활로 쏜 것)
        for (kr.servermod.cosmetic.WeaponSkin skin : SKINS) {
            STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, "skin_trail_" + skin.id() + ".png", 9, minecraft ->
                    onServer(minecraft, player -> {
                        ServerLevel level = player.level();
                        clearPreview(player);
                        net.minecraft.world.entity.projectile.arrow.Arrow arrow = new net.minecraft.world.entity.projectile.arrow.Arrow(
                                level, player, new ItemStack(Items.ARROW), skinned(skin, true));
                        arrow.snapTo(stageX - 7, stageY + 1.8, stageZ + 6, 90, 0);
                        arrow.setDeltaMovement(1.6, 0.12, 0);
                        arrow.setNoGravity(true);
                        arrow.addTag(PREVIEW_TAG);
                        level.addFreshEntity(arrow);
                    })));
        }

        // 트로피 — 앞 3칸에 은 · 금 · 동(시상대처럼 가운데가 금)
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 25, "trophy_row.png", minecraft -> onServer(minecraft, player -> {
            ServerLevel level = player.level();
            clearPreview(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.teleportTo(stageX, stageY, stageZ);
            String[] metals = {"silver", "gold", "bronze"};
            for (int i = 0; i < metals.length; i++) {
                Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.COMMAND);
                ItemStack trophy = new ItemStack(Items.GOLD_BLOCK);
                trophy.set(net.minecraft.core.component.DataComponents.ITEM_MODEL,
                        Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "trophy_" + metals[i]));
                ((ItemDisplayAccessor) display).servermod$setItemStack(trophy);
                // 남쪽을 보고 서면 +x 가 화면 왼쪽
                display.snapTo(stageX + (1 - i) * 1.5, stageY + 0.5, stageZ + 3, 180, 0);
                display.addTag(PREVIEW_TAG);
                level.addFreshEntity(display);
            }
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 30, "trophy_gold_close.png",
                minecraft -> lookAt(minecraft, stageX - 1.3, stageZ + 3 - 1.3, -45)));

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                clearPreview(player);
                player.getInventory().clearContent();
                player.teleportTo(stageX, stageY, stageZ);
            });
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

    /*
     * 시즌 순위판 셋을 진짜 마을(서버 월드 사본 run/saves/boardsite — 09-27 백업의 world)에 세워 본다.
     * 자리는 RankingBoard 의 처음 자리 그대로(가운데 = 발전 과제 판). 보는 사람은 북쪽에서 남쪽을 본다.
     */
    private static final double SITE_X = RankingBoard.ADVANCEMENTS.place().x();
    private static final double SITE_Y = RankingBoard.ADVANCEMENTS.place().y();
    private static final double SITE_Z = RankingBoard.ADVANCEMENTS.place().z();
    private static final List<Display> siteBoards = new ArrayList<>();

    private static void siteSteps() {

        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 5, "site_empty.png", minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode spectator " + player.getName().getString());
                command(player, "time set noon");
                command(player, "weather clear");
            });
            siteView(minecraft, SITE_X, SITE_Y + 1, SITE_Z - 9, 0);
        }));

        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 5, "site_front.png", minecraft -> onServer(minecraft, player -> {
            for (RankingBoard.Kind kind : List.of(RankingBoard.QUESTS, RankingBoard.ADVANCEMENTS, RankingBoard.DONATIONS)) {
                RankingBoard.Board each = RankingBoard.spawnAt(player.level(), kind, kind.place(),
                        RankingBoard.DEFAULT_SCALE, RankingBoard.render(kind, sampleRows(kind)));
                siteBoards.add(each.text());
                siteBoards.add(each.stand());
            }
        })));

        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 12, "site_far.png",
                minecraft -> siteView(minecraft, SITE_X, SITE_Y + 3, SITE_Z - 16, 0)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 8, "site_left.png",
                minecraft -> siteView(minecraft, SITE_X + 9, SITE_Y + 1.5, SITE_Z - 7, 45)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 8, "site_right.png",
                minecraft -> siteView(minecraft, SITE_X - 9, SITE_Y + 1.5, SITE_Z - 7, -45)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 55, "site_top.png",
                minecraft -> siteView(minecraft, SITE_X, SITE_Y + 14, SITE_Z - 7, 0)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 8, "site_back.png",
                minecraft -> siteView(minecraft, SITE_X, SITE_Y + 1.5, SITE_Z + 9, 180)));

        // 사본 월드라도 다음 촬영에 겹쳐 찍히지 않게 치운다
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                siteBoards.forEach(Entity::discard);
                siteBoards.clear();
            });
        }));
    }

    private static void siteView(Minecraft minecraft, double x, double y, double z, float yaw) {
        onServer(minecraft, player -> player.teleportTo(x, y, z));
        minecraft.player.setYRot(yaw);
    }

    private static int storyChats = -1;
    private static int storyPending = -1;
    private static int storyShots;
    private static int storyQuiet;

    private static void storyLive(Minecraft minecraft) {

        if (minecraft.player == null || minecraft.level == null) {
            return;
        }

        minecraft.getTutorial().setStep(TutorialSteps.NONE);
        minecraft.gui.toastManager().clear();
        int chats = ((kr.servermod.mixin.ChatComponentAccessor) minecraft.gui.hud.getChat()).servermod$allMessages().size();
        if (storyChats < 0) {
            storyChats = chats;
        }
        if (chats != storyChats) {
            storyChats = chats;
            storyPending = 14;
            storyQuiet = 0;
            // 원정대장 창(10-29) — 서버가 보낸 "[시험] …" 한 줄로 창 안 장면을 바꿔 찍는다
            String last = ((kr.servermod.mixin.ChatComponentAccessor) minecraft.gui.hud.getChat()).servermod$allMessages()
                    .getFirst().content().getString();
            if (minecraft.gui.screen() instanceof StoryScreen story) {
                if (last.contains("확인 장면")) {
                    story.previewConfirm(last.contains("하드코어") ? 3 : 1);
                } else if (last.contains("멀티 장면")) {
                    story.previewMulti();
                }
            }
        } else {
            storyQuiet++;
        }
        if (storyPending > 0 && --storyPending == 0) {
            shot(minecraft, String.format("story_live_%02d.png", ++storyShots));
        }
        // 마지막 장면(/원정)까지 찍고 조용해지면 끝
        if ((storyShots >= 10 && storyQuiet > 500) || storyQuiet > 2400) {
            ServerMod.LOGGER.info("[storylive] 끝 — {}장 찍음", storyShots);
            minecraft.stop();
        }
    }

    // =========================
    // 원정 이야기 — 시험용 1장을 채팅 화면으로(10-28)
    // =========================

    /**
     * 시험용 1장을 진짜 화면으로 끝까지 — 원정대장 · 시작 대사 · 능선 · 깃발 · 좀비 · 납품 · 끝 대사 · {@code /원정}({@code story_*.png}).
     * 월드는 run/saves/storytest(10-25 최신 백업에서 새로 복사 — 원본은 그대로). 채팅이 보이게 화면 아래 칸은 그대로 둔다.
     *
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=story ./gradlew runClient --args="--quickPlaySingleplayer storytest"
     * </pre>
     */
    /**
     * 프롤로그 이야기 물건 창(10-29) — 지도(단서 1개 · 5개 풀림 + 마우스 올림) · 일기장 · 프롤로그 원정대장 창(난이도 없음) · 가방의 물건 4개.
     * 서버 없이 창만 띄운다.
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=storybook ./gradlew runClient --args="--quickPlaySingleplayer storytest"
     * </pre>
     */
    private static void storyBookSteps() {

        String[][] text = {{"사각 별 모양", "북극성 — \"별이 가리키는 쪽으로\""}, {"봉우리 셋 위의 눈송이", "설산 — 지도에 없는 산"},
                {"바늘이 부러진 나침반", "이 지점부터 나침반이 듣지 않는다"}, {"빨간 깃발", "전 원정대의 마지막 캠프"},
                {"거꾸로 선 횃불", "불을 끄고 지나가야 하는 곳"}, {"「Ⅲ · Ⅶ · Ⅰ」", "숫자 암호(문 · 상자 비밀번호)"},
                {"얼음 속의 눈(目)", "얼음 동굴 — 무언가 잠들어 있다"}, {"끊어진 다리", "다른 길로 돌아가야 한다"},
                {"세 개의 고리", "열쇠 셋"}, {"검은 두건", "지도를 노리는 무리의 표식"}, {"지워진 글씨", "일기장 마지막 장과 이어진다"},
                {"큰 원(지도의 종점)", "종점 — 마지막 장에서"}};
        java.util.function.IntFunction<kr.servermod.story.StoryBook.Payload> map = open -> {
            List<kr.servermod.story.StoryBook.Clue> clues = new ArrayList<>();
            for (int i = 0; i < text.length; i++) {
                clues.add(new kr.servermod.story.StoryBook.Clue(text[i][0], i < open ? text[i][1] : "", i < open));
            }
            return new kr.servermod.story.StoryBook.Payload(kr.servermod.story.StoryBook.MAP, clues);
        };

        STEPS.add(new Step(100, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "time set noon");
            command(player, "weather clear");
            player.getInventory().clearContent();
            player.getInventory().add(new ItemStack(kr.servermod.enchant.ModItems.STORY_MAP));
            player.getInventory().add(new ItemStack(kr.servermod.enchant.ModItems.STORY_DIARY));
            player.getInventory().add(new ItemStack(kr.servermod.enchant.ModItems.HARVEST_SHEARS));
            player.getInventory().add(new ItemStack(kr.servermod.enchant.ModItems.LAMP_OIL, 3));
        })));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_1_map.png",
                minecraft -> minecraft.gui.setScreen(new StoryBookScreen(map.apply(1)))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_2_map_hover.png", minecraft -> {
            StoryBookScreen screen = new StoryBookScreen(map.apply(5));
            minecraft.gui.setScreen(screen);
            int[] at = screen.cluePoint(6);
            LeafUi.previewMouseX = at[0];
            LeafUi.previewMouseY = at[1];
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_3_map_locked.png", minecraft -> {
            StoryBookScreen screen = new StoryBookScreen(map.apply(5));
            minecraft.gui.setScreen(screen);
            int[] at = screen.cluePoint(9);
            LeafUi.previewMouseX = at[0];
            LeafUi.previewMouseY = at[1];
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_4_diary.png", minecraft -> {
            LeafUi.previewMouseX = -1;
            LeafUi.previewMouseY = -1;
            minecraft.gui.setScreen(new StoryBookScreen(new kr.servermod.story.StoryBook.Payload(kr.servermod.story.StoryBook.DIARY, List.of())));
        }));
        kr.servermod.story.StoryWindow.Payload gate = new kr.servermod.story.StoryWindow.Payload(1, kr.servermod.story.StoryWindow.GATE, true,
                "프롤로그 · 미상의 지도, 새로운 모험", true, -1, List.of(), -1, false, 0, "", false, List.of());
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_5_gate.png", minecraft -> minecraft.gui.setScreen(new StoryScreen(gate))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_6_gate_multi.png", minecraft -> {
            StoryScreen screen = new StoryScreen(gate);
            minecraft.gui.setScreen(screen);
            screen.previewMulti();
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storybook_7_items.png", minecraft -> minecraft.gui.setScreen(
                new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player))));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    /**
     * 원정 창 새 배치(10-31 사용자 그림) — GUI 3 · 4 에서: 프롤로그(난이도 없음) 싱글 · 멀티 방 · 난이도 있는 1장 · 안 열린 장 고름 · 확인 장면.
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=storywindow ./gradlew runClient --args="--quickPlaySingleplayer storytest"
     * </pre>
     */
    /** 미리보기용 프롤로그 줄거리 — 진짜는 장 파일 summary(시험 서버가 아니라 혼자 하는 월드라 장 파일을 못 읽는다). */
    private static final String PROLOGUE_SUMMARY = "마을에 이상한 소문이 돈다. 북쪽 얼음 바다 밑에 커다란 배 그림자가 보인다는 것이다.\n\n"
            + "소문을 따라 언 바다로 간 [닉네임]은 얼음 밑에 가라앉은 낡은 배를 찾아낸다. 뱃머리 이름판은 반쯤 깎여 있었지만, "
            + "그 배는 수십 년 전 원정을 떠났다가 돌아오지 않은 북극성호였다.\n\n"
            + "얼어붙은 선장실 상자 안에는 병에 담긴 지도 한 장과 젖은 일기장이 남아 있었다. 그런데 이 지도에는 해안선도, 마을도 없다. "
            + "처음 보는 산줄기와 풀리지 않은 기호 수십 개, 그리고 어딘가로 이어지는 길만 그려져 있을 뿐이다.\n\n"
            + "보물 지도가 아니다. 북극성호가 끝내 닿지 못한 원정의 길이다. 지도를 본 마을의 별지기 박사는 기호를 하나씩 풀어 가며 "
            + "그 길의 끝, 지도의 종점까지 가 보자고 한다.";

    private static void storyWindowSteps() {

        java.util.function.BiFunction<Integer, Integer, kr.servermod.story.StoryWindow.ChapterEntry> chapter = (n, state) ->
                new kr.servermod.story.StoryWindow.ChapterEntry(n, n == 0 ? "프롤로그" : n + "장",
                        n == 0 ? "미상의 지도, 새로운 모험" : n == 1 ? "베이스캠프" : "얼음 동굴", state, 11, 1 + 7 * n,
                        n == 0 ? PROLOGUE_SUMMARY : "");
        int done = kr.servermod.story.StoryWindow.ChapterEntry.DONE;
        int now = kr.servermod.story.StoryWindow.ChapterEntry.NOW;
        int locked = kr.servermod.story.StoryWindow.ChapterEntry.LOCKED;
        List<kr.servermod.story.StoryWindow.ChapterEntry> prologueNow = List.of(chapter.apply(0, now), chapter.apply(1, locked),
                chapter.apply(2, locked));
        List<kr.servermod.story.StoryWindow.ChapterEntry> chapterOneNow = List.of(chapter.apply(0, done), chapter.apply(1, now),
                chapter.apply(2, locked));
        List<kr.servermod.story.StoryWindow.RoomEntry> rooms = List.of(
                new kr.servermod.story.StoryWindow.RoomEntry(1, "Log090519의 프롤로그 파티", 2, 4, true, false, false),
                new kr.servermod.story.StoryWindow.RoomEntry(2, "눈사람의 프롤로그 파티", 4, 4, false, false, false));
        java.util.function.BiFunction<List<kr.servermod.story.StoryWindow.ChapterEntry>, Integer, kr.servermod.story.StoryWindow.Payload> gate =
                (list, difficulty) -> new kr.servermod.story.StoryWindow.Payload(1, kr.servermod.story.StoryWindow.GATE, true,
                        difficulty < 0 ? "프롤로그 · 미상의 지도, 새로운 모험" : "1장 · 베이스캠프", true, difficulty, rooms, -1, false, 0, "",
                        false, list);

        int[] scale = new int[1];
        STEPS.add(new Step(100, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            scale[0] = minecraft.options.guiScale().get();
            onServer(minecraft, player -> {
                command(player, "time set noon");
                command(player, "weather clear");
            });
        }));
        for (int gui : new int[]{3, 4}) {
            String tag = "storywindow_g" + gui + "_";
            STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
                minecraft.options.guiScale().set(gui);
                minecraft.resizeGui();
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "1_prologue.png",
                    minecraft -> minecraft.gui.setScreen(new StoryScreen(gate.apply(prologueNow, -1)))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "2_multi.png", minecraft -> {
                StoryScreen screen = new StoryScreen(gate.apply(prologueNow, -1));
                minecraft.gui.setScreen(screen);
                screen.previewMulti();
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "2b_join.png", minecraft -> {
                StoryScreen screen = new StoryScreen(gate.apply(prologueNow, -1));
                minecraft.gui.setScreen(screen);
                screen.previewJoining();
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "2c_in_room.png", minecraft -> minecraft.gui.setScreen(new StoryScreen(
                    new kr.servermod.story.StoryWindow.Payload(1, kr.servermod.story.StoryWindow.GATE, true, "프롤로그 · 미상의 지도, 새로운 모험",
                            true, -1, List.of(new kr.servermod.story.StoryWindow.RoomEntry(3, "Player의 프롤로그 파티", 2, 4, false, true, false)),
                            3, true, 0, "", false, prologueNow)))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "3_chapter1.png",
                    minecraft -> minecraft.gui.setScreen(new StoryScreen(gate.apply(chapterOneNow, 3)))));
            // 하드코어 붉어지기 — 진짜로 고른 순간부터 흐르는 대로(0.5초 · 2초 · 4초 · 7초)
            STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, tag + "3b_hardcore_0.5s.png",
                    minecraft -> minecraft.gui.setScreen(new StoryScreen(gate.apply(chapterOneNow, 3)))));
            STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, tag + "3c_hardcore_2s.png", minecraft -> { }));
            STEPS.add(new Step(40, CameraType.FIRST_PERSON, 0, tag + "3d_hardcore_4s.png", minecraft -> { }));
            STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, tag + "3e_hardcore_7s.png", minecraft -> { }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "1b_summary.png", minecraft -> {
                StoryScreen screen = new StoryScreen(gate.apply(prologueNow, -1));
                minecraft.gui.setScreen(screen);
                screen.previewSummary();
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "4_locked.png", minecraft -> {
                StoryScreen screen = new StoryScreen(gate.apply(prologueNow, -1));
                minecraft.gui.setScreen(screen);
                screen.previewSelect(1);
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "5_confirm.png", minecraft -> {
                StoryScreen screen = new StoryScreen(gate.apply(prologueNow, -1));
                minecraft.gui.setScreen(screen);
                screen.previewConfirm(1);
            }));
        }
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            minecraft.options.guiScale().set(scale[0]);
            minecraft.resizeGui();
        }));
    }

    /**
     * 이야기 대사 상자(10-31 "DDLC 대화창처럼") — 대사 · 나오는 중 · 해설 · 긴 줄 · 받아서 뜬 상자(채팅 숨김) · 닫은 뒤 채팅 기록.
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=storydialog ./gradlew runClient --args="--quickPlaySingleplayer storytest"
     * </pre>
     */
    private static void storyDialogSteps() {

        List<kr.servermod.story.StoryChapter.Line> rumor = List.of(
                new kr.servermod.story.StoryChapter.Line("소문 많은 어부", "어이, 거기. 북쪽 얼음 바다 얘기 들었나?"),
                new kr.servermod.story.StoryChapter.Line("소문 많은 어부", "얼음 밑에 커다란 배 그림자가 보인다더군. 돛대 끝이 얼음 위로 삐죽 나와 있다나."),
                new kr.servermod.story.StoryChapter.Line("소문 많은 어부", "가 보겠다면 다시 말 걸게. 썰매꾼을 불러 주지. …난 무서워서 안 가네."));
        List<kr.servermod.story.StoryChapter.Line> narration = List.of(
                new kr.servermod.story.StoryChapter.Line("", "얼음 사이로 부러진 돛대 끝이 삐죽 솟아 있다. 얼음 밑, 검은 배 그림자가 보인다."));
        List<kr.servermod.story.StoryChapter.Line> longLine = List.of(new kr.servermod.story.StoryChapter.Line("별지기 박사 주민",
                "북극성호… 이 배 이름을 다시 듣게 될 줄이야. 수십 년 전에 떠나서 돌아오지 않은 배일세. 그 배에 타고 있던 사람들 중에는 내 오랜 친구도 있었지. "
                        + "얼음 바다 끝에서 마지막으로 보낸 편지에는 별이 가리키는 쪽으로 간다는 말뿐이었네."));

        STEPS.add(new Step(100, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "time set noon");
            command(player, "weather clear");
        })));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storydialog_1_speaker.png",
                minecraft -> minecraft.gui.setScreen(StoryDialogScreen.preview(rumor, "minecraft:fisherman", 999))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storydialog_2_typing.png",
                minecraft -> minecraft.gui.setScreen(StoryDialogScreen.preview(rumor.subList(1, 3), "minecraft:fisherman", 14))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storydialog_3_narration.png",
                minecraft -> minecraft.gui.setScreen(StoryDialogScreen.preview(narration, "", 999))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storydialog_4_long.png",
                minecraft -> minecraft.gui.setScreen(StoryDialogScreen.preview(longLine, "minecraft:librarian", 999))));
        // 묻는 줄(10-31 밤 사용자 — 어부 [수락 / 거절]) — 다 나오면 상자 위 가운데 단추
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storydialog_7_choice.png",
                minecraft -> minecraft.gui.setScreen(StoryDialogScreen.preview(List.of(new kr.servermod.story.StoryChapter.Line("소문 많은 어부",
                        "내가 보수를 두둑하게 줄 테니, 한 번 시도해보는 것 어떤가?")), "minecraft:fisherman", 999, List.of("수락", "거절")))));
        // 사람 모양 인물(1.6.0 한겨울) — 대화창 얼굴이 알렉스로 보이던 것(11-21 사용자). 스킨 찾기는 비동기라 40틱 기다려 찍는다
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 0, "storydialog_8_skin.png",
                minecraft -> minecraft.gui.setScreen(StoryDialogScreen.preview(List.of(new kr.servermod.story.StoryChapter.Line("원정대장 한겨울",
                        "…이 눈송이 봉우리. 내가 아는 산이다.")), kr.servermod.story.StoryManager.SKIN_LOOK + "log_servermod:entity/story/han_gyeoul", 999))));
        // 진짜 받는 길 — 화면이 비면 띄우고, 채팅 기록에는 바로 들어가지만 상자가 떠 있는 동안 채팅은 숨는다
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            minecraft.gui.hud.getChat().clearMessages(false);
        }));
        STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, "storydialog_5_received.png", minecraft -> StoryDialogScreen.receive(rumor, List.of("minecraft:fisherman", "minecraft:fisherman", "minecraft:fisherman"), List.of(), 0)));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "storydialog_6_after_close.png", minecraft -> {
            if (minecraft.gui.screen() instanceof StoryDialogScreen open) {
                open.keyPressed(new net.minecraft.client.input.KeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
            }
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    /**
     * 프롤로그 땅(10-29 — 바닷가 마을 후보 수변참고02 를 옮겨 심은 원본 prologue)을 하늘에서 찍는다. 원본을 그대로 띄운다({@code Expedition.edit}).
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=prologueland ./gradlew runClient --args="--quickPlaySingleplayer storytest"
     * </pre>
     */
    private static void prologueLandSteps() {

        STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode spectator " + player.getName().getString());
            command(player, "time set noon");
            command(player, "weather clear");
        })));

        // -Dservermod.views=이름:x:y:z:yaw:pitch;… — 정한 자리에서 한 장씩(밤눈 켬 — 물속 배 안을 보려고, 10-30)
        String picked = System.getProperty("servermod.views");
        if (picked != null) {
            // -Dservermod.clean=true — 미리보기 사진용: 화면 글자(HUD · 채팅) 숨기고 밤눈 없이, -Dservermod.time=틱 이면 그 시각
            // (1.6.0 1장 미리보기 — 11-19 사용자 "Complementary 셰이더 넣고, 1장 빨간깃발 저거 없앤 채로 스샷")
            boolean clean = Boolean.getBoolean("servermod.clean");
            String time = System.getProperty("servermod.time");
            STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
                if (clean && !minecraft.gui.hud.isHidden()) {
                    minecraft.gui.hud.toggle();
                }
                onServer(minecraft, player -> {
                    if (!clean) {
                        command(player, "effect give " + player.getName().getString() + " night_vision infinite 0 true");
                    }
                    if (time != null) {
                        command(player, "time set " + time);
                    }
                });
            }));
            String[] list = picked.split(";");
            // -Dservermod.figures=모습,x,z,yaw[,손에 든 것];… — 땅 위에 사람(마네킹)을 세운다(11-19 사용자 "플레이어 몇 명도 추가해서").
            // 모습 = 장 파일 skin 이름(예: log_servermod:entity/story/han_gyeoul) 또는 player1 · player2 … (기본 스킨, 번호마다 다른 사람)
            String figures = System.getProperty("servermod.figures");
            if (figures != null && list.length > 0) {
                String[] first = list[0].split(":");
                double[] at = {Double.parseDouble(first[1]), Double.parseDouble(first[2]), Double.parseDouble(first[3])};
                STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
                    ServerLevel land = kr.servermod.story.Expedition.edit(player.level().getServer(), first[0]);
                    player.teleport(new net.minecraft.world.level.portal.TeleportTransition(land, new net.minecraft.world.phys.Vec3(at[0], at[1], at[2]),
                            net.minecraft.world.phys.Vec3.ZERO, 0F, 0F, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
                })));
                STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
                    ServerLevel land = kr.servermod.story.Expedition.edit(player.level().getServer(), first[0]);
                    // 지난 미리보기가 세운 사람은 원본 땅에 저장돼 남아 있다 — 치우고 새로
                    land.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Mannequin.class),
                            each -> each.entityTags().contains(PREVIEW_TAG)).forEach(Entity::discard);
                    for (String each : figures.split(";")) {
                        standFigure(land, each.split(","));
                    }
                })));
            }
            for (int i = 0; i < list.length; i++) {
                String[] p = list[i].split(":");
                landShot(p[0], new double[]{Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                        Double.parseDouble(p[4]), Double.parseDouble(p[5])}, "view_" + (i + 1) + ".png", i == 0 ? 260 : 120);
            }
            return;
        }

        // -Dservermod.lands=이름:x:y:z,… (마을 가운데 · 바닥 높이) — 후보 여러 곳을 남쪽 · 북동쪽에서 비스듬히. 없으면 프롤로그 땅 네 방향
        String lands = System.getProperty("servermod.lands");
        if (lands == null) {
            // 얼음 바다(10-30 — 마을과 떨어진 곳): 해안 얼음 위 시작 자리에서 돛대 · 얼음 구멍 가까이 · 물속 난파선 · 하늘에서
            double[][] views = {{-62, 64, -86, -90, 5}, {-34, 70, -80, 135, 35}, {-30, 52, -86, 90, 0}, {-44, 130, -10, 180, 40}};
            for (int i = 0; i < views.length; i++) {
                landShot("story0", views[i], "prologue_land_" + (i + 1) + ".png", i == 0 ? 260 : 160);
            }
            return;
        }
        for (String each : lands.split(",")) {
            String[] p = each.split(":");
            double x = Double.parseDouble(p[1]);
            double y = Double.parseDouble(p[2]);
            double z = Double.parseDouble(p[3]);
            landShot(p[0], new double[]{x, y + 75, z + 95, 180, 36}, "land_" + p[0] + "_south.png", 260);
            landShot(p[0], new double[]{x + 80, y + 80, z - 80, 135, 36}, "land_" + p[0] + "_northeast.png", 160);
        }
    }

    private static int editWait;
    /** 0 보다 크면 틱마다 줄여 0 이 될 때 끈다(servermod.edit.quit). */
    private static int editQuit;

    /**
     * -Dservermod.edit=이름:x:y:z:yaw (없으면 프롤로그 난파선 옆) — 크리에이티브 · 밤눈 켜고 원본 땅으로. 나가면(저장하고 나가기) 원본 폴더에 저장된다.
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=editland ./gradlew runClient --args="--quickPlaySingleplayer storytest"
     * </pre>
     */
    /** -Dservermod.edit.notes=파일 — 줄마다 "x y z 글"(# 은 주석). 손보기 땅에 덧붙일 이름표. */
    private static java.util.List<Object[]> editNotes() {
        java.util.List<Object[]> out = new java.util.ArrayList<>();
        String file = System.getProperty("servermod.edit.notes");
        if (file == null) {
            return out;
        }
        try {
            for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(file), java.nio.charset.StandardCharsets.UTF_8)) {
                String[] part = line.trim().split("\\s+", 4);
                if (part.length == 4 && !part[0].startsWith("#")) {
                    out.add(new Object[]{Double.parseDouble(part[0]), Double.parseDouble(part[1]), Double.parseDouble(part[2]), part[3]});
                }
            }
        } catch (java.io.IOException | NumberFormatException e) {
            kr.servermod.ServerMod.LOGGER.warn("손보기 이름표 파일을 읽지 못했습니다: {}", file);
        }
        return out;
    }

    /** 창밖 마네킹 번호(서버에서 세운 것) — 장면 화면에 넘긴다. */
    private static int watcherId = -1;
    private static net.minecraft.world.entity.decoration.Mannequin watcherFigure;

    /**
     * 프롤로그 「창문 너머」(11-01 사용자) — 원본 땅 박사 집 안에 서 있다가 장면이 도는 동안을 차례로 찍는다: 집 안 · 어두워짐 ·
     * 창밖 사람 눈(망원경 드는 중 · 확대) · 다시 어두워짐 · 내 눈으로 돌아옴 · 끝. 그다음 창밖에서 그 사람을 본 모습.
     */
    private static void watcherSteps() {
        STEPS.add(new Step(120, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode creative " + player.getName().getString());
            command(player, "time set noon");
            command(player, "weather clear");
        })));
        landShot("story0", new double[]{-447.5, 64, -958.5, 160, 0}, "watcher_0_house.png", 80);
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            // 혼자 하는 월드엔 원정 기능이 안 떠서 장 파일 값을 그대로 적는다(chapter_00.json 의 watcher)
            kr.servermod.story.StoryChapter.Watcher spot = new kr.servermod.story.StoryChapter.Watcher(net.minecraft.world.level.Level.OVERWORLD,
                    -455.5, 63.0, -992.5, -16.7F, -1.8F, 3);
            net.minecraft.world.entity.decoration.Mannequin figure = kr.servermod.story.StoryManager.makeWatcher(player.level(), spot);
            player.level().addFreshEntity(figure);
            watcherId = figure.getId();
            watcherFigure = figure;
        })));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, "watcher_1_fade.png", 4,
                minecraft -> minecraft.gui.setScreen(CutsceneScreen.preview(watcherId, 3))));
        // 서버는 시점이 바뀐 뒤(1초) 망원경을 눈에 댄다 — 여기서도 그쯤에
        STEPS.add(new Step(14, CameraType.FIRST_PERSON, 0, "watcher_2_raise.png", 13, minecraft -> onServer(minecraft,
                player -> watcherFigure.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND))));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "watcher_3_scope.png", 29, minecraft -> { }));
        STEPS.add(new Step(26, CameraType.FIRST_PERSON, 0, "watcher_4_fadeout.png", 25, minecraft -> { }));
        STEPS.add(new Step(16, CameraType.FIRST_PERSON, 0, "watcher_5_back.png", 15, minecraft -> { }));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "watcher_6_after.png", 29, minecraft -> { }));
        // 밖에서 본 창밖 사람 — 집 쪽에서 그 자리를 본다
        landShot("story0", new double[]{-455.5, 64, -984.5, 180, 0}, "watcher_7_figure.png", 40);
    }

    /**
     * 4장 「끊어진 다리」 땅속 무대(12-03) — 장 파일의 채우기 · 소품 · 구조물을 이 월드(하늘 위)에 그대로 짓고 자리마다 찍는다.
     * 땅 모양과 상관없이 지어지는 무대라 원본 땅 없이 본다. 하늘에 떠 있으니 껍데기에 구멍이 있으면 햇빛이 샌다(바깥 사진).
     * 처음은 게임의 빛 그대로, 뒤에 밤눈(야간 투시)으로 한 번 더 — 모양을 보려고.
     */
    private static void chapterFourStageSteps() {
        STEPS.add(new Step(80, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode creative " + player.getName().getString());
                command(player, "time set 18000");
                command(player, "gamerule advance_time false");
                command(player, "weather clear");
                kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(4);
                if (chapter != null) {
                    kr.servermod.story.StoryManager.buildStageForPreview(player.level(), chapter);
                }
            });
        }));
        double[][] views = {
                {-1658.5, 160, 1744.5, 90, 5}, {-1675.5, 160, 1744.5, 90, 35}, {-1697.5, 140, 1744.5, 90, 8},
                {-1698.5, 140, 1743.5, 90, 55}, {-1700.5, 113, 1744.5, 90, 2}, {-1716.5, 113, 1745.5, 150, 0},
                {-1759.5, 125, 1744.5, 90, 10}, {-1765.0, 125, 1739.5, 180, -35}};
        String[] names = {"door", "stairs", "ledge", "chasm", "gallery", "eye_closed", "hideout", "crevice"};
        for (int pass = 0; pass < 2; pass++) {
            String tag = pass == 0 ? "" : "_nv";
            if (pass == 1) {
                STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft,
                        player -> command(player, "effect give " + player.getName().getString() + " night_vision infinite 0 true"))));
            }
            for (int i = 0; i < views.length; i++) {
                stageShot(views[i], "ch4_" + (i + 1) + "_" + names[i] + tag + ".png", 40);
            }
            // 눈을 뜨게 하고 같은 자리에서
            STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> eyeCells(player.level(), true))));
            stageShot(new double[]{-1716.5, 113, 1745.5, 150, 0}, "ch4_9_eye_open" + tag + ".png", 30);
            stageShot(new double[]{-1700.5, 113, 1744.5, 90, 2}, "ch4_10_gallery_open" + tag + ".png", 30);
            STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> eyeCells(player.level(), false))));
        }
        // 무너진 틈 — 실제 무너뜨리기로 메우고 위에서 내려다본다
        STEPS.add(new Step(80, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(4);
            if (chapter != null) {
                kr.servermod.story.StoryCollapse.fire(player.level(), 4, 14, chapter.steps().get(14).flow().collapse());
                // 개발 창의 내장 서버엔 이야기 기능이 꺼져 있어 틱이 안 돈다 — 여기서 끝까지
                for (int i = 0; i < 80; i++) {
                    kr.servermod.story.StoryCollapse.tick();
                }
            }
        })));
        stageShot(new double[]{-1765.0, 134, 1728.5, 0, 25}, "ch4_11_collapsed.png", 40);
        // 바깥 — 하늘에 뜬 무대(껍데기 구멍 · 빛 새는 곳)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft,
                player -> command(player, "gamemode spectator " + player.getName().getString()))));
        stageShot(new double[]{-1700, 190, 1840, 180, 30}, "ch4_12_outside.png", 60);
        stageShot(new double[]{-1720, 128, 1744, 90, 10}, "ch4_13_inside_spectator.png", 40);
    }

    /**
     * 5장 「북극성호」 선장실 밑 숨은 방(12-04) — 장 파일의 채우기를 이 월드에 그대로 짓고(난파선은 없음, 방만) 안에서 찍는다.
     * 별돌 Ⅲ · Ⅶ · Ⅰ 을 켜고 금고(단계 set)를 연 모습, 되살린 일기장 두 쪽도.
     */
    private static void chapterFiveStageSteps() {
        STEPS.add(new Step(80, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode creative " + player.getName().getString());
                command(player, "time set noon");
                command(player, "gamerule advance_time false");
                command(player, "weather clear");
                kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(5);
                if (chapter != null) {
                    kr.servermod.story.StoryManager.buildStageForPreview(player.level(), chapter);
                }
            });
        }));
        for (int pass = 0; pass < 2; pass++) {
            String tag = pass == 0 ? "" : "_nv";
            if (pass == 1) {
                STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft,
                        player -> command(player, "effect give " + player.getName().getString() + " night_vision infinite 0 true"))));
            }
            // 물속에서 눈이 익는 데 시간이 걸린다(물속 시야는 600틱에 걸쳐 밝아짐) — 헤엄쳐 내려온 사람처럼 첫 사진은 오래 기다렸다 찍는다
            stageShot(new double[]{-43.5, 42, -77.5, 180, 0}, "ch5_1_stones" + tag + ".png", pass == 0 ? 300 : 40);
            stageShot(new double[]{-43.5, 42, -79.5, 0, 5}, "ch5_2_safe_closed" + tag + ".png", 30);
            stageShot(new double[]{-43.5, 45.2, -77.5, 180, 50}, "ch5_3_from_shaft" + tag + ".png", 30);
        }
        // 별돌 Ⅲ · Ⅶ · Ⅰ 을 차례로 누르고 금고를 연다(장 파일 6 · 7단계 — 내장 서버엔 이야기 기능이 꺼져 있어 바로)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(5);
            if (chapter == null) {
                return;
            }
            kr.servermod.story.StoryChapter.Objective goal = chapter.steps().get(6).objective();
            int done = 0;
            for (int k : goal.order()) {
                done = kr.servermod.story.StoryManager.press(player.level(), goal, done, goal.spots().get(k).at().getFirst());
            }
            for (kr.servermod.story.StoryChapter.Cell cell : chapter.steps().get(7).flow().set()) {
                player.level().setBlockAndUpdate(cell.pos(), kr.servermod.story.StoryManager.propState(cell.block()));
            }
        })));
        stageShot(new double[]{-43.5, 42, -77.5, 180, 0}, "ch5_4_stones_lit_nv.png", 30);
        stageShot(new double[]{-43.5, 42, -79.5, 0, 5}, "ch5_5_safe_open_nv.png", 30);
        List<kr.servermod.story.StoryBook.Clue> restored = new ArrayList<>();
        for (String[] line : kr.servermod.story.StoryBook.RESTORED) {
            restored.add(new kr.servermod.story.StoryBook.Clue(line[1], line[0], true));
        }
        for (int page = 0; page < 3; page++) {
            final int which = page;
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "ch5_6_diary_" + (page + 1) + ".png", minecraft -> {
                StoryBookScreen screen = new StoryBookScreen(new kr.servermod.story.StoryBook.Payload(kr.servermod.story.StoryBook.DIARY, restored));
                minecraft.gui.setScreen(screen);
                screen.showPage(which);
            }));
        }
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    /**
     * 6장 「별우물」 구름 위 꼭대기(12-04) — 장 파일의 채우기 · 소품 · 구조물을 이 월드 하늘에 짓고 찍는다(주민은 없음).
     * 도착 · 숨는 바위 · 문 · 별우물 안(꺼져 가는 별불 · 반쯤 뜬 눈) · 좋은 결말(신호기 빛기둥 · 오로라) · 나쁜 결말(떠진 눈) · 바깥.
     */
    private static void chapterSixStageSteps() {
        java.util.function.IntFunction<List<kr.servermod.story.StoryChapter.Cell>> set = step -> {
            kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(6);
            return chapter == null ? List.of() : chapter.steps().get(step).flow().set();
        };
        java.util.function.BiConsumer<ServerLevel, Integer> apply = (level, step) -> {
            for (kr.servermod.story.StoryChapter.Cell cell : set.apply(step)) {
                level.setBlockAndUpdate(cell.pos(), kr.servermod.story.StoryManager.propState(cell.block()));
            }
        };
        STEPS.add(new Step(100, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode creative " + player.getName().getString());
                command(player, "time set 18000");
                command(player, "gamerule advance_time false");
                command(player, "weather clear");
                kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(6);
                if (chapter != null) {
                    kr.servermod.story.StoryManager.buildStageForPreview(player.level(), chapter);
                }
            });
        }));
        stageShot(new double[]{-1679.5, 251, 1664.5, 180, 5}, "ch6_1_arrive.png", 60);
        stageShot(new double[]{-1683.5, 251, 1662.5, 160, 8}, "ch6_2_hide.png", 30);
        stageShot(new double[]{-1679.5, 251, 1652.5, 180, 0}, "ch6_3_door.png", 30);
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> apply.accept(player.level(), 9))));
        stageShot(new double[]{-1679.5, 250, 1637.5, 180, 25}, "ch6_4_well.png", 40);
        stageShot(new double[]{-1679.5, 252, 1618.5, 0, 35}, "ch6_5_eye_half.png", 30);
        // 좋은 결말 — 받침이 신호기로, 불이 다시, 눈이 감김 · 빛기둥 · 오로라(내장 서버엔 이야기 기능이 꺼져 있어 여기서 돌린다)
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            apply.accept(player.level(), 12);
            kr.servermod.story.StoryGlow.resetForTest();
            kr.servermod.story.StoryGlow.fire(player.level(), 6, 12,
                    new kr.servermod.story.StoryChapter.Glow(player.level().dimension(), new BlockPos(-1680, 251, 1630), 2000));
        })));
        for (int i = 0; i < 4; i++) {
            STEPS.add(new Step(40, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
                for (int k = 0; k < 40; k++) {
                    kr.servermod.story.StoryGlow.tick();
                }
            })));
        }
        stageShot(new double[]{-1679.5, 251, 1660.5, 180, -30}, "ch6_6_good_pillar.png", 40);
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            for (int k = 0; k < 40; k++) {
                kr.servermod.story.StoryGlow.tick();
            }
        })));
        stageShot(new double[]{-1679.5, 250, 1637.5, 180, -10}, "ch6_7_good_inside.png", 40);
        // 나쁜 결말 — 불이 꺼지고 눈이 떠짐
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            kr.servermod.story.StoryGlow.resetForTest();
            apply.accept(player.level(), 10);
            apply.accept(player.level(), 13);
        })));
        stageShot(new double[]{-1679.5, 252, 1618.5, 0, 35}, "ch6_8_bad_eye_open.png", 30);
        // 바깥 — 구름 위에 뜬 봉우리 끝
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft,
                player -> command(player, "gamemode spectator " + player.getName().getString()))));
        stageShot(new double[]{-1680, 262, 1712, 180, 12}, "ch6_9_outside.png", 60);
    }

    /** 이 월드 안에서 자리를 옮겨 찍는다. v = x · y · z · yaw · pitch. */
    private static void stageShot(double[] v, String shot, int ticks) {
        STEPS.add(new Step(ticks, CameraType.FIRST_PERSON, (float) v[4], shot, minecraft -> {
            onServer(minecraft, player -> player.teleport(new net.minecraft.world.level.portal.TeleportTransition(player.level(),
                    new net.minecraft.world.phys.Vec3(v[0], v[1], v[2]), net.minecraft.world.phys.Vec3.ZERO, (float) v[3], (float) v[4],
                    net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING)));
            minecraft.player.setYRot((float) v[3]);
        }));
    }

    /** 4장 얼음 속의 눈 칸을 떠진 · 감긴 모양으로(장 파일 7단계 "eye"). */
    private static void eyeCells(ServerLevel level, boolean open) {
        kr.servermod.story.StoryChapter chapter = kr.servermod.story.StoryEditMarkers.bundled(4);
        if (chapter == null) {
            return;
        }
        kr.servermod.story.StoryChapter.Eye eye = chapter.steps().get(7).flow().eye();
        for (kr.servermod.story.StoryChapter.Cell cell : open ? eye.open() : eye.closed()) {
            level.setBlockAndUpdate(cell.pos(), kr.servermod.story.StoryManager.propState(cell.block()));
        }
    }

    private static void editLand(Minecraft minecraft) {

        if (editQuit > 0 && --editQuit == 0) {
            minecraft.stop();
            return;
        }
        if (editWait < 0 || minecraft.player == null || minecraft.level == null || ++editWait < 60) {
            return;
        }
        editWait = -1;
        String[] p = System.getProperty("servermod.edit", "story0:-36.5:52:-88.5:90").split(":");
        onServer(minecraft, player -> {
            String name = player.getName().getString();
            command(player, "gamemode creative " + name);
            command(player, "effect give " + name + " night_vision infinite 0 true");
            ServerLevel land = kr.servermod.story.Expedition.edit(player.level().getServer(), p[0]);
            player.teleport(new net.minecraft.world.level.portal.TeleportTransition(land, new net.minecraft.world.phys.Vec3(
                    Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3])), net.minecraft.world.phys.Vec3.ZERO,
                    Float.parseFloat(p[4]), 0, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
            // -Dservermod.edit.chapter=1 — 그 장의 소품 · 구조물 · 인물 · 단계 이름표를 손보는 동안만 띄운다(끌 때 걷음, 11-22)
            String chapter = System.getProperty("servermod.edit.chapter");
            if (chapter != null) {
                kr.servermod.story.StoryChapter ch = kr.servermod.story.StoryEditMarkers.bundled(Integer.parseInt(chapter));
                if (ch != null) {
                    kr.servermod.story.StoryEditMarkers.show(land, ch, editNotes());
                }
            }
            // -Dservermod.edit.apply=파일 — "x y z 블록상태" 줄대로 놓기(손보기 뒤 원본과 다르게 남은 칸 되돌리기)
            String apply = System.getProperty("servermod.edit.apply");
            if (apply != null) {
                try {
                    kr.servermod.story.StoryEditMarkers.apply(land, java.nio.file.Path.of(apply));
                } catch (java.io.IOException | RuntimeException e) {
                    kr.servermod.ServerMod.LOGGER.error("손보기 — 파일대로 놓기 실패: {}", apply, e);
                }
            }
        });
        // -Dservermod.edit.quit=true — 놓고 나서 5초 뒤 저장하고 끈다(창 숨김으로 돌릴 때)
        if (Boolean.getBoolean("servermod.edit.quit")) {
            editQuit = 100;
        }
    }

    /**
     * 미리보기 사진에 사람 하나 — {@code p} = 모습 · x · z · yaw · (손에 든 것). 땅 높이는 그 자리 맨 위 블록에서 찾는다.
     * player 로 시작하면 기본 스킨(번호로 정한 UUID — 번호마다 다른 기본 스킨), 아니면 모드 스킨 이름.
     */
    private static void standFigure(ServerLevel land, String[] p) {
        double x = Double.parseDouble(p[1]);
        double z = Double.parseDouble(p[2]);
        float yaw = Float.parseFloat(p[3]);
        int y = land.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (int) Math.floor(x), (int) Math.floor(z));
        Mannequin figure;
        if (p[0].startsWith("player")) {
            figure = EntityTypes.MANNEQUIN.create(land, EntitySpawnReason.COMMAND);
            if (figure == null) {
                return;
            }
            UUID id = UUID.nameUUIDFromBytes(("servermod-preview-" + p[0]).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ((kr.servermod.mixin.MannequinAccessor) figure).servermod$setProfile(
                    net.minecraft.world.item.component.ResolvableProfile.createResolved(new com.mojang.authlib.GameProfile(id, p[0])));
            ((kr.servermod.mixin.MannequinAccessor) figure).servermod$setHideDescription(true);
        } else {
            figure = kr.servermod.story.StoryFigure.make(land, p[0], EntitySpawnReason.COMMAND);
            if (figure == null) {
                return;
            }
        }
        figure.snapTo(x, y, z, yaw, 0F);
        figure.setYHeadRot(yaw);
        figure.setYBodyRot(yaw);
        figure.setInvulnerable(true);
        if (p.length > 4) {
            figure.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(p[4]))));
        }
        figure.addTag(PREVIEW_TAG);
        land.addFreshEntity(figure);
    }

    private static void landShot(String template, double[] v, String shot, int ticks) {
        STEPS.add(new Step(ticks, CameraType.FIRST_PERSON, (float) v[4], shot, minecraft -> {
            onServer(minecraft, player -> {
                ServerLevel land = kr.servermod.story.Expedition.edit(player.level().getServer(), template);
                player.teleport(new net.minecraft.world.level.portal.TeleportTransition(land, new net.minecraft.world.phys.Vec3(v[0], v[1], v[2]),
                        net.minecraft.world.phys.Vec3.ZERO, (float) v[3], (float) v[4],
                        net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
            });
            minecraft.player.setYRot((float) v[3]);
        }));
    }

    private static void storySteps() {

        STEPS.add(new Step(140, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode survival " + player.getName().getString());
            command(player, "time set noon");
            command(player, "gamerule advance_time false");
            command(player, "weather clear");
            command(player, "difficulty easy");
            kr.servermod.story.StoryManager.current().reset(player.getUUID());
            player.teleportTo(-66.5, 70, 154.5);
        })));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 5, "story_1_captain.png", minecraft -> {
            onServer(minecraft, player -> kr.servermod.story.StoryManager.current().keepNpcsAndProps());
            minecraft.player.setYRot(-90);
        }));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 5, "story_2_start.png",
                minecraft -> onServer(minecraft, player -> kr.servermod.story.StoryManager.current().talk(player, "captain"))));
        STEPS.add(new Step(50, CameraType.FIRST_PERSON, 15, "story_3_ridge.png", minecraft -> {
            onServer(minecraft, player -> {
                int y = player.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, -62, 108);
                player.teleportTo(-61.5, y, 108.5);
            });
            minecraft.player.setYRot(180);
        }));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 20, "story_4_flag.png", minecraft -> {
            onServer(minecraft, player -> {
                player.teleportTo(-57.5, 70, 160.5);
                kr.servermod.story.StoryManager.current().inspect(player, new BlockPos(-55, 70, 160));
            });
            minecraft.player.setYRot(-90);
        }));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 5, "story_5_kill.png", minecraft -> onServer(minecraft, player -> {
            for (int i = 0; i < 2; i++) {
                net.minecraft.world.entity.monster.zombie.Zombie zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(player.level(),
                        net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                zombie.snapTo(player.getX() + 3, player.getY(), player.getZ() + i, 90, 0);
                player.level().addFreshEntity(zombie);
                zombie.hurtServer(player.level(), player.damageSources().playerAttack(player), 1000F);
            }
        })));
        STEPS.add(new Step(50, CameraType.FIRST_PERSON, 5, "story_6_end.png", minecraft -> {
            onServer(minecraft, player -> {
                player.teleportTo(-66.5, 70, 154.5);
                player.getInventory().add(new ItemStack(Items.SNOWBALL, 3));
                kr.servermod.story.StoryManager.current().talk(player, "captain");
            });
            minecraft.player.setYRot(-90);
        }));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 5, "story_7_command.png",
                minecraft -> minecraft.player.connection.sendCommand("원정")));
    }

    // =========================
    // 도전 공원(파쿠르) 예시안 — 10-27
    // =========================

    /**
     * 도전 공원 예시안을 서버 월드 사본(run/saves/parkourtest — 10-25 최신 백업에서 새로 복사, 원본은 그대로)에 짓고 찍는다.
     * 짓는 건 tools/parkour/generate.py 가 그 사본의 데이터팩에 써 둔 {@code function parkour:build}, 찍을 자리는
     * {@code run/parkour/cameras.json}({@code [{"shot", "x", "y", "z", "yaw", "pitch", "ticks"}]}) 그대로.
     *
     * <pre>
     * JAVA_TOOL_OPTIONS=-Dservermod.preview=parkour ./gradlew runClient --args="--quickPlaySingleplayer parkourtest"
     * </pre>
     */
    private static void parkourSteps() {

        java.nio.file.Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("parkour").resolve("cameras.json");
        com.google.gson.JsonArray shots;
        try {
            shots = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonArray();
        } catch (Exception e) {
            ServerMod.LOGGER.error("[parkour] 찍을 자리 파일을 못 읽었습니다: {}", file, e);
            return;
        }

        STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode spectator " + player.getName().getString());
                command(player, "time set noon");
                command(player, "gamerule advance_time false");
                command(player, "weather clear");
                command(player, "function parkour:build");
            });
        }));

        for (com.google.gson.JsonElement element : shots) {
            com.google.gson.JsonObject shot = element.getAsJsonObject();
            double x = shot.get("x").getAsDouble();
            double y = shot.get("y").getAsDouble();
            double z = shot.get("z").getAsDouble();
            float yaw = shot.get("yaw").getAsFloat();
            int ticks = shot.has("ticks") ? shot.get("ticks").getAsInt() : 50;
            STEPS.add(new Step(ticks, CameraType.FIRST_PERSON, shot.get("pitch").getAsFloat(), shot.get("shot").getAsString(),
                    minecraft -> siteView(minecraft, x, y, z, yaw)));
        }

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> hideHud(minecraft, false)));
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

    /**
     * 인벤토리 새 창 · 장식품 칸(10-23) — 진짜 인벤토리 화면을 연다(혼자 하는 월드의 내장 서버에도 장식품 칸이 있다).
     * 네더라이트 갑옷을 입히고 머리 장식품 칸에 왕관을 넣은 뒤: 새 창(GUI 3 · 4) → 레시피북(3 은 나란히, 4 는 좁은 화면) →
     * 3인칭 정면(왕관이 투구 대신) → 눈 단추를 진짜로 눌러 투구 보이기 → 창작 인벤토리 가방 탭(장식품 칸이 안 겹치는지).
     * 확인은 로그 {@code [inventory]}.
     */
    private static void inventorySteps() {

        int[] scale = {0};

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            scale[0] = minecraft.options.guiScale().get();
            CoinsHud.preview(1_191_691);
            onServer(minecraft, player -> {
                command(player, "gamemode survival " + player.getName().getString());
                player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
                player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
                player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
                player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(ModItems.ENCHANT_STONE, 3));
                Item[] hotbar = {Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE, Items.DIAMOND_AXE, ModItems.REINFORCE_HAMMER,
                        Items.COOKED_BEEF, Items.AIR, ModItems.RETURN_SCROLL, Items.AIR, Items.FISHING_ROD};
                for (int i = 0; i < hotbar.length; i++) {
                    player.getInventory().setItem(i, new ItemStack(hotbar[i], hotbar[i] == Items.COOKED_BEEF ? 32 : 1));
                }
                Item[] bag = {Items.OAK_LOG, Items.WHEAT, Items.CARROT, Items.AIR, Items.COBBLESTONE, Items.TORCH, Items.AIR,
                        Items.AIR, Items.BREAD, Items.GLASS, ModItems.SANTA_HAT, Items.IRON_INGOT};
                for (int i = 0; i < bag.length; i++) {
                    player.getInventory().setItem(9 + i, new ItemStack(bag[i], bag[i] == ModItems.SANTA_HAT || bag[i] == Items.AIR ? 1 : 32));
                }
                player.inventoryMenu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT).set(new ItemStack(ModItems.CROWN));
                // 눈 단추 상태는 월드에 남는다 — 지난 시험이 누른 채 끝났으면 되돌려 장식품이 보이게 시작
                if (!kr.servermod.cosmetic.CosmeticSlots.data(player).showsCosmetic(kr.servermod.cosmetic.CosmeticSlots.Part.HEAD)) {
                    kr.servermod.cosmetic.CosmeticSlots.toggle(player, kr.servermod.cosmetic.CosmeticSlots.Part.HEAD);
                }
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        // GUI 3 · 4 — 새 창, 그리고 레시피북
        for (int gui : new int[]{3, 4}) {
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "inv_gui" + gui + ".png", minecraft -> {
                minecraft.options.guiScale().set(gui);
                minecraft.resizeGui();
                // 레시피북은 월드마다 열림 상태가 기억된다 — 늘 닫힌 채로 시작해 단추로 연다
                minecraft.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
                minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
                hover(new int[]{-1, -1});
                Screen screen = minecraft.gui.screen();
                AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) screen;
                ServerMod.LOGGER.info("[inventory] GUI {} — 화면 {}×{} · 창 왼쪽 위 {},{} · 칸 {}개 · 장식품 칸 보임 {}", gui,
                        screen.width, screen.height, panel.servermod$getLeftPos(), panel.servermod$getTopPos(),
                        minecraft.player.inventoryMenu.slots.size(),
                        minecraft.player.inventoryMenu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT).isActive());
            }));
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "inv_gui" + gui + "_book.png", minecraft -> {
                Screen screen = minecraft.gui.screen();
                for (var widget : Screens.getWidgets(screen)) {
                    if (widget instanceof ImageButton book && widget.getX() < ((AbstractContainerScreenAccessor) screen).servermod$getLeftPos() + 100) {
                        pressAt(screen, new int[]{book.getX() + 5, book.getY() + 5});
                        break;
                    }
                }
            }));
            STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
                Screen screen = minecraft.gui.screen();
                ServerMod.LOGGER.info("[inventory] GUI {} 레시피북 연 뒤 창 왼쪽 {}", gui,
                        ((AbstractContainerScreenAccessor) screen).servermod$getLeftPos());
                // 레시피북은 다음 장면에도 열린 채 기억된다 — 닫아 둔다
                for (var widget : Screens.getWidgets(screen)) {
                    if (widget instanceof ImageButton book && widget.getX() < ((AbstractContainerScreenAccessor) screen).servermod$getLeftPos() + 100) {
                        pressAt(screen, new int[]{book.getX() + 5, book.getY() + 5});
                        break;
                    }
                }
                minecraft.gui.setScreen(null);
            }));
        }

        // 왕관이 투구 대신 → 눈 단추를 진짜로 눌러 투구 보이기
        STEPS.add(new Step(40, CameraType.THIRD_PERSON_FRONT, 0, "inv_cosmetic_crown.png", minecraft -> {
            minecraft.options.guiScale().set(scale[0]);
            minecraft.resizeGui();
            ServerMod.LOGGER.info("[inventory] {} 머리 장식품 칸 왕관 · 장식품 보이기",
                    kr.servermod.cosmetic.CosmeticSlots.data(minecraft.player).showsCosmetic(kr.servermod.cosmetic.CosmeticSlots.Part.HEAD)
                            ? "PASS" : "FAIL");
        }));
        STEPS.add(new Step(20, CameraType.THIRD_PERSON_FRONT, 0, null, minecraft -> {
            minecraft.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));
        STEPS.add(new Step(20, CameraType.THIRD_PERSON_FRONT, 0, "inv_eye_hover.png", minecraft -> {
            for (var widget : Screens.getWidgets(minecraft.gui.screen())) {
                if (widget instanceof InventoryLayout.EyeButton eye && eye.part() == kr.servermod.cosmetic.CosmeticSlots.Part.HEAD) {
                    hover(eye.previewCenter());
                    pressAt(minecraft.gui.screen(), eye.previewCenter());
                }
            }
        }));
        STEPS.add(new Step(40, CameraType.THIRD_PERSON_FRONT, 0, "inv_cosmetic_helmet.png", minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
            ServerMod.LOGGER.info("[inventory] {} 눈 단추를 누르면 투구 보이기",
                    kr.servermod.cosmetic.CosmeticSlots.data(minecraft.player).armorShown(kr.servermod.cosmetic.CosmeticSlots.Part.HEAD)
                            ? "PASS" : "FAIL");
        }));

        // 창작 인벤토리 가방 탭 — 장식품 칸이 핫바 줄에 겹치면 안 된다
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft,
                player -> command(player, "gamemode creative " + player.getName().getString()))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "inv_creative.png", minecraft -> {
            CreativeModeInventoryScreen creative = new CreativeModeInventoryScreen(minecraft.player,
                    minecraft.player.connection.enabledFeatures(), false);
            minecraft.gui.setScreen(creative);
            try {
                var select = CreativeModeInventoryScreen.class.getDeclaredMethod("selectTab", net.minecraft.world.item.CreativeModeTab.class);
                select.setAccessible(true);
                select.invoke(creative, BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(net.minecraft.world.item.CreativeModeTabs.INVENTORY));
            } catch (ReflectiveOperationException e) {
                ServerMod.LOGGER.info("[inventory] FAIL 창작 가방 탭을 못 엶 — {}", e.toString());
            }
            int hidden = 0;
            for (var slot : creative.getMenu().slots) {
                if (slot.container instanceof kr.servermod.cosmetic.CosmeticSlots.ClientContainer && slot.x < -1000) {
                    hidden++;
                }
            }
            ServerMod.LOGGER.info("[inventory] {} 창작 가방 탭에서 장식품 칸 {}개가 화면 밖", hidden == 4 ? "PASS" : "FAIL", hidden);
        }));

        // 창 꾸미기 팩을 끄면 인벤토리도 바닐라(11-04) — 끄고 열고, 다시 켜고 연다
        String[] pack = {null};
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> command(player, "gamemode survival " + player.getName().getString()));
            var repository = minecraft.getResourcePackRepository();
            for (String id : repository.getSelectedIds()) {
                if (id.contains("winter_gui")) {
                    pack[0] = id;
                }
            }
            ServerMod.LOGGER.info("[inventory] 창 꾸미기 팩 {} — 끈다", pack[0]);
            if (pack[0] != null) {
                repository.removePack(pack[0]);
                minecraft.reloadResourcePacks();
            }
        }));
        STEPS.add(new Step(120, CameraType.FIRST_PERSON, 0, null, minecraft -> {
        }));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "inv_pack_off.png", minecraft -> {
            minecraft.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
            AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) minecraft.gui.screen();
            var bag = minecraft.player.inventoryMenu.slots.get(net.minecraft.world.inventory.InventoryMenu.INV_SLOT_START);
            var shield = minecraft.player.inventoryMenu.slots.get(net.minecraft.world.inventory.InventoryMenu.SHIELD_SLOT);
            boolean vanilla = !InventoryLayout.enabled() && bag.x == 8 && bag.y == 84 && shield.x == 77 && shield.y == 62
                    && !minecraft.player.inventoryMenu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT).isActive();
            ServerMod.LOGGER.info("[inventory] {} 팩을 끄면 바닐라 인벤토리 — 새 창 {} · 가방 첫 칸 {},{} · 보조 손 {},{} · 장식품 칸 보임 {} · 창 왼쪽 위 {},{}",
                    vanilla ? "PASS" : "FAIL", InventoryLayout.enabled(), bag.x, bag.y, shield.x, shield.y,
                    minecraft.player.inventoryMenu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT).isActive(),
                    panel.servermod$getLeftPos(), panel.servermod$getTopPos());
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            // 서버가 "장식품 칸 안 보임"을 받았는지 · Shift+클릭한 산타 모자가 안 보이는 칸에 안 들어가는지
            var menu = player.inventoryMenu;
            var cosmetic = menu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT);
            ItemStack crown = cosmetic.getItem().copy();
            cosmetic.set(ItemStack.EMPTY);
            int hat = -1;
            for (int i = net.minecraft.world.inventory.InventoryMenu.INV_SLOT_START; i < net.minecraft.world.inventory.InventoryMenu.USE_ROW_SLOT_END; i++) {
                if (menu.slots.get(i).getItem().is(ModItems.SANTA_HAT)) {
                    hat = i;
                }
            }
            boolean told = !kr.servermod.cosmetic.CosmeticSlots.slotsShown(player);
            if (hat >= 0) {
                menu.quickMoveStack(player, hat);
            }
            boolean stayed = cosmetic.getItem().isEmpty();
            ServerMod.LOGGER.info("[inventory] {} 서버가 안 보임을 받음({}) · Shift+클릭한 산타 모자(칸 {})가 안 보이는 장식품 칸에 안 들어감({})",
                    told && stayed && hat >= 0 ? "PASS" : "FAIL", told, hat, stayed);
            if (!stayed) {
                // 들어갔으면 가방으로 되돌린다
                player.getInventory().add(cosmetic.getItem().copy());
            }
            cosmetic.set(crown);
        })));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            if (pack[0] != null) {
                minecraft.getResourcePackRepository().addPack(pack[0]);
                minecraft.reloadResourcePacks();
            }
        }));
        STEPS.add(new Step(120, CameraType.FIRST_PERSON, 0, null, minecraft -> {
        }));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "inv_pack_on_again.png", minecraft -> {
            minecraft.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
            var bag = minecraft.player.inventoryMenu.slots.get(net.minecraft.world.inventory.InventoryMenu.INV_SLOT_START);
            boolean layout = InventoryLayout.enabled() && bag.x != 8
                    && minecraft.player.inventoryMenu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT).isActive();
            ServerMod.LOGGER.info("[inventory] {} 다시 켜면 새 창 — 새 창 {} · 가방 첫 칸 {},{}", layout ? "PASS" : "FAIL",
                    InventoryLayout.enabled(), bag.x, bag.y);
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player ->
                ServerMod.LOGGER.info("[inventory] {} 다시 켜면 서버도 보임으로",
                        kr.servermod.cosmetic.CosmeticSlots.slotsShown(player) ? "PASS" : "FAIL"))));

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            CoinsHud.preview(-1);
        }));
    }

    /**
     * 핫바 겨울 꾸미기 켬/끔(10-23) — 켠 핫바 → 키(시험에서만 H 로 잠깐 묶음)를 눌러 끈 핫바 → 다시 켬. 키 이름 · 분류 이름이 번역되는지,
     * 누를 때마다 바뀌는지는 로그 {@code [hotbar]}.
     */
    /**
     * 선장(10-24) — /선장 시작 뒤 채팅의 "승선 마감까지" 줄이 진짜로 줄어드는지(1초 뒤 · 4초 뒤 글을 로그 {@code [voyage]} 로),
     * 그리고 승선 · 하선 창 모양.
     */
    private static void voyageSteps() {

        String[] lines = new String[2];

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.hud.getChat().clearMessages(false);
            // 혼자 하는 월드는 서버 기능(선장 명령)이 꺼져 있다 — 명령이 보내는 신호를 그대로 보낸다
            onServer(minecraft, player -> kr.servermod.gui.LiveCountdown.send(player, "  승선 마감까지 ", 252,
                    "  승선 마감 — 항해 중", 0x55FFFF));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "voyage_chat_1.png", minecraft -> lines[0] = lastChat(minecraft)));
        STEPS.add(new Step(60, CameraType.FIRST_PERSON, 0, "voyage_chat_2.png", minecraft -> {
            lines[1] = lastChat(minecraft);
            ServerMod.LOGGER.info("[voyage] {} 채팅 시간 줄이 줄어듦: \"{}\" → \"{}\"",
                    lines[0] != null && lines[0].contains("승선 마감까지") && !lines[0].equals(lines[1]) ? "PASS" : "FAIL",
                    lines[0], lines[1]);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "voyage_board.png", minecraft -> minecraft.gui.setScreen(
                new VoyageScreen(new kr.servermod.event.VoyageWindow.Payload(0, false, true, 252)))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "voyage_leave.png", minecraft -> minecraft.gui.setScreen(
                new VoyageScreen(new kr.servermod.event.VoyageWindow.Payload(0, true, false, 431)))));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
        }));
    }

    // =========================
    // 낚시(1.7.0) — 새 물고기 · 낚시꾼 창 · 바다 낚시 스팟 · 판정 창 · 진짜로 한 마리 낚기
    // =========================

    /** 진짜 낚기 — 판정 창이 열려 있으면 물고기가 판정선에 들 때 누른다(사람 대신). */
    private static boolean fishingAuto;
    private static String fishingLive;

    private static void fishingSteps() {

        // 혼자 하는 월드엔 서버 기능이 꺼져 있다(ServerMod 가 전용 서버에서만 켬) — 낚시 판 · 스팟만 여기서 켠다
        double[] deck = {0.5, 63, 0.5};
        kr.servermod.npc.NpcPosition anchor = new kr.servermod.npc.NpcPosition(deck[0], deck[1], deck[2], 0);
        kr.servermod.fishing.FishingSpots.VoyageAnchor.set(() -> anchor);
        kr.servermod.fishing.FishingSpots.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(kr.servermod.fishing.FishingGame::onServerStarted);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            kr.servermod.fishing.FishingGame.tick();
            kr.servermod.fishing.FishingSpots.tick(server.getLevel(kr.servermod.event.VoyageEvent.SEA), true, anchor);
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(kr.servermod.fishing.FishingGame.Press.TYPE,
                (payload, context) -> kr.servermod.fishing.FishingGame.handle(context.player(), payload));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            if (fishingAuto && minecraft.gui.screen() instanceof FishingScreen game && !game.ended()) {
                FishingScreen.previewMs = -1;
                if (game.duel().judge(game.local().round(), game.ms()) == kr.servermod.fishing.FishingDuel.Judgment.PERFECT) {
                    game.previewPress();
                }
            }
        });

        // 1. 바다 월드로 가 나무 발판(요트 대신)을 깐다 — 스팟은 바다에 누가 있으면 발판 둘레에 저절로 셋
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 10, null, minecraft -> onServer(minecraft, player -> {
            command(player, "gamemode survival " + player.getName().getString());
            command(player, "time set noon");
            command(player, "weather clear");
            ServerLevel sea = player.level().getServer().getLevel(kr.servermod.event.VoyageEvent.SEA);
            BlockPos base = BlockPos.containing(deck[0], deck[1] - 1, deck[2]);
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    sea.setBlockAndUpdate(base.offset(dx, 0, dz), Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
            }
            player.teleport(new net.minecraft.world.level.portal.TeleportTransition(sea, new net.minecraft.world.phys.Vec3(deck[0], deck[1], deck[2]),
                    net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.FISHING_ROD));
            player.getInventory().setSelectedSlot(0);
        })));
        // 2. 첫 스팟을 바라본다
        STEPS.add(new Step(50, CameraType.FIRST_PERSON, 12, "fishing_spots.png", minecraft -> onServer(minecraft, player -> {
            List<net.minecraft.world.phys.Vec3> centers = kr.servermod.fishing.FishingSpots.centers();
            ServerMod.LOGGER.info("[fishing] {} 바다에 스팟 {}개: {}", centers.size() == kr.servermod.fishing.FishingSpots.COUNT ? "PASS" : "FAIL",
                    centers.size(), centers);
            if (!centers.isEmpty()) {
                face(minecraft, player, deck[0], deck[2], centers.getFirst());
            }
        })));
        // 3. 가까이 — 스팟 앞 세 칸에 발판 한 칸을 놓고 선다
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 18, "fishing_spot_close.png", minecraft -> onServer(minecraft, player -> {
            List<net.minecraft.world.phys.Vec3> centers = kr.servermod.fishing.FishingSpots.centers();
            if (centers.isEmpty()) {
                return;
            }
            net.minecraft.world.phys.Vec3 c = centers.getFirst();
            double dx = deck[0] - c.x;
            double dz = deck[2] - c.z;
            double len = Math.max(0.01, Math.hypot(dx, dz));
            double sx = c.x + dx / len * 4.5;
            double sz = c.z + dz / len * 4.5;
            player.level().setBlockAndUpdate(BlockPos.containing(sx, c.y - 1, sz), Blocks.SPRUCE_PLANKS.defaultBlockState());
            player.teleportTo(Math.floor(sx) + 0.5, c.y, Math.floor(sz) + 0.5);
            face(minecraft, player, Math.floor(sx) + 0.5, Math.floor(sz) + 0.5, c);
        })));
        // 4. 진짜로 낚기 — 스팟에 찌를 던지고(바로 앞이라 스팟 안) 입질을 만든 뒤 당긴다 → 서버가 판정 창을 연다
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 30, null, minecraft ->
                minecraft.gameMode.useItem(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND)));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 30, null, minecraft -> onServer(minecraft, player -> {
            boolean inSpot = player.fishing != null && kr.servermod.fishing.FishingSpots.inSpot(player.fishing);
            ServerMod.LOGGER.info("[fishing] {} 찌를 던짐 · 스팟 안 {}", player.fishing != null ? "PASS" : "FAIL", inSpot);
            if (player.fishing != null) {
                ((kr.servermod.mixin.FishingHookAccessor) player.fishing).servermod$setNibble(60);
            }
        })));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_live_open.png", 16, minecraft ->
                minecraft.gameMode.useItem(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND)));
        STEPS.add(new Step(200, CameraType.FIRST_PERSON, 30, null, minecraft -> {
            boolean open = minecraft.gui.screen() instanceof FishingScreen;
            ServerMod.LOGGER.info("[fishing] {} 입질에 당기면 서버가 판정 창을 엶", open ? "PASS" : "FAIL");
            fishingLive = null;
            fishingAuto = true;
        }));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 30, null, minecraft -> {
            fishingAuto = false;
            onServer(minecraft, player -> {
                int fish = 0;
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    if (kr.servermod.fishing.FishSpecies.of(player.getInventory().getItem(i).getItem()) != null) {
                        fish += player.getInventory().getItem(i).getCount();
                    }
                }
                ServerMod.LOGGER.info("[fishing] {} 사람 대신 정확을 눌러 한 마리 낚음 — 가방의 새 물고기 {}마리", fish > 0 ? "PASS" : "FAIL", fish);
            });
        }));
        // 5. 판정 창 — 시각을 정해 두고 상태마다
        kr.servermod.fishing.FishingDuel common = kr.servermod.fishing.FishingDuel.forTier(kr.servermod.fishing.FishSpecies.Tier.COMMON, 31L);
        kr.servermod.fishing.FishingDuel big = kr.servermod.fishing.FishingDuel.forTier(kr.servermod.fishing.FishSpecies.Tier.BIG, 57L);
        kr.servermod.fishing.FishingDuel legend = kr.servermod.fishing.FishingDuel.forTier(kr.servermod.fishing.FishSpecies.Tier.LEGEND, 91L);
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_game_common.png", minecraft -> {
            FishingScreen.previewMs = common.nextPerfect(0, 2_000) - 220;
            minecraft.gui.setScreen(new FishingScreen(new kr.servermod.fishing.FishingGame.Start(0,
                    kr.servermod.fishing.FishSpecies.Tier.COMMON.ordinal(), common)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_game_perfect.png", minecraft -> {
            FishingScreen game = new FishingScreen(new kr.servermod.fishing.FishingGame.Start(0,
                    kr.servermod.fishing.FishSpecies.Tier.UNCOMMON.ordinal(), kr.servermod.fishing.FishingDuel.forTier(
                    kr.servermod.fishing.FishSpecies.Tier.UNCOMMON, 31L)));
            long at = game.duel().nextPerfect(0, 2_000);
            FishingScreen.previewMs = at;
            game.previewPress();
            FishingScreen.previewMs = at + 160;
            minecraft.gui.setScreen(game);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_game_big.png", minecraft -> {
            FishingScreen game = new FishingScreen(new kr.servermod.fishing.FishingGame.Start(0,
                    kr.servermod.fishing.FishSpecies.Tier.BIG.ordinal(), big));
            game.previewState(2, 1);
            game.previewPop(kr.servermod.fishing.FishingDuel.Judgment.MISS, 0.3, 3_000);
            FishingScreen.previewMs = 3_250;
            minecraft.gui.setScreen(game);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_game_legend.png", minecraft -> {
            FishingScreen.previewMs = 1_400;
            minecraft.gui.setScreen(new FishingScreen(new kr.servermod.fishing.FishingGame.Start(0,
                    kr.servermod.fishing.FishSpecies.Tier.LEGEND.ordinal(), legend)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_game_caught.png", minecraft -> {
            FishingScreen game = new FishingScreen(new kr.servermod.fishing.FishingGame.Start(7,
                    kr.servermod.fishing.FishSpecies.Tier.BIG.ordinal(), big));
            FishingScreen.previewMs = 5_000;
            game.accept(new kr.servermod.fishing.FishingGame.Result(7, 3, 0, 3, 2, 1,
                    BuiltInRegistries.ITEM.getKey(kr.servermod.fishing.FishSpecies.MARLIN.item())));
            minecraft.gui.setScreen(game);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 30, "fishing_game_escaped.png", minecraft -> {
            FishingScreen game = new FishingScreen(new kr.servermod.fishing.FishingGame.Start(8,
                    kr.servermod.fishing.FishSpecies.Tier.COMMON.ordinal(), common));
            FishingScreen.previewMs = 9_000;
            game.accept(new kr.servermod.fishing.FishingGame.Result(8, 4, 2, 0, 0, 2,
                    BuiltInRegistries.ITEM.getKey(kr.servermod.fishing.FishSpecies.CRUCIAN_CARP.item())));
            minecraft.gui.setScreen(game);
        }));
        // 6. 밤 — 부표 꼭대기 등이 빛난다
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 12, "fishing_spots_night.png", minecraft -> {
            FishingScreen.previewMs = -1;
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> {
                command(player, "time set midnight");
                player.teleportTo(deck[0], deck[1], deck[2]);
                List<net.minecraft.world.phys.Vec3> centers = kr.servermod.fishing.FishingSpots.centers();
                if (!centers.isEmpty()) {
                    face(minecraft, player, deck[0], deck[2], centers.getFirst());
                }
            });
        }));
        // 7. 새 물고기 — 가방(일반 9 · 대어 5) · 낚시꾼 창
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "fishing_items.png", minecraft -> {
            onServer(minecraft, player -> {
                command(player, "time set noon");
                List<Item> regular = kr.servermod.fishing.FishItems.regular();
                List<Item> bigs = kr.servermod.fishing.FishItems.big();
                for (int i = 0; i < 9; i++) {
                    player.getInventory().setItem(i, new ItemStack(regular.get(i), 1 + i * 3));
                }
                for (int i = 0; i < bigs.size(); i++) {
                    player.getInventory().setItem(9 + i, new ItemStack(bigs.get(i)));
                }
            });
            minecraft.execute(() -> minecraft.gui.setScreen(
                    new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player)));
        }));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "fishing_shop.png", minecraft ->
                minecraft.gui.setScreen(new ShopScreen(samplePayload(true, true)))));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    /**
     * 대어 3D 모델(11-23 사용자 "대어 3D만 해봐 일단") — 다섯 마리를 하나씩 들고 1인칭 · 앞에서 본 3인칭, 땅에 떨어진 모습,
     * 액자, 가방(그림 그대로인지)을 찍는다.
     * JAVA_TOOL_OPTIONS="-Dservermod.preview=bigfish -Dservermod.hidden=true" ./gradlew runClient --args="--quickPlaySingleplayer wingtest"
     */
    private static void bigFishSteps() {

        List<Item> bigs = kr.servermod.fishing.FishItems.big();
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.hud.getChat().clearMessages(false);
            onServer(minecraft, player -> {
                command(player, "gamemode survival " + player.getName().getString());
                command(player, "weather clear");
                player.getInventory().clearContent();
                clearPreview(player);
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        for (Item fish : bigs) {
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(fish).getPath();
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "bigfish_" + id + "_first.png", minecraft -> {
                minecraft.gui.hud.getChat().clearMessages(false);
                onServer(minecraft, player -> {
                    player.getInventory().setItem(0, new ItemStack(fish));
                    player.getInventory().setSelectedSlot(0);
                });
            }));
            STEPS.add(new Step(25, CameraType.THIRD_PERSON_FRONT, 0, "bigfish_" + id + "_front.png", null));
            STEPS.add(new Step(25, CameraType.THIRD_PERSON_BACK, 0, "bigfish_" + id + "_back.png", null));
        }
        // 땅 — 앞에 한 줄로 떨어뜨린다(안 주워지게)
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 35, "bigfish_ground.png", minecraft -> onServer(minecraft, player -> {
            player.getInventory().clearContent();
            for (int i = 0; i < bigs.size(); i++) {
                net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(player.level(),
                        player.getX() - 3.2 + i * 1.6, player.getY() + 0.2, player.getZ() + 3.5, new ItemStack(bigs.get(i)), 0, 0, 0);
                drop.setNeverPickUp();
                drop.setUnlimitedLifetime();
                drop.addTag(PREVIEW_TAG);
                player.level().addFreshEntity(drop);
            }
        })));
        // 액자 — 앞 벽에 다섯 개
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 0, "bigfish_frames.png", minecraft -> onServer(minecraft, player -> {
            clearPreview(player);
            ServerLevel level = player.level();
            BlockPos base = BlockPos.containing(player.getX(), player.getY(), player.getZ() + 6);
            for (int dx = -4; dx <= 4; dx++) {
                for (int dy = 0; dy <= 3; dy++) {
                    level.setBlockAndUpdate(base.offset(dx, dy, 0), Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
            }
            for (int i = 0; i < bigs.size(); i++) {
                BlockPos at = base.offset(-4 + i * 2, i % 2 == 0 ? 1 : 2, -1);
                net.minecraft.world.entity.decoration.ItemFrame frame = new net.minecraft.world.entity.decoration.ItemFrame(level, at,
                        net.minecraft.core.Direction.NORTH);
                frame.setItem(new ItemStack(bigs.get(i)), false);
                frame.addTag(PREVIEW_TAG);
                level.addFreshEntity(frame);
            }
        })));
        // 가방 — 그림(평면)이 그대로인지
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "bigfish_gui.png", minecraft -> {
            onServer(minecraft, player -> {
                for (int i = 0; i < bigs.size(); i++) {
                    player.getInventory().setItem(i, new ItemStack(bigs.get(i)));
                }
            });
            minecraft.execute(() -> minecraft.gui.setScreen(new InventoryScreen(minecraft.player)));
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> {
                clearPreview(player);
                BlockPos base = BlockPos.containing(player.getX(), player.getY(), player.getZ() + 6);
                for (int dx = -4; dx <= 4; dx++) {
                    for (int dy = 0; dy <= 3; dy++) {
                        player.level().setBlockAndUpdate(base.offset(dx, dy, 0), Blocks.AIR.defaultBlockState());
                    }
                }
                player.getInventory().clearContent();
            });
        }));
    }

    /** 서 있는 자리(x, z)에서 그 점을 보게(가로 방향만). */
    private static void face(Minecraft minecraft, ServerPlayer player, double x, double z, net.minecraft.world.phys.Vec3 target) {
        float yaw = (float) (Math.toDegrees(Math.atan2(target.z - z, target.x - x)) - 90.0);
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        // 방향은 클라이언트가 쥐고 있다 — 클라이언트 쪽을 돌리면 다음 움직임 신호로 서버도 따라온다
        minecraft.execute(() -> {
            if (minecraft.player != null) {
                minecraft.player.setYRot(yaw);
                minecraft.player.setYHeadRot(yaw);
            }
        });
    }

    /** 채팅 맨 아래 줄 글. */
    private static String lastChat(Minecraft minecraft) {
        java.util.List<net.minecraft.client.multiplayer.chat.GuiMessage> all =
                ((kr.servermod.mixin.ChatComponentAccessor) minecraft.gui.hud.getChat()).servermod$allMessages();
        return all.isEmpty() ? null : all.getFirst().content().getString();
    }

    private static void hotbarSteps() {

        String[] pack = {null};
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            WinterHotbar.set(true);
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
        // 겨울 핫바 팩은 기본 꺼짐(11-05) — 처음엔 바닐라 핫바, 목록에는 있어야 한다. 켜고 나서 겨울 핫바
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 10, "hotbar_default.png", minecraft -> {
            var repository = minecraft.getResourcePackRepository();
            pack[0] = repository.getAvailableIds().stream().filter(id -> id.contains("winter_hotbar")).findFirst().orElse(null);
            boolean off = pack[0] != null && !repository.getSelectedIds().contains(pack[0]);
            boolean window = repository.getSelectedIds().stream().anyMatch(id -> id.contains("winter_gui"));
            ServerMod.LOGGER.info("[hotbar] {} 겨울 핫바 팩 {} — 목록에 있고 기본 꺼짐 · 창 꾸미기 팩은 켜져 있음 {}",
                    off && window ? "PASS" : "FAIL", pack[0], window);
        }));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "hotbar_packs.png", minecraft -> minecraft.gui.setScreen(
                new net.minecraft.client.gui.screens.packs.PackSelectionScreen(minecraft.getResourcePackRepository(), repository -> {
                }, minecraft.getResourcePackDirectory(), Component.literal("리소스 팩")))));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            if (pack[0] != null) {
                minecraft.getResourcePackRepository().addPack(pack[0]);
                minecraft.reloadResourcePacks();
            }
        }));
        STEPS.add(new Step(120, CameraType.FIRST_PERSON, 0, null, minecraft -> {
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 10, "hotbar_on.png", minecraft -> {
            var key = WinterHotbar.previewKey();
            ServerMod.LOGGER.info("[hotbar] {} 키 '{}' · 분류 '{}' · 기본 키 없음 {} · 지금 {}",
                    key != null ? "PASS" : "FAIL",
                    key == null ? "?" : Component.translatable(key.getName()).getString(),
                    key == null ? "?" : key.getCategory().label().getString(),
                    key != null && key.isUnbound(), WinterHotbar.on() ? "켜짐" : "꺼짐");
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 10, "hotbar_off.png", minecraft -> {
            WinterHotbar.previewPress();
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 10, null, minecraft -> {
            ServerMod.LOGGER.info("[hotbar] {} 키를 누르면 꺼짐", !WinterHotbar.on() ? "PASS" : "FAIL");
            WinterHotbar.previewPress();
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 10, null, minecraft -> {
            ServerMod.LOGGER.info("[hotbar] {} 한 번 더 누르면 켜짐", WinterHotbar.on() ? "PASS" : "FAIL");
            WinterHotbar.previewUnbind();
            if (pack[0] != null) {
                minecraft.getResourcePackRepository().removePack(pack[0]);
                minecraft.reloadResourcePacks();
            }
        }));
    }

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
        // 화로 · 양조대는 불 · 진행 화살표가 반쯤 찬 모습으로(진행 그림이 잎 색 판 위에서 보이는지). 제목은 바닐라 이름 그대로(한국어)
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_furnace.png", minecraft -> onServer(minecraft,
                player -> openFurnace(player, "container.furnace", FurnaceMenu::new))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_blast_furnace.png", minecraft -> onServer(minecraft,
                player -> openFurnace(player, "container.blast_furnace", net.minecraft.world.inventory.BlastFurnaceMenu::new))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_smoker.png", minecraft -> onServer(minecraft,
                player -> openFurnace(player, "container.smoker", net.minecraft.world.inventory.SmokerMenu::new))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_crafting.png", minecraft -> onServer(minecraft,
                player -> player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CraftingMenu(id, inventory),
                        Component.translatable("container.crafting"))))));
        // 바닐라 창을 잎 색으로 다시 칠한 것 — 나머지 창도 한 장씩
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_brewing.png", minecraft -> onServer(minecraft, player -> {
            SimpleContainer slots = new SimpleContainer(5);
            slots.setItem(0, new ItemStack(Items.POTION));
            slots.setItem(3, new ItemStack(Items.NETHER_WART));
            slots.setItem(4, new ItemStack(Items.BLAZE_POWDER, 3));
            net.minecraft.world.inventory.SimpleContainerData data = new net.minecraft.world.inventory.SimpleContainerData(2);
            data.set(0, 150);
            data.set(1, 12);
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new net.minecraft.world.inventory.BrewingStandMenu(id, inventory, slots, data),
                    Component.translatable("container.brewing")));
        })));
        // 파일 이름 · 바닐라 제목(번역 키) · 창
        Object[][] menus = {
                {"anvil", "container.repair", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.AnvilMenu(id, inventory)},
                {"enchanting", "container.enchant", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.EnchantmentMenu(id, inventory)},
                {"stonecutter", "container.stonecutter", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.StonecutterMenu(id, inventory)},
                {"loom", "container.loom", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.LoomMenu(id, inventory)},
                {"grindstone", "container.grindstone_title", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.GrindstoneMenu(id, inventory)},
                {"smithing", "container.upgrade", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.SmithingMenu(id, inventory)},
                {"hopper", "container.hopper", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.HopperMenu(id, inventory)},
                {"crafter", "container.crafter", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.CrafterMenu(id, inventory)},
                {"cartography", "container.cartography_table", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.CartographyTableMenu(id, inventory)},
                {"shulker", "container.shulkerBox", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.ShulkerBoxMenu(id, inventory)},
                {"dispenser", "container.dispenser", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.DispenserMenu(id, inventory)},
                {"villager", "entity.minecraft.villager.farmer", (net.minecraft.world.inventory.MenuConstructor) (id, inventory, p) -> new net.minecraft.world.inventory.MerchantMenu(id, inventory)},
        };
        for (Object[] menu : menus) {
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_" + menu[0] + ".png", minecraft -> onServer(minecraft, player -> player.openMenu(
                    new SimpleMenuProvider((net.minecraft.world.inventory.MenuConstructor) menu[2], Component.translatable((String) menu[1]))))));
        }
        // 블록 · 동물의 창(냄비 · 신호기 · 말 · 당나귀 · 노틸러스) — 먼저 놓아 두고(같은 틱에 열면 클라이언트에 아직 없어 연결이 끊긴다)
        // 다음 단계부터 하나씩 연다
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            player.closeContainer();
            BlockPos at = player.blockPosition();
            player.level().setBlockAndUpdate(at.offset(3, 0, 0),
                    BuiltInRegistries.BLOCK.getValue(Identifier.parse("farmersdelight:cooking_pot")).defaultBlockState());
            player.level().setBlockAndUpdate(at.offset(-3, 0, 0), Blocks.BEACON.defaultBlockState());
            // 창은 가까이(몇 칸 안)에서만 열린 채로 있다 — 멀면 열리자마자 닫힌다
            for (String[] animal : new String[][]{{"horse", "0", "4"}, {"donkey", "0", "6"}, {"nautilus", "2", "-3"}}) {
                Entity entity = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse("minecraft:" + animal[0]))
                        .create(player.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                BlockPos spot = at.offset(Integer.parseInt(animal[1]), 0, Integer.parseInt(animal[2]));
                if (animal[0].equals("nautilus")) {
                    // 땅 위에 두면 금방 마른다 — 물 한 칸 안에
                    player.level().setBlockAndUpdate(spot, Blocks.WATER.defaultBlockState());
                }
                entity.setPos(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
                entity.addTag(PREVIEW_TAG);
                entity.addTag("gui_" + animal[0]);
                if (entity instanceof net.minecraft.world.entity.Mob mob) {
                    mob.setNoAi(true);
                }
                if (entity instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse) {
                    horse.setTamed(true);
                }
                if (entity instanceof net.minecraft.world.entity.animal.equine.AbstractChestedHorse chested) {
                    chested.setChest(true);
                }
                if (entity instanceof net.minecraft.world.entity.TamableAnimal tamable) {
                    tamable.setTame(true, false);
                }
                player.level().addFreshEntity(entity);
            }
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_cooking_pot.png", minecraft -> onServer(minecraft, player -> {
            if (player.level().getBlockEntity(player.blockPosition().offset(3, 0, 0)) instanceof net.minecraft.world.MenuProvider pot) {
                player.openMenu(pot);
            }
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_beacon.png", minecraft -> onServer(minecraft, player -> {
            if (player.level().getBlockEntity(player.blockPosition().offset(-3, 0, 0)) instanceof net.minecraft.world.MenuProvider beacon) {
                player.openMenu(beacon);
            }
        })));
        for (String animal : new String[]{"horse", "donkey", "nautilus"}) {
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_" + animal + ".png", minecraft -> onServer(minecraft, player -> {
                player.closeContainer();
                var found = player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(16),
                        each -> each.entityTags().contains("gui_" + animal));
                ServerMod.LOGGER.info("[gui] {} {}마리 {}", animal, found.size(), found.stream().map(each -> each.getType().toShortString()
                        + (each instanceof net.minecraft.world.entity.TamableAnimal tamable ? " 길들임 " + tamable.isTame() : "")).toList());
                found.forEach(each -> {
                    if (each instanceof net.minecraft.world.entity.HasCustomInventoryScreen screen) {
                        screen.openCustomInventoryScreen(player);
                    }
                });
            })));
        }
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            player.closeContainer();
            clearPreview(player);
            player.level().setBlockAndUpdate(player.blockPosition().offset(3, 0, 0), Blocks.AIR.defaultBlockState());
            player.level().setBlockAndUpdate(player.blockPosition().offset(-3, 0, 0), Blocks.AIR.defaultBlockState());
            player.level().setBlockAndUpdate(player.blockPosition().offset(2, 0, -3), Blocks.AIR.defaultBlockState());
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_inventory.png", minecraft -> {
            minecraft.player.closeContainer();
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));
        // 리소스팩 목록 — 겨울 창 꾸미기 팩의 그림 · 설명 두 줄이 잘리지 않는지(바꾸지 않고 닫는다)
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 10, "gui_packs.png", minecraft -> minecraft.gui.setScreen(
                new net.minecraft.client.gui.screens.packs.PackSelectionScreen(minecraft.getResourcePackRepository(), repository -> {
                }, minecraft.getResourcePackDirectory(), Component.translatable("resourcePack.title")))));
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
    // =========================
    // 시즌패스 겨울 옷(1.7.0, 11-24) — clothes
    // =========================

    /** 마네킹 넷에 세트로 — 머리 · 윗옷 · 바지 · 신발. 겨울 옷 열 벌이 한 번씩은 나온다. */
    private static final Item[][] OUTFITS = {
            {ModItems.SANTA_HAT, ModItems.SANTA_COAT, ModItems.SANTA_PANTS, ModItems.SANTA_BOOTS},
            {ModItems.POMPOM_BEANIE, ModItems.CHRISTMAS_SWEATER, ModItems.CANDY_LEGGINGS, ModItems.POMPOM_BOOTS},
            {ModItems.SNOWFLAKE_CROWN, ModItems.FROST_VEST, ModItems.SKI_PANTS, ModItems.ICE_SKATES},
            {ModItems.REINDEER_HEADBAND, ModItems.FROST_VEST, ModItems.CANDY_LEGGINGS, ModItems.REINDEER_BOOTS}};
    private static final EquipmentSlot[] OUTFIT_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};

    private static double outfitX(int index) {
        return stageX + (index - (OUTFITS.length - 1) / 2.0) * 1.7;
    }

    /** 세트 마네킹 넷을 (다시) 세운다 — yaw 180 이면 이쪽(북쪽)을, 90 이면 서쪽을 본다. */
    private static void spawnOutfits(ServerPlayer player, float yaw) {
        ServerLevel level = player.level();
        level.getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(48),
                each -> each.entityTags().contains(PREVIEW_TAG)).forEach(Entity::discard);
        for (int i = 0; i < OUTFITS.length; i++) {
            Mannequin mannequin = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
            mannequin.snapTo(outfitX(i), stageY, stageZ + HEAD_ROW, yaw, 0);
            mannequin.setYHeadRot(yaw);
            mannequin.setYBodyRot(yaw);
            for (int slot = 0; slot < OUTFIT_SLOTS.length; slot++) {
                mannequin.setItemSlot(OUTFIT_SLOTS[slot], new ItemStack(OUTFITS[i][slot]));
            }
            ((kr.servermod.mixin.MannequinAccessor) mannequin).servermod$setHideDescription(true);
            mannequin.addTag(PREVIEW_TAG);
            level.addFreshEntity(mannequin);
        }
    }

    /**
     * {@code clothes} — 겨울 옷 세트를 입은 마네킹 넷 앞 · 뒤 · 옆 · 하나씩 가까이(clothes_*.png), 내 캐릭터가 겉날개를 입은 채
     * 장식품 칸에 옷을 넣은 모습(겉날개와 옷이 같이 보여야 한다), 그 인벤토리.
     */
    private static void clothesSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            onServer(minecraft, player -> command(player, "gamemode creative " + player.getName().getString()));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 8, "clothes_row_front.png", minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                stageX = player.getX();
                stageY = player.getY();
                stageZ = player.getZ();
                // 뒤에서도 찍게 발판을 넓힌다(기본 발판은 마네킹 줄 뒤로 3칸뿐)
                BlockPos floor = BlockPos.containing(stageX, stageY - 1, stageZ);
                for (int dx = -7; dx <= 7; dx++) {
                    for (int dz = -4; dz <= 10; dz++) {
                        if (player.level().getBlockState(floor.offset(dx, 0, dz)).isAir()) {
                            player.level().setBlockAndUpdate(floor.offset(dx, 0, dz), Blocks.SNOW_BLOCK.defaultBlockState());
                        }
                    }
                }
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
                spawnOutfits(player, 180);
                player.teleportTo(stageX, stageY, stageZ - 1.5);
            });
            minecraft.player.setYRot(0);
        }));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 8, "clothes_row_back.png",
                minecraft -> lookAt(minecraft, stageX, stageZ + HEAD_ROW + 5, 180)));
        // 옆모습 — 카메라를 옮기면 옆 마네킹에 가리니, 마네킹을 서쪽으로 돌려 세운다
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 8, "clothes_row_side.png", minecraft -> {
            onServer(minecraft, player -> spawnOutfits(player, 90));
            lookAt(minecraft, stageX, stageZ - 1.5, 0);
        }));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 8, null, minecraft -> onServer(minecraft, player -> spawnOutfits(player, 180))));
        for (int i = 0; i < OUTFITS.length; i++) {
            int index = i;
            STEPS.add(new Step(25, CameraType.FIRST_PERSON, 18, "clothes_" + i + "_front.png",
                    minecraft -> lookAt(minecraft, outfitX(index), stageZ + HEAD_ROW - 2.3, 0)));
        }

        // 내 캐릭터 — 진짜 몸통 칸엔 겉날개, 장식품 칸엔 산타 세트(겉날개를 입어도 옷이 보이고 겉날개도 그대로)
        STEPS.add(new Step(40, CameraType.THIRD_PERSON_BACK, 12, "clothes_elytra_back.png", minecraft -> {
            onServer(minecraft, player -> {
                player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(48),
                        each -> each.entityTags().contains(PREVIEW_TAG)).forEach(Entity::discard);
                player.teleportTo(stageX, stageY, stageZ);
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                player.setAttached(kr.servermod.cosmetic.CosmeticSlots.DATA, new kr.servermod.cosmetic.CosmeticSlots.Data(List.of(
                        new ItemStack(ModItems.SANTA_HAT), new ItemStack(ModItems.SANTA_COAT),
                        new ItemStack(ModItems.SANTA_PANTS), new ItemStack(ModItems.SANTA_BOOTS)), 0));
            });
            minecraft.player.setYRot(0);
            minecraft.player.setYHeadRot(0);
            minecraft.player.setYBodyRot(0);
        }));
        STEPS.add(new Step(30, CameraType.THIRD_PERSON_FRONT, 12, "clothes_elytra_front.png", null));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "clothes_inventory.png", minecraft -> {
            hideHud(minecraft, false);
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            onServer(minecraft, player -> {
                player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                player.setAttached(kr.servermod.cosmetic.CosmeticSlots.DATA, kr.servermod.cosmetic.CosmeticSlots.Data.EMPTY);
            });
        }));
    }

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

        board = RankingBoard.spawnAt(level, kind,
                new NpcPosition(player.getX(), player.getY(), player.getZ() + 3, 180),
                RankingBoard.DEFAULT_SCALE, RankingBoard.render(kind, sampleRows(kind)));
    }

    private static List<RankingBoard.Row> sampleRows(RankingBoard.Kind kind) {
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
        return sample;
    }

    /** 하늘(지금 자리 위 y 200)에 눈 발판을 깔고 옮긴다 — 뒤가 하늘이라 사진이 깔끔하다. */
    /**
     * 작업대 창 둘러보기(11-17 사용자 "그 창 좀 띄워 봐, 직접 봐야겠어") — 눈 무대 앞에 작업대 9개를 두 줄로 놓고
     * 창작 모드로 둔다. 다 놓으면 아무것도 안 한다(게임도 안 끈다). 사용자가 걸어가서 하나씩 연다.
     */
    private static void stationSteps() {
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            if (minecraft.player.isDeadOrDying()) {
                minecraft.player.respawn();
            }
            onServer(minecraft, player -> {
                command(player, "gamemode creative " + player.getName().getString());
                Item[] hotbar = {Items.DIAMOND_SWORD, Items.IRON_PICKAXE, Items.RAW_IRON, Items.COAL, Items.LAPIS_LAZULI,
                        Items.OAK_PLANKS, Items.NETHER_WART, Items.BLAZE_POWDER, Items.GLASS_BOTTLE};
                for (int i = 0; i < hotbar.length; i++) {
                    player.getInventory().setItem(i, new ItemStack(hotbar[i], i < 2 ? 1 : 32));
                }
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            BlockPos at = player.blockPosition();
            net.minecraft.world.level.block.Block[] row = {Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.BLAST_FURNACE,
                    Blocks.SMOKER, Blocks.ENCHANTING_TABLE, Blocks.ANVIL, Blocks.GRINDSTONE, Blocks.SMITHING_TABLE,
                    Blocks.BREWING_STAND};
            for (int i = 0; i < row.length; i++) {
                // 앞줄 5개(z+3) · 뒷줄 4개(z+5), 두 칸 간격. 화로 셋은 기본 방향(북쪽)이라 앞면이 사람 쪽
                int x = i < 5 ? -4 + i * 2 : -3 + (i - 5) * 2;
                int z = i < 5 ? 3 : 5;
                player.level().setBlockAndUpdate(at.offset(x, 0, z), row[i].defaultBlockState());
            }
        })));
    }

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
    // 전용 상점 창
    // =========================

    /**
     * 혼자 월드라 서버가 창 내용을 안 보내 준다 — 기본 값표로 예시를 만들어 창을 직접 연다.
     * 위 칸 단추·책갈피·줄·작은 칸은 진짜 {@code mouseClicked} 로 눌러서 누르기 처리도 같이 본다.
     */
    /**
     * 창 색감 시안(1.5.0) — {@code -Dservermod.theme=b|c} 로 색을 입히고 상점 · 퀘스트 · 월드 이동 · 귀환 주문서 창과 퀘스트 도우미
     * (펼침 · 접음)를 찍는다({@code theme_<이름>_*.png}).
     */
    private static void themeSteps() {

        String name = System.getProperty("servermod.theme", "c");
        String p = "theme_" + name + "_";
        kr.servermod.quest.QuestHudPayload hud = new kr.servermod.quest.QuestHudPayload(true, List.of(
                new kr.servermod.quest.QuestHudPayload.Line(0, "밀 납품", 32, 64, 10, 1),
                new kr.servermod.quest.QuestHudPayload.Line(1, "철광석 캐기", 40, 40, -1, 3),
                new kr.servermod.quest.QuestHudPayload.Line(2, "좀비 처치", 0, 30, -1, 0)));

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, p + "shop.png", minecraft -> {
            onServer(minecraft, player -> command(player, "time set noon"));
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new ShopScreen(samplePayload(true)));
        }));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, p + "quest.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new QuestScreen(sampleQuests(1)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, p + "world.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new WorldTravelScreen(new kr.servermod.travel.WorldTravel.Payload(1, true, 1)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, p + "scroll.png", minecraft -> minecraft.gui.setScreen(
                new ReturnScrollScreen(new ReturnScrollWindow.Payload(2, true)))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, p + "hud.png", minecraft -> {
            minecraft.gui.setScreen(null);
            QuestHud.preview(hud, false);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, p + "hud_folded.png", minecraft -> QuestHud.preview(hud, true)));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            QuestHud.preview(null, false);
        }));
    }

    private static void shopSteps() {

        // 낚시꾼(10-24) — 어류 판매 · 낚시 용품 구매만
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "fishing_sell.png", minecraft -> {
            onServer(minecraft, player -> command(player, "time set noon"));
            minecraft.gui.setScreen(new ShopScreen(samplePayload(true, true)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "fishing_buy.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewPill(1));
            hover(screen.previewRow(1));
        }));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "shop_sell.png", minecraft -> {
            onServer(minecraft, player -> command(player, "time set noon"));
            minecraft.gui.setScreen(new ShopScreen(samplePayload(true)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_sell_popup.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewRow(1));
            hover(screen.previewOption(2));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, new int[]{2, 2});
            press(screen, screen.previewPill(1));
            hover(new int[]{-1, -1});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy_popup.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewRow(2));
            hover(screen.previewOption(3));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy_colors.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, new int[]{2, 2});
            press(screen, screen.previewTab(2));
            hover(new int[]{-1, -1});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy_colorgrid.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewExtra(0));
            hover(screen.previewCell(6));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy_picked.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewCell(6));
            hover(new int[]{-1, -1});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy_special.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewTab(7));
            screen.previewScroll(140);
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_buy_confirm.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            screen.previewScroll(0);
            press(screen, screen.previewRow(0));
            hover(screen.previewOption(0));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_names_colors.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, new int[]{2, 2});
            press(screen, screen.previewPill(2));
            hover(new int[]{-1, -1});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_names_buy.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewRow(3));
            hover(screen.previewOption(0));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_names_titles.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            press(screen, new int[]{2, 2});
            press(screen, screen.previewTab(1));
            hover(screen.previewRow(2));
        }));
        // 맨 아래 [삼시세퀘] — 쌓인 날(예시 12일)이 칭호 줄과 말풍선에(10-10)
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_names_progress_row.png", minecraft -> {
            shop(minecraft).previewScroll(100_000);
            hover(new int[]{-1, -1});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_names_progress.png", minecraft -> {
            ShopScreen screen = shop(minecraft);
            screen.previewScroll(100_000);
            int threeQuests = 1 + TitleCatalog.SHOP.size() + TitleCatalog.PASS.size() + TitleCatalog.EVENT.size()
                    + TitleCatalog.ACHIEVEMENTS.indexOf(TitleCatalog.byId(TitleCatalog.THREE_QUESTS));
            hover(screen.previewRow(threeQuests));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_titlecmd.png", minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(new ShopScreen(samplePayload(false)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "shop_gain.png", minecraft -> {
            minecraft.gui.setScreen(new ShopScreen(samplePayload(true)));
            ShopScreen screen = shop(minecraft);
            press(screen, screen.previewPill(0));
            screen.previewGain(1_920);
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    private static int livePhase;
    /** footsteplive — 창을 처음 열었을 때 켜져 있었는지(누른 뒤 반대로 바뀌어야 한다). */
    private static boolean liveOn;
    private static int liveTicks;
    private static long liveCoins;
    private static int liveHeld;
    private static long liveCost;
    private static String liveTitle;
    private static int liveRow;
    private static int liveTries;

    /**
     * 진짜 서버에서 상점 창 — 서버가 창을 열어 주면({@code /selftest shopopen}) 당근 1개 팔기 → 유리 16개 사기 → 강화석 가공 →
     * 안 가진 상점 칭호 사기를 진짜로 누르고, 잎·가진 수·칭호가 창에 보였던 값대로 바뀌는지 적는다(로그 {@code [shoplive]}).
     */
    private static void shopLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        Screen screen = minecraft.gui.screen();
        ShopScreen shop = screen instanceof ShopScreen open ? open : null;

        switch (livePhase) {
            case 0 -> {
                if (shop != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    live(false, "3분 안에 상점 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && shop != null) {
                    // 판매 · 농작물(처음 칸) · 당근 1개
                    press(shop, shop.previewPill(0));
                    press(shop, shop.previewTab(1));
                    shot(minecraft, "live_open.png");
                    ShopWindowPayload.SellEntry carrot = shop.previewSell(Items.CARROT);
                    live(carrot != null && carrot.held() >= 300, "서버가 연 상점 창에 당근 "
                            + (carrot == null ? "없음" : carrot.held() + "개") + " · 잎 " + shop.previewCoins());
                    liveCoins = shop.previewCoins();
                    liveHeld = carrot == null ? 0 : carrot.held();
                    liveCost = carrot == null ? 0 : -carrot.quotes()[0];
                    press(shop, shop.previewRow(1));
                    press(shop, shop.previewOption(0));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 30 && shop != null) {
                    shot(minecraft, "live_sold.png");
                    ShopWindowPayload.SellEntry carrot = shop.previewSell(Items.CARROT);
                    check(carrot.held() == liveHeld - 1, shop, "당근 1개 팔기: " + liveHeld + " → " + carrot.held());
                    // 구매 · 기본 자재 · 유리(셋째 줄) 16개
                    press(shop, shop.previewPill(1));
                    press(shop, shop.previewTab(0));
                    ShopWindowPayload.BuyEntry glass = shop.previewBuy(Items.GLASS);
                    liveCoins = shop.previewCoins();
                    liveHeld = glass.held();
                    liveCost = glass.price() * 16;
                    press(shop, shop.previewRow(2));
                    press(shop, shop.previewOption(1));
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 30 && shop != null) {
                    shot(minecraft, "live_bought.png");
                    ShopWindowPayload.BuyEntry glass = shop.previewBuy(Items.GLASS);
                    check(glass.held() == liveHeld + 16, shop, "유리 16개 사기: " + liveHeld + " → " + glass.held());
                    // 가공은 1.6.0 에 모루 옆 탭으로 옮겼다 — 상점에선 다음 단계로
                    nextLive();
                }
            }
            case 4 -> {
                if (liveTicks == 30 && shop != null) {
                    // 이름 꾸미기 · 칭호 · 아직 없는 상점 칭호 사기
                    press(shop, shop.previewPill(2));
                    press(shop, shop.previewTab(1));
                    liveTitle = null;
                    for (int i = 0; i < TitleCatalog.SHOP.size() && liveTitle == null; i++) {
                        Title title = TitleCatalog.SHOP.get(i);
                        if (!shop.previewOwns(title.id())) {
                            liveTitle = title.id();
                            liveCoins = shop.previewCoins();
                            liveCost = title.price();
                            press(shop, shop.previewRow(1 + i));
                            press(shop, shop.previewOption(0));
                        }
                    }
                    if (liveTitle == null) {
                        live(true, "상점 칭호를 이미 다 가짐 — 칭호 사기는 건너뜀");
                    }
                    nextLive();
                }
            }
            case 5 -> {
                if (liveTicks == 30 && shop != null) {
                    shot(minecraft, "live_title.png");
                    if (liveTitle != null) {
                        check(shop.previewTitle().equals(liveTitle), shop, "칭호 사기 → 바로 닮(" + liveTitle + ")");
                    }
                    shop.onClose();
                    nextLive();
                }
            }
            case 6 -> {
                if (liveTicks == 10) {
                    live(!(minecraft.gui.screen() instanceof ShopScreen), "E·ESC 처럼 닫으면 창이 닫힘");
                    ServerMod.LOGGER.info("[shoplive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    /**
     * 퀘스트 창 진짜 접속 시험(10-10) — 서버 콘솔 {@code selftest questopen} 이 오늘 퀘스트를 정하고(쉬움 밀 납품) 밀 40·잎 0 으로
     * 창을 열면: 수락 → 납품(32개 → 다 채워 보상까지) → 잎이 창에 보인 보상만큼 늘었는지. 결과는 로그 {@code [questlive]}.
     */
    private static void questLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        QuestScreen quest = minecraft.gui.screen() instanceof QuestScreen open ? open : null;

        switch (livePhase) {
            case 0 -> {
                if (quest != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    questLog(false, "3분 안에 퀘스트 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && quest != null) {
                    shot(minecraft, "live_quest_open.png");
                    QuestWindowPayload.Card easy = quest.previewCardData(0);
                    questLog(easy.assigned() && easy.state() == 0 && easy.inBag() == 40,
                            "서버가 연 퀘스트 창: 쉬움 " + easy.title() + " · 가방 " + easy.inBag() + " · 상태 " + easy.state());
                    liveCoins = quest.previewCoins();
                    liveCost = -easy.reward();
                    pressAt(quest, quest.previewButton(0));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 30 && quest != null) {
                    QuestWindowPayload.Card easy = quest.previewCardData(0);
                    questLog(easy.state() == 1, "수락 → 진행 중(상태 " + easy.state() + ")");
                    pressAt(quest, quest.previewButton(0));
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 30 && quest != null) {
                    shot(minecraft, "live_quest_done.png");
                    QuestWindowPayload.Card easy = quest.previewCardData(0);
                    long gained = quest.previewCoins() - liveCoins;
                    questLog(easy.state() == 3 && gained == -liveCost, "납품 → 다 채워 보상까지(상태 " + easy.state()
                            + ") · 잎 +" + gained + "(창에 보인 보상 " + (-liveCost) + ")");
                    minecraft.gui.setScreen(null);
                    ServerMod.LOGGER.info("[questlive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    /**
     * 발자국 단추 · 창 진짜 접속 시험(10-11) — 먼저 안 샀을 때 발자국 단추가 없는지 보고, 서버 콘솔 {@code selftest footstepopen} 이
     * 발자국을 해금해 두면: 인벤토리를 열어
     * 시즌패스 · 발자국 단추가 나란히 붙었는지 → 발자국 단추를 누르면 서버가 발자국 창(새 창)을 여는지 → 켜짐을 누르면 서버가
     * 바꿔 다시 보내는지 → 다른 모양을 고르면 그 모양으로 바뀌고 켜지는지. 혼자 하는 월드는 서버 기능이 꺼져 있어 단추 신호를
     * 받을 쪽이 없다 — 그래서 접속해서 본다. 결과는 로그 {@code [footsteplive]}.
     */
    private static void footstepLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;

        switch (livePhase) {
            case 0 -> {
                // 서버가 발자국을 주기 전(접속 6초 뒤 명령) — 안 샀으면 발자국 단추가 없어야 한다(10-11 사용자)
                if (liveTicks == 60) {
                    minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
                    nextLive();
                }
            }
            case 1 -> {
                if (liveTicks == 20) {
                    shot(minecraft, "live_footstep_none.png");
                    footstepLog(ourButton(minecraft, "시즌패스") != null && ourButton(minecraft, "발자국") == null,
                            "안 샀을 때는 발자국 단추가 없음(시즌패스 단추만)");
                    minecraft.gui.setScreen(null);
                    nextLive();
                }
            }
            case 2 -> {
                // 서버가 발자국을 준 뒤에 다시 연다 — 사는 순간 신호가 와서 단추가 생겨야 한다
                if (liveTicks == 20 * 12) {
                    minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 20) {
                    shot(minecraft, "live_footstep_buttons.png");
                    ImageButton pass = ourButton(minecraft, "시즌패스");
                    ImageButton footstep = ourButton(minecraft, "발자국");
                    footstepLog(pass != null && footstep != null && footstep.getX() == pass.getX() + 22
                            && footstep.getY() == pass.getY(), "인벤토리에 시즌패스 · 발자국 단추가 나란히");
                    if (footstep != null) {
                        footstep.onPress(new MouseButtonEvent(footstep.getX(), footstep.getY(), new MouseButtonInfo(0, 0)));
                    }
                    nextLive();
                }
            }
            case 4 -> {
                if (liveTicks == 30) {
                    FootstepScreen screen = minecraft.gui.screen() instanceof FootstepScreen open ? open : null;
                    footstepLog(screen != null && screen.previewOwned(),
                            "발자국 단추 → 서버가 발자국 창(새 창)을 엶(" + (screen == null
                                    ? String.valueOf(minecraft.gui.screen()) : screen.previewOn() ? "켜짐" : "꺼짐") + ")");
                    if (screen == null) {
                        minecraft.stop();
                        return;
                    }
                    liveOn = screen.previewOn();
                    pressAt(screen, screen.previewToggle());
                    nextLive();
                }
            }
            case 5 -> {
                if (liveTicks == 30 && minecraft.gui.screen() instanceof FootstepScreen screen) {
                    shot(minecraft, "live_footstep_window.png");
                    footstepLog(screen.previewOn() != liveOn, "켜짐을 누르면 서버가 바꿔 보냄(" + (screen.previewOn() ? "켜짐" : "꺼짐") + ")");
                    // 지금 고른 것 다음 모양을 누른다
                    FootstepEffect[] effects = FootstepEffect.values();
                    int now = 0;
                    for (int i = 0; i < effects.length; i++) {
                        if (effects[i].id().equals(screen.previewSelected())) {
                            now = i;
                        }
                    }
                    liveRow = (now + 1) % effects.length;
                    pressAt(screen, screen.previewShape(liveRow));
                    nextLive();
                }
            }
            case 6 -> {
                if (liveTicks == 30 && minecraft.gui.screen() instanceof FootstepScreen screen) {
                    shot(minecraft, "live_footstep_shape.png");
                    String want = FootstepEffect.values()[liveRow].id();
                    footstepLog(screen.previewSelected().equals(want) && screen.previewOn(),
                            "모양을 고르면 그 모양으로 바뀌고 켜짐(" + screen.previewSelected() + ")");
                    minecraft.gui.setScreen(null);
                    ServerMod.LOGGER.info("[footsteplive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void footstepLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[footsteplive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    /** 지금 화면에서 이 이름의 우리 단추(InventoryButtons). 없으면 null. */
    private static ImageButton ourButton(Minecraft minecraft, String name) {
        for (AbstractWidget widget : Screens.getWidgets(minecraft.gui.screen())) {
            if (widget instanceof ImageButton button && button.getMessage().getString().equals(name)) {
                return button;
            }
        }
        return null;
    }

    private static void questLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[questlive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    private static void pressAt(Screen screen, int[] point) {
        screen.mouseClicked(new MouseButtonEvent(point[0], point[1], new MouseButtonInfo(0, 0)), false);
    }

    private static void nextLive() {
        livePhase++;
        liveTicks = 0;
    }

    /** 가진 수가 맞게 바뀌었고, 잎이 창에 보였던 값만큼(팔면 +, 사면 -) 바뀌었는지. */
    private static void check(boolean held, ShopScreen shop, String text) {
        long moved = shop.previewCoins() - liveCoins;
        live(held && moved == -liveCost, text + " · 잎 " + (moved >= 0 ? "+" : "") + moved + "(창에 보인 값 "
                + (-liveCost >= 0 ? "+" : "") + (-liveCost) + ")");
    }

    private static void live(boolean ok, String text) {
        ServerMod.LOGGER.info("[shoplive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    private static void shot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1, message -> {
        });
    }

    private static ShopScreen shop(Minecraft minecraft) {
        return (ShopScreen) minecraft.gui.screen();
    }

    // =========================
    // 퀘스트 창(10-10)
    // =========================

    /** 수락 전 → 쉬움 진행 중(보통 수락은 막힘) → 쉬움 끝 · 보통 처치 진행 중 · 어려움 보상 대기(+잎). */
    private static void questSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "quest_start.png", minecraft -> {
            // 창 밖 왼쪽 위 — 진짜 마우스 자리에 따라 말풍선이 찍히지 않게
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new QuestScreen(sampleQuests(0)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "quest_start_hover.png",
                minecraft -> hover(quest(minecraft).previewButton(0))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "quest_tooltip.png",
                minecraft -> hover(quest(minecraft).previewCard(0))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "quest_active.png", minecraft -> {
            quest(minecraft).update(sampleQuests(1));
            hover(quest(minecraft).previewButton(1));
        }));
        // 모두 수락(11-13) — 쉬움이 진행 중이어도 켜져 있고, 말풍선
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "quest_accept_all.png",
                minecraft -> hover(quest(minecraft).previewAllButton())));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "quest_mixed.png", 6, minecraft -> {
            quest(minecraft).update(sampleQuests(2));
            hover(quest(minecraft).previewButton(2));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "quest_kill_tip.png",
                minecraft -> hover(quest(minecraft).previewCard(1))));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    private static QuestScreen quest(Minecraft minecraft) {
        return (QuestScreen) minecraft.gui.screen();
    }

    // =========================
    // 추가 강화 창(10-10)
    // =========================

    /**
     * 다이아몬드 검(날카로움 VII 최대 · 내구성 III · 약탈 II 바닐라 최대 전 · 발화 II)을 손에 들고: 목록 → 말풍선 → 내구성 강화 확인 칸 →
     * 실패(칸이 남음) → 성공(칸이 닫히고 띠) → 망치가 없으면 막힘 → 올릴 게 없는 도구.
     */
    private static void reinforceSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            var enchantments = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(enchantments.getOrThrow(Enchantments.SHARPNESS), 7);
            sword.enchant(enchantments.getOrThrow(Enchantments.UNBREAKING), 3);
            sword.enchant(enchantments.getOrThrow(Enchantments.LOOTING), 2);
            sword.enchant(enchantments.getOrThrow(Enchantments.FIRE_ASPECT), 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        })));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "reinforce_list.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new ReinforceScreen(sampleReinforce(0)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "reinforce_hover.png",
                minecraft -> hover(reinforce(minecraft).previewRow(1))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "reinforce_confirm.png", minecraft -> {
            ReinforceScreen screen = reinforce(minecraft);
            pressAt(screen, screen.previewRowButton(1));
            hover(screen.previewTry());
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "reinforce_failed.png",
                minecraft -> reinforce(minecraft).update(sampleReinforce(1))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "reinforce_success.png", 8, minecraft -> {
            reinforce(minecraft).update(sampleReinforce(2));
            hover(new int[]{0, 0});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "reinforce_blocked.png", minecraft -> {
            ReinforceScreen screen = reinforce(minecraft);
            screen.update(sampleReinforce(3));
            hover(screen.previewRowButton(1));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "reinforce_empty.png", minecraft -> {
            onServer(minecraft, player -> player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SHOVEL)));
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new ReinforceScreen(sampleReinforce(4)));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    private static ReinforceScreen reinforce(Minecraft minecraft) {
        return (ReinforceScreen) minecraft.gui.screen();
    }

    // =========================
    // 부지 관리 창(10-10)
    // =========================

    // =========================
    // 발자국 창(10-11)
    // =========================

    private static void footstepSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "footstep_window.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new FootstepScreen(sampleFootstep(true, true, "heart", 0b0011)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "footstep_hover.png",
                minecraft -> hover(footstep(minecraft).previewShape(6))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "footstep_season.png", minecraft -> {
            FootstepScreen screen = footstep(minecraft);
            screen.update(sampleFootstep(true, false, "fox_paw", 0b0011));
            hover(screen.previewSeason(3));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "footstep_locked.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new FootstepScreen(sampleFootstep(false, false, "", 0b0001)));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "footstep_locked_hover.png",
                minecraft -> hover(footstep(minecraft).previewShape(1))));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    // =========================
    // 경매 창(10-11)
    // =========================

    // =========================
    // 부지 관리인 창(10-12)
    // =========================

    // =========================
    // 대결장(10-14)
    // =========================

    /** pvplive — 방을 만든 자리(돌아오는지 본다). */
    private static double liveX;
    private static double liveZ;

    private static double arenaBackX;
    private static double arenaBackY;
    private static double arenaBackZ;

    private static void pvpSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        // 창 — 난투장 · 결투(받은 신청 · 보낸 신청 · 결투 중 · 여럿이라 넘김) · 방식 말풍선 · 상점
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "pvp_ffa.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new PvpScreen(samplePvp(46, "", false)));
            hover(pvp(minecraft).previewCreate());
        }));
        // 방 만들기 창 — 시작 직전 자리로 · 4명
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_create.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewCreate());
            pressAt(screen, screen.previewCreateOption(0, 1));
            pressAt(screen, screen.previewCreateOption(1, 1));
            hover(screen.previewCreateConfirm(0));
        }));
        // 참가 창(10-15 "참여하는 사람도 정해야 함") — Steve 의 방, 스폰으로
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_join.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewCreateConfirm(1));
            pressAt(screen, screen.previewRoom(2));
            pressAt(screen, screen.previewCreateOption(0, 0));
            hover(screen.previewCreateConfirm(0));
        }));
        // 내 방(4명 중 2명) — 방 나가기
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_myroom.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewCreateConfirm(1));
            screen.update(samplePvp(46, "방을 만들었습니다 — 2명 이상 모이면 10초 뒤 시작합니다", true));
            hover(screen.previewRoom(4));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_duel.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewTab(1));
            screen.update(samplePvp(46, "Steve님에게 신청했습니다 — 1분 안에 받으면 시작합니다", false));
            hover(screen.previewRow("Moonlight99", 1));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_mode.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewMode(1));
            hover(screen.previewMode(1));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_shop.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewTab(2));
            screen.update(samplePvp(46, "", false));
            hover(screen.previewBuy(1));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_bought.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            screen.update(samplePvp(16, "검투사 칭호를 샀습니다 — 상점 이름 꾸미기에서 바꿔 달 수 있습니다", false));
            hover(new int[]{0, 0});
        }));
        // 상점의 무기 겉모습 · 트로피(10-24) — 예시: 서리 검(결투) · 벚꽃 검 · 용암 활(결투)을 가졌고 서리 검을 든 채
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_shop_skins.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            screen.update(samplePvp(150, "서리 검을 손에 든 무기에 입혔습니다", false));
            pressAt(screen, screen.previewPage(1));
            hover(new int[]{0, 0});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_shop_skins_tip.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            hover(screen.previewSkinCard(4));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pvp_shop_trophies.png", minecraft -> {
            PvpScreen screen = pvp(minecraft);
            screen.update(samplePvp(250, "", false));
            pressAt(screen, screen.previewPage(2));
            hover(screen.previewTrophyCard(2));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            PvpScreen screen = pvp(minecraft);
            pressAt(screen, screen.previewPage(0));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));

        // 대결장 — 혼자 월드라 서버 기능이 꺼져 있어 여기서 직접 짓고 관전 모드로 둘러본다
        STEPS.add(new Step(120, CameraType.FIRST_PERSON, 55, "arena_top.png", minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                arenaBackX = player.getX();
                arenaBackY = player.getY();
                arenaBackZ = player.getZ();
                var server = player.level().getServer();
                ServerLevel arena = server.getLevel(PvpArena.KEY);
                PvpArena.build(arena);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "gamemode spectator " + player.getName().getString());
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "time set noon");
                player.teleport(new net.minecraft.world.level.portal.TeleportTransition(arena,
                        new net.minecraft.world.phys.Vec3(PvpArena.OX + 0.5, PvpArena.FLOOR_Y + 26, PvpArena.OZ - 14),
                        net.minecraft.world.phys.Vec3.ZERO, 0, 50, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
            });
            minecraft.player.setYRot(0);
        }));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 8, "arena_ffa.png", minecraft -> {
            onServer(minecraft, player -> player.teleportTo(PvpArena.ffaSpawn(0).x, PvpArena.ffaSpawn(0).y + 1.5,
                    PvpArena.ffaSpawn(0).z));
            minecraft.player.setYRot(PvpArena.ffaSpawnYaw(0) + 20);
        }));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 10, "arena_room.png", minecraft -> {
            onServer(minecraft, player -> player.teleportTo(PvpArena.spot(0, true).x, PvpArena.spot(0, true).y + 0.6,
                    PvpArena.spot(0, true).z - 1.5));
            minecraft.player.setYRot(PvpArena.spotYaw(true));
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hideHud(minecraft, false);
            onServer(minecraft, player -> {
                var server = player.level().getServer();
                player.teleport(new net.minecraft.world.level.portal.TeleportTransition(server.overworld(),
                        new net.minecraft.world.phys.Vec3(arenaBackX, arenaBackY, arenaBackZ),
                        net.minecraft.world.phys.Vec3.ZERO, 0, 0, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                        "gamemode creative " + player.getName().getString());
            });
        }));
    }

    /** 대결장 관리인 처음 자리를 진짜 마을(09-27 사본 boardsite)에서 본다 — 앞 · 위 · 옆. */
    private static void pvpSiteSteps() {
        double x = kr.servermod.npc.NpcType.PVP.defaultPosition().x();
        double y = kr.servermod.npc.NpcType.PVP.defaultPosition().y();
        double z = kr.servermod.npc.NpcType.PVP.defaultPosition().z();
        STEPS.add(new Step(60, CameraType.FIRST_PERSON, 15, "pvpsite_south.png", minecraft -> {
            hideHud(minecraft, true);
            onServer(minecraft, player -> {
                command(player, "gamemode spectator " + player.getName().getString());
                command(player, "time set noon");
                command(player, "weather clear");
            });
            siteView(minecraft, x, y + 2, z + 7, 180);
        }));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 80, "pvpsite_top.png", minecraft -> siteView(minecraft, x, y + 14, z, 180)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 15, "pvpsite_east.png", minecraft -> siteView(minecraft, x + 7, y + 2, z, 90)));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 15, "pvpsite_west.png", minecraft -> siteView(minecraft, x - 7, y + 2, z, -90)));
        // 둘레 땅 높이 · 블록을 로그로 — 서 있을 수 있는 자리 찾기(발밑 단단 · 위 두 칸 비어 있음)
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft, player -> {
            ServerLevel level = player.level();
            for (int bz = (int) Math.floor(z) - 10; bz <= (int) Math.floor(z) + 10; bz++) {
                StringBuilder line = new StringBuilder("[pvpsite] z=" + bz + " :");
                for (int bx = (int) Math.floor(x) - 10; bx <= (int) Math.floor(x) + 10; bx++) {
                    int top = 80;
                    while (top > 60 && level.getBlockState(new net.minecraft.core.BlockPos(bx, top, bz)).isAir()) {
                        top--;
                    }
                    var ground = level.getBlockState(new net.minecraft.core.BlockPos(bx, top, bz));
                    String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(ground.getBlock()).getPath();
                    line.append(' ').append(bx).append('/').append(top).append('/').append(name.length() > 10 ? name.substring(0, 10) : name);
                }
                ServerMod.LOGGER.info(line.toString());
            }
        })));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> hideHud(minecraft, false)));
    }

    private static PvpScreen pvp(Minecraft minecraft) {
        return (PvpScreen) minecraft.gui.screen();
    }

    /**
     * 대결장 창 예시 — 받은 신청 하나(같은 장비) · 보낸 신청 · 결투 중 · 나머지, 상점은 첫 칭호를 가짐. 난투 방 셋(곧 시작 ·
     * 모이는 중 · 차례 기다림)과 경기 중(Alex 의 방 3명 남음), {@code myRoom} 이면 내 방(8명 중 2명)이 하나 더.
     */
    private static PvpWindow.Payload samplePvp(long coins, String note, boolean myRoom) {
        List<PvpWindow.Entry> players = List.of(
                new PvpWindow.Entry("Moonlight99", PvpWindow.Entry.INCOMING, PvpManager.MODE_KIT),
                new PvpWindow.Entry("Steve", PvpWindow.Entry.SENT, PvpManager.MODE_OWN),
                new PvpWindow.Entry("Alex", PvpWindow.Entry.BUSY, PvpManager.MODE_OWN),
                new PvpWindow.Entry("Kim", PvpWindow.Entry.FREE, PvpManager.MODE_OWN),
                new PvpWindow.Entry("Leafy", PvpWindow.Entry.FREE, PvpManager.MODE_OWN),
                new PvpWindow.Entry("Tomato_King", PvpWindow.Entry.FREE, PvpManager.MODE_OWN));
        List<PvpWindow.Offer> shop = new ArrayList<>();
        for (int i = 0; i < PvpManager.SHOP.size(); i++) {
            shop.add(new PvpWindow.Offer(PvpManager.SHOP.get(i).title().id(), PvpManager.SHOP.get(i).price(),
                    i == 0 && coins < 46));
        }
        List<PvpWindow.RoomEntry> rooms = new ArrayList<>(List.of(
                new PvpWindow.RoomEntry(1, "Moonlight99", 3, 4, true, PvpWindow.RoomEntry.QUEUED, 0, false),
                new PvpWindow.RoomEntry(2, "Steve", 1, 2, false, PvpWindow.RoomEntry.GATHERING, 0, false),
                new PvpWindow.RoomEntry(3, "Tomato_King", 2, 4, false, PvpWindow.RoomEntry.COUNTDOWN, 7_000, false)));
        if (myRoom) {
            rooms.add(new PvpWindow.RoomEntry(4, minecraftName(), 2, 4, false, PvpWindow.RoomEntry.COUNTDOWN, 9_000, true));
        }
        return new PvpWindow.Payload(7, true, coins, 12, 4, 5, 3, 3, 1, false, players, shop, 0b00100101, 0, 5, 1, 0, rooms,
                "Alex", false, note, true);
    }

    private static String minecraftName() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? "나" : minecraft.player.getName().getString();
    }

    /**
     * 대결장 진짜 접속 시험(10-14) — 서버 콘솔 {@code selftest pvpopen} 이 PVP 코인 30 · 에메랄드 3개를 주고 창을 열면:
     * 상점에서 첫 칭호 사기 → 난투 방 만들기(2명 · 시작 직전 자리로) → 서버의 가짜 상대가 들어와 바로 시작 → 걸어서 귀퉁이 금 블록
     * → 3초 뒤 기권하고 방을 만든 자리로 → 서버가 창을 다시 열면 결투 · 같은 장비로
     * 가짜 상대(SelfTestBot)에게 신청 → 서버가 받아 결투장으로(지급 장비 · 내 것은 맡김) → 서버가 상대를 쓰러뜨리면 이겨서
     * 돌아옴(인벤토리 그대로) → 다시 열린 창에 PVP 코인 +10. 결과는 로그 {@code [pvplive]}.
     */
    private static void pvpLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        PvpScreen screen = minecraft.gui.screen() instanceof PvpScreen open ? open : null;
        boolean inArena = minecraft.level != null && minecraft.level.dimension() == PvpArena.KEY;

        switch (livePhase) {
            case 0 -> {
                if (screen != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    pvpLog(false, "3분 안에 대결장 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen != null) {
                    pvpLog(screen.previewState().coins() == 30, "서버가 연 창: PVP 코인 " + screen.previewState().coins());
                    pressAt(screen, screen.previewTab(2));
                    pressAt(screen, screen.previewBuy(0));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 15 && screen != null) {
                    var state = screen.previewState();
                    pvpLog(state.shop().getFirst().owned() && state.coins() == 0 && state.good(),
                            "상점 첫 칭호 사기 → 가짐 · 코인 " + state.coins() + " · " + state.note());
                    shot(minecraft, "live_pvp_shop.png");
                    pressAt(screen, screen.previewTab(0));
                    pressAt(screen, screen.previewCreate());
                    pressAt(screen, screen.previewCreateOption(0, 1));
                    pressAt(screen, screen.previewCreateOption(1, 0));
                    shot(minecraft, "live_pvp_create.png");
                    pressAt(screen, screen.previewCreateConfirm(0));
                    liveX = minecraft.player.getX();
                    liveZ = minecraft.player.getZ();
                    nextLive();
                }
            }
            case 3 -> {
                if (inArena && screen == null && liveTicks > 20) {
                    double x = minecraft.player.getX();
                    double z = minecraft.player.getZ();
                    pvpLog(Math.abs(x - PvpArena.OX) <= PvpArena.FFA_R + 1 && Math.abs(z - PvpArena.OZ) <= PvpArena.FFA_R + 1,
                            "방 만들기(2명 · 시작 직전 자리로) → 상대가 들어오고 10초 뒤 난투장으로(" + (int) x + ", " + (int) z + ")");
                    nextLive();
                } else if (liveTicks > 20 * 15) {
                    pvpLog(false, "15초 안에 난투가 시작 안 됨");
                    minecraft.stop();
                }
            }
            case 4 -> {
                // 가장 가까운 귀퉁이(북서) 금 블록까지 걷는다
                double dx = (PvpArena.OX - PvpArena.FFA_R + 0.5) - minecraft.player.getX();
                double dz = (PvpArena.OZ - PvpArena.FFA_R + 0.5) - minecraft.player.getZ();
                if (dx * dx + dz * dz < 0.15) {
                    minecraft.options.keyUp.setDown(false);
                    shot(minecraft, "live_pvp_exit.png");
                    nextLive();
                } else if (liveTicks > 20 * 20) {
                    minecraft.options.keyUp.setDown(false);
                    pvpLog(false, "20초 안에 금 블록까지 못 감");
                    minecraft.stop();
                } else {
                    minecraft.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
                    minecraft.player.setXRot(10);
                    minecraft.options.keyUp.setDown(true);
                }
            }
            case 5 -> {
                if (!inArena) {
                    double moved = Math.hypot(minecraft.player.getX() - liveX, minecraft.player.getZ() - liveZ);
                    pvpLog(liveTicks >= 50 && moved < 1.5, "금 블록 위 " + String.format("%.1f", liveTicks / 20.0)
                            + "초 → 기권하고 시작 직전 자리로(만든 곳에서 " + String.format("%.1f", moved) + "칸)");
                    nextLive();
                } else if (liveTicks > 20 * 10) {
                    pvpLog(false, "금 블록 위 10초가 지나도 안 나가짐");
                    minecraft.stop();
                }
            }
            case 6 -> {
                if (screen != null) {
                    nextLive();
                } else if (liveTicks > 20 * 20) {
                    pvpLog(false, "나온 뒤 창이 다시 안 열림");
                    minecraft.stop();
                }
            }
            case 7 -> {
                if (liveTicks == 20 && screen != null) {
                    pressAt(screen, screen.previewTab(1));
                    pressAt(screen, screen.previewMode(PvpManager.MODE_KIT));
                    boolean listed = screen.previewState().players().stream().anyMatch(each -> each.name().equals("SelfTestBot"));
                    pvpLog(listed, "결투 목록에 상대(SelfTestBot) · 같은 장비로 신청");
                    pressAt(screen, screen.previewRow("SelfTestBot", 0));
                    nextLive();
                }
            }
            case 8 -> {
                if (inArena && screen == null && liveTicks > 30) {
                    var inventory = minecraft.player.getInventory();
                    boolean kit = inventory.countItem(Items.DIAMOND_SWORD) == 1 && inventory.countItem(Items.EMERALD) == 0;
                    pvpLog(kit, "상대가 받아 결투장으로 — 지급 장비(다이아 검) · 내 것(에메랄드)은 맡김");
                    shot(minecraft, "live_pvp_duel.png");
                    nextLive();
                } else if (liveTicks > 20 * 20) {
                    pvpLog(false, "20초 안에 결투가 시작 안 됨");
                    minecraft.stop();
                }
            }
            case 9 -> {
                if (!inArena && liveTicks > 10) {
                    nextLive();
                } else if (liveTicks > 20 * 25) {
                    pvpLog(false, "25초 안에 결투가 안 끝남");
                    minecraft.stop();
                }
            }
            case 10 -> {
                if (liveTicks == 20) {
                    var inventory = minecraft.player.getInventory();
                    pvpLog(inventory.countItem(Items.EMERALD) == 3 && inventory.countItem(Items.DIAMOND_SWORD) == 0,
                            "이겨서 돌아옴 — 에메랄드 " + inventory.countItem(Items.EMERALD) + "개 그대로 · 지급 장비 없음");
                    nextLive();
                }
            }
            case 11 -> {
                if (screen != null && liveTicks > 5) {
                    pvpLog(screen.previewState().coins() == PvpManager.DUEL_WIN && screen.previewState().wins() >= 1,
                            "다시 열린 창: PVP 코인 " + screen.previewState().coins() + " · " + screen.previewState().wins() + "승");
                    minecraft.gui.setScreen(null);
                    ServerMod.LOGGER.info("[pvplive] 끝");
                    minecraft.stop();
                } else if (liveTicks > 20 * 20) {
                    pvpLog(false, "결투 뒤 창이 다시 안 열림");
                    ServerMod.LOGGER.info("[pvplive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    // =========================
    // 대결장 — 진짜 클라이언트 둘(10-15 사용자 "2개의 클라이언트를 동시에 굴리는 것도 방법")
    // =========================

    private static double duoX;
    private static double duoZ;
    private static int duoHits;

    /**
     * duoA — 방장. 서버 콘솔 {@code selftest pvpduo} 가 창을 열면 2명 · 시작 직전 자리로 방을 만들고, 다른 클라이언트(duoB)가
     * 들어와 10초 뒤 시작하면 걸어가 다이아 검으로 때려 쓰러뜨린다 → 마지막 한 사람이라 방을 만든 자리로 돌아오는지.
     */
    private static void duoA(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        PvpScreen screen = minecraft.gui.screen() instanceof PvpScreen open ? open : null;
        boolean inArena = minecraft.level != null && minecraft.level.dimension() == PvpArena.KEY;

        switch (livePhase) {
            case 0 -> {
                if (screen != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    duoLog("duoA", false, "3분 안에 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen != null) {
                    pressAt(screen, screen.previewTab(0));
                    pressAt(screen, screen.previewCreate());
                    pressAt(screen, screen.previewCreateOption(0, 1));
                    pressAt(screen, screen.previewCreateOption(1, 0));
                    pressAt(screen, screen.previewCreateConfirm(0));
                    duoX = minecraft.player.getX();
                    duoZ = minecraft.player.getZ();
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 20 && screen != null) {
                    var mine = screen.previewState().rooms().stream().filter(PvpWindow.RoomEntry::mine).findFirst();
                    duoLog("duoA", mine.isPresent() && mine.get().capacity() == 2 && !mine.get().toSpawn(),
                            "방 만들기(2명 · 시작 직전 자리로) → 목록에 내 방");
                }
                if (screen != null && screen.previewState().rooms().stream().anyMatch(each -> each.mine() && each.size() == 2)) {
                    duoLog("duoA", true, "상대가 들어와 2/2 — 10초 세기");
                    shot(minecraft, "duo_a_room.png");
                    nextLive();
                } else if (liveTicks > 20 * 60) {
                    duoLog("duoA", false, "1분 안에 상대가 안 들어옴");
                    minecraft.stop();
                }
            }
            case 3 -> {
                if (inArena && screen == null) {
                    duoLog("duoA", liveTicks >= 20 * 8, "기다린 지 " + String.format("%.1f", liveTicks / 20.0) + "초 만에 난투 시작 → 난투장");
                    nextLive();
                } else if (liveTicks > 20 * 30) {
                    duoLog("duoA", false, "30초 안에 난투가 시작 안 됨");
                    minecraft.stop();
                }
            }
            case 4 -> {
                // 상대에게 걸어가 때린다(시작 신호 3초 뒤부터)
                if (!inArena) {
                    minecraft.options.keyUp.setDown(false);
                    double moved = Math.hypot(minecraft.player.getX() - duoX, minecraft.player.getZ() - duoZ);
                    duoLog("duoA", duoHits >= 1 && moved < 1.5, duoHits + "번 때려 쓰러뜨리고 마지막 한 사람 → 방을 만든 자리로(만든 곳에서 "
                            + String.format("%.1f", moved) + "칸)");
                    nextLive();
                    return;
                }
                var target = minecraft.level.players().stream().filter(each -> each != minecraft.player).findFirst().orElse(null);
                if (target == null || liveTicks < 20 * 3) {
                    minecraft.options.keyUp.setDown(false);
                } else {
                    double dx = target.getX() - minecraft.player.getX();
                    double dz = target.getZ() - minecraft.player.getZ();
                    double dy = target.getEyeY() - minecraft.player.getEyeY();
                    double dist = Math.hypot(dx, dz);
                    minecraft.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
                    minecraft.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, dist)));
                    minecraft.options.keyUp.setDown(dist > 2.2);
                    if (dist <= 2.8 && minecraft.player.getAttackStrengthScale(0) >= 1.0F) {
                        minecraft.gameMode.attack(minecraft.player, target);
                        minecraft.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                        duoHits++;
                        if (duoHits == 1) {
                            shot(minecraft, "duo_a_hit.png");
                        }
                    }
                }
                if (liveTicks > 20 * 40) {
                    minecraft.options.keyUp.setDown(false);
                    duoLog("duoA", false, "40초 안에 못 쓰러뜨림(" + duoHits + "번 때림)");
                    minecraft.stop();
                }
            }
            case 5 -> {
                if (liveTicks == 40) {
                    ServerMod.LOGGER.info("[duoA] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    /**
     * duoB — 참가자. 창에 다른 사람 방이 보이면 참가 → 돌아갈 곳 "스폰으로" → 시작하면 가만히 서서 맞고, 쓰러지면 본 월드 스폰으로
     * 돌아오는지.
     */
    private static void duoB(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        PvpScreen screen = minecraft.gui.screen() instanceof PvpScreen open ? open : null;
        boolean inArena = minecraft.level != null && minecraft.level.dimension() == PvpArena.KEY;

        switch (livePhase) {
            case 0 -> {
                if (screen != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    duoLog("duoB", false, "3분 안에 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                var other = screen == null ? null
                        : screen.previewState().rooms().stream().filter(each -> !each.mine()).findFirst().orElse(null);
                if (other != null && liveTicks > 10) {
                    pressAt(screen, screen.previewTab(0));
                    pressAt(screen, screen.previewRoom(other.id()));
                    shot(minecraft, "duo_b_join.png");
                    pressAt(screen, screen.previewCreateOption(0, 0));
                    pressAt(screen, screen.previewCreateConfirm(0));
                    duoLog("duoB", true, "다른 사람 방(" + other.owner() + ") 참가 → 돌아갈 곳 스폰으로");
                    nextLive();
                } else if (liveTicks > 20 * 60) {
                    duoLog("duoB", false, "1분 안에 방이 안 보임");
                    minecraft.stop();
                }
            }
            case 2 -> {
                if (liveTicks == 20 && screen != null) {
                    var mine = screen.previewState().rooms().stream().filter(PvpWindow.RoomEntry::mine).findFirst();
                    duoLog("duoB", mine.isPresent() && mine.get().toSpawn() && mine.get().size() == 2,
                            "내 방으로 표시 · 내가 고른 돌아갈 곳 = 스폰");
                }
                if (inArena && screen == null) {
                    nextLive();
                } else if (liveTicks > 20 * 40) {
                    duoLog("duoB", false, "40초 안에 난투가 시작 안 됨");
                    minecraft.stop();
                }
            }
            case 3 -> {
                if (!inArena && liveTicks > 10) {
                    var spawn = minecraft.level.getLevelData().getRespawnData().pos();
                    double far = Math.hypot(minecraft.player.getX() - (spawn.getX() + 0.5), minecraft.player.getZ() - (spawn.getZ() + 0.5));
                    duoLog("duoB", far < 3, "맞아 쓰러짐 → 본 월드 스폰으로(스폰에서 " + String.format("%.1f", far) + "칸) · 체력 "
                            + (int) minecraft.player.getHealth());
                    nextLive();
                } else if (liveTicks > 20 * 50) {
                    duoLog("duoB", false, "50초 안에 안 쓰러짐");
                    minecraft.stop();
                }
            }
            case 4 -> {
                if (liveTicks == 40) {
                    ServerMod.LOGGER.info("[duoB] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void duoLog(String tag, boolean ok, String text) {
        ServerMod.LOGGER.info("[{}] {} {}", tag, ok ? "PASS" : "FAIL", text);
    }

    private static void pvpLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[pvplive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    // =========================
    // 귀환 주문서 · 떠돌이 상인 · 크리스마스 트리 창(10-12)
    // =========================

    private static void smallWindowSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "tree_window.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new TreeScreen(new TreeWindow.Payload(3, true, 520_000, true, 34_567, 25_000, "Moonlight99", 182_000)));
            hover(((TreeScreen) minecraft.gui.screen()).previewDonate(1));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "tree_window_done.png", minecraft -> {
            ((TreeScreen) minecraft.gui.screen()).update(new TreeWindow.Payload(3, false, 3_200_000, false, 1_234, 420_000, "Player255", 420_000));
            hover(new int[]{0, 0});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "trader_window.png", minecraft -> minecraft.gui.setScreen(
                new TraderScreen(sampleTrader(TraderWindow.Payload.TODO)))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "trader_window_done.png", minecraft -> minecraft.gui.setScreen(
                new TraderScreen(sampleTrader(TraderWindow.Payload.DONE)))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "scroll_window.png", minecraft -> {
            minecraft.gui.setScreen(new ReturnScrollScreen(new ReturnScrollWindow.Payload(5, true)));
            hover(((ReturnScrollScreen) minecraft.gui.screen()).previewCard(0));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "scroll_window_nobed.png", minecraft -> {
            minecraft.gui.setScreen(new ReturnScrollScreen(new ReturnScrollWindow.Payload(6, false)));
            hover(((ReturnScrollScreen) minecraft.gui.screen()).previewCard(1));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    private static TraderWindow.Payload sampleTrader(int status) {
        return new TraderWindow.Payload(true, Component.translatable("advancements.adventure.kill_a_mob.title"),
                Component.translatable("advancements.adventure.kill_a_mob.description"),
                BuiltInRegistries.ITEM.getKey(Items.IRON_SWORD), (3 * 60 + 12) * 60_000L, 3, status, 50_000, 30);
    }

    /**
     * 작은 창 셋 진짜 접속 시험(10-12) — 서버 콘솔 {@code selftest smallopen} 이 잎 10만을 주고 트리 창을 열면: 1,000 잎 단추 →
     * 내 기부 · 모두의 기부가 1,000 늘었는지 → 8초 뒤 서버가 연 떠돌이 상인 창에 부탁이 보이는지 → 16초 뒤 귀환 주문서 창에서
     * 스폰을 고르면 창이 닫히는지. 결과는 로그 {@code [smalllive]}.
     */
    private static void smallLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        Screen screen = minecraft.gui.screen();

        switch (livePhase) {
            case 0 -> {
                if (screen instanceof TreeScreen) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    smallLog(false, "3분 안에 트리 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen instanceof TreeScreen tree) {
                    liveHeld = (int) tree.previewMine();
                    liveCost = tree.previewTotal();
                    smallLog(tree.previewCoins() >= 100_000, "서버가 연 트리 창: 내 잎 " + tree.previewCoins()
                            + " · 모두의 기부 " + tree.previewTotal());
                    pressAt(tree, tree.previewDonate(0));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 30 && screen instanceof TreeScreen tree) {
                    smallLog(tree.previewMine() == liveHeld + 1_000 && tree.previewTotal() == liveCost + 1_000,
                            "1,000 잎 기부 → 내 기부 " + tree.previewMine() + " · 모두의 기부 " + tree.previewTotal());
                    shot(minecraft, "live_tree.png");
                    minecraft.gui.setScreen(null);
                    nextLive();
                }
            }
            case 3 -> {
                if (screen instanceof TraderScreen) {
                    nextLive();
                } else if (liveTicks > 20 * 20) {
                    smallLog(false, "떠돌이 상인 창이 안 열림");
                    nextLive();
                    livePhase = 5;
                }
            }
            case 4 -> {
                if (liveTicks == 20 && screen instanceof TraderScreen trader) {
                    smallLog(trader.previewActive() && !trader.previewTitle().isEmpty(),
                            "서버가 연 떠돌이 상인 창: 부탁 \"" + trader.previewTitle() + "\"");
                    shot(minecraft, "live_trader.png");
                    minecraft.gui.setScreen(null);
                    nextLive();
                }
            }
            case 5 -> {
                if (screen instanceof ReturnScrollScreen) {
                    nextLive();
                } else if (liveTicks > 20 * 20) {
                    smallLog(false, "귀환 주문서 창이 안 열림");
                    ServerMod.LOGGER.info("[smalllive] 끝");
                    minecraft.stop();
                }
            }
            case 6 -> {
                if (liveTicks == 20 && screen instanceof ReturnScrollScreen scroll) {
                    shot(minecraft, "live_scroll.png");
                    liveOn = scroll.previewHasBed();
                    pressAt(scroll, scroll.previewCard(0));
                    nextLive();
                }
            }
            case 7 -> {
                if (liveTicks == 10) {
                    smallLog(!(screen instanceof ReturnScrollScreen), "귀환 주문서 창에서 스폰을 고르면 창이 닫힘(침대 "
                            + (liveOn ? "있음" : "없음") + ")");
                    ServerMod.LOGGER.info("[smalllive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    // =========================
    // 사과 보상 창 · 경험치 구슬(1.6.0, 11-20)
    // =========================

    /**
     * 사과 보상 창 셋(받음 · 운영자 미리보기 · 200자 긴 글)과 경험치 구슬(손 · 핫바, 움직이는 4장).
     * 창 없이 찍으려면 {@code -Dservermod.hidden=true}(options 전체 화면은 꺼 둘 것 — {@code DevHiddenWindowMixin}).
     * <pre>
     * JAVA_TOOL_OPTIONS="-Dservermod.preview=apology -Dservermod.hidden=true" ./gradlew runClient --args="--quickPlaySingleplayer wingtest --width 1280 --height 720"
     * </pre>
     */
    private static void apologySteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            buildStage(minecraft);
            onServer(minecraft, player -> {
                player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(kr.servermod.enchant.ModItems.EXP_BOTTLE, 12));
                player.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(kr.servermod.enchant.ModItems.RETURN_SCROLL, 3));
                player.getInventory().setItem(2, new net.minecraft.world.item.ItemStack(Items.IRON_SWORD));
                player.getInventory().setSelectedSlot(0);
            });
            minecraft.player.getInventory().setSelectedSlot(0);
        }));
        // 구슬은 4틱마다 다음 장 — 4틱 간격으로 넷
        for (int i = 1; i <= 4; i++) {
            STEPS.add(new Step(4, CameraType.FIRST_PERSON, 20, "exporb_" + i + ".png", 0, null));
        }
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "apology_window.png", minecraft -> {
            minecraft.gui.setScreen(new ApologyScreen(new kr.servermod.admin.Apology.Notice(3, 100_000,
                    "어젯밤 서버가 30분 동안 멈춰 불편을 드려 죄송합니다. 작은 보상을 드려요.", false)));
            hover(((ApologyScreen) minecraft.gui.screen()).previewOk());
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "apology_preview.png", minecraft -> {
            minecraft.gui.setScreen(new ApologyScreen(new kr.servermod.admin.Apology.Notice(0, 50_000,
                    kr.servermod.admin.Apology.DEFAULT_MESSAGE, true)));
            hover(new int[]{0, 0});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "apology_long.png", minecraft -> {
            String line = "점검이 예정보다 길어져 접속하지 못한 시간이 생겼습니다. 기다려 주신 모든 분께 진심으로 사과드립니다. ";
            minecraft.gui.setScreen(new ApologyScreen(new kr.servermod.admin.Apology.Notice(4, 1_000_000,
                    line.repeat(4).substring(0, kr.servermod.admin.Apology.MAX_MESSAGE), false)));
            hover(new int[]{0, 0});
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    /**
     * 1.6.0 배포 전 화면 확인(11-20) — 강화석 가공 창(모루 셋째 탭, 잎 넉넉 · 모자람 · 강화석 없음) · 추가 강화 창의 탭 셋 ·
     * 원정 창 하드코어 설명 · 확인 글씨를 GUI 크기 2 · 3 · 4 에서. 창 없이: {@code -Dservermod.hidden=true}.
     * <pre>
     * JAVA_TOOL_OPTIONS="-Dservermod.preview=check160 -Dservermod.hidden=true" ./gradlew runClient --args="--quickPlaySingleplayer wingtest --width 1280 --height 720"
     * </pre>
     */
    private static void check160Steps() {

        int[] scale = new int[1];
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            scale[0] = minecraft.options.guiScale().get();
            buildStage(minecraft);
        }));
        java.util.function.BiFunction<List<kr.servermod.story.StoryWindow.ChapterEntry>, Integer, kr.servermod.story.StoryWindow.Payload> gate =
                (list, difficulty) -> new kr.servermod.story.StoryWindow.Payload(1, kr.servermod.story.StoryWindow.GATE, true,
                        "1장 · 빨간 깃발", true, difficulty, List.of(), -1, false, 0, "", false, list);
        List<kr.servermod.story.StoryWindow.ChapterEntry> chapters = List.of(
                new kr.servermod.story.StoryWindow.ChapterEntry(0, "프롤로그", "미상의 지도, 새로운 모험",
                        kr.servermod.story.StoryWindow.ChapterEntry.DONE, 11, 1, ""),
                new kr.servermod.story.StoryWindow.ChapterEntry(1, "1장", "빨간 깃발",
                        kr.servermod.story.StoryWindow.ChapterEntry.NOW, 11, 8, ""));

        for (int gui : new int[]{2, 3, 4}) {
            String tag = "check160_g" + gui + "_";
            STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
                minecraft.options.guiScale().set(gui);
                minecraft.resizeGui();
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "1_process.png", minecraft -> {
                ProcessScreen screen = new ProcessScreen(new kr.servermod.shop.ProcessWindowPayload(1, true, 12, 3, 154_000, 20_000));
                minecraft.gui.setScreen(screen);
                int[] b = screen.processButton();
                screen.previewMouseX = b[0] + b[2] / 2;
                screen.previewMouseY = b[1] + b[3] / 2;
            }));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "2_process_poor.png", minecraft ->
                    minecraft.gui.setScreen(new ProcessScreen(new kr.servermod.shop.ProcessWindowPayload(1, true, 4, 0, 8_500, 20_000)))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "3_process_nostone.png", minecraft ->
                    minecraft.gui.setScreen(new ProcessScreen(new kr.servermod.shop.ProcessWindowPayload(1, true, 0, 0, 300_000, 20_000)))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "4_reinforce_tabs.png", minecraft ->
                    minecraft.gui.setScreen(new ReinforceScreen(sampleReinforce(0)))));
            // 하드코어 — 붉어지는 데 1초쯤, 2초 뒤에 찍음
            STEPS.add(new Step(50, CameraType.FIRST_PERSON, 0, tag + "5_hardcore.png",
                    minecraft -> minecraft.gui.setScreen(new StoryScreen(gate.apply(chapters, 3)))));
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, tag + "6_hardcore_confirm.png", minecraft -> {
                StoryScreen screen = new StoryScreen(gate.apply(chapters, 3));
                minecraft.gui.setScreen(screen);
                screen.previewConfirm(3);
            }));
        }
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            minecraft.options.guiScale().set(scale[0]);
            minecraft.resizeGui();
        }));
    }

    /**
     * 인벤토리 칸 색 비교(11-20 시인성) — 밝은 아이템(유리 · 철괴 · 밀 · 종이 · 눈덩이 …)과 개수 글씨가 잘 보이는지 칸 모양마다
     * GUI 3 · 4 로 한 장씩({@link LeafUi#slotStyle}). 창 숨김으로 찍는다.
     */
    private static void slotSteps() {
        int[] scale = {0};
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            scale[0] = minecraft.options.guiScale().get();
            CoinsHud.preview(1_191_691);
            onServer(minecraft, player -> {
                command(player, "gamemode survival " + player.getName().getString());
                player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
                player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
                player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
                Item[] items = {
                        Items.DIAMOND_SWORD, Items.IRON_PICKAXE, Items.BREAD, Items.TORCH, Items.GLASS, Items.BONE_MEAL,
                        ModItems.RETURN_SCROLL, ModItems.EXP_BOTTLE, Items.FISHING_ROD,
                        Items.IRON_INGOT, Items.GOLD_INGOT, Items.QUARTZ, Items.SNOWBALL, Items.SUGAR, Items.PAPER,
                        Items.BONE, Items.STRING, Items.FEATHER, Items.WHEAT, Items.EGG, Items.SAND,
                        Items.BIRCH_PLANKS, Items.GLASS_PANE, Items.CLAY_BALL, Items.FLINT, Items.SNOW_BLOCK,
                        ModItems.ENCHANT_STONE, Items.COAL, Items.OAK_LOG, Items.COBBLESTONE, Items.CARROT, Items.EMERALD,
                        Items.AIR, Items.AIR, Items.AIR, Items.AIR};
                for (int i = 0; i < items.length; i++) {
                    int count = items[i].getDefaultMaxStackSize() == 1 ? 1 : i % 3 == 0 ? 64 : i % 3 == 1 ? 32 : 7;
                    player.getInventory().setItem(i, new ItemStack(items[i], count));
                }
                player.inventoryMenu.slots.get(kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT).set(new ItemStack(ModItems.CROWN));
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        for (String style : new String[]{"cream", "wood", "moss", "stone"}) {
            for (int gui : new int[]{4, 3}) {
                STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "slots_" + style + "_g" + gui + ".png", minecraft -> {
                    LeafUi.slotStyle(style);
                    minecraft.options.guiScale().set(gui);
                    minecraft.resizeGui();
                    minecraft.player.getRecipeBook().setOpen(net.minecraft.world.inventory.RecipeBookType.CRAFTING, false);
                    minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
                }));
            }
        }
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            minecraft.gui.setScreen(null);
            LeafUi.slotStyle("cream");
            minecraft.options.guiScale().set(scale[0]);
            minecraft.resizeGui();
        }));
    }

    private static int titleTicks;

    /**
     * 진짜 첫 화면(월드에 안 들어간 채) — 5초 뒤 한 장 찍고 화면의 단추를 전부 로그 {@code [titleshot]} 에 적은 뒤 끈다(11-20 Replay Mod 단추 찾기).
     * {@code --quickPlaySingleplayer} 없이 켠다.
     */
    private static int bootTicks;

    private static void titleShot(Minecraft minecraft) {
        // 다른 모드의 처음 한 번 창이 첫 화면을 가리면 — 그 창을 찍고 이름을 적고 끈다
        if (++bootTicks == 1200) {
            ServerMod.LOGGER.info("[titleshot] 60초 지나도 첫 화면이 아님: {}", minecraft.gui.screen());
            shot(minecraft, "title_other.png");
        }
        if (bootTicks == 1220) {
            minecraft.stop();
        }
        if (!(minecraft.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen title)) {
            titleTicks = 0;
            return;
        }
        titleTicks++;
        if (titleTicks == 100) {
            shot(minecraft, "title_menu.png");
        }
        if (titleTicks == 110) {
            for (var child : title.children()) {
                if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget) {
                    ServerMod.LOGGER.info("[titleshot] {} | {} | {},{} {}x{}", child.getClass().getName(),
                            widget.getMessage().getString(), widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
                }
            }
        }
        if (titleTicks == 130) {
            minecraft.stop();
        }
    }

    /**
     * 팩 모드 같이 켜기(11-20 Replay Mod) — 월드에 들어가 10초 뒤 한 장 · 일시 정지 창 · 첫 화면(Replay Mod 단추)을 찍고 끈다.
     * 팩 모드 jar(fabric-api · Farmer's Delight 빼고)를 {@code run/mods} 에 잠깐 넣고 창 숨김으로 돌린다. 오류는 run 로그에서 본다.
     */
    private static void packBootSteps() {
        STEPS.add(new Step(200, CameraType.FIRST_PERSON, 0, "packboot_1_world.png", DevPreview::buildStage));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 0, "packboot_2_pause.png",
                minecraft -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true))));
        STEPS.add(new Step(40, CameraType.FIRST_PERSON, 0, "packboot_3_title.png",
                minecraft -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.TitleScreen())));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> minecraft.gui.setScreen(null)));
    }

    // =========================
    // 처음 들어오면 뜨는 튜토리얼(10-22)
    // =========================

    /** 장마다 한 장 — 오른쪽 단추([다음] · 마지막은 [시작하기]) 위에 마우스. */
    private static void tutorialSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));

        for (int i = 0; i < TutorialScreen.PAGES.size(); i++) {
            int index = i;
            STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "tutorial_" + (i + 1) + ".png", minecraft -> {
                if (!(minecraft.gui.screen() instanceof TutorialScreen)) {
                    minecraft.gui.setScreen(new TutorialScreen(false));
                }
                TutorialScreen screen = (TutorialScreen) minecraft.gui.screen();
                screen.previewPage(index);
                hover(screen.previewNext());
            }));
        }

        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    /**
     * 튜토리얼 진짜 접속 시험(11-04 — 처음 들어오면 "튜토리얼 시작 / 건너뛰기"): 고른 기록이 없는 채로 들어오면 고르는 창이 저절로
     * 뜨는지 → [튜토리얼 시작]을 누르면 튜토리얼 무대 월드로 가는지 · 안내원 대사 창이 뜨는지 → 대사를 닫으면 무대가 보이는지(사진).
     * 결과는 로그 {@code [tutoriallive]}, 사진 {@code live_tutorial_offer · intro · stage}. (10-22 판은 설명 창 7장을 넘기는 시험이었다.)
     */
    private static void tutorialLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        Screen screen = minecraft.gui.screen();

        switch (livePhase) {
            case 0 -> {
                if (screen instanceof TutorialOfferScreen offer) {
                    if (liveTicks % 10 == 0) {
                        tutorialLog(true, "처음 들어오자 시작 / 건너뛰기 창이 저절로 뜸(들어온 지 " + liveTicks + "틱)");
                        shot(minecraft, "live_tutorial_offer.png");
                        pressAt(offer, offer.previewStart());
                        nextLive();
                    }
                } else if (liveTicks > 20 * 90) {
                    tutorialLog(false, "90초 안에 시작 / 건너뛰기 창이 안 뜸");
                    ServerMod.LOGGER.info("[tutoriallive] 끝");
                    minecraft.stop();
                }
            }
            case 1 -> {
                boolean inStage = minecraft.level != null && minecraft.level.dimension() == kr.servermod.tutorial.TutorialStage.KEY;
                if (inStage && screen instanceof StoryDialogScreen && liveTicks > 40) {
                    tutorialLog(true, "[튜토리얼 시작] → 무대 월드 · 안내원 대사 창");
                    shot(minecraft, "live_tutorial_intro.png");
                    screen.onClose();
                    nextLive();
                } else if (liveTicks > 20 * 30) {
                    tutorialLog(false, "30초 안에 무대로 안 감(무대 " + inStage + " · 창 " + screen + ")");
                    ServerMod.LOGGER.info("[tutoriallive] 끝");
                    minecraft.stop();
                }
            }
            case 2 -> {
                if (minecraft.gui.screen() != null && liveTicks % 10 == 0) {
                    minecraft.gui.screen().onClose();
                }
                if (liveTicks == 60) {
                    shot(minecraft, "live_tutorial_stage.png");
                    tutorialLog(minecraft.gui.screen() == null, "대사를 닫으면 무대가 보임(사진)");
                    ServerMod.LOGGER.info("[tutoriallive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    // =========================
    // 장식품 칸 진짜 접속 두 명(10-23)
    // =========================

    /**
     * 칸 하나를 누르고 뗀다 — 아이템을 든 채 칸을 누르면 바닐라는 "끌어서 나눠 놓기"를 시작하고 뗄 때 놓는다. 그래서 칸은 누르기만
     * 하면 안 놓인다(10-23 장식품 칸 두 명 시험이 처음에 여기서 멈췄다).
     */
    private static void clickSlot(Screen screen, int[] point) {
        MouseButtonEvent event = new MouseButtonEvent(point[0], point[1], new MouseButtonInfo(0, 0));
        screen.mouseClicked(event, false);
        screen.mouseReleased(event);
    }

    /** 인벤토리 새 창에서 메뉴 칸 하나의 가운데(화면 좌표). */
    private static int[] slotCenter(Screen screen, int menuSlot) {
        AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) screen;
        var slot = Minecraft.getInstance().player.inventoryMenu.slots.get(menuSlot);
        return new int[]{panel.servermod$getLeftPos() + slot.x + 8, panel.servermod$getTopPos() + slot.y + 8};
    }

    /**
     * A — 서버({@code selftest cosmeticduo})가 투구를 씌우고 가방 9번에 왕관을 주면: 인벤토리를 열어 왕관을 눌러 들고 머리 장식품
     * 칸을 눌러 넣는다 → 서버가 저장해 돌려보내는지 → 8초 뒤(B 가 보는 동안) 눈 단추를 진짜로 눌러 "투구 보이기" → 끝.
     * 결과는 로그 {@code [cosmeticA]}.
     */
    private static void cosmeticA(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        var player = minecraft.player;
        Screen screen = minecraft.gui.screen();
        var head = kr.servermod.cosmetic.CosmeticSlots.Part.HEAD;

        switch (livePhase) {
            case 0 -> {
                if (player.getInventory().getItem(9).is(ModItems.CROWN) && player.getItemBySlot(EquipmentSlot.HEAD).is(Items.NETHERITE_HELMET)) {
                    minecraft.gui.setScreen(new InventoryScreen(player));
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    cosmeticLog("cosmeticA", false, "3분 안에 서버가 왕관 · 투구를 안 줌");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen instanceof InventoryScreen inventory) {
                    shot(minecraft, "cosmetic_a_before.png");
                    clickSlot(inventory, slotCenter(inventory, 9));
                    clickSlot(inventory, slotCenter(inventory, kr.servermod.cosmetic.CosmeticSlots.FIRST_MENU_SLOT));
                    nextLive();
                }
            }
            case 2 -> {
                var data = kr.servermod.cosmetic.CosmeticSlots.data(player);
                if (data.item(head).is(ModItems.CROWN) && player.getInventory().getItem(9).isEmpty()) {
                    cosmeticLog("cosmeticA", true, "가방의 왕관을 눌러 들고 머리 장식품 칸을 누름 → 서버가 저장하고 돌려보냄(" + liveTicks + "틱)");
                    // 사진은 1초 뒤 — 바로 찍으면 돌려받기 전 화면(아직 투구)이 찍힌다
                    nextLive();
                } else if (liveTicks > 100) {
                    cosmeticLog("cosmeticA", false, "5초 안에 장식품 칸에 안 들어감 — 가방 9번 " + player.getInventory().getItem(9)
                            + " · 장식품 칸 " + data.item(head) + " · 손 " + player.inventoryMenu.getCarried());
                    minecraft.stop();
                }
            }
            case 3 -> {
                if (liveTicks == 20) {
                    shot(minecraft, "cosmetic_a_inventory.png");
                    minecraft.gui.setScreen(null);
                } else if (liveTicks == 20 * 8) {
                    minecraft.gui.setScreen(new InventoryScreen(player));
                    nextLive();
                }
            }
            case 4 -> {
                if (liveTicks == 20 && screen instanceof InventoryScreen inventory) {
                    for (var widget : Screens.getWidgets(inventory)) {
                        if (widget instanceof InventoryLayout.EyeButton eye && eye.part() == head) {
                            pressAt(inventory, eye.previewCenter());
                        }
                    }
                    nextLive();
                }
            }
            case 5 -> {
                if (kr.servermod.cosmetic.CosmeticSlots.data(player).armorShown(head)) {
                    cosmeticLog("cosmeticA", true, "눈 단추를 누르니 서버가 \"투구 보이기\"로 바꿔 돌려보냄(" + liveTicks + "틱)");
                    shot(minecraft, "cosmetic_a_eye.png");
                    minecraft.gui.setScreen(null);
                    nextLive();
                } else if (liveTicks > 100) {
                    cosmeticLog("cosmeticA", false, "5초 안에 눈 단추가 안 먹음");
                    minecraft.stop();
                }
            }
            case 6 -> {
                if (liveTicks == 20 * 10) {
                    ServerMod.LOGGER.info("[cosmeticA] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    /**
     * B — A 를 마주 보고 선다. A 의 머리 장식품 칸 왕관이 내 화면에도 보이는지(첨부가 주변에 전해지고, A 를 그릴 때 투구 대신
     * 머리 위 아이템으로 바뀌는지 — 그리기 상태까지 본다) → A 가 눈 단추를 누르면 내 화면에서도 투구로 돌아오는지.
     */
    private static void cosmeticB(Minecraft minecraft) {

        if (minecraft.player == null || minecraft.level == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        var player = minecraft.player;
        var other = minecraft.level.players().stream().filter(each -> each != player).findFirst().orElse(null);
        var head = kr.servermod.cosmetic.CosmeticSlots.Part.HEAD;

        switch (livePhase) {
            case 0 -> {
                if (other != null && kr.servermod.cosmetic.CosmeticSlots.data(other).showsCosmetic(head)
                        && kr.servermod.cosmetic.CosmeticSlots.data(other).item(head).is(ModItems.CROWN)) {
                    var state = minecraft.getEntityRenderDispatcher().getRenderer(other).createRenderState(other, 1f);
                    boolean drawn = state instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState humanoid
                            && humanoid.headEquipment.isEmpty() && !humanoid.headItem.isEmpty();
                    cosmeticLog("cosmeticB", drawn, "A(" + other.getName().getString() + ")의 왕관이 내 화면에도 — 투구 대신 머리 위 아이템으로 그림");
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    cosmeticLog("cosmeticB", false, "3분 안에 A 의 왕관이 안 보임");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 30) {
                    shot(minecraft, "cosmetic_b_sees_crown.png");
                    nextLive();
                }
            }
            case 2 -> {
                if (other != null && kr.servermod.cosmetic.CosmeticSlots.data(other).armorShown(head)) {
                    var state = minecraft.getEntityRenderDispatcher().getRenderer(other).createRenderState(other, 1f);
                    boolean drawn = state instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState humanoid
                            && humanoid.headEquipment.is(Items.NETHERITE_HELMET);
                    cosmeticLog("cosmeticB", drawn, "A 가 눈 단추를 누르니 내 화면에서도 투구로");
                    nextLive();
                } else if (liveTicks > 20 * 90) {
                    cosmeticLog("cosmeticB", false, "90초 안에 A 의 눈 단추가 안 전해짐");
                    minecraft.stop();
                }
            }
            case 3 -> {
                if (liveTicks == 30) {
                    shot(minecraft, "cosmetic_b_sees_helmet.png");
                    ServerMod.LOGGER.info("[cosmeticB] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void cosmeticLog(String tag, boolean ok, String text) {
        ServerMod.LOGGER.info("[{}] {} {}", tag, ok ? "PASS" : "FAIL", text);
    }

    // =========================
    // 생야생 비행 프레임 재기(10-23) — 미니맵 모드 비교
    // =========================

    /** 초당 10칸(말 · 배 정도). 아무도 안 가 본 땅이라 청크를 새로 만들고, 미니맵도 처음 보는 땅을 계속 그린다. */
    private static final double WILD_SPEED = 0.5;
    private static final int WILD_WARMUP = 200;
    private static final int WILD_MEASURE = 1200;
    private static final List<Long> WILD_FRAMES = new ArrayList<>();
    private static long wildLast;
    private static boolean wildMeasuring;
    private static double wildStartX;

    /** 화면 한 장마다(HUD 를 그릴 때) — 재는 동안만 프레임 사이 시간을 모은다. */
    private static void wildFrame() {
        if (!wildMeasuring) {
            wildLast = 0;
            return;
        }
        long now = System.nanoTime();
        if (wildLast != 0) {
            WILD_FRAMES.add(now - wildLast);
        }
        wildLast = now;
    }

    /**
     * 생야생 비행(10-23 사용자 "좀 더 생야생에서") — 월드에 들어오면 관전 모드로 x 50000 · y 130 에 가서 동쪽으로 초당 10칸씩
     * 날며 10초 데운 뒤 60초 동안 프레임을 잰다. 결과는 로그 {@code [wildfly] RESULT}, 이름은 {@code -Dservermod.benchlabel}.
     * 미니맵 모드가 처음 띄우는 창이 있으면 닫는다(그것도 로그에).
     */
    private static void wildFly(Minecraft minecraft) {

        if (minecraft.player == null || minecraft.level == null) {
            return;
        }

        if (minecraft.gui.screen() != null) {
            if (livePhase == 0) {
                return;   // 땅 불러오는 화면
            }
            ServerMod.LOGGER.info("[wildfly] 열린 창을 닫음: {}", minecraft.gui.screen().getClass().getName());
            minecraft.gui.setScreen(null);
        }

        liveTicks++;

        switch (livePhase) {
            case 0 -> {
                if (liveTicks == 40) {
                    onServer(minecraft, player -> {
                        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
                        player.teleportTo(50_000.5, 130, 0.5);
                    });
                    nextLive();
                }
            }
            case 1 -> {
                wildSteer(minecraft);
                if (liveTicks == WILD_WARMUP) {
                    WILD_FRAMES.clear();
                    wildStartX = minecraft.player.getX();
                    wildMeasuring = true;
                    nextLive();
                }
            }
            case 2 -> {
                wildSteer(minecraft);
                if (liveTicks == WILD_MEASURE) {
                    wildMeasuring = false;
                    wildReport(minecraft);
                    nextLive();
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void wildSteer(Minecraft minecraft) {
        minecraft.player.setYRot(-90f);
        minecraft.player.setXRot(25f);
        minecraft.player.setDeltaMovement(WILD_SPEED, 0, 0);
    }

    private static void wildReport(Minecraft minecraft) {

        List<Long> frames = new ArrayList<>(WILD_FRAMES);
        frames.sort(null);
        long total = frames.stream().mapToLong(Long::longValue).sum();
        double avg = frames.size() / (total / 1e9);

        ServerMod.LOGGER.info("[wildfly] RESULT {} avg {} low1 {} low01 {} max_ms {} frames {} moved {}",
                System.getProperty("servermod.benchlabel", "?"),
                String.format(java.util.Locale.ROOT, "%.1f", avg),
                String.format(java.util.Locale.ROOT, "%.1f", worstFps(frames, 0.01)),
                String.format(java.util.Locale.ROOT, "%.1f", worstFps(frames, 0.001)),
                String.format(java.util.Locale.ROOT, "%.1f", frames.isEmpty() ? 0 : frames.get(frames.size() - 1) / 1e6),
                frames.size(),
                String.format(java.util.Locale.ROOT, "%.0f", minecraft.player.getX() - wildStartX));
    }

    /** 가장 느린 프레임 {@code share} 만큼의 평균을 FPS 로(1% low · 0.1% low). */
    private static double worstFps(List<Long> sorted, double share) {
        int count = Math.max(1, (int) Math.round(sorted.size() * share));
        double mean = sorted.subList(sorted.size() - count, sorted.size()).stream().mapToLong(Long::longValue).average().orElse(0);
        return mean == 0 ? 0 : 1e9 / mean;
    }

    private static void tutorialLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[tutoriallive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    private static void smallLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[smalllive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    // =========================
    // 시즌패스 발도장(10-11)
    // =========================

    /** 발도장 넷 — 한 줄씩(왼쪽부터 장화 · 여우 · 펭귄 · 순록). */
    private static final WinterFootstep[] FOOTPRINT_LANES = WinterFootstep.values();

    /**
     * 바닥 네 가지(잔디 · 눈 · 돌 · 모래) 위에서 발도장 넷이 한 줄씩 걸음마다 피어오른 모양을 앞에서 본다. 혼자 월드라 서버가
     * 띄워 주지 않아 클라이언트에 직접 띄운다(서버가 띄우는 건 진짜 접속 시험 {@code footprintlive}). 그림은 1초 남짓이라
     * 띄우고 몇 틱 안에 찍는다.
     */
    private static void footprintSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::footprintStage));
        STEPS.add(new Step(16, CameraType.FIRST_PERSON, 24, "footprint_icons.png", 7, minecraft -> footprintTrails(minecraft, 2.0)));
        STEPS.add(new Step(30, CameraType.FIRST_PERSON, 14, null, 0, minecraft -> onServer(minecraft,
                player -> player.teleportTo(printX + 0.5, STAGE_Y + 1, printZ - 0.2))));
        STEPS.add(new Step(16, CameraType.FIRST_PERSON, 14, "footprint_icons_close.png", 7,
                minecraft -> footprintTrails(minecraft, 1.4)));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
        }));
    }

    private static final int STAGE_Y = 200;
    private static double printX;
    private static double printZ;

    /** 남쪽으로 가며 잔디 → 눈 → 돌 → 모래. 사람은 북쪽 끝에서 남쪽을 본다. */
    private static void footprintStage(Minecraft minecraft) {
        onServer(minecraft, player -> {
            ServerLevel level = player.level();
            BlockPos center = BlockPos.containing(player.getX(), STAGE_Y, player.getZ());
            printX = center.getX();
            printZ = center.getZ();
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -3; dz <= 15; dz++) {
                    var ground = dz <= 2 ? Blocks.GRASS_BLOCK : dz <= 5 ? Blocks.SNOW_BLOCK
                            : dz <= 8 ? Blocks.STONE : Blocks.SAND;
                    level.setBlockAndUpdate(center.offset(dx, 0, dz), ground.defaultBlockState());
                    for (int dy = 1; dy <= 6; dy++) {
                        level.setBlockAndUpdate(center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                    }
                }
            }
            player.teleportTo(center.getX() + 0.5, STAGE_Y + 1, center.getZ() - 1.5);
            player.setYRot(0);
            player.setYHeadRot(0);
            var server = level.getServer();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                    "time set noon");
        });
        minecraft.player.setYRot(0);
    }

    /** 줄마다 남쪽으로 여섯 걸음 — 왼발 · 오른발 자리에 번갈아(서버 {@code WinterFootstep#stamp} 과 같은 자리 · 신호). */
    private static void footprintTrails(Minecraft minecraft, double from) {
        for (int lane = 0; lane < FOOTPRINT_LANES.length; lane++) {
            // 남쪽을 보면 화면 왼쪽이 동쪽(+x) — 장화가 왼쪽에 오게
            double x = printX + 0.5 + (1.5 - lane) * 1.1;
            for (int i = 0; i < 6; i++) {
                boolean left = i % 2 == 0;
                minecraft.level.addParticle(FOOTPRINT_LANES[lane].particle(), x + (left ? 0.13 : -0.13),
                        STAGE_Y + 1.3, printZ + from + i * 0.55, 0, left ? -1 : 1, 0);
            }
        }
    }

    /**
     * 시즌패스 발도장 진짜 접속 시험(10-11) — 서버 콘솔 {@code selftest footprintopen} 이 발자국 · 눈 장화 발도장을 주고
     * 하늘 돌길 위에 세우면: 뒤에서 보는 3인칭으로 2초 동안 걷는다 → 서버가 띄운 발자국 그림이 들어왔는지(왼발 · 오른발
     * 둘 다)와 걷는 동안의 모습(지나온 자리에 피어오른 그림)을 찍는다. 결과는 로그 {@code [footprintlive]}.
     */
    private static void footprintLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;

        switch (livePhase) {
            case 0 -> {
                if (liveTicks == 20 * 14) {
                    minecraft.player.setYRot(0);
                    minecraft.player.setXRot(28);
                    minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    liveHeld = FootprintParticle.spawned;
                    liveCost = FootprintParticle.spawnedLeft;
                    minecraft.options.keyUp.setDown(true);
                    nextLive();
                }
            }
            case 1 -> {
                if (liveTicks == 26) {
                    minecraft.gui.hud.getChat().clearMessages(false);
                }
                if (liveTicks == 28) {
                    shot(minecraft, "live_footprint_walk.png");
                }
                if (liveTicks == 40) {
                    minecraft.options.keyUp.setDown(false);
                    int steps = FootprintParticle.spawned - liveHeld;
                    int lefts = FootprintParticle.spawnedLeft - (int) liveCost;
                    footprintLog(steps >= 8 && lefts >= 3 && steps - lefts >= 3,
                            "2초 걷기 → 서버가 띄운 발자국 그림 " + steps + "개(왼발 " + lefts + " · 오른발 " + (steps - lefts) + ")");
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 20) {
                    minecraft.options.setCameraType(CameraType.FIRST_PERSON);
                    ServerMod.LOGGER.info("[footprintlive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void footprintLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[footprintlive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    // =========================
    // 시즌패스 창(10-11)
    // =========================

    private static void passSteps() {

        long all = (1L << SeasonPass.TIERS) - 1;

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        // 12단계 · 유료 줄 잠김 · 무료 2~8 받음 → 받을 수 있는 칸은 무료 10 · 12
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "pass_window.png", minecraft -> {
            hover(new int[]{0, 0});
            minecraft.gui.setScreen(new SeasonPassScreen(samplePass(1_240, false, tiers(2, 4, 6, 8), 0, false)));
            hover(passScreen(minecraft).previewCard(10, false));
        }));
        // 유료 줄을 열면 유료 칸도 받을 수 있게 깜박임 · 다음 쪽의 아직 안 닿은 칸 말풍선
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_premium.png", minecraft -> {
            SeasonPassScreen screen = passScreen(minecraft);
            screen.update(samplePass(1_240, true, tiers(2, 4, 6, 8, 10), tiers(1, 2, 3, 4, 5), true));
            screen.previewCard(1, true);
            hover(screen.previewCard(6, true));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_next_page.png", minecraft -> {
            SeasonPassScreen screen = passScreen(minecraft);
            hover(screen.previewCard(13, true));
        }));
        // 1.7.0 31~40단계 쪽 — 33단계까지 닿고 32단계까지 받은 사람: 33 칸이 깜박이고 겨울 옷 말풍선
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_page4.png", minecraft -> {
            SeasonPassScreen screen = passScreen(minecraft);
            screen.update(samplePass(3_350, true, tiers(2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24, 26, 28, 30, 32),
                    (1L << 32) - 1, true));
            hover(screen.previewCard(36, true));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_howto.png",
                minecraft -> hover(passScreen(minecraft).previewHowTo())));
        // 내 부지로(11-13) — 유료 줄 열림: 켜진 단추 말풍선 · 잠김: 꺼진 단추 말풍선
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_plot.png",
                minecraft -> hover(passScreen(minecraft).previewPlotButton())));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_plot_locked.png", minecraft -> {
            passScreen(minecraft).update(samplePass(1_240, false, tiers(2, 4, 6, 8), 0, false));
            hover(passScreen(minecraft).previewPlotButton());
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft ->
                passScreen(minecraft).update(samplePass(1_240, true, tiers(2, 4, 6, 8, 10), tiers(1, 2, 3, 4, 5), true))));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_complete.png", minecraft -> {
            SeasonPassScreen screen = passScreen(minecraft);
            screen.update(samplePass(SeasonPass.MAX_POINTS, true, all, all, true));
            screen.previewCard(SeasonPass.TIERS, true);
            hover(new int[]{0, 0});
        }));
        // 겨울 꾸미기 화면 — 12단계까지 받은 사람
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_cosmetics.png", minecraft -> {
            SeasonPassScreen screen = passScreen(minecraft);
            screen.update(samplePass(1_240, true, tiers(2, 4, 6, 8, 10, 12), (1 << 12) - 1, true));
            pressAt(screen, screen.previewCosmeticsButton());
            hover(screen.previewCosmetic(WinterCosmetics.Kind.HELD, 0));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_cosmetics_locked.png",
                minecraft -> hover(passScreen(minecraft).previewCosmetic(WinterCosmetics.Kind.AURA, 3))));
        // 1.7.0 옷 쪽 — 아래 오른쪽 "옷" 단추로 넘김. 받은 것 · 가방에 있는 것 · 안 가진 것("N단계 (유료)")
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "pass_cosmetics_clothes.png", minecraft -> {
            SeasonPassScreen screen = passScreen(minecraft);
            pressAt(screen, screen.previewCosmeticPage(1));
            hover(screen.previewCosmetic(WinterCosmetics.Kind.SHOES, 1));
        }));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    private static SeasonPassScreen passScreen(Minecraft minecraft) {
        return (SeasonPassScreen) minecraft.gui.screen();
    }

    private static long tiers(int... tiers) {
        long bits = 0;
        for (int tier : tiers) {
            bits |= 1L << (tier - 1);
        }
        return bits;
    }

    /** 겨울 꾸미기는 12단계까지 받은 모습 — 오라 둘(별빛 고리 켬) · 입장 하나 · 날개 하나(켬) · 손에 둘 · 머리 하나. */
    private static SeasonPassWindowPayload samplePass(int points, boolean premium, long free, long paid,
                                                      boolean cosmetics) {
        // 종류 순서: 발도장 · 오라 · 입장 연출 · 등 날개 · 손에 드는 것 · 머리 장식 · 윗옷 · 바지 · 신발(1.7.0)
        List<Integer> owned = cosmetics ? List.of(0b0011, 0b0011, 0b0001, 0b0001, 0b0011, 0b0001, 0b0101, 0b0010, 0b0011)
                : List.of(0, 0, 0, 0, 0, 0, 0, 0, 0);
        List<Integer> chosen = cosmetics ? List.of(-1, 1, -1, 0, -1, -1, -1, -1, -1) : List.of(-1, -1, -1, -1, -1, -1, -1, -1, -1);
        List<Integer> bag = cosmetics ? List.of(0, 0, 0, 0, 0b0001, 0b0001, 0b0001, 0, 0b0010) : List.of(0, 0, 0, 0, 0, 0, 0, 0, 0);
        return new SeasonPassWindowPayload(7, true, points, premium, free, paid, 23 * 60, owned, chosen, bag);
    }

    /**
     * 시즌패스 창 진짜 접속 시험(10-11) — 서버 콘솔 {@code selftest passopen} 이 1,240점(12단계)·유료 줄을 준 뒤: 인벤토리의
     * 시즌패스 단추 → 서버가 새 창을 엶(받을 칸 18개) → 무료 2단계 칸 받기 → 모두 받기 → 겨울 꾸미기 화면 → 오라를 별빛
     * 고리로 → 끄기 → 받은 사탕 지팡이는 가방에 → 시즌패스로. 결과는 로그 {@code [passlive]}.
     */
    private static void passLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        SeasonPassScreen screen = minecraft.gui.screen() instanceof SeasonPassScreen open ? open : null;
        WinterCosmetics.Kind aura = WinterCosmetics.Kind.AURA;

        switch (livePhase) {
            case 0 -> {
                // 서버가 점수·유료 줄을 준 뒤(접속 6초 뒤 명령)에 인벤토리를 연다
                if (liveTicks == 20 * 14) {
                    minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
                    nextLive();
                }
            }
            case 1 -> {
                if (liveTicks == 20) {
                    ImageButton button = ourButton(minecraft, "시즌패스");
                    passLog(button != null, "인벤토리에 시즌패스 단추");
                    if (button == null) {
                        minecraft.stop();
                        return;
                    }
                    button.onPress(new MouseButtonEvent(button.getX(), button.getY(), new MouseButtonInfo(0, 0)));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 30) {
                    passLog(screen != null && screen.previewPoints() == 1_240 && screen.previewPremium()
                                    && screen.previewPage() == 0 && screen.previewClaimable() == 18,
                            "시즌패스 단추 → 서버가 새 창을 엶(" + (screen == null ? String.valueOf(minecraft.gui.screen())
                                    : screen.previewPoints() + "점 · 받을 칸 " + screen.previewClaimable() + "개") + ")");
                    if (screen == null) {
                        minecraft.stop();
                        return;
                    }
                    shot(minecraft, "live_pass_open.png");
                    pressAt(screen, screen.previewCard(2, false));
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 30 && screen != null) {
                    passLog(screen.previewClaimed(2, false) && screen.previewClaimable() == 17, "무료 2단계 칸을 눌러 받음");
                    pressAt(screen, screen.previewClaimAll());
                    nextLive();
                }
            }
            case 4 -> {
                if (liveTicks == 30 && screen != null) {
                    passLog(screen.previewClaimable() == 0 && screen.previewClaimed(12, false)
                            && screen.previewClaimed(12, true), "모두 받기 → 12단계까지 다 받음");
                    shot(minecraft, "live_pass_claimed.png");
                    pressAt(screen, screen.previewCosmeticsButton());
                    nextLive();
                }
            }
            case 5 -> {
                if (liveTicks == 20 && screen != null) {
                    passLog(screen.previewCosmeticsShown() && screen.previewOwns(aura, 0) && screen.previewOwns(aura, 1)
                            && screen.previewChosen(aura) == 0, "겨울 꾸미기 화면 — 받은 오라 둘(눈구름은 받자마자 켜짐)");
                    pressAt(screen, screen.previewCosmetic(aura, 1));
                    nextLive();
                }
            }
            case 6 -> {
                if (liveTicks == 30 && screen != null) {
                    passLog(screen.previewChosen(aura) == 1, "오라를 별빛 고리로 바꿈");
                    shot(minecraft, "live_pass_cosmetics.png");
                    pressAt(screen, screen.previewOff(aura));
                    nextLive();
                }
            }
            case 7 -> {
                if (liveTicks == 30 && screen != null) {
                    passLog(screen.previewChosen(aura) == -1 && screen.previewInBag(WinterCosmetics.Kind.HELD, 0),
                            "오라 끄기 · 받은 사탕 지팡이는 가방에 있음");
                    pressAt(screen, screen.previewBack());
                    nextLive();
                }
            }
            case 8 -> {
                if (liveTicks == 10) {
                    passLog(screen != null && !screen.previewCosmeticsShown(), "시즌패스로 돌아옴");
                    minecraft.gui.setScreen(null);
                    ServerMod.LOGGER.info("[passlive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void passLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[passlive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    // =========================
    // 특별 마법 부여 창(10-11)
    // =========================

    private static void enchantSteps() {

        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, null, DevPreview::buildStage));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> onServer(minecraft,
                player -> player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE)))));
        STEPS.add(new Step(25, CameraType.FIRST_PERSON, 0, "enchant_window.png", minecraft -> {
            minecraft.gui.setScreen(new EnchantScreen(sampleEnchant(30, 2, 1, 2, 1, "", 0, 0)));
            hover(enchant(minecraft).previewBook(1));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "enchant_result.png", minecraft -> {
            enchant(minecraft).update(sampleEnchant(20, 2, 0, 1, 1, "vein_mining", 2, 1));
            hover(new int[]{0, 0});
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "enchant_blocked.png", minecraft -> {
            EnchantScreen screen = enchant(minecraft);
            screen.update(sampleEnchant(4, 0, 0, 0, 1, "vein_mining", 2, 0));
            hover(screen.previewBook(0));
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "enchant_catalog.png", minecraft -> {
            EnchantScreen screen = enchant(minecraft);
            pressAt(screen, screen.previewCatalog());
            hover(screen.previewEnchantLine(1, 1));
        }));
        // 1.7.0 — 목록 둘째 쪽(낚싯대 · 방어구), 입은 갑옷을 고른 창
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "enchant_catalog_gear.png", minecraft -> {
            EnchantScreen screen = enchant(minecraft);
            pressAt(screen, screen.previewCatalogPage(1));
            hover(screen.previewEnchantLine(kr.servermod.enchant.ToolCategory.HELMET.ordinal(), 2));
        }));
        STEPS.add(new Step(10, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            EnchantScreen screen = enchant(minecraft);
            pressAt(screen, screen.previewCatalog());
            hover(new int[]{-1, -1});
            onServer(minecraft, player -> {
                player.getInventory().setItem(1, new ItemStack(Items.FISHING_ROD));
                player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            });
        }));
        STEPS.add(new Step(20, CameraType.FIRST_PERSON, 0, "enchant_armor.png", minecraft -> enchant(minecraft).update(
                new EnchantWindowPayload(5, false, 30, 10, 2, 1, 2, kr.servermod.enchant.ToolCategory.CHESTPLATE.ordinal(),
                        "unyielding", 2, 0, 38, List.of(0, 1, 38), true))));
        STEPS.add(new Step(5, CameraType.FIRST_PERSON, 0, null, minecraft -> {
            hover(new int[]{-1, -1});
            minecraft.gui.setScreen(null);
        }));
    }

    private static EnchantScreen enchant(Minecraft minecraft) {
        return (EnchantScreen) minecraft.gui.screen();
    }

    private static EnchantWindowPayload sampleEnchant(int levels, int raw, int processed, int next, int category,
                                                      String current, int currentLevel, int result) {
        return new EnchantWindowPayload(5, true, levels, 10, raw, processed, next, category, current, currentLevel,
                result, 0, List.of(0, 1, 2), true);
    }

    /**
     * 특별 마법 부여 창 진짜 접속 시험(10-11) — 서버 콘솔 {@code selftest enchantopen} 이 검·가공된 강화석 2·레벨 30을 주고 창을
     * 열면: 창 내용(검 · 강화석 2 · 레벨 30) → 물음표 책 → 특별 인챈트가 깃들고 강화석 하나·레벨 10을 씀(창은 그대로) →
     * 성공 채팅이 없는지(창 안 결과 줄만) → 특별 인챈트 목록으로 바뀌는지.
     * 결과는 로그 {@code [enchantlive]}.
     */
    private static void enchantLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        EnchantScreen screen = minecraft.gui.screen() instanceof EnchantScreen open ? open : null;

        switch (livePhase) {
            case 0 -> {
                if (screen != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    enchantLog(false, "3분 안에 특별 마법 부여 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen != null) {
                    shot(minecraft, "live_enchant_open.png");
                    liveHeld = screen.previewStones();
                    enchantLog(screen.previewCategory() == 0 && liveHeld == 2 && screen.previewLevels() == 30,
                            "서버가 연 창: 종류 " + screen.previewCategory() + " · 강화석 " + liveHeld + " · 레벨 "
                                    + screen.previewLevels());
                    LIVE_CHAT.clear();
                    pressAt(screen, screen.previewBook(1));
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks == 30 && screen != null) {
                    shot(minecraft, "live_enchant_result.png");
                    SpecialEnchant now = SpecialEnchant.byId(screen.previewCurrent());
                    enchantLog(screen.previewResult() == 1 && now != null
                                    && screen.previewStones() == liveHeld - 1 && screen.previewLevels() == 20,
                            "물음표 책 → " + screen.previewCurrent() + " 이(가) 깃들고 강화석 · 레벨을 씀(창은 그대로, 결과 줄)");
                    enchantLog(LIVE_CHAT.stream().noneMatch(line -> line.contains("깃들었")),
                            "성공 채팅 없음(창 안 결과 줄만): " + LIVE_CHAT);
                    pressAt(screen, screen.previewCatalog());
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 20) {
                    enchantLog(screen != null && screen.previewCatalogShown(), "특별 인챈트 목록으로 바뀜");
                    if (screen != null) {
                        pressAt(screen, screen.previewCatalogPage(1)); // 1.7.0 — 둘째 쪽(낚싯대 · 방어구)
                    }
                } else if (liveTicks == 40) {
                    shot(minecraft, "live_enchant_catalog_gear.png");
                    enchantLog(screen != null && screen.previewCatalogShown() && screen.previewCatalogPageShown() == 1,
                            "목록 둘째 쪽(낚싯대 · 방어구)으로 넘어감");
                    minecraft.gui.setScreen(null);
                    ServerMod.LOGGER.info("[enchantlive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    /** tablive — 탭을 누른 뒤 창이 한 번이라도 닫혔는지(닫히면 마우스가 가운데로 튄다). */
    private static boolean tabClosed;

    /**
     * 진짜 서버에서 옆 탭(11-17) — 서버가 마법부여대 창을 열어 주면({@code /selftest tabopen}) 아래 탭 → 특별 부여 창 → 가방의 둘째 도구
     * 고르기 → 위 탭으로 바닐라 창에, 이어서 서버가 모루 창을 열면 아래 탭 → 추가 강화 창 → 둘째 도구 고르기. 장면마다 찍는다.
     */
    private static void tabLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        Screen now = minecraft.gui.screen();

        if (now == null && (livePhase == 2 || livePhase == 7)) {
            tabClosed = true;
        }

        if (liveTicks > 20 * 120) {
            tabLog(false, livePhase + "단계에서 2분 동안 다음 창이 안 뜸(지금 " + (now == null ? "없음" : now.getClass().getSimpleName()) + ")");
            ServerMod.LOGGER.info("[tablive] 끝");
            minecraft.stop();
            return;
        }

        switch (livePhase) {
            case 0, 5 -> {
                if (now instanceof net.minecraft.client.gui.screens.inventory.EnchantmentScreen) {
                    if (livePhase == 5) {
                        tabLog(true, "위 탭 → 바닐라 마법부여대 창으로 돌아옴");
                    }
                    nextLive();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && now != null) {
                    shot(minecraft, "live_tab_1_table.png");
                    AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) now;
                    int[] tab = StationTabUi.previewTab(panel.servermod$getLeftPos() + panel.servermod$getImageWidth(),
                            panel.servermod$getTopPos(), StationTabUi.OURS);
                    tabClosed = false;
                    tabLog(StationTabUi.pressed(now, tab[0], tab[1], false), "마법부여대 창의 아래 탭을 누름");
                    nextLive();
                }
            }
            case 2 -> {
                if (now instanceof EnchantScreen) {
                    tabLog(!tabClosed, "특별 부여 창이 뜸 — 사이에 창이 닫힌 적 " + (tabClosed ? "있음(마우스가 튄다)" : "없음"));
                    nextLive();
                }
            }
            case 3 -> {
                if (liveTicks == 20 && now instanceof EnchantScreen screen) {
                    shot(minecraft, "live_tab_2_enchant.png");
                    tabLog(screen.previewSlot() == 0 && screen.previewCategory() == 0,
                            "처음엔 주 손(0번 칸 검): 칸 " + screen.previewSlot() + " · 종류 " + screen.previewCategory());
                    pressAt(screen, screen.previewTool(1));
                    nextLive();
                }
            }
            case 4 -> {
                if (liveTicks == 15 && now instanceof EnchantScreen screen) {
                    shot(minecraft, "live_tab_3_enchant_picked.png");
                    tabLog(screen.previewSlot() == 1 && screen.previewCategory() == 1,
                            "둘째 도구를 누르면 곡괭이(1번 칸): 칸 " + screen.previewSlot() + " · 종류 " + screen.previewCategory());
                    pressAt(screen, screen.previewBackTab());
                    nextLive();
                }
            }
            case 6 -> {
                if (now instanceof net.minecraft.client.gui.screens.inventory.AnvilScreen && liveTicks >= 20) {
                    shot(minecraft, "live_tab_4_anvil.png");
                    AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) now;
                    int[] tab = StationTabUi.previewTab(panel.servermod$getLeftPos() + panel.servermod$getImageWidth(),
                            panel.servermod$getTopPos(), StationTabUi.OURS);
                    tabClosed = false;
                    tabLog(StationTabUi.pressed(now, tab[0], tab[1], true), "모루 창의 아래 탭을 누름");
                    nextLive();
                } else if (!(now instanceof net.minecraft.client.gui.screens.inventory.AnvilScreen)) {
                    // 모루 창이 뜬 뒤부터 센다
                    liveTicks = Math.min(liveTicks, 1);
                }
            }
            case 7 -> {
                if (now instanceof ReinforceScreen) {
                    tabLog(!tabClosed, "추가 강화 창이 뜸 — 사이에 창이 닫힌 적 " + (tabClosed ? "있음(마우스가 튄다)" : "없음"));
                    nextLive();
                }
            }
            case 8 -> {
                if (liveTicks == 20 && now instanceof ReinforceScreen screen) {
                    shot(minecraft, "live_tab_5_reinforce.png");
                    tabLog(screen.previewSlot() == 0 && screen.previewEntryCount() == 1,
                            "처음엔 주 손(0번 칸 검): 칸 " + screen.previewSlot() + " · 인챈트 " + screen.previewEntryCount() + "줄");
                    pressAt(screen, screen.previewTool(1));
                    nextLive();
                }
            }
            case 9 -> {
                if (liveTicks == 15 && now instanceof ReinforceScreen screen) {
                    shot(minecraft, "live_tab_6_reinforce_picked.png");
                    tabLog(screen.previewSlot() == 1, "둘째 도구를 누르면 곡괭이(1번 칸): 칸 " + screen.previewSlot());
                    nextLive();
                }
            }
            case 10 -> {
                if (liveTicks == 10) {
                    minecraft.gui.setScreen(null);
                    ServerMod.LOGGER.info("[tablive] 끝");
                    minecraft.stop();
                }
            }
            default -> {
            }
        }
    }

    private static void tabLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[tablive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    /** enchantlive 동안 받은 채팅(액션바 빼고). */
    private static final List<String> LIVE_CHAT = new ArrayList<>();

    private static void enchantLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[enchantlive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    /** gearlive — 오르는 동안 틱마다 높이(맨 바지 · 재빠른 몸놀림 III). */
    private static final List<Double> gearClimb = new ArrayList<>();
    private static double gearPlain;
    private static double gearBaseY;
    private static int gearWait;

    /**
     * 진짜 접속으로 방어구 특별 인챈트(1.7.0, 11-25 사용자 "클라이언트에서 켜서 직접 테스트"). 서버 {@code /selftest gearopen} 이 하늘 위 사다리 앞에
     * 세우고 돌머리 · 더욱 단단하게 III · 신속한 접근 III · 맨 바지를 입힌다. 최대 체력 · 걷는 속도를 보고, 사다리를 앞키로 올라 한 틱에 오르는
     * 높이를 잰 뒤, 서버가 바지를 재빠른 몸놀림 III 으로 바꾸면 다시 올라 1.25 배인지 본다(사다리 오르기는 클라이언트가 계산 — 봇으로는 못 봄).
     */
    private static void gearLive(Minecraft minecraft) {

        net.minecraft.client.player.LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        minecraft.gui.toastManager().clear();
        minecraft.getTutorial().setStep(TutorialSteps.NONE);
        liveTicks++;
        int nimble = kr.servermod.enchant.SpecialEnchants.levelOnStack(
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS), kr.servermod.enchant.SpecialEnchant.NIMBLE);
        boolean dressed = kr.servermod.enchant.SpecialEnchants.levelOnStack(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET),
                kr.servermod.enchant.SpecialEnchant.SWIFT_APPROACH) == 3;

        switch (livePhase) {
            case 0 -> {
                // 입혀지고 사다리 밑(높이 200)에 섬 — 속성이 따라오게 2초 더 기다린다
                if (dressed && nimble == 0 && player.onClimbable() && Math.abs(player.getY() - 200) < 0.05) {
                    if (liveTicks > 40) {
                        gearBaseY = player.getY();
                        double health = player.getMaxHealth();
                        double speed = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
                        double want = 0.1 + kr.servermod.enchant.ArmorEffects.speedValue(kr.servermod.enchant.ArmorEffects.swiftBonus(3))
                                - kr.servermod.enchant.ArmorEffects.speedValue(kr.servermod.enchant.ArmorEffects.sturdySlow(3));
                        gearLog(Math.abs(health - 36) < 0.01, "더욱 단단하게 III — 최대 체력 " + health + "(20 + 16 = 36 이어야 함)");
                        gearLog(Math.abs(speed - want) < 0.0005, String.format("신속한 접근 III − 더욱 단단하게 III — 걷는 속도 %.4f (%.4f 이어야 함, %.2f m/s)",
                                speed, want, speed / 0.1 * kr.servermod.enchant.ArmorEffects.WALK_METERS_PER_SECOND));
                        shot(minecraft, "live_gear_hearts.png");
                        gearClimb.clear();
                        minecraft.options.keyUp.setDown(true);
                        nextLive();
                    }
                } else {
                    liveTicks = Math.min(liveTicks, 1);
                    if (++gearWait > 20 * 120) {
                        gearLog(false, "2분 안에 사다리 앞에 안 섬(입힘 " + dressed + " · 사다리 " + player.onClimbable() + " · 높이 " + player.getY() + ")");
                        gearEnd(minecraft);
                    }
                }
            }
            case 1, 3 -> {
                gearClimb.add(player.getY());
                if (liveTicks == 15 && livePhase == 3) {
                    shot(minecraft, "live_gear_climb.png");
                }
                if (liveTicks >= 30) {
                    minecraft.options.keyUp.setDown(false);
                    double rate = steadyRate();
                    if (livePhase == 1) {
                        gearPlain = rate;
                        double vanilla = (0.2 - 0.08) * 0.98;
                        gearLog(Math.abs(rate - vanilla) < 0.01, String.format("맨 바지 — 한 틱에 %.4f 칸 오름(바닐라 %.4f)", rate, vanilla));
                    } else {
                        double ratio = gearPlain <= 0 ? 0 : rate / gearPlain;
                        gearLog(Math.abs(ratio - kr.servermod.enchant.ArmorEffects.nimbleScale(3)) < 0.05,
                                String.format("재빠른 몸놀림 III — 한 틱에 %.4f 칸 (맨 바지의 %.3f 배, 1.25 배여야 함)", rate, ratio));
                    }
                    nextLive();
                }
            }
            case 2 -> {
                // 서버가 바지를 바꾸고 밑으로 되돌릴 때까지
                if (nimble == 3 && Math.abs(player.getY() - gearBaseY) < 0.05 && player.onClimbable()) {
                    if (liveTicks > 40) {
                        gearClimb.clear();
                        minecraft.options.keyUp.setDown(true);
                        nextLive();
                    }
                } else if (liveTicks > 20 * 30) {
                    gearLog(false, "30초 안에 재빠른 몸놀림 바지로 안 바뀜(바지 " + nimble + " · 높이 " + player.getY() + ")");
                    gearEnd(minecraft);
                } else if (nimble != 3) {
                    liveTicks = Math.min(liveTicks, 1);
                }
            }
            case 4 -> gearEnd(minecraft);
            default -> {
            }
        }
    }

    /** 가운데 틱들(처음 붙는 · 끝 틱 빼고)의 한 틱 오름 — 가운데값. */
    private static double steadyRate() {
        List<Double> steps = new ArrayList<>();
        for (int i = 6; i < gearClimb.size() - 2; i++) {
            steps.add(gearClimb.get(i) - gearClimb.get(i - 1));
        }
        if (steps.isEmpty()) {
            return 0;
        }
        steps.sort(Double::compare);
        return steps.get(steps.size() / 2);
    }

    private static void gearEnd(Minecraft minecraft) {
        minecraft.options.keyUp.setDown(false);
        ServerMod.LOGGER.info("[gearlive] 끝");
        livePhase = 99;
        minecraft.stop();
    }

    private static void gearLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[gearlive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    private static FootstepScreen footstep(Minecraft minecraft) {
        return (FootstepScreen) minecraft.gui.screen();
    }

    private static FootstepWindowPayload sampleFootstep(boolean owned, boolean on, String selected, int seasonOwned) {
        return new FootstepWindowPayload(7, true, owned, on, selected, seasonOwned, 50_000);
    }

    /** 0 = 처음 · 1 = 내구성 실패 · 2 = 내구성 IV 성공 · 3 = 망치 없음 · 4 = 올릴 게 없는 도구. */
    private static ReinforceWindowPayload sampleReinforce(int stage) {

        Identifier sharpness = Identifier.withDefaultNamespace("sharpness");
        Identifier unbreaking = Identifier.withDefaultNamespace("unbreaking");
        Identifier looting = Identifier.withDefaultNamespace("looting");
        Identifier fireAspect = Identifier.withDefaultNamespace("fire_aspect");
        int unbreakingLevel = stage >= 2 ? 4 : 3;
        int hammers = stage == 3 ? 0 : stage == 0 ? 12 : stage == 1 ? 11 : 10;
        int levels = stage == 0 ? 95 : stage == 1 ? 65 : 35;

        List<ReinforceWindowPayload.Entry> entries = stage == 4 ? List.of() : List.of(
                new ReinforceWindowPayload.Entry(sharpness, 7, 5, 7, 2, 0, 0, 0),
                unbreakingLevel == 3
                        ? new ReinforceWindowPayload.Entry(unbreaking, 3, 3, 6, 1, 1, 30, 60)
                        : new ReinforceWindowPayload.Entry(unbreaking, 4, 3, 6, 1, 3, 35, 35),
                new ReinforceWindowPayload.Entry(looting, 2, 3, 4, 0, 0, 0, 0),
                new ReinforceWindowPayload.Entry(fireAspect, 2, 2, 4, 1, 1, 30, 60));
        List<ReinforceWindowPayload.Allowed> allowed = List.of(
                new ReinforceWindowPayload.Allowed(Identifier.withDefaultNamespace("efficiency"), 7),
                new ReinforceWindowPayload.Allowed(unbreaking, 6),
                new ReinforceWindowPayload.Allowed(sharpness, 7),
                new ReinforceWindowPayload.Allowed(Identifier.withDefaultNamespace("smite"), 7),
                new ReinforceWindowPayload.Allowed(Identifier.withDefaultNamespace("bane_of_arthropods"), 7),
                new ReinforceWindowPayload.Allowed(looting, 4),
                new ReinforceWindowPayload.Allowed(fireAspect, 4),
                new ReinforceWindowPayload.Allowed(Identifier.withDefaultNamespace("power"), 8),
                new ReinforceWindowPayload.Allowed(Identifier.withDefaultNamespace("protection"), 5));
        int result = stage == 1 ? 2 : stage == 2 ? 1 : 0;

        return new ReinforceWindowPayload(0, stage == 0 || stage == 4, hammers, levels, result, entries, allowed, 0,
                List.of(0, 1, 2), true);
    }

    /**
     * 추가 강화 창 진짜 접속 시험(10-10) — 서버 콘솔 {@code selftest reinforceopen} 이 효율 V 곡괭이·망치 32·200레벨로 창을 열면:
     * 효율 줄의 강화 → 확인 칸 → 강화하기를 성공할 때까지(실패하면 칸이 남는지) → 효율 VI 이고 망치·레벨이 누른 만큼 빠졌는지.
     */
    private static void reinforceLive(Minecraft minecraft) {

        if (minecraft.player == null) {
            return;
        }

        minecraft.gui.toastManager().clear();
        liveTicks++;
        ReinforceScreen screen = minecraft.gui.screen() instanceof ReinforceScreen open ? open : null;

        switch (livePhase) {
            case 0 -> {
                if (screen != null) {
                    nextLive();
                } else if (liveTicks > 20 * 180) {
                    reinforceLog(false, "3분 안에 추가 강화 창이 안 열림");
                    minecraft.stop();
                }
            }
            case 1 -> {
                if (liveTicks == 20 && screen != null) {
                    shot(minecraft, "live_reinforce_open.png");
                    liveRow = -1;
                    for (int i = 0; i < screen.previewEntryCount(); i++) {
                        if (screen.previewEntry(i).enchantment().getPath().equals("efficiency")) {
                            liveRow = i;
                        }
                    }
                    ReinforceWindowPayload.Entry eff = liveRow < 0 ? null : screen.previewEntry(liveRow);
                    reinforceLog(eff != null && eff.level() == 5 && eff.state() == 1, "서버가 연 창: 효율 "
                            + (eff == null ? "없음" : eff.level()) + " · 망치 " + screen.previewHammers()
                            + " · 레벨 " + screen.previewLevels());
                    if (eff == null) {
                        minecraft.stop();
                        return;
                    }
                    liveHeld = screen.previewHammers();
                    liveCoins = screen.previewLevels();
                    liveTries = 0;
                    pressAt(screen, screen.previewRowButton(liveRow));
                    reinforceLog(screen.previewConfirming(), "강화 → 확인 칸이 뜸");
                    pressAt(screen, screen.previewTry());
                    liveTries++;
                    nextLive();
                }
            }
            case 2 -> {
                if (liveTicks % 30 == 0 && screen != null) {
                    ReinforceWindowPayload.Entry eff = screen.previewEntry(liveRow);
                    if (eff.level() == 6) {
                        shot(minecraft, "live_reinforce_done.png");
                        reinforceLog(!screen.previewConfirming() && screen.previewHammers() == liveHeld - liveTries
                                        && screen.previewLevels() == liveCoins - 30L * liveTries,
                                liveTries + "번 만에 효율 VI · 확인 칸 닫힘 · 망치 " + liveHeld + " → " + screen.previewHammers()
                                        + " · 레벨 " + liveCoins + " → " + screen.previewLevels());
                        screen.onClose();
                        ServerMod.LOGGER.info("[reinforcelive] 끝");
                        minecraft.stop();
                    } else if (screen.previewConfirming() && liveTries < 15) {
                        // 실패 — 확인 칸이 남아 있어야 한 번 더 누를 수 있다
                        pressAt(screen, screen.previewTry());
                        liveTries++;
                    } else {
                        reinforceLog(false, "실패 뒤 확인 칸이 없음 또는 15번 넘게 실패(" + liveTries + ")");
                        ServerMod.LOGGER.info("[reinforcelive] 끝");
                        minecraft.stop();
                    }
                }
            }
            default -> {
            }
        }
    }

    private static void reinforceLog(boolean ok, String text) {
        ServerMod.LOGGER.info("[reinforcelive] {} {}", ok ? "PASS" : "FAIL", text);
    }

    /** 0 = 수락 전 · 1 = 쉬움 납품 진행 중 · 2 = 쉬움 끝, 보통 처치 진행 중, 어려움 보상 대기. */
    private static QuestWindowPayload sampleQuests(int stage) {

        int easyState = stage == 0 ? 0 : stage == 1 ? 1 : 3;
        int easyProgress = stage == 0 ? 0 : stage == 1 ? 20 : 32;
        QuestWindowPayload.Card easy = new QuestWindowPayload.Card(true, "밀 수확", "밀 32개를 모아 납품하세요.", 0,
                BuiltInRegistries.ITEM.getKey(Items.WHEAT), 32, easyProgress, stage == 0 ? 40 : 12, 1_620, 10, easyState);
        QuestWindowPayload.Card normal = new QuestWindowPayload.Card(true, "좀비 처치", "좀비 30마리를 처치하세요.", 2,
                BuiltInRegistries.ITEM.getKey(Items.IRON_SWORD), 30, stage == 2 ? 12 : 0, 0, 3_240, 20,
                stage == 2 ? 1 : 0);
        QuestWindowPayload.Card hard = new QuestWindowPayload.Card(true, "다이아몬드 수집", "다이아몬드 8개를 모아 납품하세요.", 0,
                BuiltInRegistries.ITEM.getKey(Items.DIAMOND), 8, stage == 2 ? 8 : 0, 0, 7_200, 30, stage == 2 ? 2 : 0);

        return new QuestWindowPayload(0, true, stage == 2 ? 124_536 : 123_456, stage == 0 ? 0 : stage == 1 ? 1 : 3, 3,
                List.of(easy, normal, hard));
    }

    private static void hover(int[] point) {
        LeafUi.previewMouseX = point[0];
        LeafUi.previewMouseY = point[1];
    }

    private static void press(ShopScreen screen, int[] point) {
        screen.mouseClicked(new MouseButtonEvent(point[0], point[1], new MouseButtonInfo(0, 0)), false);
    }

    /**
     * 기본 값표 + 줄마다 다른 모습(없음 · 제값 · 70% · 40% · 깊은 구간 …). {@code atShop} 이 false 면
     * {@code /칭호} 로 연 창(이름 꾸미기만).
     */
    private static ShopWindowPayload samplePayload(boolean atShop) {
        return samplePayload(atShop, false);
    }

    /** {@code fishing} — 낚시꾼 창(어류 판매 · 낚시 용품 구매만). */
    private static ShopWindowPayload samplePayload(boolean atShop, boolean fishing) {

        Map<Item, Long> prices = ShopCatalog.defaultSellPrices();
        Map<Item, Integer> quotas = ShopCatalog.defaultQuotas();
        List<List<Item>> sellLists = fishing ? List.of(ShopCatalog.FISH) : List.of(ShopCatalog.ORES, ShopCatalog.CROPS,
                ShopCatalog.MEALS, ShopCatalog.TREATS);

        int[] held = {0, 230, 64, 12, 640, 5, 31};
        double[] soldRatio = {0, 0.3, 1.4, 2.5, 9, 0.9, 0};
        List<ShopWindowPayload.SellEntry> sell = new ArrayList<>();

        for (int c = 0; c < sellLists.size() && atShop; c++) {

            List<Item> items = sellLists.get(c);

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
                long[] quotes = new long[ShopWindowPayload.SELL_AMOUNTS.length];
                int[] after = new int[quotes.length];

                for (int i = 0; i < quotes.length; i++) {
                    int amount = Math.max(0, ShopWindowPayload.SELL_AMOUNTS[i] == ShopActionPayload.ALL
                            ? have : ShopWindowPayload.SELL_AMOUNTS[i]);
                    quotes[i] = SellLedger.revenueCents(base, quota, sold, amount) / 100;
                    after[i] = SellLedger.percentAt(quota, sold + amount);
                }

                String ingredients = ShopCatalog.ingredients(item);
                String group = ShopCatalog.groupName(item);

                sell.add(new ShopWindowPayload.SellEntry(BuiltInRegistries.ITEM.getKey(item), c, base, quota, sold,
                        percent, SellLedger.unitPrice(base, percent), have, ingredients == null ? "" : ingredients,
                        group == null ? "" : group, quotes, after));
            }
        }

        Map<Item, Long> buyPrices = ShopCatalog.defaultBuyPrices();
        List<List<Item>> buyLists = List.of(
                ShopCatalog.BASIC_MATERIALS,
                ShopCatalog.WOOD_ROWS.stream().flatMap(List::stream).toList(),
                ShopCatalog.COLOR_BLOCKS.stream().flatMap(colors -> colors.asList().stream()).toList(),
                ShopCatalog.COPPER, ShopCatalog.LIGHTING, ShopCatalog.SPECIAL_BLOCKS,
                ShopCatalog.SEEDS, ShopCatalog.SPECIAL);
        int[] buyHeld = {0, 0, 128, 0, 17, 0, 1, 0};
        List<ShopWindowPayload.BuyEntry> buy = new ArrayList<>();

        if (fishing) {
            for (kr.servermod.shop.FishingCatalog.Offer offer : kr.servermod.shop.FishingCatalog.offers()) {
                buy.add(new ShopWindowPayload.BuyEntry(BuiltInRegistries.ITEM.getKey(offer.item()), 0, offer.price(),
                        offer.item() == Items.FISHING_ROD && offer.variant().isEmpty() ? 1 : 0, offer.variant()));
            }
        }

        for (int c = 0; c < buyLists.size() && atShop && !fishing; c++) {
            List<Item> items = buyLists.get(c);
            for (int k = 0; k < items.size(); k++) {
                long price = buyPrices.getOrDefault(items.get(k), 0L);
                if (price > 0) {
                    buy.add(new ShopWindowPayload.BuyEntry(BuiltInRegistries.ITEM.getKey(items.get(k)), c, price,
                            buyHeld[k % buyHeld.length], ""));
                }
            }
        }

        // 이름 꾸미기: 색 하나와 상점 칭호 하나·업적 칭호 하나를 가졌고 상점 칭호를 단 사람
        NameColor[] colors = NameColor.values();
        List<String> ownedColors = List.of(colors[1].id());
        List<String> ownedTitles = List.of(TitleCatalog.SHOP.getFirst().id(), TitleCatalog.ACHIEVEMENTS.getFirst().id());

        return new ShopWindowPayload(0, true, atShop, fishing, 123_456, sell, buy, atShop && !fishing ? 3 : 0, "",
                TitleCatalog.SHOP.getFirst().id(), ownedColors, ownedTitles, 12);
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
