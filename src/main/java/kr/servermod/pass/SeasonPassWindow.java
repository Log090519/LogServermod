package kr.servermod.pass;

import kr.servermod.gui.Sounds;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 시즌패스 창 — 서버 쪽. 상자 창({@link SeasonPassGui} · {@link WinterCosmeticsGui}) 대신 직접 그린 창으로(10-11 사용자:
 * "시즌패스 창 작업하자"). 모양은 클라이언트 {@code SeasonPassScreen}, 오가는 신호는 {@link SeasonPassWindowPayload}·
 * {@link SeasonPassActionPayload}. 겨울 꾸미기는 같은 창의 다른 화면이다.
 *
 * <p>다른 새 창과 같은 규칙: 열 때마다 창 번호를 새로 주고 지난 창의 누름은 버린다. 받기·켜기·꺼내기는 상자 창과 같은
 * 함수라 안내·소리가 같다. 인벤토리 단추로 어디서나 여는 창이라 "연 자리 근처" 조건은 없다. 우리 모드가 없는
 * 클라이언트(가짜 플레이어 포함)면 열지 않고 부르는 쪽이 상자 창을 연다.
 */
public final class SeasonPassWindow {

    private static final Map<UUID, Integer> SESSIONS = new HashMap<>();
    private static int nextId = 1;

    private static SeasonPassManager pass;

    private SeasonPassWindow() {
    }

    public static void init(SeasonPassManager seasonPass) {
        pass = seasonPass;
    }

    /** 인벤토리 시즌패스 단추 · {@code /패스} — 새 창을 연다. 못 열면 false(부르는 쪽이 상자 창으로). */
    public static boolean open(ServerPlayer player) {

        if (pass == null || !ServerPlayNetworking.canSend(player, SeasonPassWindowPayload.TYPE)) {
            return false;
        }

        // 진짜 상자 창이 열려 있을 때만 닫는다(인벤토리에서 넘어올 때 닫기를 보내면 마우스가 가운데로 튄다).
        // 소리는 인벤토리 단추를 누른 클라이언트가 낸다
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        int session = begin(player);
        ServerPlayNetworking.send(player, payload(player, session, true));
        kr.servermod.tutorial.TutorialRun.reached(player, kr.servermod.tutorial.TutorialRun.Goal.PASS);

        return true;
    }

    /** 창을 연 것으로 적고 창 번호를 돌려준다. 시험({@code dev/PassWindowTest})은 신호 없이 여기부터 부른다. */
    public static int begin(ServerPlayer player) {
        int session = nextId++;
        SESSIONS.put(player.getUUID(), session);
        return session;
    }

    /** 나갈 때 — 남겨 두면 다시 들어와 옛 창 번호로 누를 수 있다. */
    public static void forget(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    /** 클라이언트가 누른 것. 서버 스레드에서 돈다. 무엇을 누르든 끝나면 새 값을 보낸다. */
    public static void handle(ServerPlayer player, SeasonPassActionPayload action) {

        UUID uuid = player.getUUID();
        Integer session = SESSIONS.get(uuid);

        // 닫힌 창이나 지난 창의 신호
        if (session == null || session != action.session() || pass == null) {
            return;
        }

        if (action.action() == SeasonPassActionPayload.CLOSE) {
            SESSIONS.remove(uuid);
            return;
        }

        // 내 부지로(11-13 사용자 "부지 들어가는걸 시즌패스 창에 두자") — /부지 와 같은 함수(유료 줄 · 위험한 순간 · 갈 수 없는 곳을
        // 거기서 다시 보고 까닭을 채팅으로 알린다). 창은 클라이언트가 닫으니 새 값을 안 보낸다
        if (action.action() == SeasonPassActionPayload.PLOT) {
            SESSIONS.remove(uuid);
            kr.servermod.plot.PlotManager plots = kr.servermod.plot.PlotManager.instance();
            if (plots == null) {
                Sounds.deny(player);
            } else {
                plots.requestEnter(player);
            }
            return;
        }

        // 튜토리얼 무대에선 구경만 — 받은 보상이 맡긴 가방과 함께 사라진다
        if ((action.action() == SeasonPassActionPayload.CLAIM || action.action() == SeasonPassActionPayload.CLAIM_ALL)
                && (kr.servermod.tutorial.TutorialRun.inStage(player) || kr.servermod.plot.PlotManager.busy(player))) {
            // 시즌패스 부지(1.5.0)도 — 받은 물건이 부지 가방에 남아 본 월드로 못 나온다
            player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(kr.servermod.plot.PlotManager.busy(player)
                    ? "부지에서는 보상을 받을 수 없습니다 — 본 월드에서 받아 주세요" : "튜토리얼에서는 보상을 받을 수 없습니다")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            Sounds.deny(player);
            return;
        }

        switch (action.action()) {
            case SeasonPassActionPayload.CLAIM -> {
                int tier = action.a();
                if (tier >= 1 && tier <= SeasonPass.TIERS && (action.b() == 0 || action.b() == 1)) {
                    SeasonPassManager.Track track = action.b() == 1
                            ? SeasonPassManager.Track.PAID : SeasonPassManager.Track.FREE;
                    if (SeasonPassManager.reward(tier, track) != null) {
                        SeasonPassGui.claim(player, pass, tier, track);
                    }
                } else {
                    Sounds.deny(player);
                }
            }
            case SeasonPassActionPayload.CLAIM_ALL -> SeasonPassGui.claimAll(player, pass);
            case SeasonPassActionPayload.PRESS -> {
                WinterCosmetics.Kind kind = kind(action.a());
                if (kind != null && action.b() >= 0 && action.b() < kind.all().size()) {
                    WinterCosmeticsGui.press(player, pass.cosmetics(), kind, kind.all().get(action.b()));
                } else {
                    Sounds.deny(player);
                }
            }
            case SeasonPassActionPayload.OFF -> {
                WinterCosmetics.Kind kind = kind(action.a());
                if (kind != null && !kind.isItem()) {
                    WinterCosmeticsGui.turnOff(player, pass.cosmetics(), kind);
                } else {
                    Sounds.deny(player);
                }
            }
            default -> Sounds.deny(player);
        }

        ServerPlayNetworking.send(player, payload(player, session, false));
    }

    /** 겨울 꾸미기 화면에 있는 종류만(발도장은 발자국 창). 아니면 null. */
    private static WinterCosmetics.Kind kind(int ordinal) {
        WinterCosmetics.Kind[] kinds = WinterCosmetics.Kind.values();
        if (ordinal < 0 || ordinal >= kinds.length || !SeasonPassWindowPayload.kinds().contains(kinds[ordinal])) {
            return null;
        }
        return kinds[ordinal];
    }

    /** 창에 그릴 것 전부. 시험도 이걸 직접 본다. */
    public static SeasonPassWindowPayload payload(ServerPlayer player, int session, boolean open) {

        long free = 0;
        long paid = 0;

        for (int tier = 1; tier <= SeasonPass.TIERS; tier++) {
            if (pass.claimed(player, tier, SeasonPassManager.Track.FREE)) {
                free |= 1L << (tier - 1);
            }
            if (pass.claimed(player, tier, SeasonPassManager.Track.PAID)) {
                paid |= 1L << (tier - 1);
            }
        }

        WinterCosmetics cosmetics = pass.cosmetics();
        List<Integer> owned = new ArrayList<>();
        List<Integer> chosen = new ArrayList<>();
        List<Integer> bag = new ArrayList<>();

        for (WinterCosmetics.Kind kind : WinterCosmetics.Kind.values()) {

            List<WinterCosmetic> all = kind.all();
            int ownedBits = 0;
            int bagBits = 0;

            for (int i = 0; i < all.size(); i++) {
                if (cosmetics.owns(player, kind, all.get(i))) {
                    ownedBits |= 1 << i;
                }
                if (all.get(i) instanceof WinterItem item && WinterCosmetics.countItem(player, item) > 0) {
                    bagBits |= 1 << i;
                }
            }

            WinterCosmetic on = cosmetics.chosen(player, kind);
            owned.add(ownedBits);
            chosen.add(on == null ? -1 : all.indexOf(on));
            bag.add(bagBits);
        }

        return new SeasonPassWindowPayload(session, open, pass.points(player), pass.premium(player), free, paid,
                pass.playSecondsLeft(player), owned, chosen, bag);
    }
}
