package kr.servermod.story;

import com.mojang.math.Transformation;
import kr.servermod.ServerMod;
import kr.servermod.mixin.DisplayAccessor;
import kr.servermod.mixin.ItemDisplayAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 이야기 구조물 — 블록 대신 직접 만든 3D 모델로 세운다(11-11 사용자 "구조물을 직접 3D 같은 걸로 만들어서 표현", "빨간 깃발은 흔들리는 모션").
 * 장 파일 {@code "models": [{"world": "expedition", "pos": [x, y, z], "model": "sled", "yaw": 0, "scale": 1.1}]} — pos 는 바닥 가운데.
 * 모델은 {@code tools/story/models.py} 가 만든 {@code assets/log_servermod/items/story_<이름>.json}. 아이템 표시 엔티티라 부딪히지도
 * 눌리지도 않는다 — 살펴볼 자리 · 막힐 자리는 장 파일 소품에 {@code barrier}(안 보이는 블록)를 같은 칸에 둔다.
 *
 * <p>{@code "model": "flag"} 는 깃대 + 천 조각 {@link #CLOTH} 개. 천은 조각마다 깃대 쪽 끝을 이음매로 따로 돌려서, 물결이 깃대에서 끝으로
 * 흘러가듯 펄럭인다. 서버는 {@link #EVERY} 틱마다 다음 모양만 보내고 그 사이는 클라이언트가 부드럽게 잇는다.
 *
 * <p>표시 엔티티는 모델을 Y 축으로 180도 돌려 그린다(바닐라 {@code ItemDisplayRenderer}) — 오른쪽 회전에 같은 180도를 넣어 없앤다.
 * 그래서 모델의 +x 가 그대로 월드의 +x(yaw 0 일 때).
 */
final class StoryModels {

    static final String TAG = ServerMod.MOD_ID + "_story_model";
    private static final String TAG_AT = TAG + "_";

    /** 깃발 천 조각 수 · 조각 하나의 너비(모델 픽셀) · 천을 키우는 배수(모델 한 칸 = 이만큼). */
    static final int CLOTH = 6;
    private static final float CLOTH_PX = 3F;
    private static final float CLOTH_SCALE = 1.5F;
    /** 천 윗변의 높이(깃대 발치에서, 칸) · 깃대 세로 배수(모델 32px = 2칸 → 3.2칸). */
    private static final float CLOTH_TOP = 3.05F;
    private static final float POLE_STRETCH = 1.6F;
    /** 펄럭임 — 이만큼(틱)마다 다음 모양을 보낸다 · 한 번 물결치는 데 걸리는 시간(초). */
    private static final int EVERY = 4;
    private static final double WAVE_SECONDS = 1.7;

    private static final Quaternionf UNFLIP = new Quaternionf().rotateY((float) Math.PI);

    /** 펄럭이는 천 조각 → {yaw(도), scale, 몇 번째 조각}. 엔티티가 사라지면 뺀다. */
    private final Map<Display.ItemDisplay, float[]> cloths = new IdentityHashMap<>();

    /** 이 판에 그 장의 구조물을 맞춘다 — 청크가 열린 곳만, 수가 안 맞으면 지우고 다시 세운다. 세운 수를 돌려준다. */
    int keep(ServerLevel level, StoryChapter chapter) {
        return keep(level, chapter, false);
    }

    /** anyLevel = 판 월드가 아니어도 세운다(원본 땅 손보기 표시 {@link StoryEditMarkers}). */
    int keep(ServerLevel level, StoryChapter chapter, boolean anyLevel) {
        int standing = 0;
        List<StoryChapter.Model> models = chapter.models();
        for (int i = 0; i < models.size(); i++) {
            StoryChapter.Model model = models.get(i);
            if ((!anyLevel && !Expedition.matches(model.world(), level.dimension()))
                    || !level.isLoaded(BlockPos.containing(model.x(), model.y(), model.z()))) {
                continue;
            }
            String tag = TAG_AT + chapter.number() + "_" + i;
            List<Display.ItemDisplay> found = new ArrayList<>(level.getEntities(EntityTypeTest.forClass(Display.ItemDisplay.class),
                    d -> d.entityTags().contains(tag)));
            boolean flag = model.model().equals("flag");
            int wanted = flag ? 1 + CLOTH : 1;
            if (found.size() != wanted) {
                found.forEach(Display.ItemDisplay::discard);
                if (flag) {
                    flag(level, model, tag);
                } else {
                    spawn(level, model, tag, "story_" + model.model(), still(model.yaw(), model.scale(), 1F), 0);
                }
            } else if (flag) {
                // 다시 불러온 청크의 천 조각 — 어느 조각인지는 태그에
                for (Display.ItemDisplay piece : found) {
                    int part = part(piece);
                    if (part >= 0) {
                        cloths.putIfAbsent(piece, new float[]{model.yaw(), model.scale(), part});
                    }
                }
            }
            standing++;
        }
        return standing;
    }

    /** 매 틱 — 깃발 천을 펄럭인다. */
    void tick(int ticks) {
        if (cloths.isEmpty() || ticks % EVERY != 0) {
            return;
        }
        for (Iterator<Map.Entry<Display.ItemDisplay, float[]>> it = cloths.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Display.ItemDisplay, float[]> each = it.next();
            if (each.getKey().isRemoved()) {
                it.remove();
                continue;
            }
            float[] at = each.getValue();
            DisplayAccessor display = (DisplayAccessor) each.getKey();
            display.servermod$setTransformation(cloth(at[0], at[1], (int) at[2], ticks + EVERY));
            display.servermod$setInterpolationDuration(EVERY);
            display.servermod$setInterpolationDelay(0);
        }
    }

    private void flag(ServerLevel level, StoryChapter.Model model, String tag) {
        spawn(level, model, tag, "story_flag_pole", still(model.yaw(), model.scale(), POLE_STRETCH), 0);
        for (int part = 0; part < CLOTH; part++) {
            String look = part == CLOTH - 1 ? "story_flag_cloth_tip" : part == 2 ? "story_flag_cloth_star" : "story_flag_cloth";
            Display.ItemDisplay piece = spawn(level, model, tag, look, cloth(model.yaw(), model.scale(), part, 0), 9);
            piece.addTag(TAG_AT + "part_" + part);
            cloths.put(piece, new float[]{model.yaw(), model.scale(), part});
        }
    }

    private static int part(Display.ItemDisplay piece) {
        for (String tag : piece.entityTags()) {
            if (tag.startsWith(TAG_AT + "part_")) {
                return Integer.parseInt(tag.substring((TAG_AT + "part_").length()));
            }
        }
        return -1;
    }

    private static Display.ItemDisplay spawn(ServerLevel level, StoryChapter.Model model, String tag, String look, Transformation shape, int glow) {
        Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.COMMAND);
        // snap — 진짜 땅 높이에(눈 한 겹 위로 0.01 띄워 겹쳐 깜빡이지 않게)
        double y = model.snap() ? StoryWalk.groundY(level, model.x(), model.z(), model.y()) + 0.01 : model.y();
        display.setPos(model.x(), y, model.z());
        display.addTag(TAG);
        display.addTag(tag);
        ItemStack stack = new ItemStack(Items.STICK);
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ServerMod.MOD_ID, look));
        ((ItemDisplayAccessor) display).servermod$setItemStack(stack);
        DisplayAccessor accessor = (DisplayAccessor) display;
        accessor.servermod$setTransformation(shape);
        accessor.servermod$setViewRange(2.5F);
        if (glow > 0) {
            // 밤에도 깃발 빛깔이 보이게
            accessor.servermod$setBrightnessOverride(new Brightness(glow, 15));
        }
        level.addFreshEntity(display);
        return display;
    }

    /** 가만히 있는 모델 — 모델 바닥(y = 0)이 엔티티 자리에 오게 반 칸 올린다. stretch = 세로로만 더 늘리는 배수. */
    private static Transformation still(float yaw, float scale, float stretch) {
        return new Transformation(new Vector3f(0, 0.5F * scale * stretch, 0), new Quaternionf().rotateY((float) Math.toRadians(yaw)),
                new Vector3f(scale, scale * stretch, scale), UNFLIP);
    }

    /**
     * 천 조각 part 의 그때(ticks) 모양 — 앞 조각들이 꺾인 만큼 이어 붙인 자리에서, 제 각도로. 끝으로 갈수록 크게, 늦게 흔들린다.
     */
    static Transformation cloth(float yaw, float scale, int part, int ticks) {
        float size = CLOTH_SCALE * scale;
        float width = CLOTH_PX / 16F * size;
        Vector3f at = new Vector3f(0.05F * scale, 0, 0).rotateY((float) Math.toRadians(yaw));
        Quaternionf turn = new Quaternionf();
        for (int i = 0; i <= part; i++) {
            turn = new Quaternionf().rotateY((float) Math.toRadians(yaw) + bend(i, ticks));
            if (i < part) {
                at.add(turn.transform(new Vector3f(width, 0, 0)));
            }
        }
        // 천 모델은 세로 0 ~ 14px — 윗변이 CLOTH_TOP 에 오게
        at.y = CLOTH_TOP * scale - (14F / 16F - 0.5F) * size;
        return new Transformation(at, turn, new Vector3f(size, size, size), UNFLIP);
    }

    private static float bend(int part, int ticks) {
        double t = ticks / 20.0 * 2 * Math.PI / WAVE_SECONDS;
        double sway = 0.16 * Math.sin(t * 0.37);
        return (float) (sway + (0.10 + 0.075 * part) * Math.sin(t - 0.85 * part));
    }
}
