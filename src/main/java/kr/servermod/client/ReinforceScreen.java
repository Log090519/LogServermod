package kr.servermod.client;

import kr.servermod.enchant.ModItems;
import kr.servermod.reinforce.ReinforceActionPayload;
import kr.servermod.reinforce.ReinforceWindowPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.List;

import static kr.servermod.client.LeafUi.*;

/**
 * 추가 강화 창 — 모루 창의 옆 탭({@link StationTabUi})으로 연다(11-16, 그 전엔 보조 손에 강화 망치를 들고 눌렀다.
 * 창은 10-10 사용자: 상자 창 대신 "우리가 바꾼 듯이 직접 만들어서").
 *
 * <pre>
 *   [추가 강화                         망치 12  병 45]
 *   [ 주 손 ]  [책  효율 V → VI      성공 60% · 망치 1 · 30레벨   (강화)]
 *   [ 도구  ]  [책  내구성 III → IV  …                             (강화)]
 *   [ 이름  ]  [책  날카로움 VII     최대 강화                     (최대)]
 *   [가방의 도구 [곡][검][흉] …]                                         ← 눌러서 고른다(11-16, {@link ToolStrip})
 *   [실패해도 인챈트는 그대로 · 망치와 경험치만 사라져요]
 * </pre>
 *
 * <p>"강화"를 누르면 확인 칸이 뜬다 — 한 번에 망치를 여덟 개까지 쓰므로 목록에서 바로 굴리지 않는다(상자 창의 시도 화면과
 * 같은 뜻). 실패하면 확인 칸이 남아 한 번 더 누를 수 있고, 성공하면 닫힌다(다음 단계는 더 비싸서 모르고 누르지 않게).
 * 값은 전부 서버가 보낸다({@link ReinforceWindowPayload}). 도구는 내 가방의 고른 칸을 그린다.
 */
public final class ReinforceScreen extends Screen {

    // =========================
    // 크기 (GUI 픽셀)
    // =========================

    private static final int W = 300;
    private static final int H = 238;
    private static final int HEADER = 24;
    private static final int PAD = 7;
    private static final int TOOL_W = 76;
    private static final int ROW_H = 36;
    private static final int ROW_GAP = 3;
    private static final int BTN_W = 40;
    private static final int BTN_H = 16;
    private static final int POP_W = 172;
    private static final int POP_H = 104;
    private static final int POP_BTN_W = 76;
    private static final int BANNER_TICKS = 50;

    /** 인챈트 상태 — {@code ReinforceManager.State} 순서. */
    private static final int BELOW_VANILLA_MAX = 0;
    private static final int UPGRADABLE = 1;

    /** 결과 — {@code ReinforceManager.Outcome} 순서 + 1. */
    private static final int SUCCESS = 1;
    private static final int FAILURE = 2;
    private static final int CHANGED = 5;

    private int session;
    private int hammers;
    private int levels;
    private List<ReinforceWindowPayload.Entry> entries = List.of();
    private List<ReinforceWindowPayload.Allowed> allowed = List.of();
    /** 고른 도구의 가방 칸 · 강화할 것이 붙은 도구가 든 칸들 · 옆 탭으로 열었는지(11-16). */
    private int slot;
    private List<Integer> tools = List.of();
    private boolean station;
    private final ToolStrip strip = new ToolStrip();

    /** 확인 칸 — 무엇을 몇 레벨에서 올리려는지. 없으면 null. */
    private Identifier confirming;
    private int confirmingLevel;
    /** 확인 칸에서 방금 실패했는지 — 다시 누를 수 있게 칸이 남는다. */
    private boolean failedOnce;

    /** 방금 성공한 것 — 목록 위에 잠깐. */
    private Component banner;
    private int bannerTicks;

    private double scroll;

    private int left;
    private int top;

    ReinforceScreen(ReinforceWindowPayload payload) {
        super(Component.literal("추가 강화"));
        apply(payload);
    }

    /** 서버가 보낸 창 내용을 받는다 — 새 창을 열거나, 열려 있는 창을 바꾼다. */
    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ReinforceWindowPayload.TYPE, (payload, context) -> {

            Minecraft minecraft = Minecraft.getInstance();

            if (minecraft.gui.screen() instanceof ReinforceScreen open
                    && (payload.open() || open.session == payload.session())) {
                open.update(payload);
            } else if (payload.open()) {
                StationTabUi.leaveVanilla(minecraft);
                minecraft.gui.setScreen(new ReinforceScreen(payload));
            }
        });
    }

    void update(ReinforceWindowPayload payload) {

        apply(payload);

        if (payload.result() == SUCCESS && confirming != null) {
            ReinforceWindowPayload.Entry done = entry(confirming);
            banner = Component.literal("강화 성공! " + (done == null ? "" : fullname(done, done.level()).getString()));
            bannerTicks = BANNER_TICKS;
            confirming = null;
        } else if (payload.result() == FAILURE) {
            failedOnce = true;
        } else if (payload.result() == CHANGED) {
            confirming = null;
        }

        // 고르던 인챈트가 목록에서 빠졌거나 레벨이 바뀌었으면 확인 칸을 닫는다
        if (confirming != null) {
            ReinforceWindowPayload.Entry now = entry(confirming);
            if (now == null || now.level() != confirmingLevel || now.state() != UPGRADABLE) {
                confirming = null;
            }
        }
    }

    private void apply(ReinforceWindowPayload payload) {
        session = payload.session();
        hammers = payload.hammers();
        levels = payload.levels();
        entries = payload.entries();
        allowed = payload.allowed();
        slot = payload.slot();
        tools = payload.tools();
        station = payload.station();
        setScroll(scroll);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    // =========================
    // 자리
    // =========================

    private int listX() {
        return left + PAD + TOOL_W + 5;
    }

    private int listY() {
        return top + HEADER + 6;
    }

    private int listW() {
        return W - PAD - TOOL_W - 5 - PAD;
    }

    private int listH() {
        return 4 * ROW_H + 3 * ROW_GAP;
    }

    private int[] stripBox() {
        return new int[]{left + PAD, listY() + listH() + 4, W - PAD * 2};
    }

    private int rowY(int index) {
        return listY() + index * (ROW_H + ROW_GAP) - (int) scroll;
    }

    private int[] rowButton(int index) {
        return new int[]{listX() + listW() - BTN_W - 5, rowY(index) + (ROW_H - BTN_H) / 2, BTN_W, BTN_H};
    }

    private double maxScroll() {
        int content = entries.size() * ROW_H + Math.max(0, entries.size() - 1) * ROW_GAP;
        return Math.max(0, content - listH());
    }

    private void setScroll(double value) {
        scroll = Math.max(0, Math.min(maxScroll(), value));
    }

    private int popX() {
        return listX() + (listW() - POP_W) / 2;
    }

    private int popY() {
        return listY() + (listH() - POP_H) / 2;
    }

    private int[] popTry() {
        return new int[]{popX() + 6, popY() + POP_H - BTN_H - 6, POP_BTN_W, BTN_H};
    }

    private int[] popClose() {
        return new int[]{popX() + POP_W - POP_BTN_W - 6, popY() + POP_H - BTN_H - 6, POP_BTN_W, BTN_H};
    }

    // =========================
    // 인챈트 이름 — 클라이언트 언어로
    // =========================

    private Holder<Enchantment> holder(Identifier id) {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        return minecraft.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .get(ResourceKey.create(Registries.ENCHANTMENT, id)).map(found -> (Holder<Enchantment>) found)
                .orElse(null);
    }

    private Component fullname(ReinforceWindowPayload.Entry entry, int level) {
        Holder<Enchantment> holder = holder(entry.enchantment());
        return holder == null ? Component.literal(entry.enchantment().getPath() + " " + level)
                : Enchantment.getFullname(holder, level);
    }

    private Component fullname(Identifier id, int level) {
        Holder<Enchantment> holder = holder(id);
        return holder == null ? Component.literal(id.getPath() + " " + level) : Enchantment.getFullname(holder, level);
    }

    private ReinforceWindowPayload.Entry entry(Identifier id) {
        return entries.stream().filter(each -> each.enchantment().equals(id)).findFirst().orElse(null);
    }

    /** 이 단계를 지금 할 수 있는지 — 안 되면 이유, 되면 null. */
    private String blocker(ReinforceWindowPayload.Entry entry) {
        if (hammers < entry.stepHammers()) {
            return "강화 망치가 " + (entry.stepHammers() - hammers) + "개 모자랍니다";
        }
        if (levels < entry.stepLevels()) {
            return "경험치 레벨이 " + (entry.stepLevels() - levels) + " 모자랍니다";
        }
        return null;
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
            StationTabUi.draw(g, font, left + W, top, true, StationTabUi.OURS, confirming == null ? mouseX : -1, mouseY);
        }
        g.text(font, "추가 강화", left + PAD + 2, top + 8, C_TEXT, false);
        drawHeaderCounts(g);
        drawTool(g);

        if (entries.isEmpty()) {
            drawEmpty(g);
        } else {
            drawRows(g, mouseX, mouseY);
        }

        int[] s = stripBox();
        strip.draw(g, font, s[0], s[1], s[2], tools, slot, "강화할 인챈트가 붙은 것이 없습니다",
                confirming == null ? mouseX : -1, mouseY);

        // 아래 줄 — 평소엔 안내, 방금 성공했으면 잠깐 그 소식(목록 위에 띄우면 첫 줄을 가린다)
        if (bannerTicks > 0 && banner != null) {
            g.text(font, banner, left + PAD + 2, top + H - 17, C_GOOD, false);
        } else {
            g.text(font, "실패해도 인챈트는 그대로 · 망치와 경험치만 사라집니다", left + PAD + 2, top + H - 17, C_SUB, false);
        }

        if (confirming != null) {
            // 줄의 글자·아이콘보다 위에 오게 층을 하나 올린다
            g.nextStratum();
            drawConfirm(g, mouseX, mouseY);
            return;
        }

        tooltips(g, mouseX, mouseY);
    }

    /** 머리 오른쪽 — 가진 경험치 레벨과 강화 망치. */
    private void drawHeaderCounts(GuiGraphicsExtractor g) {

        String lv = String.valueOf(levels);
        int x = left + W - PAD - font.width(lv);
        g.text(font, lv, x, top + 8, C_TEXT, false);
        g.item(new ItemStack(Items.EXPERIENCE_BOTTLE), x - 18, top + 4);

        String hm = String.valueOf(hammers);
        int hx = x - 18 - 10 - font.width(hm);
        g.text(font, hm, hx, top + 8, C_TEXT, false);
        g.item(new ItemStack(ModItems.REINFORCE_HAMMER), hx - 18, top + 4);
    }

    /** 왼쪽 — 고른 도구(내 가방의 그 칸을 그대로). */
    private void drawTool(GuiGraphicsExtractor g) {

        int x = left + PAD;
        int y = listY();
        int h = listH();
        box(g, x, y, TOOL_W, h, 3, C_CARD, C_CARD_EDGE);
        centered(g, font, "고른 도구", x + TOOL_W / 2, y + 6, C_SUB);

        ItemStack tool = ToolStrip.selected(slot);

        if (tool.isEmpty()) {
            drawBig(g, new ItemStack(Items.BARRIER), x + (TOOL_W - 32) / 2, y + 20);
            wrapped(g, "아래에서 강화할 도구를 골라 주세요", x + TOOL_W / 2, y + 60, TOOL_W - 8, 3, C_BAD);
            return;
        }

        drawBig(g, tool, x + (TOOL_W - 32) / 2, y + 20);
        wrapped(g, tool.getHoverName().getString(), x + TOOL_W / 2, y + 60, TOOL_W - 8, 3, C_TEXT);
    }

    private void wrapped(GuiGraphicsExtractor g, String text, int cx, int y, int width, int maxLines, int color) {
        List<FormattedCharSequence> lines = font.split(Component.literal(text), width);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) {
            FormattedCharSequence line = lines.get(i);
            g.text(font, line, cx - font.width(line) / 2, y + i * 10, color, false);
        }
    }

    /** 도구는 있는데 올릴 게 없으면 — 무엇을 어디까지 올릴 수 있는지. */
    private void drawEmpty(GuiGraphicsExtractor g) {

        int x = listX();
        int y = listY();
        box(g, x, y, listW(), listH(), 3, C_CARD, C_CARD_EDGE);
        g.text(font, "강화할 수 있는 인챈트가 없습니다", x + 8, y + 8, C_BAD, false);
        g.text(font, "올릴 수 있는 것(최대):", x + 8, y + 24, C_SUB, false);

        int line = 0;
        StringBuilder row = new StringBuilder();
        List<String> rows = new ArrayList<>();
        for (ReinforceWindowPayload.Allowed each : allowed) {
            String part = fullname(each.enchantment(), each.max()).getString();
            String next = row.isEmpty() ? part : row + " · " + part;
            if (font.width(next) > listW() - 16 && !row.isEmpty()) {
                rows.add(row.toString());
                row = new StringBuilder(part);
            } else {
                row = new StringBuilder(next);
            }
        }
        if (!row.isEmpty()) {
            rows.add(row.toString());
        }
        for (String each : rows) {
            if (y + 36 + line * 10 > y + listH() - 10) {
                break;
            }
            g.text(font, each, x + 8, y + 36 + line * 10, C_TEXT, false);
            line++;
        }
    }

    private void drawRows(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        int x = listX();
        int w = listW();
        boolean live = confirming == null;

        g.enableScissor(x, listY(), x + w, listY() + listH());

        for (int i = 0; i < entries.size(); i++) {

            int y = rowY(i);

            if (y + ROW_H < listY() || y > listY() + listH()) {
                continue;
            }

            ReinforceWindowPayload.Entry entry = entries.get(i);
            boolean hover = live && inside(mouseX, mouseY, x, y, w, ROW_H) && inList(mouseY);
            box(g, x, y, w, ROW_H, 2, hover ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
            drawBig(g, new ItemStack(Items.ENCHANTED_BOOK), x + 3, y + 2);

            int textX = x + 41;
            int right = rowButton(i)[0] - 6;

            // 첫 줄 — 지금 → 다음
            MutableComponent name = fullname(entry, entry.level()).copy();
            if (entry.state() == UPGRADABLE) {
                name.append(Component.literal(" → ")).append(numeral(entry.level() + 1));
            }
            g.text(font, fit(font, name.getString(), right - textX), textX, y + 7, C_TEXT, false);

            // 둘째 줄 — 성공률 · 망치 · 레벨(모자라면 빨강) / 최대 / 먼저 바닐라 최대까지
            if (entry.state() == UPGRADABLE) {
                int cx = textX;
                cx = segment(g, "성공 " + entry.chance() + "%", cx, y + 21, C_TEXT);
                cx = segment(g, " · 망치 " + entry.stepHammers(), cx, y + 21, hammers >= entry.stepHammers() ? C_GOOD : C_BAD);
                segment(g, " · " + entry.stepLevels() + "레벨", cx, y + 21, levels >= entry.stepLevels() ? C_GOOD : C_BAD);
            } else if (entry.state() == BELOW_VANILLA_MAX) {
                g.text(font, fit(font, "먼저 " + fullname(entry, entry.vanillaMax()).getString() + "까지 올리세요",
                        right - textX), textX, y + 21, C_SUB, false);
            } else {
                g.text(font, "최대 강화", textX, y + 21, C_OK, false);
            }

            int[] b = rowButton(i);
            if (entry.state() == UPGRADABLE) {
                boolean ok = blocker(entry) == null;
                drawButton(g, font, b[0], b[1], b[2], b[3], "강화", ok ? BUTTON_ON : BUTTON_OFF,
                        ok && live && inside(mouseX, mouseY, b[0], b[1], b[2], b[3]) && inList(mouseY));
            } else if (entry.state() != BELOW_VANILLA_MAX) {
                drawButton(g, font, b[0], b[1], b[2], b[3], "최대", BUTTON_USED, false);
            }
        }

        g.disableScissor();

        if (maxScroll() > 0) {
            // 넘치면 오른쪽 끝에 얇은 막대
            int track = listH();
            int thumb = Math.max(14, (int) (track * track / (track + maxScroll())));
            int ty = listY() + (int) ((track - thumb) * scroll / maxScroll());
            round(g, x + w + 1, ty, 3, thumb, 1, C_THUMB);
        }
    }

    private int segment(GuiGraphicsExtractor g, String text, int x, int y, int color) {
        g.text(font, text, x, y, color, false);
        return x + font.width(text);
    }

    private static Component numeral(int level) {
        return Component.translatable("enchantment.level." + level);
    }

    private boolean inList(double my) {
        return my >= listY() && my < listY() + listH();
    }

    /** 확인 칸 — 무엇을 올리는지 · 성공률 · 드는 것(가진 수) · 실패하면 · 강화하기/닫기. */
    private void drawConfirm(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        ReinforceWindowPayload.Entry entry = entry(confirming);

        if (entry == null) {
            return;
        }

        int x = popX();
        int y = popY();
        round(g, x + 2, y + 3, POP_W, POP_H, 3, C_SHADOW);
        box(g, x, y, POP_W, POP_H, 3, C_PANEL_LIGHT, C_OUTLINE);

        Component head = fullname(entry, entry.level()).copy().append(Component.literal(" → "))
                .append(fullname(entry, entry.level() + 1));
        String headText = fit(font, head.getString(), POP_W - 10);
        centered(g, font, headText, x + POP_W / 2, y + 7, C_TEXT);

        int cy = y + 22;
        g.text(font, "성공률 " + entry.chance() + "%", x + 8, cy, C_TEXT, false);
        int hx = segment(g, "강화 망치 " + entry.stepHammers() + "개", x + 8, cy + 11,
                hammers >= entry.stepHammers() ? C_GOOD : C_BAD);
        segment(g, " (보유 " + hammers + ")", hx, cy + 11, C_SUB);
        int lx = segment(g, "경험치 " + entry.stepLevels() + "레벨", x + 8, cy + 22,
                levels >= entry.stepLevels() ? C_GOOD : C_BAD);
        segment(g, " (보유 " + levels + ")", lx, cy + 22, C_SUB);

        if (failedOnce) {
            g.text(font, "실패했습니다 — 한 번 더 해 보시겠습니까?", x + 8, cy + 36, C_BAD, false);
        } else {
            g.text(font, "실패하면 망치와 경험치만 사라집니다", x + 8, cy + 36, C_SUB, false);
        }

        String blocked = blocker(entry);
        int[] t = popTry();
        drawButton(g, font, t[0], t[1], t[2], t[3], "강화하기", blocked == null ? BUTTON_ON : BUTTON_OFF,
                blocked == null && inside(mouseX, mouseY, t[0], t[1], t[2], t[3]));
        int[] c = popClose();
        boolean overClose = inside(mouseX, mouseY, c[0], c[1], c[2], c[3]);
        box(g, c[0], c[1], c[2], c[3], 2, overClose ? C_CARD_HOVER : C_CARD, C_CARD_EDGE);
        centered(g, font, "닫기", c[0] + c[2] / 2, c[1] + 4, C_TEXT);

        if (blocked != null && inside(mouseX, mouseY, t[0], t[1], t[2], t[3])) {
            g.setTooltipForNextFrame(font, Component.literal(blocked), mouseX, mouseY);
        }
    }

    private void tooltips(GuiGraphicsExtractor g, int mouseX, int mouseY) {

        if (!inList(mouseY)) {
            return;
        }

        for (int i = 0; i < entries.size(); i++) {

            ReinforceWindowPayload.Entry entry = entries.get(i);
            int[] b = rowButton(i);

            if (entry.state() == UPGRADABLE && inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                String blocked = blocker(entry);
                if (blocked != null) {
                    g.setTooltipForNextFrame(font, Component.literal(blocked), mouseX, mouseY);
                }
                return;
            }

            if (inside(mouseX, mouseY, listX(), rowY(i), listW(), ROW_H)) {
                List<Component> lines = new ArrayList<>();
                lines.add(fullname(entry, entry.level()).copy().withStyle(ChatFormatting.WHITE));
                lines.add(gray("최대 ").append(fullname(entry, entry.max()).copy().withStyle(ChatFormatting.AQUA))
                        .append(gray("까지 · 바닐라 최대 ").append(numeral(entry.vanillaMax()))));
                if (entry.state() == UPGRADABLE) {
                    lines.add(Component.literal("성공률: ").withStyle(ChatFormatting.YELLOW)
                            .append(Component.literal(entry.chance() + "%").withStyle(ChatFormatting.WHITE)));
                    lines.add(Component.literal("강화 망치: ").withStyle(ChatFormatting.YELLOW)
                            .append(Component.literal(entry.stepHammers() + "개").withStyle(
                                    hammers >= entry.stepHammers() ? ChatFormatting.GREEN : ChatFormatting.RED))
                            .append(gray(" (보유 " + hammers + ")")));
                    lines.add(Component.literal("경험치: ").withStyle(ChatFormatting.YELLOW)
                            .append(Component.literal(entry.stepLevels() + "레벨").withStyle(
                                    levels >= entry.stepLevels() ? ChatFormatting.GREEN : ChatFormatting.RED))
                            .append(gray(" (보유 " + levels + ")")));
                }
                g.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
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

        // 확인 칸이 열려 있으면 그것부터 — 바깥을 누르면 닫기만 한다
        if (confirming != null) {
            ReinforceWindowPayload.Entry entry = entry(confirming);
            int[] t = popTry();
            int[] c = popClose();
            if (entry != null && blocker(entry) == null && inside(mx, my, t[0], t[1], t[2], t[3])) {
                send(ReinforceActionPayload.attempt(session, entry.enchantment(), entry.level()));
                click();
            } else if (inside(mx, my, c[0], c[1], c[2], c[3]) || !inside(mx, my, popX(), popY(), POP_W, POP_H)) {
                confirming = null;
                click();
            }
            return true;
        }

        if (station) {
            int tab = StationTabUi.hit(mx, my, left + W, top, true);
            if (tab == StationTabUi.VANILLA) {
                send(ReinforceActionPayload.back(session));
                click();
                return true;
            }
            if (tab == StationTabUi.PROCESS) {
                send(ReinforceActionPayload.processTab(session));
                click();
                return true;
            }
            if (tab >= 0) {
                return true;
            }
        }

        int[] s = stripBox();
        int chosen = strip.hit(font, mx, my, s[0], s[1], s[2], tools);
        if (chosen >= 0) {
            if (chosen != slot) {
                send(ReinforceActionPayload.select(session, chosen));
                click();
            }
            return true;
        }

        if (inList(my)) {
            for (int i = 0; i < entries.size(); i++) {
                ReinforceWindowPayload.Entry entry = entries.get(i);
                int[] b = rowButton(i);
                if (entry.state() == UPGRADABLE && blocker(entry) == null && inside(mx, my, b[0], b[1], b[2], b[3])) {
                    confirming = entry.enchantment();
                    confirmingLevel = entry.level();
                    failedOnce = false;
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
        if (confirming == null && !strip.scroll(font, mouseX, mouseY, s[0], s[1], s[2], tools, scrollY)) {
            setScroll(scroll - scrollY * (ROW_H + ROW_GAP) / 2.0);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (event.isEscape() && confirming != null) {
            confirming = null;
            return true;
        }

        // 상자 창처럼 인벤토리 키(E)로도 닫힌다
        if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void tick() {
        if (bannerTicks > 0) {
            bannerTicks--;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 닫히거나 다른 창으로 바뀌면 서버에 알린다 — 서버는 그 뒤로 이 창의 누름을 안 받는다. */
    @Override
    public void removed() {
        send(ReinforceActionPayload.close(session));
        super.removed();
    }

    // =========================
    // 미리보기({@link DevPreview})
    // =========================

    int[] previewRowButton(int index) {
        int[] b = rowButton(index);
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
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

    int[] previewRow(int index) {
        return new int[]{listX() + 60, rowY(index) + ROW_H / 2};
    }

    int[] previewTry() {
        int[] b = popTry();
        return new int[]{b[0] + b[2] / 2, b[1] + b[3] / 2};
    }

    boolean previewConfirming() {
        return confirming != null;
    }

    int previewHammers() {
        return hammers;
    }

    int previewLevels() {
        return levels;
    }

    ReinforceWindowPayload.Entry previewEntry(int index) {
        return entries.get(index);
    }

    int previewEntryCount() {
        return entries.size();
    }
}
