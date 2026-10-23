package kr.servermod.plot;

import kr.servermod.ServerMod;
import kr.servermod.coin.CoinManager;
import kr.servermod.database.Database;
import kr.servermod.gui.Sounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 부지 경매. 레거시 PlotAuctionManager 를 그대로 옮겼고 경제 규칙은 손대지 않았다.
 *
 * 흐름: 등록 신청(등록비 차감) → 관리자 승인(시작가 지정, 예약 가능) → 입찰
 * → 마지막 입찰 후 5분 무입찰이면 낙찰 / 3시간 동안 입찰이 없으면 유찰.
 */
public class PlotAuctionManager {

    public static final long LISTING_FEE = 2_000L;
    /** 최소 시작가 — 새 부지 값과 같다(10-15 에 2.5만 → 10만, 부지 2만 → 10만에 맞춰). */
    public static final long MIN_STARTING_PRICE = PlotManager.PLOT_PRICE;
    /** 좌클릭 한 번에 올리는 폭. 10-15 에 부지가 10만이 되면서 1,000 → 5,000(우클릭 5,000 → 1만, 사용자). */
    public static final long MIN_BID_INCREMENT = 5_000L;
    /** 우클릭 한 번에 올리는 폭. 좌클릭은 {@link #MIN_BID_INCREMENT} 만큼만 올린다. */
    public static final long JUMP_BID_INCREMENT = 10_000L;
    public static final double SALE_FEE_RATE = 0.03;
    public static final double FAILED_LISTING_REFUND_RATE = 0.95;

    /**
     * 아무도 입찰하지 않으면 유찰되기까지.
     *
     * <p>30분이었는데, 동시 접속이 다섯 명 남짓인 서버에서는 그 사이에 아무도 경매를
     * 못 보고 지나간다. 세 시간이면 한 번은 눈에 띈다. 승인할 때 {@code at <시>} 로
     * 사람이 많은 시간에 맞춰 예약하는 것과 같이 쓰면 된다.
     */
    private static final long NO_BID_TIMEOUT_MS = 3L * 60 * 60 * 1000;

    /** 마지막 입찰 후 이만큼 조용하면 낙찰. 막판 눈치싸움에 숨 돌릴 틈은 줘야 한다. */
    private static final long BID_SETTLE_TIMEOUT_MS = 5L * 60 * 1000;

    /** 낙찰까지 조용해야 하는 분 — 경매 창 안내용. */
    public static final int SETTLE_MINUTES = (int) (BID_SETTLE_TIMEOUT_MS / 60_000);

    /** 유찰까지 분 — 디스코드 알림 안내용. */
    static final int NO_BID_MINUTES = (int) (NO_BID_TIMEOUT_MS / 60_000);
    private static final long RELIST_COOLDOWN_MS = 4L * 60 * 60 * 1000;

    /** 레거시는 1초 주기 BukkitRunnable 이었다. 서버 틱에서 같은 주기로 돌린다. */
    private static final int TICKS_PER_CHECK = 20;

    public enum AuctionState {
        PENDING_APPROVAL,
        SCHEDULED,
        ACTIVE,
        COOLDOWN
    }

    public static class PlotAuction {
        public int plotId;
        public UUID sellerUuid;
        public boolean resetOnSale;
        public AuctionState state;
        public Long startingPrice;
        public Long currentBid;
        public UUID currentBidderUuid;
        public Long startTime;
        public Long activatedAt;
        public Long lastBidAt;
        public Long cooldownUntil;
    }

    private final Database database;
    private final CoinManager coinManager;
    private final PlotManager plotManager;

    private MinecraftServer server;
    private int tickCounter;

    /** 디스코드 "곧 시작"을 보낸 예약(부지@시각) — 메모리에만 둔다. 서버를 다시 켜면 그 사이 한 번 더 갈 수 있다. */
    private final Set<String> discordNoticed = new HashSet<>();

    public PlotAuctionManager(Database database, CoinManager coinManager, PlotManager plotManager) {
        this.database = database;
        this.coinManager = coinManager;
        this.plotManager = plotManager;
    }

    public void onServerStarted(MinecraftServer server) {
        this.server = server;
        createTables();
        AuctionDiscord.init();
    }

    // =========================
    // 데이터베이스
    // =========================

    private void createTables() {

        String auctions = """
                CREATE TABLE IF NOT EXISTS plot_auctions (
                    plot_id INTEGER PRIMARY KEY,
                    seller_uuid TEXT NOT NULL,
                    reset_on_sale INTEGER NOT NULL,
                    state TEXT NOT NULL,
                    starting_price INTEGER,
                    current_bid INTEGER,
                    current_bidder_uuid TEXT,
                    start_time INTEGER,
                    activated_at INTEGER,
                    last_bid_at INTEGER,
                    cooldown_until INTEGER
                )
                """;

        String bids = """
                CREATE TABLE IF NOT EXISTS plot_auction_bids (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    plot_id INTEGER NOT NULL,
                    bidder_uuid TEXT NOT NULL,
                    amount INTEGER NOT NULL,
                    bid_time INTEGER NOT NULL
                )
                """;

        execute(auctions, "부지 경매 테이블 생성에 실패했습니다.");
        execute(bids, "부지 경매 입찰 테이블 생성에 실패했습니다.");
    }

    private void execute(String sql, String errorMessage) {
        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error(errorMessage, e);
        }
    }

    private static Long nullableLong(ResultSet result, String column) throws SQLException {
        long value = result.getLong(column);
        return result.wasNull() ? null : value;
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value)
            throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    private static PlotAuction read(ResultSet result) throws SQLException {

        PlotAuction auction = new PlotAuction();

        auction.plotId = result.getInt("plot_id");
        auction.sellerUuid = UUID.fromString(result.getString("seller_uuid"));
        auction.resetOnSale = result.getInt("reset_on_sale") != 0;
        auction.state = AuctionState.valueOf(result.getString("state"));
        auction.startingPrice = nullableLong(result, "starting_price");
        auction.currentBid = nullableLong(result, "current_bid");

        String bidder = result.getString("current_bidder_uuid");
        auction.currentBidderUuid = bidder == null ? null : UUID.fromString(bidder);

        auction.startTime = nullableLong(result, "start_time");
        auction.activatedAt = nullableLong(result, "activated_at");
        auction.lastBidAt = nullableLong(result, "last_bid_at");
        auction.cooldownUntil = nullableLong(result, "cooldown_until");

        return auction;
    }

    public PlotAuction getAuction(int plotId) {

        String sql = "SELECT * FROM plot_auctions WHERE plot_id = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setInt(1, plotId);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return read(result);
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("경매 조회 실패: {}번", plotId, e);
        }

        return null;
    }

    public List<PlotAuction> getAuctionsByState(AuctionState state) {

        List<PlotAuction> auctions = new ArrayList<>();

        String sql = "SELECT * FROM plot_auctions WHERE state = ? ORDER BY plot_id";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, state.name());

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    auctions.add(read(result));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("경매 목록 조회 실패: {}", state, e);
        }

        return auctions;
    }

    private void save(PlotAuction auction) {

        String sql = """
                INSERT INTO plot_auctions (
                    plot_id, seller_uuid, reset_on_sale, state,
                    starting_price, current_bid, current_bidder_uuid,
                    start_time, activated_at, last_bid_at, cooldown_until
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(plot_id) DO UPDATE SET
                    seller_uuid = excluded.seller_uuid,
                    reset_on_sale = excluded.reset_on_sale,
                    state = excluded.state,
                    starting_price = excluded.starting_price,
                    current_bid = excluded.current_bid,
                    current_bidder_uuid = excluded.current_bidder_uuid,
                    start_time = excluded.start_time,
                    activated_at = excluded.activated_at,
                    last_bid_at = excluded.last_bid_at,
                    cooldown_until = excluded.cooldown_until
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setInt(1, auction.plotId);
            statement.setString(2, auction.sellerUuid.toString());
            statement.setInt(3, auction.resetOnSale ? 1 : 0);
            statement.setString(4, auction.state.name());
            setNullableLong(statement, 5, auction.startingPrice);
            setNullableLong(statement, 6, auction.currentBid);
            statement.setString(7, auction.currentBidderUuid == null
                    ? null : auction.currentBidderUuid.toString());
            setNullableLong(statement, 8, auction.startTime);
            setNullableLong(statement, 9, auction.activatedAt);
            setNullableLong(statement, 10, auction.lastBidAt);
            setNullableLong(statement, 11, auction.cooldownUntil);

            statement.executeUpdate();

        } catch (SQLException e) {
            ServerMod.LOGGER.error("경매 저장 실패: {}번", auction.plotId, e);
        }
    }

    private void deleteAuction(int plotId) {

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("DELETE FROM plot_auctions WHERE plot_id = ?")) {
            statement.setInt(1, plotId);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("경매 삭제 실패: {}번", plotId, e);
        }

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("DELETE FROM plot_auction_bids WHERE plot_id = ?")) {
            statement.setInt(1, plotId);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("입찰 기록 삭제 실패: {}번", plotId, e);
        }
    }

    /** 입찰자별 최고액 내림차순. 같은 사람이 여러 번 넣었으면 제일 높은 것만 센다. */
    private List<Map.Entry<UUID, Long>> getRankedBidders(int plotId) {

        Map<UUID, Long> best = new LinkedHashMap<>();

        String sql = """
                SELECT bidder_uuid, MAX(amount) AS best_amount
                FROM plot_auction_bids
                WHERE plot_id = ?
                GROUP BY bidder_uuid
                ORDER BY best_amount DESC
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setInt(1, plotId);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    best.put(UUID.fromString(result.getString("bidder_uuid")),
                            result.getLong("best_amount"));
                }
            }

        } catch (SQLException | IllegalArgumentException e) {
            ServerMod.LOGGER.error("입찰자 순위 조회 실패: {}번", plotId, e);
        }

        return new ArrayList<>(best.entrySet());
    }

    // =========================
    // 등록
    // =========================

    public enum ListingResult {
        SUCCESS, NOT_OWNER, ALREADY_LISTED, ON_COOLDOWN, NOT_ENOUGH_COINS
    }

    /**
     * 경매 절차가 걸려 있어 부지를 반납하거나 다른 방법으로 넘길 수 없는 상태인지.
     * 유찰 후 쿨다운(COOLDOWN)은 경매가 이미 끝난 상태라 잠그지 않는다.
     */
    public boolean isInProgress(int plotId) {

        PlotAuction auction = getAuction(plotId);

        return auction != null && auction.state != AuctionState.COOLDOWN;
    }

    /**
     * 부지가 주인 손을 떠날 때(반납 등) 남아 있는 쿨다운 기록을 지운다.
     * 안 지우면 다음 주인이 자기와 무관한 4시간 재등록 대기에 걸린다.
     */
    public void onPlotReleased(int plotId) {

        PlotAuction auction = getAuction(plotId);

        if (auction != null && auction.state == AuctionState.COOLDOWN) {
            deleteAuction(plotId);
        }
    }

    public ListingResult requestAuction(ServerPlayer seller, int plotId, boolean resetOnSale) {

        Plot plot = plotManager.getPlot(plotId);

        if (plot == null || !plot.isOwner(seller.getUUID())) {
            return ListingResult.NOT_OWNER;
        }

        PlotAuction existing = getAuction(plotId);

        if (existing != null) {

            boolean cooldownExpired = existing.state == AuctionState.COOLDOWN
                    && existing.cooldownUntil != null
                    && existing.cooldownUntil <= System.currentTimeMillis();

            if (!cooldownExpired) {
                return existing.state == AuctionState.COOLDOWN
                        ? ListingResult.ON_COOLDOWN
                        : ListingResult.ALREADY_LISTED;
            }

            deleteAuction(plotId);
        }

        if (!coinManager.removeCoins(seller.getUUID(), LISTING_FEE)) {
            return ListingResult.NOT_ENOUGH_COINS;
        }

        PlotAuction auction = new PlotAuction();
        auction.plotId = plotId;
        auction.sellerUuid = seller.getUUID();
        auction.resetOnSale = resetOnSale;
        auction.state = AuctionState.PENDING_APPROVAL;

        save(auction);

        notifyAdmins(plotId + "번 부지 경매 신청이 들어왔습니다. (신청자 "
                        + seller.nameAndId().name()
                        + (resetOnSale ? ", 초기화 후 판매)" : ", 부지 유지)")
                        + " - /plot auction viewpending 으로 확인",
                ChatFormatting.LIGHT_PURPLE, seller.getUUID());

        return ListingResult.SUCCESS;
    }

    // =========================
    // 관리자 승인 / 거절
    // =========================

    public enum ApprovalResult {
        SUCCESS, NOT_PENDING, PRICE_TOO_LOW
    }

    public ApprovalResult approveAuction(int plotId, long startingPrice, Long scheduledStartMillis) {

        PlotAuction auction = getAuction(plotId);

        if (auction == null || auction.state != AuctionState.PENDING_APPROVAL) {
            return ApprovalResult.NOT_PENDING;
        }

        if (startingPrice < MIN_STARTING_PRICE) {
            return ApprovalResult.PRICE_TOO_LOW;
        }

        auction.startingPrice = startingPrice;

        long now = System.currentTimeMillis();

        if (scheduledStartMillis != null && scheduledStartMillis > now) {
            auction.state = AuctionState.SCHEDULED;
            auction.startTime = scheduledStartMillis;
        } else {
            auction.state = AuctionState.ACTIVE;
            auction.activatedAt = now;
        }

        save(auction);

        if (auction.state == AuctionState.ACTIVE) {
            AuctionDiscord.started(plotId, startingPrice, auction.resetOnSale);
        } else {
            discordSoon(auction, now);
        }

        notify(auction.sellerUuid, auction.state == AuctionState.ACTIVE
                ? plotId + "번 부지 경매가 승인되어 시작되었습니다. (시작가 " + startingPrice + " 잎)"
                : plotId + "번 부지 경매가 승인되었습니다. 예약된 시각에 시작됩니다.", ChatFormatting.GREEN);

        return ApprovalResult.SUCCESS;
    }

    public boolean denyAuction(int plotId) {

        PlotAuction auction = getAuction(plotId);

        if (auction == null || auction.state != AuctionState.PENDING_APPROVAL) {
            return false;
        }

        coinManager.addCoins(auction.sellerUuid, LISTING_FEE);
        deleteAuction(plotId);

        notify(auction.sellerUuid,
                plotId + "번 부지 경매 신청이 거절되었습니다. 등록비 " + LISTING_FEE + " 잎을 전액 환불했습니다.",
                ChatFormatting.RED);

        return true;
    }

    // =========================
    // 입찰
    // =========================

    public enum BidResult {
        SUCCESS, NOT_ACTIVE, TOO_LOW, NOT_ENOUGH_COINS, IS_SELLER
    }

    /** 입찰 시점엔 잔액 확인만 하고 차감하지 않는다 (낙찰 때 차감). 레거시와 동일. */
    public BidResult placeBid(ServerPlayer bidder, int plotId, long amount) {

        PlotAuction auction = getAuction(plotId);

        if (auction == null || auction.state != AuctionState.ACTIVE) {
            return BidResult.NOT_ACTIVE;
        }

        if (auction.sellerUuid.equals(bidder.getUUID())) {
            return BidResult.IS_SELLER;
        }

        if (amount < getMinimumNextBid(auction)) {
            return BidResult.TOO_LOW;
        }

        if (coinManager.getCoins(bidder.getUUID()) < amount) {
            return BidResult.NOT_ENOUGH_COINS;
        }

        long now = System.currentTimeMillis();

        String sql = """
                INSERT INTO plot_auction_bids (plot_id, bidder_uuid, amount, bid_time)
                VALUES (?, ?, ?, ?)
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.setInt(1, plotId);
            statement.setString(2, bidder.getUUID().toString());
            statement.setLong(3, amount);
            statement.setLong(4, now);
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("입찰 기록 실패: {}번", plotId, e);
            return BidResult.NOT_ACTIVE;
        }

        UUID previousBidder = auction.currentBidderUuid;

        auction.currentBid = amount;
        auction.currentBidderUuid = bidder.getUUID();
        auction.lastBidAt = now;

        save(auction);

        if (previousBidder != null && !previousBidder.equals(bidder.getUUID())) {
            notify(previousBidder,
                    plotId + "번 부지 경매에서 상위 입찰이 들어왔습니다. (현재가 " + amount + " 잎)",
                    ChatFormatting.YELLOW);
        }

        return BidResult.SUCCESS;
    }

    /** 현재가. 아직 입찰이 없으면 시작가. */
    public long getCurrentPrice(PlotAuction auction) {

        if (auction.currentBid != null) {
            return auction.currentBid;
        }

        return auction.startingPrice != null ? auction.startingPrice : MIN_STARTING_PRICE;
    }

    /**
     * 끝날 때까지 남은 초 — 입찰이 있으면 낙찰까지, 없으면 유찰까지. 경매 창이 보여 준다(창은 받은 뒤로 스스로 줄인다).
     */
    public int secondsLeft(PlotAuction auction) {

        long now = System.currentTimeMillis();
        long end = auction.lastBidAt != null ? auction.lastBidAt + BID_SETTLE_TIMEOUT_MS
                : auction.activatedAt != null ? auction.activatedAt + NO_BID_TIMEOUT_MS : now;

        return (int) Math.max(0, (end - now) / 1000);
    }

    /** 좌클릭(최소) 입찰액. 첫 입찰이면 시작가 그대로, 아니면 현재가 +{@link #MIN_BID_INCREMENT}. */
    public long getMinimumNextBid(PlotAuction auction) {

        if (auction.currentBid != null) {
            return auction.currentBid + MIN_BID_INCREMENT;
        }

        return getCurrentPrice(auction);
    }

    /**
     * 우클릭(큰 폭) 입찰액. <b>현재가</b> 기준으로 딱 {@link #JUMP_BID_INCREMENT}(1만) 을 올린다.
     *
     * 예전엔 "최소 입찰가 + 9,000" 으로 계산해서 첫 입찰일 때만 시작가 대비 9,000 이
     * 오르는 어중간한 금액이 나왔다. 현재가 기준으로 바꿔 항상 떨어지는 수가 되게 했다.
     */
    public long getJumpBid(PlotAuction auction) {
        return getCurrentPrice(auction) + JUMP_BID_INCREMENT;
    }

    // =========================
    // 주기 처리
    // =========================

    /** 서버 틱마다 호출된다. 실제 검사는 1초에 한 번. */
    public void tick() {

        if (server == null || ++tickCounter < TICKS_PER_CHECK) {
            return;
        }

        tickCounter = 0;

        long now = System.currentTimeMillis();

        for (PlotAuction auction : getAuctionsByState(AuctionState.SCHEDULED)) {

            if (auction.startTime != null && auction.startTime <= now) {
                auction.state = AuctionState.ACTIVE;
                auction.activatedAt = now;
                save(auction);

                notify(auction.sellerUuid, auction.plotId + "번 부지 경매가 시작되었습니다.",
                        ChatFormatting.GREEN);
            } else if (auction.startTime != null) {
                discordSoon(auction, now);
            }
        }

        for (PlotAuction auction : getAuctionsByState(AuctionState.ACTIVE)) {

            if (auction.currentBidderUuid == null) {

                if (auction.activatedAt != null && now - auction.activatedAt >= NO_BID_TIMEOUT_MS) {
                    failNoBids(auction);
                }

                continue;
            }

            if (auction.lastBidAt != null && now - auction.lastBidAt >= BID_SETTLE_TIMEOUT_MS) {
                resolve(auction);
            }
        }
    }

    /** 디스코드 "곧 시작" — 예약 시각 {@code notice_minutes} 분 전에 한 번({@link AuctionDiscord}). */
    private void discordSoon(PlotAuction auction, long now) {
        String key = auction.plotId + "@" + auction.startTime;
        if (!discordNoticed.contains(key) && auction.startTime - now <= AuctionDiscord.noticeMinutes() * 60_000L) {
            discordNoticed.add(key);
            AuctionDiscord.soon(auction.plotId, auction.startingPrice == null ? 0 : auction.startingPrice,
                    auction.resetOnSale, auction.startTime);
        }
    }

    private void failNoBids(PlotAuction auction) {

        long refund = Math.round(LISTING_FEE * FAILED_LISTING_REFUND_RATE);

        coinManager.addCoins(auction.sellerUuid, refund);

        auction.state = AuctionState.COOLDOWN;
        auction.cooldownUntil = System.currentTimeMillis() + RELIST_COOLDOWN_MS;
        auction.currentBid = null;
        auction.currentBidderUuid = null;
        auction.activatedAt = null;
        auction.lastBidAt = null;

        save(auction);

        notify(auction.sellerUuid,
                auction.plotId + "번 부지 경매가 유찰되어 등록비의 95%(" + refund + " 잎)를 환불했습니다.",
                ChatFormatting.RED);
    }

    /**
     * 낙찰 처리. 최고 입찰자부터 차례로 코인을 확인하고, 감당 못 하면 다음 순위로 넘어간다.
     * 아무도 못 내면 유찰과 동일하게 처리한다(레거시에서 임의로 정한 규칙).
     */
    private void resolve(PlotAuction auction) {

        for (Map.Entry<UUID, Long> candidate : getRankedBidders(auction.plotId)) {

            UUID winner = candidate.getKey();
            long amount = candidate.getValue();

            if (!coinManager.removeCoins(winner, amount)) {
                continue;
            }

            long fee = Math.round(amount * SALE_FEE_RATE);
            long payout = amount - fee;

            coinManager.addCoins(auction.sellerUuid, payout);

            plotManager.transferOwnershipViaAuction(auction.plotId, winner, auction.resetOnSale);

            deleteAuction(auction.plotId);

            notify(winner, auction.plotId + "번 부지 경매에 낙찰되었습니다! (-" + amount + " 잎)",
                    ChatFormatting.GREEN);

            ServerPlayer winnerPlayer = server == null ? null : server.getPlayerList().getPlayer(winner);

            if (winnerPlayer != null) {
                Sounds.achievement(winnerPlayer);
            }

            notify(auction.sellerUuid,
                    auction.plotId + "번 부지가 " + amount + " 잎에 낙찰되었습니다. (+" + payout
                            + " 잎, 수수료 3% 제외)", ChatFormatting.GREEN);

            ServerMod.LOGGER.info("부지 경매 낙찰: {}번 / {} / {}코인", auction.plotId, winner, amount);

            return;
        }

        failNoBids(auction);
    }

    // =========================
    // 유틸
    // =========================

    private void notify(UUID uuid, String message, ChatFormatting color) {

        if (server == null) {
            return;
        }

        ServerPlayer player = server.getPlayerList().getPlayer(uuid);

        if (player != null) {
            player.sendSystemMessage(Component.literal(message).withStyle(color));
            Sounds.ding(player);
        }
    }

    /**
     * 접속 중인 관리자 전원에게 알린다. 승인 대기가 쌓인 줄 모르고 지나치지 않도록.
     * 그때 접속해 있지 않았던 관리자를 위해 콘솔에도 남긴다.
     */
    private void notifyAdmins(String message, ChatFormatting color, UUID except) {

        ServerMod.LOGGER.info(message);

        if (server == null) {
            return;
        }

        Component text = Component.literal(message).withStyle(color);

        for (ServerPlayer admin : server.getPlayerList().getPlayers()) {

            if (admin.getUUID().equals(except)) {
                continue;
            }

            if (admin.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
                admin.sendSystemMessage(text);
            }
        }
    }

    /** UUID → 이름. 접속 중이면 그쪽에서, 아니면 DB 에 저장해둔 이름에서. */
    public String nameOf(UUID uuid) {

        if (server != null) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);

            if (player != null) {
                return player.nameAndId().name();
            }
        }

        String name = coinManager.getName(uuid);

        return name != null ? name : "알 수 없음";
    }

    public static String describeState(AuctionState state) {
        return switch (state) {
            case PENDING_APPROVAL -> "승인 대기 중";
            case SCHEDULED -> "시작 예약됨";
            case ACTIVE -> "입찰 진행 중";
            case COOLDOWN -> "재등록 대기 중";
        };
    }
}
