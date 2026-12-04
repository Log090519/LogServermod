package kr.servermod.story;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 원정 이야기 한 장(10-27) — {@code log_servermod/story/chapter_NN.json} 하나. 사용자가 양식(docs/story/장_양식.md)으로 쓴
 * 이야기를 이 모양으로 옮긴다. 장 = 주민 · 장소 · 소품(놓아 둘 블록) · 단계(대사 → 목표 → 보상) · 끝 대사 · 끝 보상.
 * {@code "difficulty": false} 면 난이도가 없는 장(프롤로그, 10-29 사용자) — 창에 난이도 칸이 없고 늘 보통 세기.
 * {@code "land"} = 판 땅(없으면 설산 — {@link Expedition.Land}). 장 파일의 월드 "expedition" 은 어느 땅이든 "그 사람의 판 월드".
 * {@code "summary"} = 원정 창의 접고 펴는 줄거리(10-31 사용자 "나무위키처럼") — 문단은 빈 줄, {@code [닉네임]} 은 보는 사람 이름으로.
 */
public record StoryChapter(int number, String title, LocalDate opens, String startNpc, Map<String, Npc> npcs,
                           Map<String, Place> places, List<Prop> props, List<Step> steps, List<Line> endDialog,
                           Reward endReward, Warp camp, boolean difficulty, List<BreakRule> breaks, Expedition.Land land,
                           List<LeverPair> leverPairs, List<Bonus> bonuses, String summary, Watcher watcher,
                           List<StoryScene.Scene> endScenes, int nightClock, List<Model> models, List<Fill> fills,
                           Map<String, String> farewells) {

    /** 밤 고정 기본 시각(자정 · 보름달 주기의 첫날). */
    public static final int MIDNIGHT = 18000;
    /** 그믐(달 없음) 자정 — 달 모양은 overworld 시계가 192,000틱마다 한 바퀴(timeline/moon.json), 96,000틱이 그믐. 3장 「달 없는 밤」. */
    public static final int NEW_MOON_MIDNIGHT = 96000 + MIDNIGHT;

    /**
     * 늘 밤인 판인지 — 장 파일 {@code "night": true}(자정 18000) 또는 {@code "night": 시계 틱}(3장 그믐 114000, 12-03).
     * {@link #nightClock} 이 판 월드 시계를 멈춰 둘 값(0 = 밤 고정 아님).
     */
    public boolean night() {
        return nightClock > 0;
    }

    /** 보이는 이름 — 0장은 프롤로그(10-29 사용자: 오픈 뒤 첫 주 11-08 까지는 프롤로그만). */
    public static String label(int number) {
        return number == 0 ? "프롤로그" : number + "장";
    }

    public String label() {
        return label(number);
    }

    /** 장 파일에 camp 가 없을 때 — 설산 캠프(사용자가 고른 자리 바로 아래 기슭 남쪽, 10-28). */
    static final Warp DEFAULT_CAMP = new Warp(Expedition.KEY, -1690.5, 93, 1978.5, 180F, null, false, 0, false);

    /** 대사 한 줄. 화자가 비면 해설. */
    /**
     * 대사 한 줄. when = 이럴 때만 나오는 줄(없으면 늘) — "door_open": 말하는 주민 둘레 8칸에 열린 문이 있을 때.
     * "watcher" 는 조건이 아니라 표시 — 이 줄이 뜰 때 장의 {@link Watcher}(창밖에 잠깐 서 있는 사람)가 나타난다
     * (10-31 밤 사용자 — 박사 "문 닫게, 문!" 은 문을 안 닫고 왔을 때만).
     */
    public record Line(String speaker, String text, String when) {

        public Line(String speaker, String text) {
            this(speaker, text, null);
        }
    }

    /**
     * 데려다줄 자리 — 단계가 시작될 때(단계의 warp), 장에 들어올 때 · 쓰러졌을 때(장의 camp). "expedition" 이면 그 사람의 판 월드.
     * border(없으면 null) = 여기로 오면 판 월드 경계를 옮긴다 — 한 판 땅에 떨어진 두 곳(프롤로그: 얼음 바다 → 마을, 10-30 사용자)을 둘 때.
     * fade(ms, 장 파일 "fade", first 일 때만) = 옮기기 전에 화면이 어두워진다 — 도착해서는 그 단계의 장면이 밝히며 시작하면 된다(11-10).
     * stay(단계의 "warp" 대신 "spot") = 단계가 시작될 땐 옮기지 않고, 다시 들어오거나 쓰러졌을 때 데려다줄 자리로만 쓴다
     * (11-26 사용자 "계속 시선이 강제 변경되고, 특정 위치로 옮겨지는 문제" — 한겨울을 걸어서 따라가니 단계마다 옮길 일이 없다).
     */
    public record Warp(ResourceKey<Level> world, double x, double y, double z, float yaw, Border border, boolean first, int fade,
                       boolean stay) {
    }

    /** 월드 경계 — 가운데 · 크기(정사각형). */
    public record Border(double x, double z, double size) {
    }

    /**
     * role — "gate": 원정 창을 여는 주민(우클릭 = 원정 창 — 싱글/멀티 · 난이도 · 시작, 스토리 모드인데 목표면 이야기),
     * "exit": 판 안의 돌아가기 주민(이야기 목표가 아니면 우클릭 = 본 월드로 돌아가기 확인). 없으면 이야기 주민.
     * pitch = 고개 위아래(아래가 +). lookAtPlayer = 말 걸면 그 사람을 본다(10-31 밤 사용자 — 별지기 박사).
     * fromStep · toStep(장 파일 "from_step" · "to_step", 단계 번호 0부터, 없으면 -1) = 판 월드에서 이 단계 사이에만 서 있다 — 주민은
     * 따라 걷지 못해서, 한겨울이 자리마다 한 명씩 서고 앞 자리의 한겨울은 사라진다(1장).
     * skin(장 파일 "skin", 없으면 null) = 주민 대신 이 스킨을 입은 사람 모양으로 선다({@link StoryFigure}, 1.6.0 한겨울).
     */
    public record Npc(String id, String name, String profession, ResourceKey<Level> world, double x, double y, double z, float yaw,
                      String role, float pitch, boolean lookAtPlayer, int fromStep, int toStep, String skin, Walk walk) {

        public boolean gate() {
            return "gate".equals(role);
        }

        public boolean exit() {
            return "exit".equals(role);
        }

        public BlockPos blockPos() {
            return BlockPos.containing(x, y, z);
        }
    }

    /**
     * 걸어서 오는 주민(11-26 사용자 "한겨울이 직접 걸으면서 이동하고, 유저가 그걸 따라가는 식으로") — 주민 칸 {@code "walk"}.
     * 그 주민이 나올 단계가 되면 path 첫 점(앞 단계 자리)에 서서, 대사를 다 읽은 뒤 path 를 따라 걸어 주민 자리(pos)에 선다.
     * path 는 발 자리 [x, y, z] 들(tools/story/walk_path.py) — 걷는 동안 높이는 그 자리 땅에 맞춘다.
     * <ul>
     *   <li>speed = 한 틱에 가는 칸(기본 0.16, 사람 걷기 0.22) · lag(장 파일 "wait") = 사람이 이만큼 넘게 뒤처지면 서서 돌아본다(기본 8칸)</li>
     *   <li>behind = 앞장서지 않고 사람 뒤를 따라감 — 사람이 자기보다 도착 자리에 가까울 때만 걷는다(「조용히 들어가라. 뒤는 내가 보마.」)</li>
     *   <li>crouch = 웅크려 걷기(몰래 지나가기 능선)</li>
     * </ul>
     */
    public record Walk(List<Vec3> path, double speed, double lag, boolean behind, boolean crouch) {
    }

    public record Place(String id, String name, ResourceKey<Level> world, double x, double y, double z, double radius) {

        public boolean contains(ResourceKey<Level> level, Vec3 pos) {
            return Expedition.matches(world, level) && pos.distanceToSqr(x, y, z) <= radius * radius;
        }
    }

    /**
     * 장이 열려 있는 동안 늘 그 자리에 있어야 하는 블록(조사할 깃발 등). block 에 상태를 붙일 수 있다 — {@code campfire[lit=false]}.
     * 블록 종류만 지키므로 상태는 처음 놓을 때 한 번 쓰인다. 설산 원본 땅을 고치지 않고 판 월드에만 꾸밀 수 있다(1장 마지막 캠프).
     */
    public record Prop(ResourceKey<Level> world, BlockPos pos, String block) {
    }

    /** 직접 만든 3D 구조물({@link StoryModels}) — pos 는 바닥 가운데, yaw 는 도(위에서 봐 시계 반대 방향), model 은 story_ 뒤 이름 또는 "flag". */
    /**
     * snap(장 파일 "snap": true) = 세울 때 서버가 그 칸의 진짜 땅(눈 겹 · 반 블록 포함) 높이에 붙인다 — 발자국처럼 땅에 납작 붙어야 하는 것.
     * 땅 덤프에는 눈이 몇 겹인지가 없어 높이를 미리 적으면 떠 보였다(11-27 사용자 "발자국이 위에 떠있는 현상이 2개 있음").
     */
    public record Model(ResourceKey<Level> world, double x, double y, double z, String model, float yaw, float scale, boolean snap) {
    }

    /**
     * 목표 — type: talk(npc) · go(place) · deliver(item, count, npc) · kill(entity, count, place 선택) · inspect(pos 의 블록 우클릭 —
     * 그 자리에 선 갑옷 거치대도 된다. item 이 있으면 그걸 가지고 있어야 하고 쓴다 · 그 블록이 문이면 열린다) · read(item 의 창 열기 —
     * 지도 · 일기장). text 는 플레이어에게 보일 설명. also = inspect 에서 pos 와 같이 쳐 주는 자리(장작더미처럼 여러 칸인 것).
     * 2장(11-24): sneak(place — go 처럼 닿으면 끝, 가는 길에 단계의 sleepers 가 잠들어 있다) · none(목표 없음 — 대사 · 장면만 보이고
     * 단계의 back_to 로 되돌리거나 다음 단계로).
     * 5장(12-04): inspect_order(spots 를 order 의 차례로 누르기 — 맞게 누른 수가 count. 틀리면 눌린 곳이 base 로 돌아가고 wrong 대사,
     * 처음부터. pos 가 있으면 나침반이 거기를 가리킨다 — 정답 칸을 가리키지 않게).
     */
    public record Objective(String type, String text, String npc, String place, String item, String entity, int count,
                            ResourceKey<Level> world, BlockPos pos, Ask ask, List<BlockPos> also, List<Spot> spots,
                            List<Integer> order, List<Line> wrong) {
    }

    /**
     * inspect_all 목표의 한 곳(11-12 사용자 검토안 "짐 확인을 한 목표로") — at 의 아무 칸이나 누르면 본 것으로 치고 dialog 를 보여 준다.
     * 순서는 상관없고, 다 보면 다음 단계로. 본 곳은 진행의 count 에 비트로 남는다(그래서 32곳까지).
     * inspect_order 목표(12-04 5장 별돌)도 같은 칸을 쓴다 — 목표의 order 차례로 눌러야 하고, 틀리면 눌린 곳이 모두 base 로 돌아간다.
     */
    public record Spot(List<BlockPos> at, List<Line> dialog, String becomes, String base) {
    }

    /**
     * talk 목표의 묻기(10-31 사용자 — 소문 많은 어부 "한 번 시도해보는 것 어떤가?" [수락 / 거절]). 말 걸면 dialog 끝에 고르는 단추 둘.
     * 수락 = 목표를 함(다음 단계 대사), 거절 = refuse 대사 뒤 스토리 모드를 끝내고 그 장을 처음으로.
     * noGoto(장 파일 "no_goto", 없으면 -1) = 거절해도 끝내지 않고 그 단계로 간다(2장 갈림길 — "돌아간다"는 나쁜 결말 단계로).
     * waitSeconds(초, 장 파일 "wait")가 있으면 거절해도 끝내지 않고 그만큼 기다린다 — 그 안에 다시 말 걸어 수락하지 않으면 스토리 모드를 끝낸다(진행은 그대로,
     * 10-31 밤 사용자 썰매꾼 "알겠어, 기다릴게. 3분 안에는 와야 해.").
     */
    public record Ask(List<Line> dialog, String yes, String no, List<Line> refuse, int waitSeconds, int noGoto) {
    }

    public record ItemReward(String item, int count) {
    }

    public record Reward(long leaves, List<ItemReward> items, String title) {

        static final Reward NONE = new Reward(0, List.of(), null);

        boolean isEmpty() {
            return leaves == 0 && items.isEmpty() && title == null;
        }
    }

    /**
     * warp 가 있으면 대사 뒤에 그 자리로 보낸다 — 그 뒤 단계에서도 다른 월드에 가 있으면 이야기 주민이 다시 데려다준다.
     * clue(1~12, 없으면 0) = 이 단계에 닿으면 지도의 그 단서가 풀린다({@code clues.json}).
     * home = 본 월드(원정 기지)에서 하는 단계 — 스토리 모드로 바뀌어도 판 월드로 보내지 않는다. 판으로 가는 건 다음 단계의 warp(10-31 사용자 —
     * 시작하면 "어부와 대화하기" → 썰매꾼 → 얼음 바다).
     * spawn = 잡기 목표의 몹을 정해진 자리에 불러낸다 — 대사를 다 읽은 뒤부터 남은 수만큼.
     * scenes = 대사 사이사이의 장면(카메라 이동 · 어두워지기, {@link StoryScene}).
     */
    public record Step(List<Line> dialog, Objective objective, Reward reward, Warp warp, int clue, boolean home, Spawn spawn,
                       List<StoryScene.Scene> scenes, Flow flow) {

        /** 이 단계를 마치면 장 끝인지. */
        public boolean finish() {
            return flow.finish();
        }
    }

    /**
     * 단계의 흐름 · 무대(2장, 11-24 사용자 초안 — 갈림길 · 나쁜 결말 · 몰래 지나가기).
     * <ul>
     *   <li>finish(장 파일 "finish") = 이 단계를 마치면 장 끝(끝 대사 · 보상) — 뒤 단계(다른 갈래)는 건너뛴다</li>
     *   <li>backTo(장 파일 "back_to", 없으면 -1) = 목표 없는 단계(objective type "none")가 대사 · 장면을 다 보이면 그 단계로 되돌린다
     *       — 되돌린 단계는 대사 없이 목표만 다시(나쁜 결말 → 갈림길). backWarp(장 파일 "back_warp") = 되돌릴 때 데려다줄 자리</li>
     *   <li>blizzard(장 파일 "blizzard") = 이 단계 동안 눈보라(잡기 단계처럼 그 사람 화면에만)</li>
     *   <li>sleepers(장 파일 "sleepers") = sneak 목표의 잠든 몹 — 단계가 시작되면 그 자리에 세우고, 웅크리지 않고 가까이 오면 깨어난다</li>
     * </ul>
     */
    /**
     * retry(장 파일 "retry": true) = 되돌리기(back_to) 전에, 어두운 채로 「다시 시작하시겠습니까?」를 묻는다 — [다시 시작] 이면 back_to 로,
     * [그만두기] 면 그 단계로 되돌려 둔 채 원정에서 나간다(11-27 사용자 "배드 엔딩 이후, 페이드 아웃된 상태에서 다시 시작하겠냐는 걸 묻는 게 좋아보임").
     */
    /**
     * set(장 파일 "set": [{pos, block}], 12-04 5장) = 단계가 시작되면 판 월드의 칸을 바꾼다(금고 문이 열린다 등). 새 판에서 이어 할 때도
     * 지난 단계들의 set · 살펴보기 becomes 를 다시 놓는다 — {@code StoryManager#replay}.
     */
    public record Flow(boolean finish, int backTo, Warp backWarp, boolean blizzard, List<Sleeper> sleepers, Fall fall, boolean retry,
                       Volley volley, Eye eye, Collapse collapse, List<Cell> set, Timer timer, Glow glow) {

        static final Flow NONE = new Flow(false, -1, null, false, List.of(), null, false, null, null, null, List.of(), null, null);
    }

    /** 블록 한 칸 — 자리와 블록 글(소품과 같은 꼴, 예 "sea_lantern"). */
    public record Cell(BlockPos pos, String block) {
    }

    /**
     * 얼음 속의 눈(장 파일 단계 "eye" — 4장 「끊어진 다리」, 12-03). 이 단계 동안 area 장소 안에 있는 사람이 있으면 눈이 감겼다(closed 블록)
     * closedMin ~ closedMax 틱 뒤 warn 틱 동안 숨소리로 알리고 떠진다(open 블록) — openTicks 동안. 떠 있을 때 움직이면(잠깐의 틈 뒤)
     * reset 자리로 돌아간다. 대사를 읽는 동안은 보지 않는다 — {@code story/StoryEye}.
     */
    public record Eye(ResourceKey<Level> world, String area, List<Cell> open, List<Cell> closed, int openTicks, int closedMin, int closedMax,
                      int warnTicks, Warp reset) {
    }

    /**
     * 무너지는 굴(장 파일 단계 "collapse" — 4장 끝, 12-03). 단계가 시작되면 from ~ to 를 위층부터 block 으로 ticks 동안 메운다(먼지 ·
     * 우르릉 소리). 메울 칸에 사람이 있으면 safe 자리로 옮긴다. 판 월드 · 단계마다 한 번 — {@code story/StoryCollapse}.
     */
    public record Collapse(ResourceKey<Level> world, BlockPos from, BlockPos to, String block, int ticks, Warp safe) {
    }

    /**
     * 불화살 비(장 파일 단계 "volley" — 3장 「그믐」, 12-03). 단계가 시작되면 target 위로 불붙은 화살 count 개를 ticks 동안 나눠 쏟고,
     * 첫 화살이 닿을 즈음 ignite 의 모닥불을 켜고 burn 초 동안 그 둘레에 불꽃 · 연기를 피운다. 멀리서도 보이게 입자는 거리 제한 없이.
     * 판 월드에 한 번만(여럿이 같은 단계에 들어와도) — {@code story/StoryVolley}.
     */
    public record Volley(ResourceKey<Level> world, Vec3 target, int count, int ticks, int burn, List<BlockPos> ignite) {
    }

    /**
     * 떨어지기(장 파일 단계 "fall" — 2장 나쁜 결말, 11-26 사용자 "떨어질 때 엔티티가 불에 타는 소리와 함께 사망하되, 실제 플레이어는 죽지
     * 않도록"). 대사를 다 읽으면 pos 블록(묶인 자리 발판)이 빠져 그 사람이 정말로 떨어진다. ticks 동안 불에 타는 소리 · 맞는 흔들림만 나고
     * 피해는 들지 않으며, 끝에 죽는 소리 · 연기와 함께 단계의 "end" 장면(어두워지며 END)으로 넘어간다. 발판은 그 뒤에 다시 놓는다.
     * 11-27 사용자 "3인칭 시점으로 빠지는 걸 유지하되 유저를 닮은 엔티티 하나를 만들어 빠져 죽는 걸 연출" — 이제 진짜 사람은 발판 위에 투명하게 남고
     * 그 사람 스킨을 입힌 마네킹이 대신 떨어져 타다 쓰러진다. scenes(장 파일 "fall" 안의 "scene") = 그동안 보여 줄 카메라 장면(3인칭).
     */
    public record Fall(BlockPos pos, int ticks, List<StoryScene.Scene> scenes) {
    }

    /** 잠든 몹 한 마리 — 판 월드 자리 · 바라보는 쪽. */
    public record Sleeper(String entity, double x, double y, double z, float yaw) {
    }

    /**
     * 판 월드를 열 때 한 번 채우는 상자(장 파일 "fills") — from ~ to 를 block 으로(동굴 파기는 "air"). 원본 땅을 고치지 않고 판마다 깎거나 짓는다
     * (2장 동굴 · 용암 무대 — 서버에 땅을 다시 올리지 않게). 차례대로 채우니 뒤의 것이 앞의 것을 덮는다.
     * disc(장 파일 "disc": {center: [x, z], radius, inner}, 12-04 6장) = 상자 안에서 가운데로부터 거리가 inner ~ radius 인 칸만
     * (둥근 판 · 고리 · 좁아지는 봉우리 — 줄마다 상자 하나씩 적던 것을 한 줄로).
     */
    public record Fill(ResourceKey<Level> world, BlockPos from, BlockPos to, String block, Disc disc) {

        public Fill(ResourceKey<Level> world, BlockPos from, BlockPos to, String block) {
            this(world, from, to, block, null);
        }

        /** 이 칸이 채울 칸인지(상자 안이라고 보고 — 둥근 모양만 본다). */
        public boolean covers(int x, int z) {
            if (disc == null) {
                return true;
            }
            double d = Math.hypot(x - disc.x(), z - disc.z());
            return d >= disc.inner() && d <= disc.radius();
        }

        /** 채울 칸들(상자 안 · 둥근 모양). */
        public Iterable<BlockPos> cells() {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
                if (covers(pos.getX(), pos.getZ())) {
                    out.add(pos.immutable());
                }
            }
            return out;
        }
    }

    /** 둥근 채우기 — 가운데(x, z) · 바깥 반지름 · 안 반지름(0 = 꽉 찬 원판). */
    public record Disc(double x, double z, double radius, double inner) {
    }

    /**
     * 잡기 단계의 몹 — 자연 스폰은 밤에만이라 낮에 막히지 않게(1장). pos 둘레 radius 칸 안의 땅 위.
     * cave(장 파일 "cave": true, 4장 땅속 싸움) = 하늘 쪽 땅 위가 아니라 pos 높이 둘레의 바닥에(파낸 굴 안).
     */
    public record Spawn(String entity, BlockPos pos, int radius, String outfit, boolean cave, Boss boss) {

        public Spawn(String entity, BlockPos pos, int radius, String outfit, boolean cave) {
            this(entity, pos, radius, outfit, cave, null);
        }
    }

    /**
     * 우두머리(장 파일 싸움 "boss": {name, health}, 12-04 6장 「까마귀」) — 그 싸움에서 처음 불러낸 몹 하나가 우두머리가 된다.
     * 이름 · 체력 · 위쪽 체력 막대({@code story/StoryBoss}). 쓰러지면 그 판에서는 다시 안 나온다.
     */
    public record Boss(String name, double health) {
    }

    /**
     * 시간 안에(장 파일 단계 "timer": {seconds, fail, reset}, 12-04 6장 「불을 끈 사이」) — 대사를 다 읽은 때부터 seconds 초 안에
     * 목표를 못 하면 fail 대사를 보이고 reset 자리로 되돌려 다시 센다. 남은 초는 액션바에 — {@code story/StoryTimer}.
     */
    public record Timer(int seconds, List<Line> fail, Warp reset) {
    }

    /**
     * 빛기둥 · 오로라(장 파일 단계 "glow": {pos, ticks}, 12-04 6장 좋은 결말) — 단계가 시작되면 pos 에서 하늘로 빛 입자 기둥,
     * 하늘에 초록 · 푸른 빛 물결을 ticks 동안. 판 · 단계마다 한 번 — {@code story/StoryGlow}.
     */
    public record Glow(ResourceKey<Level> world, BlockPos pos, int ticks) {
    }

    /**
     * 스토리 모드에서 이 블록을 캐면 바닐라 드롭 대신 이 아이템(예: 항아리 → 등불 기름, 10-29 사용자).
     * pos 가 있으면 그 자리 블록만 아이템이 나오고, 같은 블록 다른 자리는 빈 채로 깨진다(10-31 밤 사용자 "등불 기름은 항아리 하나에만").
     */
    public record BreakRule(String block, String item, int count, BlockPos pos) {
    }

    /**
     * 두 레버를 window 틱 안에 서로 다른 사람이 당기면 door 가 열린다(프롤로그 화물칸 — 사용자 "멀티 전용: 레버 두 개를 동시에").
     * multi 면 혼자 판은 첫 레버 하나만 남기고 그것만 당기면 열린다(10-31 사용자). 자리는 판 월드("expedition").
     */
    public record LeverPair(List<BlockPos> levers, BlockPos door, boolean multi, int window) {
    }

    /** 우클릭하면 한 사람에 한 번 받는 덤(프롤로그 화물칸 상자 — 사용자 "레버 문 뒤: 잎 500"). id 로 받았는지 기억한다. */
    /**
     * 창밖에서 지켜보는 사람(11-01 사용자 — 프롤로그 「창문 너머」, 검은 두건) — {@code "watcher": {"world": "expedition",
     * "pos": [x, y, z], "yaw": 0, "pitch": 0, "seconds": 3}}. 대사 중 "watcher" 표시가 붙은 줄 앞에서 그 자리에 서고, 그 사람의 눈으로
     * 망원경을 들어 yaw · pitch 쪽을 seconds 초 본 뒤(장면) 그 줄부터 나온다. 문을 열거나 밖에 나오면 사라진다.
     */
    public record Watcher(ResourceKey<Level> world, double x, double y, double z, float yaw, float pitch, int seconds) {
    }

    public record Bonus(String id, BlockPos pos, Reward reward, String text) {
    }

    // =========================
    // 읽기
    // =========================

    /**
     * 마지막 인사(장 파일 "farewells": {주민 id: 한 줄}, 12-04 6장) — 이 장을 끝낸 사람이 할 이야기가 없을 때 그 주민에게 말 걸면 듣는다
     * (원정 기지의 어부 · 썰매꾼 · 한겨울).
     */
    private static Map<String, String> farewells(JsonObject json) {
        Map<String, String> out = new LinkedHashMap<>();
        if (json.has("farewells")) {
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("farewells").entrySet()) {
                out.put(e.getKey(), e.getValue().getAsString());
            }
        }
        return Map.copyOf(out);
    }

    /** 시험용 — 장 파일 글을 바로 읽는다(config 에 쓰지 않고). */
    public static StoryChapter parseForTest(String text) {
        return parse(com.google.gson.JsonParser.parseString(text).getAsJsonObject());
    }

    static StoryChapter parse(JsonObject json) {

        Map<String, Npc> npcs = new LinkedHashMap<>();
        for (JsonElement each : array(json, "npcs")) {
            JsonObject o = each.getAsJsonObject();
            double[] at = xyz(o.getAsJsonArray("pos"));
            npcs.put(o.get("id").getAsString(), new Npc(o.get("id").getAsString(), o.get("name").getAsString(),
                    str(o, "profession", "minecraft:cartographer"), world(str(o, "world", "overworld")), at[0], at[1], at[2],
                    o.has("yaw") ? o.get("yaw").getAsFloat() : 0F, str(o, "role", null),
                    o.has("pitch") ? o.get("pitch").getAsFloat() : 0F, o.has("look_at_player") && o.get("look_at_player").getAsBoolean(),
                    o.has("from_step") ? o.get("from_step").getAsInt() : -1, o.has("to_step") ? o.get("to_step").getAsInt() : -1,
                    str(o, "skin", null), walk(o.getAsJsonObject("walk"), at)));
        }

        Map<String, Place> places = new LinkedHashMap<>();
        for (JsonElement each : array(json, "places")) {
            JsonObject o = each.getAsJsonObject();
            double[] at = xyz(o.getAsJsonArray("pos"));
            places.put(o.get("id").getAsString(), new Place(o.get("id").getAsString(), str(o, "name", o.get("id").getAsString()),
                    world(str(o, "world", "overworld")), at[0], at[1], at[2], o.has("radius") ? o.get("radius").getAsDouble() : 5));
        }

        List<Prop> props = new ArrayList<>();
        for (JsonElement each : array(json, "props")) {
            JsonObject o = each.getAsJsonObject();
            props.add(new Prop(world(str(o, "world", "overworld")), pos(o.getAsJsonArray("pos")), o.get("block").getAsString()));
        }

        List<Model> models = new ArrayList<>();
        for (JsonElement each : array(json, "models")) {
            JsonObject o = each.getAsJsonObject();
            double[] at = xyz(o.getAsJsonArray("pos"));
            models.add(new Model(world(str(o, "world", "expedition")), at[0], at[1], at[2], o.get("model").getAsString(),
                    o.has("yaw") ? o.get("yaw").getAsFloat() : 0F, o.has("scale") ? o.get("scale").getAsFloat() : 1F,
                    o.has("snap") && o.get("snap").getAsBoolean()));
        }

        List<Step> steps = new ArrayList<>();
        for (JsonElement each : array(json, "steps")) {
            JsonObject o = each.getAsJsonObject();
            steps.add(new Step(lines(o, "dialog"), objective(o.getAsJsonObject("objective")), reward(o.getAsJsonObject("reward")),
                    o.has("warp") ? warp(o.getAsJsonObject("warp")) : spot(o.getAsJsonObject("spot")), o.has("clue") ? o.get("clue").getAsInt() : 0,
                    o.has("home") && o.get("home").getAsBoolean(), spawn(o.getAsJsonObject("spawn")), StoryScene.list(o, "scene"),
                    flow(o)));
        }

        List<BreakRule> breaks = new ArrayList<>();
        for (JsonElement each : array(json, "breaks")) {
            JsonObject o = each.getAsJsonObject();
            breaks.add(new BreakRule(o.get("block").getAsString(), o.get("item").getAsString(), o.has("count") ? o.get("count").getAsInt() : 1,
                    o.has("pos") ? pos(o.getAsJsonArray("pos")) : null));
        }

        List<LeverPair> leverPairs = new ArrayList<>();
        for (JsonElement each : array(json, "lever_pairs")) {
            JsonObject o = each.getAsJsonObject();
            List<BlockPos> levers = new ArrayList<>();
            for (JsonElement lever : o.getAsJsonArray("levers")) {
                levers.add(pos(lever.getAsJsonArray()));
            }
            leverPairs.add(new LeverPair(levers, pos(o.getAsJsonArray("door")), !o.has("multi") || o.get("multi").getAsBoolean(),
                    o.has("window") ? o.get("window").getAsInt() : 20));
        }

        List<Bonus> bonuses = new ArrayList<>();
        for (JsonElement each : array(json, "bonuses")) {
            JsonObject o = each.getAsJsonObject();
            bonuses.add(new Bonus(o.get("id").getAsString(), pos(o.getAsJsonArray("pos")), reward(o.getAsJsonObject("reward")),
                    str(o, "text", null)));
        }

        List<Fill> fills = new ArrayList<>();
        for (JsonElement each : array(json, "fills")) {
            JsonObject o = each.getAsJsonObject();
            Disc disc = null;
            if (o.has("disc")) {
                JsonObject d = o.getAsJsonObject("disc");
                JsonArray c = d.getAsJsonArray("center");
                disc = new Disc(c.get(0).getAsDouble(), c.get(1).getAsDouble(), d.get("radius").getAsDouble(),
                        d.has("inner") ? d.get("inner").getAsDouble() : 0);
            }
            fills.add(new Fill(world(str(o, "world", "expedition")), pos(o.getAsJsonArray("from")), pos(o.getAsJsonArray("to")),
                    o.get("block").getAsString(), disc));
        }

        return new StoryChapter(json.get("chapter").getAsInt(), json.get("title").getAsString(),
                LocalDate.parse(json.get("opens").getAsString()), json.get("start_npc").getAsString(), npcs, places, props, steps,
                lines(json, "end_dialog"), reward(json.getAsJsonObject("end_reward")),
                json.has("camp") ? warp(json.getAsJsonObject("camp")) : DEFAULT_CAMP,
                !json.has("difficulty") || json.get("difficulty").getAsBoolean(), breaks, land(json.getAsJsonObject("land")),
                leverPairs, bonuses, str(json, "summary", ""), watcher(json.getAsJsonObject("watcher")),
                StoryScene.list(json, "end_scene"), nightClock(json), models, List.copyOf(fills), farewells(json));
    }

    private static int nightClock(JsonObject json) {
        if (!json.has("night")) {
            return 0;
        }
        com.google.gson.JsonPrimitive night = json.getAsJsonPrimitive("night");
        if (night.isBoolean()) {
            return night.getAsBoolean() ? MIDNIGHT : 0;
        }
        return Math.max(0, night.getAsInt());
    }

    /**
     * {@code "land": {"template": "story0", "border": [x, z, 크기], "biome": "plains", "monsters": false}} — 없으면 설산(story1). monsters 기본 true.
     * {@code "monsters": "story"} 는 이야기 싸움 몹만(저절로 생기는 몬스터 없음 · 12-04 5장).
     * 옛 이름(prologue · expedition)을 쓴 장 파일(서버 config 에 고쳐 둔 것)도 새 이름으로 읽는다(11-22).
     */
    private static Expedition.Land land(JsonObject o) {
        if (o == null) {
            return Expedition.SNOW;
        }
        JsonArray border = o.getAsJsonArray("border");
        String biome = str(o, "biome", "plains");
        String template = o.get("template").getAsString();
        boolean storyOnly = o.has("monsters") && o.get("monsters").isJsonPrimitive() && o.get("monsters").getAsJsonPrimitive().isString()
                && o.get("monsters").getAsString().equals("story");
        return new Expedition.Land(Expedition.OLD_LANDS.getOrDefault(template, template), border.get(0).getAsDouble(), border.get(1).getAsDouble(),
                border.get(2).getAsDouble(), ResourceKey.create(Registries.BIOME, Identifier.parse(biome.contains(":") ? biome : "minecraft:" + biome)),
                storyOnly || !o.has("monsters") || o.get("monsters").getAsBoolean(), storyOnly);
    }

    private static Watcher watcher(JsonObject o) {
        if (o == null) {
            return null;
        }
        double[] at = xyz(o.getAsJsonArray("pos"));
        return new Watcher(world(str(o, "world", "expedition")), at[0], at[1], at[2], o.has("yaw") ? o.get("yaw").getAsFloat() : 0F,
                o.has("pitch") ? o.get("pitch").getAsFloat() : 0F, o.has("seconds") ? o.get("seconds").getAsInt() : 3);
    }

    private static Objective objective(JsonObject o) {
        List<BlockPos> also = new ArrayList<>();
        for (JsonElement each : array(o, "also")) {
            also.add(pos(each.getAsJsonArray()));
        }
        List<Spot> spots = new ArrayList<>();
        for (JsonElement each : array(o, "spots")) {
            JsonObject spot = each.getAsJsonObject();
            List<BlockPos> at = new ArrayList<>();
            at.add(pos(spot.getAsJsonArray("pos")));
            for (JsonElement more : array(spot, "also")) {
                at.add(pos(more.getAsJsonArray()));
            }
            spots.add(new Spot(at, lines(spot, "dialog"), str(spot, "becomes", null), str(spot, "base", null)));
        }
        List<Integer> order = new ArrayList<>();
        for (JsonElement each : array(o, "order")) {
            order.add(each.getAsInt());
        }
        return new Objective(o.get("type").getAsString(), str(o, "text", ""), str(o, "npc", null), str(o, "place", null),
                str(o, "item", null), str(o, "entity", null), o.has("count") ? o.get("count").getAsInt() : 1,
                world(str(o, "world", "overworld")), o.has("pos") ? pos(o.getAsJsonArray("pos")) : null, ask(o.getAsJsonObject("ask")), also, spots,
                order, lines(o, "wrong"));
    }

    private static Spawn spawn(JsonObject o) {
        JsonObject b = o == null ? null : o.getAsJsonObject("boss");
        return o == null ? null : new Spawn(o.get("entity").getAsString(), pos(o.getAsJsonArray("pos")),
                o.has("radius") ? o.get("radius").getAsInt() : 8, str(o, "outfit", null), o.has("cave") && o.get("cave").getAsBoolean(),
                b == null ? null : new Boss(str(b, "name", "우두머리"), b.has("health") ? b.get("health").getAsDouble() : 60));
    }

    private static Ask ask(JsonObject o) {
        if (o == null) {
            return null;
        }
        return new Ask(lines(o, "dialog"), str(o, "yes", "수락"), str(o, "no", "거절"), lines(o, "refuse"),
                o.has("wait") ? o.get("wait").getAsInt() : 0, o.has("no_goto") ? o.get("no_goto").getAsInt() : -1);
    }

    /** 주민 칸 "walk" — 끝 점이 주민 자리와 다르면 주민 자리를 덧붙인다. 없으면 null. */
    private static Walk walk(JsonObject o, double[] home) {
        if (o == null) {
            return null;
        }
        List<Vec3> path = new ArrayList<>();
        for (JsonElement each : o.getAsJsonArray("path")) {
            double[] p = xyz(each.getAsJsonArray());
            path.add(new Vec3(p[0], p[1], p[2]));
        }
        Vec3 end = new Vec3(home[0], home[1], home[2]);
        if (path.isEmpty() || path.getLast().distanceToSqr(end) > 0.01) {
            path.add(end);
        }
        return new Walk(List.copyOf(path), o.has("speed") ? o.get("speed").getAsDouble() : 0.16,
                o.has("wait") ? o.get("wait").getAsDouble() : 8, o.has("behind") && o.get("behind").getAsBoolean(),
                o.has("crouch") && o.get("crouch").getAsBoolean());
    }

    private static Flow flow(JsonObject o) {
        List<Sleeper> sleepers = new ArrayList<>();
        for (JsonElement each : array(o, "sleepers")) {
            JsonObject s = each.getAsJsonObject();
            double[] at = xyz(s.getAsJsonArray("pos"));
            sleepers.add(new Sleeper(s.get("entity").getAsString(), at[0], at[1], at[2], s.has("yaw") ? s.get("yaw").getAsFloat() : 0F));
        }
        boolean finish = o.has("finish") && o.get("finish").getAsBoolean();
        int backTo = o.has("back_to") ? o.get("back_to").getAsInt() : -1;
        boolean blizzard = o.has("blizzard") && o.get("blizzard").getAsBoolean();
        Warp backWarp = warp(o.getAsJsonObject("back_warp"));
        Fall fall = null;
        if (o.has("fall")) {
            JsonObject f = o.getAsJsonObject("fall");
            double[] at = xyz(f.getAsJsonArray("pos"));
            fall = new Fall(BlockPos.containing(at[0], at[1], at[2]), Math.max(1, (f.has("ms") ? f.get("ms").getAsInt() : 2500) / 50),
                    StoryScene.list(f, "scene"));
        }
        boolean retry = o.has("retry") && o.get("retry").getAsBoolean();
        Volley volley = null;
        if (o.has("volley")) {
            JsonObject v = o.getAsJsonObject("volley");
            double[] at = xyz(v.getAsJsonArray("target"));
            List<BlockPos> ignite = new ArrayList<>();
            for (JsonElement each : array(v, "ignite")) {
                ignite.add(pos(each.getAsJsonArray()));
            }
            volley = new Volley(world(str(v, "world", "expedition")), new Vec3(at[0], at[1], at[2]),
                    v.has("count") ? v.get("count").getAsInt() : 12, v.has("ticks") ? v.get("ticks").getAsInt() : 40,
                    v.has("burn") ? v.get("burn").getAsInt() : 20, List.copyOf(ignite));
        }
        Eye eye = null;
        if (o.has("eye")) {
            JsonObject e = o.getAsJsonObject("eye");
            JsonArray closed = e.getAsJsonArray("closed_ticks");
            eye = new Eye(world(str(e, "world", "expedition")), e.get("area").getAsString(), cells(e, "open"), cells(e, "closed"),
                    e.has("open_ticks") ? e.get("open_ticks").getAsInt() : 60,
                    closed == null ? 70 : closed.get(0).getAsInt(), closed == null ? 120 : closed.get(1).getAsInt(),
                    e.has("warn_ticks") ? e.get("warn_ticks").getAsInt() : 20, warp(e.getAsJsonObject("reset")));
        }
        Collapse collapse = null;
        if (o.has("collapse")) {
            JsonObject c = o.getAsJsonObject("collapse");
            collapse = new Collapse(world(str(c, "world", "expedition")), pos(c.getAsJsonArray("from")), pos(c.getAsJsonArray("to")),
                    str(c, "block", "cobblestone"), c.has("ticks") ? c.get("ticks").getAsInt() : 60, warp(c.getAsJsonObject("safe")));
        }
        List<Cell> set = cells(o, "set");
        Timer timer = null;
        if (o.has("timer")) {
            JsonObject t = o.getAsJsonObject("timer");
            timer = new Timer(t.has("seconds") ? t.get("seconds").getAsInt() : 20, lines(t, "fail"), warp(t.getAsJsonObject("reset")));
        }
        Glow glow = null;
        if (o.has("glow")) {
            JsonObject g = o.getAsJsonObject("glow");
            glow = new Glow(world(str(g, "world", "expedition")), pos(g.getAsJsonArray("pos")), g.has("ticks") ? g.get("ticks").getAsInt() : 600);
        }
        return !finish && backTo < 0 && !blizzard && sleepers.isEmpty() && backWarp == null && fall == null && !retry && volley == null
                && eye == null && collapse == null && set.isEmpty() && timer == null && glow == null
                ? Flow.NONE : new Flow(finish, backTo, backWarp, blizzard, List.copyOf(sleepers), fall, retry, volley, eye, collapse, set,
                timer, glow);
    }

    private static List<Cell> cells(JsonObject o, String key) {
        List<Cell> out = new ArrayList<>();
        for (JsonElement each : array(o, key)) {
            JsonObject c = each.getAsJsonObject();
            out.add(new Cell(pos(c.getAsJsonArray("pos")), c.get("block").getAsString()));
        }
        return List.copyOf(out);
    }

    private static Warp warp(JsonObject o) {
        if (o == null) {
            return null;
        }
        double[] at = xyz(o.getAsJsonArray("pos"));
        JsonArray b = o.getAsJsonArray("border");
        return new Warp(world(str(o, "world", "expedition")), at[0], at[1], at[2], o.has("yaw") ? o.get("yaw").getAsFloat() : 0F,
                b == null ? null : new Border(b.get(0).getAsDouble(), b.get(1).getAsDouble(), b.get(2).getAsDouble()),
                o.has("first") && o.get("first").getAsBoolean(), o.has("fade") ? Math.max(0, o.get("fade").getAsInt()) : 0, false);
    }

    /** 단계 "spot" — 옮기지 않는 자리(다시 들어오거나 쓰러졌을 때만). {@link Warp#stay()}. */
    private static Warp spot(JsonObject o) {
        Warp at = warp(o);
        return at == null ? null : new Warp(at.world(), at.x(), at.y(), at.z(), at.yaw(), at.border(), false, 0, true);
    }

    private static Reward reward(JsonObject o) {

        if (o == null) {
            return Reward.NONE;
        }

        List<ItemReward> items = new ArrayList<>();
        for (JsonElement each : array(o, "items")) {
            JsonObject item = each.getAsJsonObject();
            items.add(new ItemReward(item.get("item").getAsString(), item.has("count") ? item.get("count").getAsInt() : 1));
        }
        return new Reward(o.has("leaves") ? o.get("leaves").getAsLong() : 0, items, str(o, "title", null));
    }

    private static List<Line> lines(JsonObject o, String key) {
        List<Line> out = new ArrayList<>();
        for (JsonElement each : array(o, key)) {
            JsonArray pair = each.getAsJsonArray();
            out.add(new Line(pair.get(0).getAsString(), pair.get(1).getAsString(), pair.size() > 2 ? pair.get(2).getAsString() : null));
        }
        return out;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static String str(JsonObject o, String key, String fallback) {
        return o.has(key) ? o.get(key).getAsString() : fallback;
    }

    private static double[] xyz(JsonArray a) {
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }

    private static BlockPos pos(JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    /** "overworld" · "minecraft:overworld" · "log_servermod:sea" 처럼. "expedition" = 설산 원정 월드. */
    static ResourceKey<Level> world(String name) {
        if (name.equals("expedition")) {
            return Expedition.KEY;
        }
        Identifier id = Identifier.parse(name.contains(":") ? name : "minecraft:" + name);
        return ResourceKey.create(Registries.DIMENSION, id);
    }
}
