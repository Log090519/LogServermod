package kr.servermod.client;

import kr.servermod.ServerMod;
import kr.servermod.backpack.BackpackOwnedPayload;
import kr.servermod.backpack.OpenBackpackPayload;
import kr.servermod.cosmetic.FootstepOwnedPayload;
import kr.servermod.cosmetic.OpenFootstepPayload;
import kr.servermod.mixin.AbstractContainerScreenAccessor;
import kr.servermod.pass.OpenPassPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * 인벤토리 화면의 단추 — 레시피북 단추 바로 오른쪽에 시즌패스, 그 오른쪽에 발자국 부적
 * (10-05 사용자: "레시피북처럼 버튼 하나" · 10-10 사용자: "시즌패스 GUI 처럼 옆에 발자국 부적 탭").
 *
 * <p>누르면 서버에 빈 신호({@link OpenPassPayload} · {@link OpenFootstepPayload})를 보내고, 서버가 창을 연다.
 * 그 신호를 받는 서버(우리 서버)에서만 단추가 생긴다 — 다른 서버나 혼자 하는 월드에선 안 보인다(미리보기 중은 예외,
 * {@link DevPreview}).
 *
 * <p>레시피북을 열고 닫으면 인벤토리가 옆으로 밀리며 레시피북 단추도 따라 옮겨진다. 그래서 그리기 직전마다
 * 레시피북 단추 자리를 보고 그 오른쪽에 붙인다. 그림은 {@code tools/passbutton/draw.py} · {@code tools/footstepbutton/draw.py}.
 *
 * <p>창작 모드 인벤토리엔 레시피북 단추가 없어서 창 오른쪽 바깥에 위에서부터 세로로 붙인다(10-10 사용자: "/시즌패스" 를
 * 관리자 전용으로 돌리며 창작 화면에도 들어가는 길이 필요했다).
 *
 * <p>발자국 단추는 산 사람에게만 — 서버가 들어올 때와 사는 순간 {@link FootstepOwnedPayload} 로 알려 준다(10-11 사용자:
 * "안 사면 아이콘 자체를 안 띄우고 사면 띄우게"). 인벤토리를 연 채로 사면 다음에 열 때 생긴다.
 */
final class InventoryButtons {

    /** 단추 하나 — 그림 · 보낼 신호 · 이름(풍선 도움말) · 띄울지(우리 서버인 것 말고 더). */
    private record Kind(WidgetSprites sprites, CustomPacketPayload payload, String name, BooleanSupplier shown) {

        Kind(String sprite, CustomPacketPayload payload, String name, BooleanSupplier shown) {
            this(new WidgetSprites(
                    Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, sprite + "/button"),
                    Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, sprite + "/button_highlighted")), payload, name,
                    shown);
        }

        boolean available() {
            return DevPreview.staticPreview() || ClientPlayNetworking.canSend(payload.type()) && shown.getAsBoolean();
        }
    }

    /** 서버가 알려 준 "발자국을 샀는지". 나가면 지운다. */
    private static boolean footstepOwned;

    /** 서버가 알려 준 "배낭을 샀는지"(11-03). 나가면 지운다. */
    private static boolean backpackOwned;

    private static final List<Kind> KINDS = List.of(
            new Kind("season_pass", OpenPassPayload.INSTANCE, "시즌패스", () -> true),
            new Kind("footstep", OpenFootstepPayload.INSTANCE, "발자국", () -> footstepOwned),
            new Kind("backpack", OpenBackpackPayload.INSTANCE, "배낭", () -> backpackOwned));

    /** 단추(20 × 18) 사이 간격 포함 — 레시피북 단추에서부터 2칸씩 띄운다. */
    private static final int STEP_X = 22;

    /** 창작 화면에서 세로로 쌓을 때. */
    private static final int STEP_Y = 20;

    /** 창작 인벤토리 창 크기(바닐라 {@code CreativeModeInventoryScreen} 의 imageWidth·imageHeight). */
    private static final int CREATIVE_W = 195;
    private static final int CREATIVE_H = 136;

    private InventoryButtons() {
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(FootstepOwnedPayload.TYPE,
                (payload, context) -> footstepOwned = payload.owned());
        ClientPlayNetworking.registerGlobalReceiver(BackpackOwnedPayload.TYPE,
                (payload, context) -> backpackOwned = payload.owned());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            footstepOwned = false;
            backpackOwned = false;
        });

        ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {

            if (!(screen instanceof InventoryScreen) && !(screen instanceof CreativeModeInventoryScreen)) {
                return;
            }

            List<Kind> kinds = KINDS.stream().filter(Kind::available).toList();

            if (kinds.isEmpty()) {
                return;
            }

            List<AbstractWidget> widgets = Screens.getWidgets(screen);

            if (screen instanceof CreativeModeInventoryScreen) {
                int x = (width - CREATIVE_W) / 2 + CREATIVE_W + 2;
                int y = (height - CREATIVE_H) / 2;
                for (int i = 0; i < kinds.size(); i++) {
                    widgets.add(button(kinds.get(i), x, y + STEP_Y * i));
                }
                return;
            }

            // 인벤토리 새 창(10-23)은 가방 판 맨 위 줄 오른쪽 끝 — 레시피북을 여닫으면 창이 밀리니 그릴 때마다 붙인다
            if (InventoryLayout.enabled()) {
                List<ImageButton> ours = new ArrayList<>();
                for (Kind kind : kinds) {
                    ImageButton button = button(kind, 0, 0);
                    ours.add(button);
                    widgets.add(button);
                }
                ScreenEvents.beforeExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> {
                    AbstractContainerScreenAccessor panel = (AbstractContainerScreenAccessor) current;
                    for (int i = 0; i < ours.size(); i++) {
                        ours.get(i).setX(InventoryLayout.headerButtonX(panel.servermod$getLeftPos(), i, ours.size()));
                        ours.get(i).setY(InventoryLayout.headerButtonY(panel.servermod$getTopPos()));
                    }
                });
                return;
            }

            ImageButton recipeBook = recipeBookButton(widgets, List.of());

            if (recipeBook == null) {
                return;
            }

            List<ImageButton> ours = new ArrayList<>();
            for (int i = 0; i < kinds.size(); i++) {
                ImageButton button = button(kinds.get(i), recipeBook.getX() + STEP_X * (i + 1), recipeBook.getY());
                ours.add(button);
                widgets.add(button);
            }

            // 레시피북을 여닫으면 그 단추가 옮겨진다 — 그릴 때마다 옆에 다시 붙인다
            ScreenEvents.beforeExtract(screen).register((current, graphics, mouseX, mouseY, delta) -> {
                ImageButton book = recipeBookButton(Screens.getWidgets(current), ours);
                if (book != null) {
                    for (int i = 0; i < ours.size(); i++) {
                        ours.get(i).setX(book.getX() + STEP_X * (i + 1));
                        ours.get(i).setY(book.getY());
                    }
                }
            });
        });
    }

    private static ImageButton button(Kind kind, int x, int y) {
        ImageButton button = new ImageButton(x, y, 20, 18, kind.sprites(),
                pressed -> {
                    if (ClientPlayNetworking.canSend(kind.payload().type())) {
                        ClientPlayNetworking.send(kind.payload());
                    }
                },
                Component.literal(kind.name()));
        button.setTooltip(Tooltip.create(Component.literal(kind.name())));
        return button;
    }

    /** 인벤토리 화면의 그림 단추는 레시피북 단추 하나뿐이다(우리 것은 빼고 찾는다). */
    private static ImageButton recipeBookButton(List<AbstractWidget> widgets, List<ImageButton> except) {
        for (AbstractWidget widget : widgets) {
            if (widget instanceof ImageButton image && !except.contains(image)) {
                return image;
            }
        }
        return null;
    }
}
