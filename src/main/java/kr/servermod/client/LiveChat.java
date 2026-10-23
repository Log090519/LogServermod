package kr.servermod.client;

import kr.servermod.gui.LiveCountdown;
import kr.servermod.mixin.ChatComponentAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;

/**
 * 채팅의 움직이는 시간 줄({@link LiveCountdown}). 받으면 채팅에 한 줄 넣고, 1초마다 그 줄을 같은 자리에서 새 시간으로 바꿔 쓴다
 * (줄이 들어온 시각은 그대로라 채팅이 사라지는 때도 그대로). 다 줄었거나, 채팅이 밀려 그 줄이 없어졌으면 그만둔다.
 */
final class LiveChat {

    private static final class Live {
        final LiveCountdown payload;
        final long receivedAt = System.currentTimeMillis();
        GuiMessage message;
        int shown = -1;

        Live(LiveCountdown payload) {
            this.payload = payload;
        }

        int left() {
            return (int) Math.max(0, payload.seconds() - (System.currentTimeMillis() - receivedAt) / 1000);
        }

        Component text() {
            int left = left();
            String body = left > 0 ? payload.text() + left / 60 + ":" + String.format("%02d", left % 60) : payload.done();
            return Component.literal(body).withStyle(Style.EMPTY.withColor(payload.color()));
        }
    }

    private static final List<Live> LIVE = new ArrayList<>();

    private LiveChat() {
    }

    static void register() {

        ClientPlayNetworking.registerGlobalReceiver(LiveCountdown.TYPE, (payload, context) -> {
            Minecraft minecraft = Minecraft.getInstance();
            Live live = new Live(payload);
            live.shown = live.left();
            minecraft.gui.hud.getChat().addServerSystemMessage(live.text());
            List<GuiMessage> all = ((ChatComponentAccessor) minecraft.gui.hud.getChat()).servermod$allMessages();
            if (!all.isEmpty()) {
                live.message = all.getFirst();
                LIVE.add(live);
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {

            if (LIVE.isEmpty()) {
                return;
            }

            ChatComponentAccessor chat = (ChatComponentAccessor) minecraft.gui.hud.getChat();
            List<GuiMessage> all = chat.servermod$allMessages();
            boolean changed = false;

            for (Live live : new ArrayList<>(LIVE)) {

                int left = live.left();
                if (left == live.shown) {
                    continue;
                }

                int index = indexOf(all, live.message);
                if (index < 0) {
                    LIVE.remove(live);
                    continue;
                }

                GuiMessage old = live.message;
                live.message = new GuiMessage(old.addedTime(), live.text(), old.signature(), old.source(), old.tag());
                live.shown = left;
                all.set(index, live.message);
                changed = true;

                if (left == 0) {
                    LIVE.remove(live);
                }
            }

            if (changed) {
                chat.servermod$refreshTrimmedMessages();
            }
        });

        // 서버를 나가면 지난 줄은 그만 바꾼다
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT
                .register((handler, client) -> LIVE.clear());
    }

    /** 같은 줄(같은 객체)의 자리 — 내용이 같은 다른 줄과 헷갈리지 않게. */
    private static int indexOf(List<GuiMessage> all, GuiMessage message) {
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i) == message) {
                return i;
            }
        }
        return -1;
    }
}
