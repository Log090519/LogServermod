package kr.servermod.shop;

import kr.servermod.ServerMod;
import kr.servermod.database.Database;
import net.minecraft.world.item.Item;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 오늘 누가 무엇을 얼마나 팔았는지, 그래서 지금 단가가 얼마인지.
 *
 * <p>많이 팔수록 값이 떨어진다. 하루 한도를 걸어 "오늘은 더 못 팝니다"를 띄우는 방법도
 * 있었지만, 그건 규칙으로 읽히고 이건 시장으로 읽힌다. 유저 입장에서 막히는 순간이
 * 없다는 게 중요하다 — 계속 팔 수는 있고, 다만 남는 게 적어질 뿐이다.
 *
 * <p>이 장치가 있어야 단가를 후하게 줄 수 있다. 무한 생산(AFK 낚시, 대형 자동 농장)이
 * 자동으로 무력화되기 때문이다. 밭 크기에는 제한을 걸 방법이 없어서, 가격을 깎는 것
 * 말고는 대형 농장을 막을 수단이 없었다.
 *
 * <p>구간은 품목마다 다르다 — {@link ShopCatalog#defaultQuotas()} 참고. 어느 활동을
 * 해도 제값 구간 하나가 7,000~10,000 코인쯤 되도록 맞춰뒀다.
 *
 * <p>어류처럼 한 번의 활동으로 같이 나오는 품목은 구간을 함께 쓴다
 * ({@link ShopCatalog#quotaKey}). 안 그러면 낚싯대 하나가 구간 네 개를 먹는다.
 */
public final class SellLedger {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /**
     * 누적 판매량이 제값 구간의 몇 배를 넘을 때마다 단가가 어떻게 되는지.
     *
     * <p>{@code TIER_MULTIPLIER[i]} 배를 넘으면 {@code TIER_PERCENT[i + 1]} 이 된다.
     * 마지막 5% 는 바닥이라 더 내려가지 않는다 — 0 으로 만들면 "팔 수 없음"과 같아져서
     * 한도를 거부한 이유가 무색해진다.
     *
     * <p>처음에는 20% 에서 끊었는데, 그러면 무한히 반복할 수 있는 활동이 그 값에
     * 정비례해서 계속 돈을 만든다. 손 낚시가 시급 15,400 으로 농사(7,560)의 두 배였다.
     * 8배·16배 구간을 더 파서 갈아넣을수록 손해가 되게 했다. 한두 시간 하는 사람은
     * 8배 근처까지도 못 가므로 <b>정상적인 플레이에는 영향이 없다.</b>
     */
    private static final int[] TIER_MULTIPLIER = {1, 2, 4, 8, 16};
    private static final int[] TIER_PERCENT = {100, 70, 40, 20, 10, 5};

    /** 장부를 며칠치 남길지. 오늘 것만 쓰지만 나중에 랭킹에 쓸 수 있게 조금 남긴다. */
    private static final int KEEP_DAYS = 7;

    private final Database database;

    /**
     * uuid → (구간 키 → 오늘 누적 판매량). {@link #cacheDate} 가 오늘이 아니면 통째로 버린다.
     *
     * <p>키가 아이템이 아니라 {@link ShopCatalog#quotaKey} 인 이유: 어류처럼 한 번의
     * 활동으로 같이 나오는 품목은 합쳐서 세야 한다.
     */
    private final Map<UUID, Map<String, Integer>> cache = new HashMap<>();

    private String cacheDate = "";

    public SellLedger(Database database) {
        this.database = database;
    }

    // =========================
    // 단가 계산 (상태 없음 — 이 부분만 떼서 검산할 수 있다)
    // =========================

    /**
     * 이미 {@code sold} 개를 판 상태에서 다음 한 개의 단가가 제값의 몇 %인지.
     *
     * @param quota 제값 구간. 0 이하면 누진을 적용하지 않는다 (설정에서 빠진 품목).
     */
    public static int percentAt(int quota, int sold) {

        if (quota <= 0) {
            return 100;
        }

        for (int i = 0; i < TIER_MULTIPLIER.length; i++) {
            if (sold < (long) quota * TIER_MULTIPLIER[i]) {
                return TIER_PERCENT[i];
            }
        }

        return TIER_PERCENT[TIER_PERCENT.length - 1];
    }

    /**
     * 단가가 다음으로 바뀌는 누적 판매량. 더 바뀔 곳이 없으면 {@link Integer#MAX_VALUE}.
     *
     * <p>한 번의 판매가 구간을 넘어갈 수 있어서 필요하다. 64개를 파는데 앞 10개만
     * 제값이면 그 10개는 제값으로 쳐줘야 한다.
     */
    private static int nextBoundary(int quota, int sold) {

        if (quota <= 0) {
            return Integer.MAX_VALUE;
        }

        for (int multiplier : TIER_MULTIPLIER) {

            long boundary = (long) quota * multiplier;

            if (sold < boundary) {
                return boundary > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) boundary;
            }
        }

        return Integer.MAX_VALUE;
    }

    /** 제값 {@code base} 인 품목의 현재 단가. 1 코인 밑으로는 내려가지 않는다. */
    public static long unitPrice(long base, int percent) {
        return Math.max(1L, base * percent / 100);
    }

    /**
     * 이미 {@code sold} 개를 판 사람이 {@code amount} 개를 더 팔 때 받는 총액.
     *
     * <p>구간을 넘어가면 넘어간 만큼만 깎인다. 한 번에 몰아 파는 것과 나눠 파는 것의
     * 결과가 같아야 하기 때문이다 — 다르면 유저가 클릭 수로 이득을 보는 요령이 생긴다.
     */
    public static long revenue(long base, int quota, int sold, int amount) {

        long total = 0;
        int cursor = sold;
        int remaining = amount;

        while (remaining > 0) {

            int boundary = nextBoundary(quota, cursor);

            int take = boundary == Integer.MAX_VALUE
                    ? remaining
                    : Math.min(remaining, boundary - cursor);

            total += unitPrice(base, percentAt(quota, cursor)) * take;

            cursor += take;
            remaining -= take;
        }

        return total;
    }

    // =========================
    // 조회 / 기록
    // =========================

    private static String today() {
        return LocalDate.now(KST).toString();
    }

    /** 오늘 이 사람이 이 품목(묶음이면 묶음 전체)을 몇 개 팔았는지. */
    public int sold(UUID uuid, Item item) {
        return todayOf(uuid).getOrDefault(ShopCatalog.quotaKey(item), 0);
    }

    /** 판매를 장부에 더한다. 코인을 지급한 뒤에 부를 것. */
    public void record(UUID uuid, Item item, int amount) {

        if (amount <= 0) {
            return;
        }

        String key = ShopCatalog.quotaKey(item);

        Map<String, Integer> mine = todayOf(uuid);
        mine.merge(key, amount, Integer::sum);

        String sql = """
                INSERT INTO sell_ledger (uuid, item, date, amount)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(uuid, item, date)
                DO UPDATE SET amount = amount + excluded.amount
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());
            statement.setString(2, key);
            statement.setString(3, cacheDate);
            statement.setInt(4, amount);

            statement.executeUpdate();

        } catch (SQLException e) {
            // 기록을 못 남겨도 판매 자체는 이미 끝났다. 여기서 되돌리면 코인만 사라진다.
            ServerMod.LOGGER.error("판매 장부 기록 실패: {} {} {}개", uuid, item, amount, e);
        }
    }

    /**
     * 이 사람의 오늘치 장부. 없으면 DB 에서 읽어 캐시에 올린다.
     *
     * <p>날짜가 바뀌면 캐시를 통째로 버린다. 접속해 있는 채로 자정을 넘겨도 다음 판매
     * 때 알아서 새 날이 된다 — 따로 자정 감지를 돌릴 필요가 없다.
     */
    private Map<String, Integer> todayOf(UUID uuid) {

        String today = today();

        if (!today.equals(cacheDate)) {
            cache.clear();
            cacheDate = today;
        }

        Map<String, Integer> cached = cache.get(uuid);

        if (cached != null) {
            return cached;
        }

        Map<String, Integer> loaded = load(uuid, today);
        cache.put(uuid, loaded);

        return loaded;
    }

    private Map<String, Integer> load(UUID uuid, String date) {

        Map<String, Integer> amounts = new HashMap<>();

        String sql = "SELECT item, amount FROM sell_ledger WHERE uuid = ? AND date = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());
            statement.setString(2, date);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    // 상점에서 빠진 품목이 남아 있을 수 있다. 아무도 안 찾으면 그만이다.
                    amounts.put(result.getString("item"), result.getInt("amount"));
                }
            }

        } catch (SQLException e) {
            // 못 읽으면 오늘 안 판 것으로 친다. 유저에게 유리한 쪽이라 조용히 넘겨도 된다.
            ServerMod.LOGGER.error("판매 장부 조회 실패: {}", uuid, e);
        }

        return amounts;
    }

    // =========================
    // 표 관리
    // =========================

    public void onServerStarted() {

        String sql = """
                CREATE TABLE IF NOT EXISTS sell_ledger (
                    uuid TEXT NOT NULL,
                    -- 아이템 등록 ID, 또는 묶음 키("fish" 처럼)
                    item TEXT NOT NULL,
                    date TEXT NOT NULL,
                    amount INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, item, date)
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("판매 장부 표 생성에 실패했습니다.", e);
            return;
        }

        prune();
    }

    /** 오래된 날짜를 지운다. 날짜가 ISO 문자열이라 문자열 비교로 정렬이 맞는다. */
    private void prune() {

        String cutoff = LocalDate.now(KST).minusDays(KEEP_DAYS).toString();

        try (PreparedStatement statement = database.getConnection()
                .prepareStatement("DELETE FROM sell_ledger WHERE date < ?")) {

            statement.setString(1, cutoff);

            int removed = statement.executeUpdate();

            if (removed > 0) {
                ServerMod.LOGGER.info("판매 장부에서 {}일 이전 기록 {}줄을 지웠습니다.", KEEP_DAYS, removed);
            }

        } catch (SQLException e) {
            ServerMod.LOGGER.error("판매 장부 정리에 실패했습니다.", e);
        }
    }
}
