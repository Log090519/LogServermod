package kr.servermod.client;

import kr.servermod.pass.WinterWings;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * 개발용 — 날개가 실제로 어떻게 보이는지 사람 손 없이 찍어 본다.
 *
 * <p>{@code -Dservermod.wingsPreview=1} 로 켜면, 월드에 들어간 뒤 날개 넷을 차례로 달고 3인칭 뒷모습·앞모습
 * 스크린샷({@code screenshots/wings_<id>_back.png}, {@code _front.png})을 찍은 다음 게임을 끈다. 혼자 하는 월드라 서버가
 * 날개를 알려 주지 않으니 {@link WingsClient#of} 가 여기 값을 대신 쓴다. 이 값이 없으면(평소) 아무 일도 없다.
 */
final class WingsPreview {

    static final boolean ON = System.getProperty("servermod.wingsPreview") != null;

    private static final int TICKS_EACH = 40;

    /** 지금 모두에게 씌울 날개 id. 끝났으면 null. */
    static String current;

    private static int ticks;

    private WingsPreview() {
    }

    static void register() {

        if (!ON) {
            return;
        }

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {

            if (minecraft.player == null || minecraft.level == null) {
                return;
            }

            ticks++;

            // 날개마다 뒷모습 한 장, 앞모습 한 장. 시선은 수평으로 — 내려다보면 날개가 판 옆면만 보인다
            minecraft.player.setXRot(0);

            WinterWings[] all = WinterWings.values();
            int index = ticks / (2 * TICKS_EACH);

            if (index >= all.length) {
                current = null;
                minecraft.stop();
                return;
            }

            current = all[index].id();
            int within = ticks % (2 * TICKS_EACH);
            boolean back = within < TICKS_EACH;

            minecraft.options.setCameraType(back ? CameraType.THIRD_PERSON_BACK : CameraType.THIRD_PERSON_FRONT);

            if (within % TICKS_EACH == TICKS_EACH - 10) {
                grab(minecraft, "wings_" + current + (back ? "_back" : "_front") + ".png");
            }
        });
    }

    private static void grab(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1, message -> {
        });
    }
}
