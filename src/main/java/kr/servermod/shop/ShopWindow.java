package kr.servermod.shop;

import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import kr.servermod.gui.GuiItems;
import kr.servermod.enchant.ModItems;
import kr.servermod.gui.Sounds;
import kr.servermod.name.NameColor;
import kr.servermod.name.NameStyleGui;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * 전용 상점 창의 서버 쪽 — 창 열기, 누른 것 받기, 누른 뒤 새 값 보내기(10-09 사용자: "새 창 하나로 합치기",
 * "이름 꾸미기도 새 모양으로").
 *
 * <p>창은 클라이언트가 그린다({@code client/ShopScreen}). 우리 모드가 없는 클라이언트(신호를 못 받음)나 시험용 가짜
 * 플레이어에겐 열지 않고, 부르는 쪽이 예전 상자 창을 연다. 사고팔기·가공·이름 꾸미기의 계산과 안내(소리·채팅)는
 * 상자 창과 같은 것을 부른다 — 두 창이 다르게 굴면 안 된다.
 *
 * <p>상점 주민에게서 연 창만 사고팔고 가공한다. 연 자리를 적어 두고({@link Session}) 그 근처를 벗어나면 막는다 —
 * 클라이언트 신호만 믿으면 조작한 클라이언트는 아무 데서나 사고판다. 이름 꾸미기는 {@code /칭호} 로 어디서나 열리던 것이라
 * 자리를 안 본다.
 */
public final class ShopWindow {

    /** 창을 연 자리에서 이만큼(블록) 벗어나면 사고팔 수 없다. 주민 앞에 서서 쓰는 창이다. */
    static final double REACH = 8.0;

    /**
     * 판매 카테고리 — {@link ShopWindowPayload#SELL_CATEGORIES} 와 같은 순서.
     *
     * <p><b>필드로 두지 말 것</b> — 이 클래스는 모드 초기화 때 읽히는데({@link #init}), 그때 {@link ShopCatalog} 를 건드리면
     * 농부의 기쁨이 아직 등록 전일 때 "아이템이 없습니다"로 서버가 못 켜진다(Fabric 은 초기화 순서를 보장하지 않는다 —
     * 10-09 개발 서버에서 한 번은 켜지고 한 번은 안 켜졌다). 창을 그릴 때 만들면 늘 서버가 다 켜진 뒤다.
     */
    private static List<List<Item>> sellLists() {
        return List.of(ShopCatalog.ORES, ShopCatalog.CROPS, ShopCatalog.WILD,
                ShopCatalog.MEALS, ShopCatalog.TREATS);
    }

    /** 구매 카테고리 — {@link ShopWindowPayload#BUY_CATEGORIES} 와 같은 순서. 필드로 두지 않는 이유는 위와 같다. */
    private static List<List<Item>> buyLists() {
        return List.of(
                ShopCatalog.BASIC_MATERIALS,
                ShopCatalog.WOOD_ROWS.stream().flatMap(List::stream).toList(),
                ShopCatalog.COLOR_BLOCKS.stream().flatMap(colors -> colors.asList().stream()).toList(),
                ShopCatalog.COPPER,
                ShopCatalog.LIGHTING,
                ShopCatalog.SPECIAL_BLOCKS,
                java.util.stream.Stream.concat(ShopCatalog.SEEDS.stream(), java.util.stream.Stream.of(DailyFood.today())).toList(),
                ShopCatalog.SPECIAL);
    }

    /**
     * 지금 열려 있는 창. id 는 열 때마다 새로 — 지난 창이 늦게 보낸 신호를 걸러 낸다.
     *
     * @param shop 상점 주민에게서 열었는지(아니면 이름 꾸미기만)
     */
    private record Session(int id, boolean shop, boolean fishing, ResourceKey<Level> level, Vec3 origin) {
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static ShopManager shop;

    /** [삼시세퀘]까지 쌓인 날({@code QuestManager#fullDays}) — 이름 꾸미기 칭호 줄에 보인다. */
    private static ToIntFunction<UUID> questDays = uuid -> 0;

    private ShopWindow() {
    }

    /** 서버가 시작될 때 — 이름 꾸미기 명령({@code /칭호})도 이 창을 열어서 상점을 여기 둔다. */
    public static void init(ShopManager manager, ToIntFunction<UUID> fullDays) {
        shop = manager;
        questDays = fullDays;
    }

    /** 상점 주민 — 우리 모드가 있는 클라이언트면 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {
        return open(player, true, false);
    }

    /** 낚시꾼 — 어류 판매 · 낚시 용품 구매만 보이는 같은 창(10-24). 못 열면 false. */
    public static boolean openFishing(ServerPlayer player) {
        return open(player, true, true);
    }

    /** {@code /칭호} — 이름 꾸미기만 쓰는 창. 못 열면 false. */
    public static boolean openNames(ServerPlayer player) {
        return open(player, false, false);
    }

    private static boolean open(ServerPlayer player, boolean atShop, boolean fishing) {
        if (kr.servermod.story.StoryMode.active(player)) {
            kr.servermod.story.StoryMode.deny(player);
            return false;
        }

        if (shop == null || !ServerPlayNetworking.canSend(player, ShopWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다 — 우리 창(직접 그린 창)이나 인벤토리에서 넘어올 때 닫기를 보내면 클라이언트가
        // 지금 창을 한 번 닫으며 마우스를 잡았다 놓아 가운데로 튄다(10-11 사용자: "마우스가 가운데로 온다")
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player, atShop, fishing);
        Sounds.click(player);
        ServerPlayNetworking.send(player, payload(player, session, true));

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/ShopWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player, boolean atShop) {
        return begin(player, atShop, false);
    }

    public static int begin(ServerPlayer player, boolean atShop, boolean fishing) {

        Session session = new Session(nextId++, atShop, fishing, player.level().dimension(), player.position());
        SESSIONS.put(player.getUUID(), session);

        return session.id();
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 사고팔 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 무엇을 누르든 끝나면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, ShopActionPayload action) {

        UUID uuid = player.getUUID();
        Session session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session.id() != action.session() || shop == null) {
            return;
        }

        if (action.action() == ShopActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        boolean atShop = session.shop() && near(player, session);

        boolean valid = switch (action.action()) {
            // 어류는 낚시꾼에서만, 나머지는 상점에서만(10-24)
            case ShopActionPayload.SELL -> atShop
                    && ShopCatalog.FISH.contains(BuiltInRegistries.ITEM.getValue(action.item())) == session.fishing()
                    && sell(player, action);
            case ShopActionPayload.BUY -> atShop && (session.fishing() ? buyFishing(player, action) : buy(player, action));
            case ShopActionPayload.PROCESS -> atShop && !session.fishing() && process(player);
            case ShopActionPayload.SET_COLOR, ShopActionPayload.BUY_COLOR,
                 ShopActionPayload.SET_TITLE, ShopActionPayload.BUY_TITLE -> names(player, action);
            // 디스코드 닉네임 연동(11-04) — 이름 꾸미기 창 어디서나. 1.4.0.1 부터 숫자는 디스코드 단추가 주므로 여기선 방법만 채팅에 알린다
            case ShopActionPayload.DISCORD_LINK -> kr.servermod.discord.DiscordLink.instance() != null
                    && kr.servermod.discord.DiscordLink.instance().guide(player);
            case ShopActionPayload.DISCORD_UNLINK -> kr.servermod.discord.DiscordLink.instance() != null
                    && kr.servermod.discord.DiscordLink.instance().unlink(player.getUUID());
            default -> false;
        };

        // 맞는 요청은 상자 창과 같은 함수가 소리·안내를 낸다. 틀린 요청(옛 창이 본 값, 조작)만 여기서 막힌 소리
        if (!valid) {
            Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session.id(), false));
    }

    private static boolean sell(ServerPlayer player, ShopActionPayload action) {

        Item item = BuiltInRegistries.ITEM.getValue(action.item());

        if (!ShopCatalog.SELLABLE.contains(item) || shop.basePrice(item) <= 0
                || !contains(ShopWindowPayload.SELL_AMOUNTS, action.amount())) {
            return false;
        }

        int amount = action.amount() == ShopActionPayload.ALL ? shop.countItems(player, item) : action.amount();

        if (amount <= 0 || !shop.canSell(player, item, amount)) {
            return false;
        }

        SellGui.sell(player, shop, item, amount);
        return true;
    }

    private static boolean buy(ServerPlayer player, ShopActionPayload action) {

        Item item = BuiltInRegistries.ITEM.getValue(action.item());
        int amount = action.amount();

        // 오늘의 음식은 남은 만큼(32개 안에서 아무 수)도 산다 — 창이 "남은 n개" 단추를 띄운다
        boolean daily = ShopCatalog.DAILY_FOODS.contains(item) && amount >= 1 && amount <= ShopCatalog.DAILY_FOOD_LIMIT;

        if (!ShopCatalog.BUYABLE.contains(item) || shop.buyPrice(item) <= 0
                || !contains(ShopWindowPayload.BUY_AMOUNTS, amount) && !daily) {
            return false;
        }

        // 겹쳐지지 않는 꾸미기(왕관·바람개비)는 하나씩 — 창은 구매 확인 하나만 띄운다
        if (item.getDefaultMaxStackSize() <= 1 && amount != 1) {
            return false;
        }

        // 잎이 모자라면 상자 창처럼 막힌 소리와 안내가 나간다
        BuyGui.buy(player, shop, item, amount);
        return true;
    }

    private static boolean process(ServerPlayer player) {
        ShopGui.process(player, shop);
        return true;
    }

    private static boolean names(ServerPlayer player, ShopActionPayload action) {

        NameStyleManager styles = shop.nameStyles();
        String id = action.id();

        switch (action.action()) {

            case ShopActionPayload.SET_COLOR -> {
                NameColor color = id.isEmpty() ? null : colorById(id);
                if ((!id.isEmpty() && color == null) || (color != null && !styles.owns(player, color))) {
                    return false;
                }
                if (color != styles.color(player)) {
                    NameStyleGui.wear(player, styles, color);
                }
                return true;
            }

            case ShopActionPayload.BUY_COLOR -> {
                NameColor color = colorById(id);
                // 튜토리얼 무대에선 잎을 되돌려서 이름 꾸미기는 못 산다
                if (color == null || styles.owns(player, color) || NameStyleManager.price(color) <= 0
                        || kr.servermod.tutorial.TutorialRun.inStage(player)) {
                    return false;
                }
                NameStyleGui.purchase(player, styles, color);
                return true;
            }

            case ShopActionPayload.SET_TITLE -> {
                Title title = id.isEmpty() ? null : TitleCatalog.byId(id);
                if ((!id.isEmpty() && title == null) || (title != null && !styles.owns(player, title))) {
                    return false;
                }
                if (title != styles.title(player)) {
                    NameStyleGui.wear(player, styles, title);
                }
                return true;
            }

            case ShopActionPayload.BUY_TITLE -> {
                Title title = TitleCatalog.byId(id);
                if (title == null || styles.owns(player, title) || !title.purchasable()) {
                    return false;
                }
                NameStyleGui.purchase(player, styles, title);
                return true;
            }

            default -> {
                return false;
            }
        }
    }

    private static NameColor colorById(String id) {
        return Arrays.stream(NameColor.values()).filter(color -> color.id().equals(id)).findFirst().orElse(null);
    }

    private static boolean contains(int[] values, int value) {
        return Arrays.stream(values).anyMatch(each -> each == value);
    }

    private static boolean near(ServerPlayer player, Session session) {
        return player.level().dimension() == session.level()
                && player.position().distanceToSqr(session.origin()) <= REACH * REACH;
    }

    /** 창에 그릴 것 전부. 이름 꾸미기만 쓰는 창이면 사고팔 목록은 비운다. 시험도 이걸 직접 본다. */
    public static ShopWindowPayload payload(ServerPlayer player, int session, boolean open) {

        Session current = SESSIONS.get(player.getUUID());
        boolean atShop = current != null && current.id() == session && current.shop();
        boolean fishing = atShop && current.fishing();

        NameStyleManager styles = shop.nameStyles();
        NameColor color = styles.color(player);
        Title title = styles.title(player);

        List<String> colors = Arrays.stream(NameColor.values())
                .filter(each -> styles.owns(player, each)).map(NameColor::id).toList();
        List<String> titles = TitleCatalog.ALL.stream()
                .filter(each -> styles.owns(player, each)).map(Title::id).toList();

        return new ShopWindowPayload(session, open, atShop, fishing, shop.coins(player),
                atShop ? sellEntries(player, fishing) : List.of(),
                atShop ? buyEntries(player, fishing) : List.of(),
                atShop && !fishing ? shop.countItems(player, ModItems.ENCHANT_STONE) : 0,
                color == null ? "" : color.id(), title == null ? "" : title.id(), colors, titles,
                questDays.applyAsInt(player.getUUID()), discordState(player));
    }

    /** 디스코드 연동 칸 — 연동이 꺼져 있으면 채널이 빈 글자. */
    private static ShopWindowPayload.Discord discordState(ServerPlayer player) {
        kr.servermod.discord.DiscordLink link = kr.servermod.discord.DiscordLink.instance();
        if (link == null || !link.enabled()) {
            return ShopWindowPayload.Discord.OFF;
        }
        String name = kr.servermod.discord.DiscordLink.displayName(player.getUUID());
        return new ShopWindowPayload.Discord(name == null ? "" : name, link.channelName());
    }

    /** 판매 품목마다 지금 시세·가진 수·수량 단추별 받을 잎. */
    private static List<ShopWindowPayload.SellEntry> sellEntries(ServerPlayer player, boolean fishing) {

        List<ShopWindowPayload.SellEntry> entries = new ArrayList<>();
        // 낚시꾼은 어류 한 칸뿐(창의 책갈피 0)
        List<List<Item>> lists = fishing ? List.of(ShopCatalog.FISH) : sellLists();
        int[] amounts = ShopWindowPayload.SELL_AMOUNTS;

        for (int category = 0; category < lists.size(); category++) {

            for (Item item : lists.get(category)) {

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
                    int amount = amounts[i] == ShopActionPayload.ALL ? held : amounts[i];
                    quotes[i] = amount > 0 ? shop.quote(player, item, amount) : 0;
                    percentsAfter[i] = SellLedger.percentAt(quota, sold + Math.max(amount, 0));
                }

                entries.add(new ShopWindowPayload.SellEntry(
                        BuiltInRegistries.ITEM.getKey(item), category, base, quota, sold, percent,
                        SellLedger.unitPrice(base, percent), held,
                        orEmpty(ShopCatalog.ingredients(item)), orEmpty(ShopCatalog.groupName(item)),
                        quotes, percentsAfter));
            }
        }

        return entries;
    }

    /** 구매 품목마다 개당 값과 가진 수. 색 블록은 16색 전부 보낸다(창이 종류마다 한 줄로 접는다). */
    private static List<ShopWindowPayload.BuyEntry> buyEntries(ServerPlayer player, boolean fishing) {

        List<ShopWindowPayload.BuyEntry> entries = new ArrayList<>();

        if (fishing) {
            for (FishingCatalog.Offer offer : FishingCatalog.offers()) {
                entries.add(new ShopWindowPayload.BuyEntry(BuiltInRegistries.ITEM.getKey(offer.item()), 0, offer.price(),
                        shop.held(player, offer.item()), offer.variant()));
            }
            return entries;
        }

        List<List<Item>> lists = buyLists();

        for (int category = 0; category < lists.size(); category++) {
            for (Item item : lists.get(category)) {
                long price = shop.buyPrice(item);
                if (price > 0) {
                    entries.add(new ShopWindowPayload.BuyEntry(BuiltInRegistries.ITEM.getKey(item), category, price,
                            shop.held(player, item), "", shop.dailyLeft(player, item)));
                }
            }
        }

        return entries;
    }

    /** 낚시꾼 물건 — 하나씩. 마법부여 낚싯대는 {@code action.id()} 로 가린다. */
    private static boolean buyFishing(ServerPlayer player, ShopActionPayload action) {

        Item item = BuiltInRegistries.ITEM.getValue(action.item());
        FishingCatalog.Offer offer = FishingCatalog.find(item, action.id());

        if (offer == null || action.amount() != 1) {
            return false;
        }

        ItemStack stack = FishingCatalog.stack(item, offer.variant(), player.level().registryAccess());

        if (shop.buyStack(player, stack, offer.price()) < 0) {
            player.sendSystemMessage(GuiItems.text("잎이 부족합니다.", ChatFormatting.RED));
            Sounds.deny(player);
            return true;
        }

        if (offer.price() >= 10_000) {
            Sounds.bigBuy(player);
        } else {
            Sounds.buy(player);
        }

        player.sendSystemMessage(Component.empty().withStyle(ChatFormatting.GREEN)
                .append(FishingCatalog.name(item, offer.variant()))
                .append(Component.literal(" 1개를 구매했습니다. "))
                .append(Component.literal("-" + offer.price() + " 잎").withStyle(ChatFormatting.YELLOW)));
        return true;
    }

    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }
}
