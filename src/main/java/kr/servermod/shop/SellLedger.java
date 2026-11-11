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
 * <p><b>11-11 부터 누진 하락은 꺼져 있다</b>(사용자 "제값 삭제, 대신 기존 판매가 30% 하락") — 기본 구간 표
 * ({@link ShopCatalog#defaultQuotas()})가 비어 있어서 모든 품목이 구간 0 = 언제나 100% 다. 오늘 판 개수는 그대로 적는다.
 * 아래는 구간이 적힌 품목에만 해당하는 설명이다(설정 파일 {@code quota} 칸에 적으면 되살아난다).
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
 * 해도 제값 구간 하나가 700~1,000 코인쯤 되도록 맞춰뒀다.
 *
 * <p>야생 작물처럼 한 번의 활동으로 같이 나오는 품목은 구간을 함께 쓴다
 * ({@link ShopCatalog#quotaKey}). 안 그러면 돌아다니기 한 번이 구간 일곱 개를 먹는다(어류는 11-01 부터 종류마다 따로).
 *
 * <h2>잔돈</h2>
 *
 * <p>코인 단위가 작아서(밀 6) 깊은 구간은 한 개에 1코인이 안 된다 — 밀의 5% 는 0.3 이다.
 * 예전에는 1코인 밑으로 안 내려가게 막아뒀는데, 그러면 밀의 20%·10%·5% 구간이 전부
 * 1코인으로 뭉개져서 자동 농장을 막으려던 깊은 구간이 제 역할을 못 했다.
 *
 * <p>그래서 계산은 1/100 코인 단위로 하고, 1코인이 안 되는 나머지는 장부에 적어뒀다가
 * 다음 판매에 보탠다. 화면과 잔고에는 정수만 나온다. 이렇게 하면 한 개씩 열 번 팔든
 * 열 개를 한 번에 팔든 받는 돈이 정확히 같다.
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
     * 정비례해서 계속 돈을 만든다. 손 낚시가 시급 1,540 으로 농사(756)의 두 배였다.
     * 8배·16배 구간을 더 파서 갈아넣을수록 손해가 되게 했다. 한두 시간 하는 사람은
     * 8배 근처까지도 못 가므로 <b>정상적인 플레이에는 영향이 없다.</b>
     *
     * <p>10-15 에 2배 · 4배 구간을 70 · 40 → 80 · 50 으로 풀었다(사용자: 경매도 굴릴 테니 조금 더 풀자). 많이 파는 사람이
     * 4배까지 팔 때 받는 돈이 구간값의 2.5배 → 2.8배. 8배부터(무한 반복 막는 곳)는 그대로다.
     */
    private static final int[] TIER_MULTIPLIER = {1, 2, 4, 8, 16};
    private static final int[] TIER_PERCENT = {100, 80, 50, 20, 10, 5};

    /** 장부를 며칠치 남길지. 오늘 것만 쓰지만 나중에 랭킹에 쓸 수 있게 조금 남긴다. */
    private static final int KEEP_DAYS = 7;

    private final Database database;

    /**
     * uuid → (구간 키 → 오늘치 기록). {@link #cacheDate} 가 오늘이 아니면 통째로 버린다.
     *
     * <p>키가 아이템이 아니라 {@link ShopCatalog#quotaKey} 인 이유: 야생 작물처럼 한 번의
     * 활동으로 같이 나오는 품목은 합쳐서 세야 한다.
     */
    private final Map<UUID, Map<String, Tally>> cache = new HashMap<>();

    private String cacheDate = "";

    public SellLedger(Database database) {
        this.database = database;
    }

    /** 구간 키 하나의 오늘치 기록. */
    private static final class Tally {

        /** 오늘 판 개수. */
        int amount;

        /** 아직 1코인이 안 돼서 못 준 돈. 1/100 코인 단위라 0~99 다. */
        int remainder;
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
    public static int nextBoundary(int quota, int sold) {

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

    /**
     * 화면에 보여줄 한 개 값. 1코인이 안 되면 0 이다 — 화면에서 "1 미만"으로 보여준다.
     *
     * <p>표시용이다. 실제 정산은 {@link #revenueCents} 로 잔돈까지 따진다.
     */
    public static long unitPrice(long base, int percent) {
        return base * percent / 100;
    }

    /**
     * 이미 {@code sold} 개를 판 사람이 {@code amount} 개를 더 팔 때 받는 총액,
     * <b>1/100 코인 단위</b>.
     *
     * <p>구간을 넘어가면 넘어간 만큼만 깎인다. 한 번에 몰아 파는 것과 나눠 파는 것의
     * 결과가 같아야 하기 때문이다 — 다르면 유저가 클릭 수로 이득을 보는 요령이 생긴다.
     * 제값 × 퍼센트가 곧 1/100 코인이라 나눗셈이 없고, 그래서 버려지는 끝수도 없다.
     */
    public static long revenueCents(long base, int quota, int sold, int amount) {

        long total = 0;
        int cursor = sold;
        int remaining = amount;

        while (remaining > 0) {

            int boundary = nextBoundary(quota, cursor);

            int take = boundary == Integer.MAX_VALUE
                    ? remaining
                    : Math.min(remaining, boundary - cursor);

            total += base * percentAt(quota, cursor) * take;

            cursor += take;
            remaining -= take;
        }

        return total;
    }

    // =========================
    // 정산
    // =========================

    /**
     * 한 번의 판매 정산.
     *
     * @param coins     지금 줄 코인
     * @param remainder 다음 판매로 넘길 잔돈 (1/100 코인, 0~99)
     */
    public record Settlement(long coins, int remainder) {
    }

    /**
     * 이 사람이 지금 {@code amount} 개를 팔면 얼마를 받는지. <b>장부는 바꾸지 않는다.</b>
     *
     * <p>미리보기(수량 버튼의 "받을 코인")와 실제 판매가 같은 계산을 쓴다. 그래야 보여준
     * 금액과 받는 금액이 어긋나지 않는다.
     */
    public Settlement settle(UUID uuid, Item item, long base, int quota, int amount) {

        Tally tally = todayOf(uuid).get(ShopCatalog.quotaKey(item));

        int sold = tally == null ? 0 : tally.amount;
        int carried = tally == null ? 0 : tally.remainder;

        long cents = revenueCents(base, quota, sold, amount) + carried;

        return new Settlement(cents / 100, (int) (cents % 100));
    }

    // =========================
    // 조회 / 기록
    // =========================

    private static String today() {
        return LocalDate.now(KST).toString();
    }

    /** 오늘 이 사람이 이 품목(묶음이면 묶음 전체)을 몇 개 팔았는지. */
    public int sold(UUID uuid, Item item) {

        Tally tally = todayOf(uuid).get(ShopCatalog.quotaKey(item));

        return tally == null ? 0 : tally.amount;
    }

    /**
     * 판매를 장부에 더한다. 코인을 지급한 뒤에 부를 것.
     *
     * @param remainder {@link #settle} 이 돌려준 잔돈. 더하는 게 아니라 그 값으로 바꾼다 —
     *                  settle 이 이미 이전 잔돈을 보태서 계산했기 때문이다.
     */
    public void record(UUID uuid, Item item, int amount, int remainder) {

        if (amount <= 0) {
            return;
        }

        String key = ShopCatalog.quotaKey(item);

        Tally tally = todayOf(uuid).computeIfAbsent(key, k -> new Tally());
        tally.amount += amount;
        tally.remainder = remainder;

        String sql = """
                INSERT INTO sell_ledger (uuid, item, date, amount, remainder)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(uuid, item, date)
                DO UPDATE SET amount = amount + excluded.amount,
                              remainder = excluded.remainder
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());
            statement.setString(2, key);
            statement.setString(3, cacheDate);
            statement.setInt(4, amount);
            statement.setInt(5, remainder);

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
     * 때 알아서 새 날이 된다 — 따로 자정 감지를 돌릴 필요가 없다. 잔돈도 같이 버려지는데,
     * 품목마다 1코인이 안 되는 돈이라 신경 쓸 일이 아니다.
     */
    private Map<String, Tally> todayOf(UUID uuid) {

        String today = today();

        if (!today.equals(cacheDate)) {
            cache.clear();
            cacheDate = today;
        }

        Map<String, Tally> cached = cache.get(uuid);

        if (cached != null) {
            return cached;
        }

        Map<String, Tally> loaded = load(uuid, today);
        cache.put(uuid, loaded);

        return loaded;
    }

    private Map<String, Tally> load(UUID uuid, String date) {

        Map<String, Tally> tallies = new HashMap<>();

        String sql = "SELECT item, amount, remainder FROM sell_ledger WHERE uuid = ? AND date = ?";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {

            statement.setString(1, uuid.toString());
            statement.setString(2, date);

            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    // 상점에서 빠진 품목이 남아 있을 수 있다. 아무도 안 찾으면 그만이다.
                    Tally tally = new Tally();
                    tally.amount = result.getInt("amount");
                    tally.remainder = result.getInt("remainder");

                    tallies.put(result.getString("item"), tally);
                }
            }

        } catch (SQLException e) {
            // 못 읽으면 오늘 안 판 것으로 친다. 유저에게 유리한 쪽이라 조용히 넘겨도 된다.
            ServerMod.LOGGER.error("판매 장부 조회 실패: {}", uuid, e);
        }

        return tallies;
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
                    -- 1코인이 안 돼서 다음 판매로 넘긴 돈. 1/100 코인 단위
                    remainder INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY (uuid, item, date)
                )
                """;

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
        } catch (SQLException e) {
            ServerMod.LOGGER.error("판매 장부 표 생성에 실패했습니다.", e);
            return;
        }

        addRemainderColumn();
        prune();
    }

    /**
     * 잔돈 칸이 생기기 전(0.8.0)에 만든 표에 칸을 덧붙인다.
     * 이미 있으면 SQLite 가 거부하는데 그게 정상이다.
     */
    private void addRemainderColumn() {

        String sql = "ALTER TABLE sell_ledger ADD COLUMN remainder INTEGER NOT NULL DEFAULT 0";

        try (PreparedStatement statement = database.getConnection().prepareStatement(sql)) {
            statement.executeUpdate();
            ServerMod.LOGGER.info("판매 장부 표에 remainder 칸을 추가했습니다.");
        } catch (SQLException e) {
            // 이미 있는 경우 — 손댈 것 없다
        }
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
