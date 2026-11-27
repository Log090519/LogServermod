package kr.servermod.story;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.netty.buffer.ByteBuf;
import kr.servermod.ServerMod;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 이야기 장면(11-10 사용자 "카메라 이동이나 페이드인 · 페이드아웃으로 연출을 더") — 장 파일의 단계 {@code "scenes"} · 장 {@code "end_scenes"}.
 * 장면 = 컷 여러 개. 컷은 카메라가 from → to 로 움직이며(없으면 내 눈 그대로) 처음에 밝아지고(fade_in) 끝에 어두워진다(fade_out).
 * 모양은 클라이언트 {@code client/StorySceneScreen}, 카메라 자리는 {@code mixin/CameraSceneMixin}. 우리 모드가 없는 클라이언트 · 시험 봇에겐
 * 안 보내고 대사만 예전대로 나간다.
 *
 * <pre>
 * "scenes": [{
 *   "at": 0,            // 대사 몇 번째 줄 앞에서(0 = 맨 앞, "end" = 다 읽은 뒤)
 *   "bars": true,       // 카메라 컷 동안 위아래 검은 띠
 *   "hold": false,      // 끝난 뒤 어두운 채로 기다림(바로 다른 곳으로 옮길 때)
 *   "shots": [
 *     {"ms": 500, "fade_out": 500},
 *     {"from": [x, y, z], "to": [x, y, z], "look": [x, y, z], "look_to": [x, y, z], "ms": 6000,
 *      "fade_in": 900, "fade_out": 500, "zoom": [1, 0.85], "ease": "out", "color": "white", "title": "큰 글씨", "text": "작은 글씨"}
 *   ]
 * }]
 * </pre>
 * look 은 "player"(내 캐릭터를 따라 봄)도 된다. look 이 없으면 {@code "yaw": [처음, 끝]} · {@code "pitch": [처음, 끝]}.
 * 자리는 판 월드 좌표(원본 땅과 같다). 카메라는 그 사람 둘레에 불려 온 청크 안에 둘 것.
 */
public final class StoryScene {

    private StoryScene() {
    }

    public static final int LOOK_ANGLES = 0;
    public static final int LOOK_POINT = 1;
    public static final int LOOK_PLAYER = 2;

    public static final int EASE_LINEAR = 0;
    public static final int EASE_IN_OUT = 1;
    public static final int EASE_OUT = 2;
    public static final int EASE_IN = 3;

    /**
     * 컷의 color 에 붙는 표시 — 컷 내내 그 색으로 화면을 덮고 글씨는 그 위에(장 파일 "solid": true). 카메라 없이 「END」 같은 큰 글씨를
     * 어둠 위에 띄울 때(11-26 사용자 "강제로 시선을 이동시키는 … 그대로 냅두는 편이") — 컷 색은 아래 24비트.
     */
    public static final int SOLID = 0x01000000;

    private static final int MAX_SHOTS = 16;
    private static final int MAX_MS = 60_000;

    /**
     * 컷 하나. camera = 카메라를 옮기나(아니면 내 눈 그대로 — 어두워지기 · 하얗게 번쩍이기만). look: {@link #LOOK_ANGLES} 면 a = (yaw, pitch) 처음,
     * b = 끝. {@link #LOOK_POINT} 면 a → b 로 옮겨 가는 지점을 본다. {@link #LOOK_PLAYER} 는 내 캐릭터. color = 어두워질 때 색(0xRRGGBB).
     */
    public record Shot(boolean camera, double fx, double fy, double fz, double tx, double ty, double tz, int look,
                       double ax, double ay, double az, double bx, double by, double bz, int ms, int fadeIn, int fadeOut, int color,
                       float zoomFrom, float zoomTo, int ease, String title, String text) {
    }

    /**
     * at = 대사 몇 번째 줄 앞에서(줄 수보다 크면 다 읽은 뒤). sounds = 장면이 시작될 때 그 사람에게 들려줄 소리(서버가 낸다 — 클라이언트로는 안 보냄).
     * 11-27 사용자 "뒤에서 습격당할 때, 세게 때리는 소리가 필요해보임".
     */
    public record Scene(int at, boolean bars, boolean hold, List<Shot> shots, List<Sound> sounds) {

        public Scene(int at, boolean bars, boolean hold, List<Shot> shots) {
            this(at, bars, hold, shots, List.of());
        }
    }

    /** 장 파일 {@code "sounds": [{"id": "entity.player.attack.knockback", "pitch": 0.6, "volume": 1}]} — 이름에 ":" 없으면 minecraft. */
    public record Sound(String id, float volume, float pitch) {
    }

    /** 어둠에서 ms 동안 밝아진다 — 어두운 채로 옮긴 뒤(나쁜 결말에서 다시 시작, 11-27). */
    public static Scene fadeIn(int ms) {
        return new Scene(0, false, false, List.of(new Shot(false, 0, 0, 0, 0, 0, 0, LOOK_ANGLES, 0, 0, 0, 0, 0, 0,
                Math.clamp(ms, 1, MAX_MS), Math.clamp(ms, 1, MAX_MS), 0, 0x000000, 1F, 1F, EASE_LINEAR, "", "")));
    }

    /** 내 눈 그대로 ms 동안 어두워지고 그대로 기다린다 — 다른 곳으로 옮기기 직전에(warp 의 "fade"). */
    public static Scene fadeOut(int ms) {
        return new Scene(0, false, true, List.of(new Shot(false, 0, 0, 0, 0, 0, 0, LOOK_ANGLES, 0, 0, 0, 0, 0, 0,
                Math.clamp(ms, 1, MAX_MS), 0, Math.clamp(ms, 1, MAX_MS), 0x000000, 1F, 1F, EASE_LINEAR, "", "")));
    }

    /** 끝난 뒤 어두운 채로 기다리는 장면이 있나 — 있으면 바로 옮겨야 한다. */
    public static boolean holds(List<Scene> scenes) {
        return !scenes.isEmpty() && scenes.getLast().hold();
    }

    // =========================
    // 읽기
    // =========================

    /** parent 의 "scenes"(목록) 또는 "scene"(하나) — at 순서로. 없으면 빈 목록. */
    static List<Scene> list(JsonObject parent, String key) {
        List<Scene> out = new ArrayList<>();
        if (parent.has(key + "s")) {
            for (JsonElement each : parent.getAsJsonArray(key + "s")) {
                out.add(parse(each.getAsJsonObject()));
            }
        } else if (parent.has(key)) {
            out.add(parse(parent.getAsJsonObject(key)));
        }
        out.sort(Comparator.comparingInt(Scene::at));
        return List.copyOf(out);
    }

    private static Scene parse(JsonObject o) {
        int at = 0;
        if (o.has("at")) {
            JsonElement value = o.get("at");
            at = value.getAsJsonPrimitive().isString() ? Integer.MAX_VALUE : Math.max(0, value.getAsInt());
        }
        List<Shot> shots = new ArrayList<>();
        for (JsonElement each : o.getAsJsonArray("shots")) {
            if (shots.size() < MAX_SHOTS) {
                shots.add(shot(each.getAsJsonObject()));
            }
        }
        if (shots.isEmpty()) {
            throw new IllegalArgumentException("장면에 컷(shots)이 없음");
        }
        List<Sound> sounds = new ArrayList<>();
        if (o.has("sounds")) {
            for (JsonElement each : o.getAsJsonArray("sounds")) {
                JsonObject s = each.getAsJsonObject();
                sounds.add(new Sound(s.get("id").getAsString(), s.has("volume") ? s.get("volume").getAsFloat() : 1F,
                        s.has("pitch") ? s.get("pitch").getAsFloat() : 1F));
            }
        }
        return new Scene(at, !o.has("bars") || o.get("bars").getAsBoolean(), o.has("hold") && o.get("hold").getAsBoolean(), List.copyOf(shots),
                List.copyOf(sounds));
    }

    private static Shot shot(JsonObject o) {
        boolean camera = o.has("from");
        double[] from = camera ? xyz(o.getAsJsonArray("from")) : new double[3];
        double[] to = o.has("to") ? xyz(o.getAsJsonArray("to")) : from;
        int look = LOOK_ANGLES;
        double[] a = new double[3];
        double[] b = new double[3];
        if (o.has("look") && o.get("look").isJsonArray()) {
            look = LOOK_POINT;
            a = xyz(o.getAsJsonArray("look"));
            b = o.has("look_to") ? xyz(o.getAsJsonArray("look_to")) : a;
        } else if (o.has("look")) {
            look = LOOK_PLAYER;
        } else {
            double[] yaw = pair(o, "yaw", 0);
            double[] pitch = pair(o, "pitch", 0);
            a = new double[]{yaw[0], pitch[0], 0};
            b = new double[]{yaw[1], pitch[1], 0};
        }
        double[] zoom = pair(o, "zoom", 1);
        String ease = o.has("ease") ? o.get("ease").getAsString() : "linear";
        String color = o.has("color") ? o.get("color").getAsString() : "black";
        return new Shot(camera, from[0], from[1], from[2], to[0], to[1], to[2], look, a[0], a[1], a[2], b[0], b[1], b[2],
                Math.clamp(o.has("ms") ? o.get("ms").getAsInt() : 3000, 1, MAX_MS), ms(o, "fade_in"), ms(o, "fade_out"),
                switch (color) {
                    case "white" -> 0xFFFFFF;
                    case "black" -> 0x000000;
                    default -> Integer.parseInt(color.replace("#", ""), 16) & 0xFFFFFF;
                } | (o.has("solid") && o.get("solid").getAsBoolean() ? SOLID : 0),
                (float) Math.clamp(zoom[0], 0.05, 2.0), (float) Math.clamp(zoom[1], 0.05, 2.0),
                switch (ease) {
                    case "inout" -> EASE_IN_OUT;
                    case "out" -> EASE_OUT;
                    case "in" -> EASE_IN;
                    default -> EASE_LINEAR;
                },
                o.has("title") ? o.get("title").getAsString() : "", o.has("text") ? o.get("text").getAsString() : "");
    }

    private static int ms(JsonObject o, String key) {
        return o.has(key) ? Math.clamp(o.get(key).getAsInt(), 0, MAX_MS) : 0;
    }

    /** 숫자 하나면 처음 = 끝, 둘이면 [처음, 끝]. */
    private static double[] pair(JsonObject o, String key, double fallback) {
        if (!o.has(key)) {
            return new double[]{fallback, fallback};
        }
        if (o.get(key).isJsonArray()) {
            JsonArray array = o.getAsJsonArray(key);
            return new double[]{array.get(0).getAsDouble(), array.get(array.size() - 1).getAsDouble()};
        }
        return new double[]{o.get(key).getAsDouble(), o.get(key).getAsDouble()};
    }

    private static double[] xyz(JsonArray a) {
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    // =========================
    // 보내기
    // =========================

    /** 서버 → 클라이언트: 이 장면을 보여 주고 끝나면(Esc 로 건너뛰어도) {@link StoryDialog.Done}(token, 0 = 없음). */
    public record Payload(Scene scene, int token) implements CustomPacketPayload {

        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, "story_scene"));

        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of((buf, payload) -> payload.write(buf), Payload::read);

        private void write(ByteBuf buf) {
            buf.writeBoolean(scene.bars());
            buf.writeBoolean(scene.hold());
            ByteBufCodecs.VAR_INT.encode(buf, token);
            ByteBufCodecs.VAR_INT.encode(buf, scene.shots().size());
            for (Shot s : scene.shots()) {
                buf.writeBoolean(s.camera());
                for (double each : new double[]{s.fx(), s.fy(), s.fz(), s.tx(), s.ty(), s.tz(), s.ax(), s.ay(), s.az(), s.bx(), s.by(), s.bz()}) {
                    buf.writeDouble(each);
                }
                buf.writeByte(s.look());
                ByteBufCodecs.VAR_INT.encode(buf, s.ms());
                ByteBufCodecs.VAR_INT.encode(buf, s.fadeIn());
                ByteBufCodecs.VAR_INT.encode(buf, s.fadeOut());
                buf.writeInt(s.color());
                buf.writeFloat(s.zoomFrom());
                buf.writeFloat(s.zoomTo());
                buf.writeByte(s.ease());
                ByteBufCodecs.STRING_UTF8.encode(buf, s.title());
                ByteBufCodecs.STRING_UTF8.encode(buf, s.text());
            }
        }

        private static Payload read(ByteBuf buf) {
            boolean bars = buf.readBoolean();
            boolean hold = buf.readBoolean();
            int token = ByteBufCodecs.VAR_INT.decode(buf);
            int count = ByteBufCodecs.VAR_INT.decode(buf);
            List<Shot> shots = new ArrayList<>(Math.min(count, MAX_SHOTS));
            for (int i = 0; i < count; i++) {
                boolean camera = buf.readBoolean();
                double[] d = new double[12];
                for (int k = 0; k < d.length; k++) {
                    d[k] = buf.readDouble();
                }
                int look = buf.readByte();
                int ms = ByteBufCodecs.VAR_INT.decode(buf);
                int fadeIn = ByteBufCodecs.VAR_INT.decode(buf);
                int fadeOut = ByteBufCodecs.VAR_INT.decode(buf);
                int color = buf.readInt();
                float zoomFrom = buf.readFloat();
                float zoomTo = buf.readFloat();
                int ease = buf.readByte();
                String title = ByteBufCodecs.STRING_UTF8.decode(buf);
                String text = ByteBufCodecs.STRING_UTF8.decode(buf);
                shots.add(new Shot(camera, d[0], d[1], d[2], d[3], d[4], d[5], look, d[6], d[7], d[8], d[9], d[10], d[11],
                        Math.clamp(ms, 1, MAX_MS), fadeIn, fadeOut, color, zoomFrom, zoomTo, ease, title, text));
            }
            return new Payload(new Scene(0, bars, hold, shots), token);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
