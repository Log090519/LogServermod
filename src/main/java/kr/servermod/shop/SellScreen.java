package kr.servermod.shop;

import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 전용 판매 창의 서버 쪽 — 창 열기, 판매 요청 받기, 판 뒤 새 값 보내기(10-09 사용자: "전용 GUI — 판매 창부터").
 *
 * <p>창은 클라이언트가 그린다({@code client/SellShopScreen}). 우리 모드가 없는 클라이언트(신호를 못 받음)나 시험용
 * 가짜 플레이어에겐 열지 않고 상자 창 판매({@link SellGui})로 간다. 파는 계산·안내는 상자 창과 같은 것을 쓴다.
 *
 * <p>창은 상점 주민에게서만 열린다. 그래서 연 자리를 적어 두고({@link Session}), 그 근처를 벗어나면 팔 수 없다 —
 * 클라이언트가 보내는 신호만 믿으면 조작한 클라이언트는 아무 데서나 팔 수 있다.
 */
public final class SellScreen {

    /** 창을 연 자리에서 이만큼(블록) 벗어나면 팔 수 없다. 주민 앞에 서서 쓰는 창이다. */
    static final double REACH = 8.0;

    /** 판매 카테고리 — {@link SellScreenPayload#CATEGORIES} 와 같은 순서. */
    private static final List<List<Item>> CATEGORIES = List.of(
            ShopCatalog.ORES, ShopCatalog.CROPS, ShopCatalog.WILD,
            ShopCatalog.FISH, ShopCatalog.MEALS, ShopCatalog.TREATS);

    /** 지금 열려 있는 창. id 는 창을 열 때마다 새로 — 지난 창이 늦게 보낸 신호를 걸러 낸다. */
    private record Session(int id, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private SellScreen() {
    }

    /** 우리 모드가 있는 클라이언트면 창을 연다. 못 열면 false — 부르는 쪽이 상자 창으로 연다. */
    public static boolean open(ServerPlayer player, ShopManager shop) {

        if (!ServerPlayNetworking.canSend(player, SellScreenPayload.TYPE)) {
            return false;
        }

        player.closeContainer();
        int session = begin(player);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, shop, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/SellScreenTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {

        Session session = new Session(nextId++, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);

        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 팔 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. */
    public static void handle(ServerPlayer player, ShopManager shop, SellActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session()) {
            return;
        }

        switch (action.action()) {

            case SellActionPayload.CLOSE -> SESSIONS.remove(uuid);

            case SellActionPayload.BACK -> {
                SESSIONS.remove(uuid);
                ShopGui.open(player, shop);
            }

            case SellActionPayload.SELL -> sell(player, shop, session, action);

            default -> {
            }
        }
    }

    private static void sell(ServerPlayer player, ShopManager shop, Session session, SellActionPayload action) {

        Item item = BuiltInRegistries.ITEM.getValue(action.item());
        boolean valid = near(player, session) && ShopCatalog.SELLABLE.contains(item) && shop.basePrice(item) > 0
                && isButton(action.amount());

        int amount = action.amount() == SellActionPayload.ALL ? shop.countItems(player, item) : action.amount();

        if (!valid || amount <= 0 || !shop.canSell(player, item, amount)) {
            // 가방이 바뀌었는데 창이 옛 값을 보고 눌렀을 수 있다 — 새 값을 보내 단추를 맞춘다
            Sounds.deny(player);
            ServerPlayNetworking.send(player, payload(player, shop, session.id(), false));
            return;
        }

        SellGui.sell(player, shop, item, amount);
        ServerPlayNetworking.send(player, payload(player, shop, session.id(), false));
    }

    /** 단추에 있는 수량만 받는다(1·16·64·전부). */
    private static boolean isButton(int amount) {

        for (int each : SellScreenPayload.AMOUNTS) {
            if (each == amount) {
                return true;
            }
        }

        return false;
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부 — 품목마다 지금 시세·가진 수·수량 단추별 받을 잎. 시험도 이걸 직접 본다. */
    public static SellScreenPayload payload(ServerPlayer player, ShopManager shop, int session, boolean open) {

        List<SellScreenPayload.Entry> entries = new ArrayList<>();
        int[] amounts = SellScreenPayload.AMOUNTS;

        for (int category = 0; category < CATEGORIES.size(); category++) {

            for (Item item : CATEGORIES.get(category)) {

                long base = shop.basePrice(item);

                // 설정에서 값을 지운 품목은 상자 창처럼 팔 수 없다
                if (base <= 0) {
                    continue;
                }

                int quota = shop.quota(item);
                int sold = shop.soldToday(player, item);
                int percent = SellLedger.percentAt(quota, sold);
                int held = shop.countItems(player, item);

                long[] quotes = new long[amounts.length];
                int[] percentsAfter = new int[amounts.length];

                for (int i = 0; i < amounts.length; i++) {

                    int amount = amounts[i] == SellActionPayload.ALL ? held : amounts[i];

                    quotes[i] = amount > 0 ? shop.quote(player, item, amount) : 0;
                    percentsAfter[i] = SellLedger.percentAt(quota, sold + Math.max(amount, 0));
                }

                entries.add(new SellScreenPayload.Entry(
                        BuiltInRegistries.ITEM.getKey(item), category, base, quota, sold, percent,
                        SellLedger.unitPrice(base, percent), held,
                        orEmpty(ShopCatalog.ingredients(item)), orEmpty(ShopCatalog.groupName(item)),
                        quotes, percentsAfter));
            }
        }

        return new SellScreenPayload(session, open, shop.coins(player), entries);
    }

    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }
}
