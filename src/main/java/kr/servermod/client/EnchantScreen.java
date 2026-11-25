package kr.servermod.client;

import kr.servermod.enchant.EnchantActionPayload;
import kr.servermod.enchant.EnchantManager;
import kr.servermod.enchant.EnchantWindowPayload;
import kr.servermod.enchant.ModItems;
import kr.servermod.enchant.SpecialEnchant;
import kr.servermod.enchant.ToolCategory;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 특별 마법 부여 창 — 마법부여대 창의 옆 탭({@link StationTabUi})으로 연다(11-16, 그 전엔 보조 손에 강화석을 들고 눌렀다.
 * 창은 10-11 사용자: "인챈트 GUI 변경").
 *
 * <pre>
 *   [특별 마법 부여                              레벨 · 강화석]
 *   [ 고른 도구  ][  ??? ][  ??? ][  ??? ]     ← 물음표 책 셋(무엇을 골라도 결과는 같다)
 *   [ 지금 붙은 힘 ]
 *   [강화석 1개 + 경험치 레벨 10 · 가공된 강화석일수록 …         ]
 *   [(덮어씌워져요) / (알 수 없는 힘이 도구에 깃들었습니다...!)       ]
 *   [가방의 도구 [곡][검][도] …                                  ]   ← 눌러서 고른다(11-16, {@link ToolStrip})
 *   [(특별 인챈트 목록)                                          ]
 * </pre>
 *
 * <p>값은 서버가 보낸다({@link EnchantWindowPayload}) — 누를 때마다 새 값이 오면 그 자리에서 바꿔 그린다. 상자 창과 달리
 * 성공해도 닫지 않고 창 안에 "알 수 없는 힘이 도구에 깃들었습니다...!"(채팅은 없음 — 10-11 사용자), 무엇이 붙었는지는
 * 왼쪽 "지금 붙은 힘". "특별 인챈트 목록"은 같은 창에서 도구 종류별 목록으로 바뀐다(설명은 말풍선). 목록은 두 쪽 —
 * 「도구」(검 · 곡괭이 · 도끼 · 괭이)와 「낚싯대 · 방어구」(1.7.0, 낚싯대 셋 + 부위마다 하나). 오른쪽 아래 단추로 넘긴다.
 * 모양 확인은 {@link DevPreview} 의 {@code enchant}, 진짜 접속은 {@code enchantlive}.
 */
public final class EnchantScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 300;
    private static final int H = 222;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int TOOL_W = 96;
    private static final int BODY_H = 100;
    private static final int GAP = 6;

    private static final int C_MAGIC = 0xFF9B59D0;
    private static final int C_SELECT = 0xFFFFF4B0;

    private int session;
    private int levels;
    private int cost;
    private int raw;
    private int processed;
    private int nextStone;
    private int category;
    private String current = "";
    private int currentLevel;
    private int result;
    /** 고른 도구의 가방 칸 · 부여할 수 있는 도구가 든 칸들 · 옆 탭으로 열었는지(11-16). */
    private int slot;
    private List<Integer> tools = List.of();
    private boolean station;
    private final ToolStrip strip = new ToolStrip();

    /** 목록 보기인지. */
    private boolean catalog;
    /** 목록의 쪽 — 0 = 도구 넷, 1 = 낚싯대 · 방어구(1.7.0). */
    private int catalogPage;
    private static final String[] CATALOG_PAGES = {"도구", "낚싯대 · 방어구"};
    /** 쪽 1 에서 낚싯대가 차지하는 종류 번호 — 그 뒤 넷이 방어구. */
    private static final int ROD = ToolCategory.FISHING_ROD.ordinal();
    /** 마지막에 누른 책(결과가 올 때까지 표시). */
    private int picked = -1;

    private int left;
    private int top;

    EnchantScreen(EnchantWindowPayload payload) {
        super(Component.literal("특별 마법 부여"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(EnchantWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof EnchantScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                StationTabUi.leaveVanilla(minecraft);
                minecraft.gui.setScreen(new EnchantScreen(payload));
            }
        });
    }

    void update(EnchantWindowPayload payload) {
        apply(payload);
        if (payload.result() != EnchantWindowPayload.NO_RESULT) {
            picked = -1;
        }
    }

    private void apply(EnchantWindowPayload payload) {
        session = payload.session();
        levels = payload.levels();
        cost = payload.cost();
        raw = payload.raw();
        processed = payload.processed();
        nextStone = payload.nextStone();
        category = payload.category();
        current = payload.current();
        currentLevel = payload.currentLevel();
        result = payload.result();
        slot = payload.slot();
        tools = payload.tools();
        station = payload.station();
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int bodyY() {
        return top + HEADER + 6;
    }

    private int[] book(int index) {
        int x0 = left + PAD + TOOL_W + GAP;
        int w = (W - PAD - (PAD + TOOL_W + GAP) - GAP * 2) / 3;
        return new int[]{x0 + index * (w + GAP), bodyY(), w, BODY_H};
    }

    private int infoY() {
        return bodyY() + BODY_H + 7;
    }

    private int[] stripBox() {
        return new int[]{left + PAD, infoY() + 36, W - PAD * 2};
    }

    private int[] catalogButton() {
        return new int[]{left + PAD, top + H - PAD - 14, 96, 14};
    }

    /**
     * 목록 보기의 도구 종류 칸. 쪽 0 은 도구 넷이 한 줄, 쪽 1 은 왼쪽에 낚싯대(도구 칸과 같은 크기), 오른쪽에 방어구 넷이 2 × 2.
     */
    private int[] categoryCard(int index) {
        int w = (W - PAD * 2 - GAP * 3) / 4;
        // 둘째 쪽은 방어구 칸마다 인챈트가 세 줄이라 조금 높게(수선 안내 두 줄은 그 아래에 그대로 들어간다)
        int h = BODY_H + (index < ROD ? 14 : 32);
        if (index < ROD) {
            return new int[]{left + PAD + index * (w + GAP), bodyY(), w, h};
        }
        if (index == ROD) {
            return new int[]{left + PAD, bodyY(), w, h};
        }
        int armor = index - ROD - 1;
        int x0 = left + PAD + w + GAP;
        int aw = (W - PAD - x0 + left - GAP) / 2;
        int ah = (h - GAP) / 2;
        return new int[]{x0 + (armor % 2) * (aw + GAP), bodyY() + (armor / 2) * (ah + GAP), aw, ah};
    }

    /** 방어구 칸인지(쪽 1 의 2 × 2) — 그림과 이름을 한 줄에, 인챈트 세 줄은 그 아래(줄 높이 12). */
    private static boolean armorCard(int index) {
        return index > ROD;
    }

    /** 목록 보기에서 종류 칸 안 특별 인챈트 한 줄. */
    private int[] enchantLine(int categoryIndex, int line) {
        int[] c = categoryCard(categoryIndex);
        if (armorCard(categoryIndex)) {
            return new int[]{c[0] + 3, c[1] + 22 + line * 12, c[2] - 6, 12};
        }
        return new int[]{c[0] + 3, c[1] + 40 + line * 22, c[2] - 6, 20};
    }

    /** 지금 쪽에 그리는 종류 번호(처음 · 끝 다음). */
    private int[] catalogRange() {
        return catalogPage == 0 ? new int[]{0, ROD} : new int[]{ROD, ToolCategory.values().length};
    }

    /** 목록 쪽 넘기기 단추 — 오른쪽 아래, 돌아가기 단추와 같은 줄. */
    private int[] catalogPageButton(int page) {
        int[] b = catalogButton();
        int wide = font.width(CATALOG_PAGES[1]) + 14;
        int narrow = font.width(CATALOG_PAGES[0]) + 14;
        int x = left + W - PAD - wide;
        return page == 1 ? new int[]{x, b[1], wide, b[3]} : new int[]{x - 4 - narrow, b[1], narrow, b[3]};
    }

    /** 부여를 지금 누를 수 있는지 — 안 되면 이유, 되면 null. */
    private String blocker() {
        if (category < 0) {
            return "가방에서 도구나 낚싯대, 방어구를 골라야 합니다";
        }
        if (levels < cost) {
            return String.format("경험치 레벨이 %d 모자랍니다", cost - levels);
        }
        if (nextStone == 0) {
            return "강화석이 없습니다";
        }
        return null;
    }

    private static Item categoryIcon(ToolCategory category) {
        return switch (category) {
            case SWORD -> Items.IRON_SWORD;
            case PICKAXE -> Items.IRON_PICKAXE;
            case AXE -> Items.IRON_AXE;
            case HOE -> Items.IRON_HOE;
            case FISHING_ROD -> Items.FISHING_ROD;
            case HELMET -> Items.IRON_HELMET;
            case CHESTPLATE -> Items.IRON_CHESTPLATE;
            case LEGGINGS -> Items.IRON_LEGGINGS;
            case BOOTS -> Items.IRON_BOOTS;
        };
    }

    // =========================
    // 그리기
    // =========================

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        if (previewMouseX >= 0) {
            mouseX = previewMouseX;
            mouseY = previewMouseY;
        }

        panel(g, left, top, W, H, HEADER, PAD);
        if (station) {
            // 판 뒤에 그린다 — 보는 쪽 탭이 창 테두리를 덮어 붙어 보이게
            StationTabUi.draw(g, font, left + W, top, false, StationTabUi.OURS, mouseX, mouseY);
        }
        g.text(font, catalog ? "특별 인챈트 목록" : "특별 마법 부여", left + PAD + 2, top + 8, C_TEXT, false);
        drawHeaderCounts(g);

        if (catalog) {
            drawCatalog(g, mouseX, mouseY);
        } else {
            drawTool(g);
            drawBooks(g, mouseX, mouseY);
            drawInfo(g);
            int[] s = stripBox();
            strip.draw(g, font, s[0], s[1], s[2], tools, slot, "부여할 수 있는 도구 · 방어구가 없습니다", mouseX, mouseY);
        }

        int[] b = catalogButton();
        drawButton(g, font, b[0], b[1], b[2], b[3], catalog ? "돌아가기" : "특별 인챈트 목록", BUTTON_ON,
                inside(mouseX, mouseY, b[0], b[1], b[2], b[3]));
        if (catalog) {
            for (int page = 0; page < CATALOG_PAGES.length; page++) {
                int[] t = catalogPageButton(page);
                boolean current = page == catalogPage;
                boolean hover = inside(mouseX, mouseY, t[0], t[1], t[2], t[3]);
                box(g, t[0], t[1], t[2], t[3], 2, current ? C_BUTTON : hover ? C_TAB_HOVER : C_TAB,
                        current ? C_BUTTON_EDGE : C_CARD_EDGE);
                centered(g, font, CATALOG_PAGES[page], t[0] + t[2] / 2, t[1] + 3, current ? C_WHITE : C_TEXT);
            }
        }

        tooltips(g, mouseX, mouseY);
    }

    /** 머리 오른쪽 — 가진 경험치 레벨과 강화석(다음에 쓸 것의 그림). */
    private void drawHeaderCounts(GuiGraphicsExtractor g) {

        String lv = String.valueOf(levels);
        int x = left + W - PAD - font.width(lv);
        g.text(font, lv, x, top + 8, levels >= cost ? C_TEXT : C_BAD, false);
        g.item(new ItemStack(Items.EXPERIENCE_BOTTLE), x - 18, top + 4);

        String stones = String.valueOf(raw + processed);
        int sx = x - 18 - 10 - font.width(stones);
        g.text(font, stones, sx, top + 8, nextStone > 0 ? C_TEXT : C_BAD, false);
        g.item(new ItemStack(nextStone == 1 ? ModItems.ENCHANT_STONE : ModItems.PROCESSED_ENCHANT_STONE), sx - 18, top + 4);
    }

    /** 왼쪽 — 고른 도구(내 가방의 그 칸을 그대로)와 지금 붙은 특별 인챈트. */
    private void drawTool(GuiGraphicsExtractor g) {

        int x = left + PAD;
        int y = bodyY();
        box(g, x, y, TOOL_W, BODY_H, 3, C_CARD, C_CARD_EDGE);

        ItemStack tool = ToolStrip.selected(slot);
        drawBig(g, category < 0 ? new ItemStack(Items.BARRIER) : tool, x + (TOOL_W - 32) / 2, y + 8);

        if (category < 0) {
            centered(g, font, "고른 것이 없습니다", x + TOOL_W / 2, y + 46, C_BAD);
            centered(g, font, "도구 · 낚싯대 · 방어구", x + TOOL_W / 2, y + 58, C_SUB);
            return;
        }

        centered(g, font, fit(font, tool.getHoverName().getString(), TOOL_W - 8), x + TOOL_W / 2, y + 46, C_TEXT);
        centered(g, font, ToolCategory.values()[category].displayName(), x + TOOL_W / 2, y + 58, C_SUB);

        SpecialEnchant now = SpecialEnchant.byId(current);
        centered(g, font, "지금 붙은 힘", x + TOOL_W / 2, y + 74, C_SUB);
        centered(g, font, now == null ? "없음" : fit(font, "✦ " + now.displayName() + " " + SpecialEnchant.roman(currentLevel), TOOL_W - 6),
                x + TOOL_W / 2, y + 86, now == null ? C_SUB : C_MAGIC);
    }

    /** 가운데 — 물음표 책 셋. 글자는 바닐라 마법부여대처럼 계속 바뀐다. */
    private void drawBooks(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        boolean ok = blocker() == null;

        for (int i = 0; i < 3; i++) {

            int[] c = book(i);
            boolean hover = ok && inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
            boolean chosen = picked == i;
            box(g, c[0], c[1], c[2], c[3], 3, chosen ? C_SELECT : hover ? C_CARD_HOVER : C_CARD,
                    chosen || hover ? C_OUTLINE : C_CARD_EDGE);
            drawBig(g, new ItemStack(Items.ENCHANTED_BOOK), c[0] + (c[2] - 32) / 2, c[1] + 18);

            Component mystery = Component.literal("?????").withStyle(ChatFormatting.OBFUSCATED);
            g.text(font, mystery, c[0] + (c[2] - font.width(mystery)) / 2, c[1] + 62, ok ? C_MAGIC : C_SUB, false);

            if (!ok) {
                g.fill(c[0] + 1, c[1] + 1, c[0] + c[2] - 1, c[1] + c[3] - 1, C_FADE);
            }
        }
    }

    /** 아래 — 드는 것 · 안내 · 덮어씌움 경고나 방금 결과. */
    private void drawInfo(GuiGraphicsExtractor g) {

        int x = left + PAD + 2;
        int y = infoY();

        // 강화석 1개 + 경험치 레벨 10 — 모자란 쪽은 빨강
        String stonePart = "강화석 1개";
        String levelPart = "경험치 레벨 " + cost;
        g.text(font, "소모: ", x, y, C_SUB, false);
        int px = x + font.width("소모: ");
        g.text(font, stonePart, px, y, nextStone > 0 ? C_GOOD : C_BAD, false);
        px += font.width(stonePart);
        g.text(font, " + ", px, y, C_SUB, false);
        px += font.width(" + ");
        g.text(font, levelPart, px, y, levels >= cost ? C_GOOD : C_BAD, false);
        g.text(font, "가공된 강화석일수록 좋은 결과가 잘 나옵니다", x, y + 11, C_SUB, false);

        SpecialEnchant now = SpecialEnchant.byId(current);
        if (result == EnchantManager.EnchantResult.SUCCESS.ordinal() + 1) {
            g.text(font, "알 수 없는 힘이 도구에 깃들었습니다...!", x, y + 24, C_MAGIC, false);
        } else if (now != null) {
            g.text(font, "지금 붙은 특별 인챈트는 덮어씌워집니다", x, y + 24, C_BAD, false);
        }
    }

    /** 목록 보기 — 지금 쪽의 종류와 그 특별 인챈트, 아래에 어디에나 나오는 수선. */
    private void drawCatalog(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        ToolCategory[] categories = ToolCategory.values();
        int[] range = catalogRange();

        for (int i = range[0]; i < range[1]; i++) {

            int[] c = categoryCard(i);
            boolean mine = category == i;
            box(g, c[0], c[1], c[2], c[3], 3, mine ? C_SELECT : C_CARD, mine ? C_OUTLINE : C_CARD_EDGE);
            if (armorCard(i)) {
                // 방어구 칸은 낮아서 그림과 이름을 한 줄에
                String name = categories[i].displayName();
                int rowW = 16 + 3 + font.width(name);
                int rx = c[0] + (c[2] - rowW) / 2;
                g.item(new ItemStack(categoryIcon(categories[i])), rx, c[1] + 3);
                g.text(font, name, rx + 19, c[1] + 7, C_TEXT, false);
            } else {
                g.item(new ItemStack(categoryIcon(categories[i])), c[0] + (c[2] - 16) / 2, c[1] + 6);
                centered(g, font, categories[i].displayName(), c[0] + c[2] / 2, c[1] + 25, C_TEXT);
            }

            List<SpecialEnchant> enchants = SpecialEnchant.forCategory(categories[i]);
            for (int line = 0; line < enchants.size(); line++) {
                int[] r = enchantLine(i, line);
                if (inside(mouseX, mouseY, r[0], r[1], r[2], r[3])) {
                    round(g, r[0], r[1], r[2], r[3], 2, C_CARD_HOVER);
                }
                centered(g, font, fit(font, "✦ " + enchants.get(line).displayName(), r[2] - 2), r[0] + r[2] / 2,
                        r[1] + (armorCard(i) ? 2 : 6), C_MAGIC);
            }
        }

        int[] first = categoryCard(range[0]);
        int y = first[1] + first[3] + 7;
        g.text(font, "✦ " + SpecialEnchant.MENDING.displayName() + "은 종류와 상관없이 낮은 확률로 붙습니다",
                left + PAD + 2, y, C_MAGIC, false);
        g.text(font, SpecialEnchant.MENDING.description(), left + PAD + 2, y + 11, C_SUB, false);
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        if (catalog) {
            ToolCategory[] categories = ToolCategory.values();
            int[] range = catalogRange();
            for (int i = range[0]; i < range[1]; i++) {
                List<SpecialEnchant> enchants = SpecialEnchant.forCategory(categories[i]);
                for (int line = 0; line < enchants.size(); line++) {
                    int[] r = enchantLine(i, line);
                    if (inside(mouseX, mouseY, r[0], r[1], r[2], r[3])) {
                        g.setComponentTooltipForNextFrame(font, List.of(
                                Component.literal("✦ " + enchants.get(line).displayName())
                                        .withStyle(ChatFormatting.LIGHT_PURPLE),
                                gray(enchants.get(line).description())), mouseX, mouseY);
                        return;
                    }
                }
            }
            return;
        }

        for (int i = 0; i < 3; i++) {
            int[] c = book(i);
            if (inside(mouseX, mouseY, c[0], c[1], c[2], c[3])) {
                String blocker = blocker();
                g.setComponentTooltipForNextFrame(font, blocker == null
                        ? List.of(Component.literal("?????").withStyle(ChatFormatting.OBFUSCATED, ChatFormatting.AQUA),
                        gray("클릭하여 알 수 없는 힘을 부여합니다"))
                        : List.of(Component.literal(blocker).withStyle(ChatFormatting.RED)), mouseX, mouseY);
                return;
            }
        }
    }

    // =========================
    // 누르기
    // =========================

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {

        if (event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }

        double mx = event.x();
        double my = event.y();

        int[] b = catalogButton();
        if (inside(mx, my, b[0], b[1], b[2], b[3])) {
            catalog = !catalog;
            // 목록을 열면 지금 고른 것이 있는 쪽부터
            catalogPage = category >= ROD ? 1 : 0;
            click();
            return true;
        }

        if (catalog) {
            for (int page = 0; page < CATALOG_PAGES.length; page++) {
                int[] t = catalogPageButton(page);
                if (inside(mx, my, t[0], t[1], t[2], t[3])) {
                    if (catalogPage != page) {
                        catalogPage = page;
                        click();
                    }
                    return true;
                }
            }
        }

        if (station) {
            int tab = StationTabUi.hit(mx, my, left + W, top);
            if (tab == StationTabUi.VANILLA) {
                send(new EnchantActionPayload(session, EnchantActionPayload.BACK));
                click();
                return true;
            }
            if (tab >= 0) {
                return true;
            }
        }

        if (!catalog) {
            int[] s = stripBox();
            int chosen = strip.hit(font, mx, my, s[0], s[1], s[2], tools);
            if (chosen >= 0) {
                if (chosen != slot) {
                    send(new EnchantActionPayload(session, EnchantActionPayload.SELECT, chosen));
                    click();
                }
                return true;
            }
        }

        if (!catalog && blocker() == null) {
            for (int i = 0; i < 3; i++) {
                int[] c = book(i);
                if (inside(mx, my, c[0], c[1], c[2], c[3])) {
                    picked = i;
                    send(new EnchantActionPayload(session, EnchantActionPayload.ATTEMPT));
                    click();
                    return true;
                }
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int[] s = stripBox();
        return !catalog && strip.scroll(font, mouseX, mouseY, s[0], s[1], s[2], tools, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        // 상자 창처럼 인벤토리 키(E)로도 닫힌다
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(new EnchantActionPayload(session, EnchantActionPayload.CLOSE));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewBook(int index) {
        int[] c = book(index);
        return new int[]{c[0] + c[2] / 2, c[1] + c[3] / 2};
    }

    int[] previewBackTab() {
        return StationTabUi.previewTab(left + W, top, StationTabUi.VANILLA);
    }

    int[] previewTool(int index) {
        int[] s = stripBox();
        return ToolStrip.previewSlot(font, s[0], s[1], index);
    }

    int previewSlot() {
        return slot;
    }

    int[] previewCatalog() {
        int[] b = catalogButton();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    int[] previewCatalogPage(int page) {
        int[] t = catalogPageButton(page);
        return new int[]{t[0] + t[2] / 2, t[1] + t[3] / 2};
    }

    int previewCatalogPageShown() {
        return catalogPage;
    }

    int[] previewEnchantLine(int categoryIndex, int line) {
        int[] r = enchantLine(categoryIndex, line);
        return new int[]{r[0] + r[2] / 2, r[1] + r[3] / 2};
    }

    boolean previewCatalogShown() {
        return catalog;
    }

    String previewCurrent() {
        return current;
    }

    int previewResult() {
        return result;
    }

    int previewStones() {
        return raw + processed;
    }

    int previewLevels() {
        return levels;
    }

    int previewCategory() {
        return category;
    }
}
