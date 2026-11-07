package kr.servermod.dev;

import kr.servermod.coin.CoinManager;
import kr.servermod.cosmetic.FootstepManager;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.enchant.ModItems;
import kr.servermod.pass.SeasonPassManager;
import kr.servermod.shop.ShopCatalog;
import kr.servermod.tutorial.TutorialRun;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

import static kr.servermod.dev.ShopTest.fresh;

/**
 * /selftest passgift — 시즌패스 구매 혜택(11-08 사용자): 발자국을 받고, 이미 있으면 그 값만큼 잎을 돌려받는다. 한 사람 한 번.
 * 안 산 사람 · 오프라인 지급 · 다시 들어와도 한 번 · 회수 뒤 재지급 · 튜토리얼 중(끝날 때 잎이 되돌려져 없던 일이 되는 함정)을 본다.
 */
final class PassGiftTest {

    private PassGiftTest() {
    }

    static int run(CommandSourceStack source, SeasonPassManager pass, CoinManager coins) {

        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        BlockPos spot = new BlockPos(5000, 101, 5400);
        level.getChunk(spot);
        long price = ShopCatalog.defaultBuyPrices().get(ModItems.FOOTSTEP_CHARM);

        // ---- 안 산 사람은 아무것도 없음
        Bot free = fresh(level, coins, 100, spot);
        pass.deliverGift(free);
        report.check("패스를 안 산 사람은 발자국도 잎도 안 받음",
                !FootstepManager.owns(free) && coins.getCoins(free.getUUID()) == 100);

        // ---- 발자국이 없는 구매자
        Bot buyer = fresh(level, coins, 100, spot);
        pass.setPremium(buyer.getUUID(), true);
        pass.deliverGift(buyer);
        boolean first = FootstepManager.owns(buyer) && coins.getCoins(buyer.getUUID()) == 100;
        pass.deliverGift(buyer);
        report.check("발자국이 없으면 발자국을 받음 · 잎은 그대로 · 두 번 불러도 한 번",
                first && FootstepManager.owns(buyer) && coins.getCoins(buyer.getUUID()) == 100);

        // ---- 이미 산 구매자
        Bot owner = fresh(level, coins, 100, spot);
        UUID ownerId = owner.getUUID();
        FootstepManager.unlock(owner);
        pass.setPremium(ownerId, true);
        pass.deliverGift(owner);
        boolean refunded = coins.getCoins(ownerId) == 100 + price;
        pass.deliverGift(owner);
        report.check("이미 발자국이 있으면 " + price + " 잎을 돌려받음 · 두 번 불러도 한 번",
                refunded && coins.getCoins(ownerId) == 100 + price);

        pass.unload(ownerId);
        pass.deliverGift(owner);
        report.check("나갔다 들어와도 다시 안 받음(기록은 DB)", coins.getCoins(ownerId) == 100 + price);

        pass.setPremium(ownerId, false);
        pass.setPremium(ownerId, true);
        pass.deliverGift(owner);
        report.check("회수했다 다시 지급해도 또 안 받음", coins.getCoins(ownerId) == 100 + price);

        // ---- 접속하지 않은 사람에게 지급
        Bot away = fresh(level, coins, 100, spot);
        pass.unload(away.getUUID());
        pass.setPremium(away.getUUID(), true);
        report.check("오프라인 지급 — 접속 전엔 아직 안 받음", !FootstepManager.owns(away));
        pass.deliverGift(away);
        report.check("오프라인 지급 — 접속하면 받음(이미 산 사람 소급도 같은 길)", FootstepManager.owns(away));

        // ---- 튜토리얼: 끝날 때 잎을 맡긴 값으로 되돌리므로, 그동안 주면 사라진다
        TutorialRun run = TutorialRun.instance();
        Bot trainee = fresh(level, coins, 300, spot);
        UUID traineeId = trainee.getUUID();
        FootstepManager.unlock(trainee);
        pass.setPremium(traineeId, true);
        boolean started = run != null && run.start(trainee);
        pass.deliverGift(trainee);
        boolean heldDuring = coins.getCoins(traineeId) == 300;
        report.check("튜토리얼 중엔 미룸", started && heldDuring);

        if (started) {
            // 도중에 끊긴 뒤 다시 들어온 순간 — 아직 맡긴 것을 돌려받기 전
            run.forget(traineeId);
            pass.deliverGift(trainee);
            boolean heldRejoin = coins.getCoins(traineeId) == 300;
            run.onJoin(trainee);
            boolean restored = coins.getCoins(traineeId) == 300 && !run.hasStash(traineeId);
            pass.deliverGift(trainee);
            report.check("돌려받기 전에도 미룸 · 끝난 뒤 받은 잎이 사라지지 않음",
                    heldRejoin && restored && coins.getCoins(traineeId) == 300 + price);
        }

        return report.finish("시즌패스 구매 혜택");
    }
}
