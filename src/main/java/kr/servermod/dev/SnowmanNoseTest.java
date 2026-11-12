package kr.servermod.dev;

import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.event.SnowmanNose;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** /selftest snowman — 눈사람 당근 코({@link SnowmanNose}): 당근으로 달기 · 호박 쓴 눈사람엔 안 됨 · 가위로 빼기. */
final class SnowmanNoseTest {

    private SnowmanNoseTest() {
    }

    static int run(CommandSourceStack source) {
        Report report = new Report(source);
        ServerLevel level = source.getServer().overworld();
        Bot bot = new Bot(level);
        bot.snapTo(0.5, 200, 0.5, 0, 0);

        SnowGolem golem = EntityTypes.SNOW_GOLEM.create(level, EntitySpawnReason.COMMAND);
        golem.snapTo(1.5, 200, 0.5, 0, 0);
        golem.setNoAi(true);
        golem.setInvulnerable(true);
        level.addFreshEntity(golem);

        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARROT, 3));
        InteractionResult withPumpkin = click(bot, level, golem);
        report.check("호박을 쓴 눈사람엔 당근이 안 꽂힘(그냥 지나감)", withPumpkin == InteractionResult.PASS && !SnowmanNose.hasNose(golem)
                && bot.getMainHandItem().getCount() == 3);

        golem.setPumpkin(false);
        InteractionResult put = click(bot, level, golem);
        report.check("맨얼굴 눈사람에 당근 우클릭 → 코가 달리고 당근 하나 줆 · 먹지 않게 받아 줌", put == InteractionResult.SUCCESS
                && SnowmanNose.hasNose(golem) && bot.getMainHandItem().getCount() == 2);
        report.check("머리 칸의 것은 당근 코 모델", SnowmanNose.MODEL.equals(golem.getItemBySlot(EquipmentSlot.HEAD)
                .get(net.minecraft.core.component.DataComponents.ITEM_MODEL)));
        InteractionResult again = click(bot, level, golem);
        report.check("이미 코가 있으면 또 안 꽂힘", again == InteractionResult.PASS && bot.getMainHandItem().getCount() == 2);

        bot.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        InteractionResult pull = click(bot, level, golem);
        // 시험 자리(사람 없는 청크)에 갓 넣은 엔티티는 월드에서 찾아지지 않아서, 떨어뜨린 것을 바로 받아 본다
        ItemEntity drop = SnowmanNose.lastDrop;
        report.check("가위로 우클릭 → 코가 빠지고 보통 당근 하나가 떨어짐", pull == InteractionResult.SUCCESS && !SnowmanNose.hasNose(golem)
                && drop != null && drop.getItem().is(Items.CARROT) && drop.getItem().getCount() == 1
                && !SnowmanNose.MODEL.equals(drop.getItem().get(net.minecraft.core.component.DataComponents.ITEM_MODEL)));
        if (drop != null) {
            drop.discard();
        }
        golem.discard();
        return report.finish("눈사람 당근 코");
    }

    private static InteractionResult click(Bot bot, ServerLevel level, SnowGolem golem) {
        return UseEntityCallback.EVENT.invoker().interact(bot, level, InteractionHand.MAIN_HAND, golem, null);
    }
}
