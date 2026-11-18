package kr.servermod.dev;

import kr.servermod.gui.Sounds;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import kr.servermod.dev.SelfTest.Bot;
import kr.servermod.dev.SelfTest.Report;
import kr.servermod.name.NameStyleManager;
import kr.servermod.name.Title;
import kr.servermod.name.TitleCatalog;
import kr.servermod.cosmetic.WeaponSkin;
import kr.servermod.pvp.PvpSkins;
import kr.servermod.pvp.TrophyBlock;
import net.minecraft.world.InteractionHand;
import kr.servermod.pvp.FfaRooms;
import kr.servermod.pvp.PvpArena;
import kr.servermod.pvp.PvpManager;
import kr.servermod.pvp.PvpWindow;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.entity.FakePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /selftest pvp — 대결장(10-14). 가짜 플레이어 여럿을 접속 목록에 넣고 난투장 · 결투(내 장비 · 같은 장비) · 나가기 · 상점 ·
 * 맡긴 인벤토리 돌려주기를 본다. 창 모양은 미리보기({@code pvp})와 진짜 접속 시험({@code pvplive}).
 */
final class PvpTest {

    private PvpTest() {
    }

    static int run(CommandSourceStack source, PvpManager pvp, NameStyleManager styles) {

        Report report = new Report(source);
        ServerLevel level = pvp.level();

        if (level == null) {
            report.check("대결장 월드 있음", false);
            return report.finish("대결장");
        }

        // 대결장 둘레 청크
        for (int x = PvpArena.OX - 32; x <= PvpArena.OX + 32; x += 16) {
            for (int z = PvpArena.OZ - 32; z <= PvpArena.OZ + 64; z += 16) {
                level.getChunk(new BlockPos(x, PvpArena.FLOOR_Y, z));
            }
        }

        report.check("대결장을 지어 둠 — 가운데 표시 · 네 귀퉁이 금 블록 · 결투장 보이지 않는 천장",
                PvpArena.built(level)
                        && level.getBlockState(new BlockPos(PvpArena.OX + PvpArena.FFA_R, PvpArena.FLOOR_Y, PvpArena.OZ + PvpArena.FFA_R))
                        .is(Blocks.GOLD_BLOCK)
                        && !level.getBlockState(new BlockPos(PvpArena.OX, PvpArena.FLOOR_Y, PvpArena.OZ - PvpArena.FFA_R))
                        .is(Blocks.GOLD_BLOCK)
                        && level.getBlockState(BlockPos.containing(PvpArena.spot(0, true)).above(6)).is(Blocks.BARRIER));

        pvp.resetLimits();
        List<Bot> bots = new ArrayList<>();
        try {
            Bot a = bot(level, bots);
            Bot b = bot(level, bots);
            Vec3 out = PvpArena.outside();

            // ---- 밖 ----
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            hit(level, a, b, 4);
            report.check("대결장 밖에선 사람끼리 피해가 안 들어감", b.getHealth() == b.getMaxHealth());

            // ---- 난투 방(10-14 "방을 만들어 두고 사람이 들어오면 자동으로 시작") ----
            FfaRooms ffa = pvp.ffa();
            MinecraftServer server = level.getServer();
            Bot c3 = bot(level, bots);
            come(pvp, c3, out.add(2, 0, 0));

            report.check("방 만들기 — 4명 · 끝나면 시작 직전 자리로",
                    ffa.create(a, 4, false) == FfaRooms.Result.OK && ffa.roomOf(a.getUUID()) != null
                            && ffa.roomOf(a.getUUID()).capacity() == 4 && !ffa.roomOf(a.getUUID()).toSpawn(a.getUUID()));
            int roomId = ffa.roomOf(a.getUUID()).id();
            report.check("방에 있으면 또 못 만듦 · 없는 인원(3명 · 8명)은 거절",
                    ffa.create(a, 4, false) == FfaRooms.Result.IN_ROOM && ffa.create(b, 3, false) == FfaRooms.Result.BAD
                            && ffa.create(b, 8, false) == FfaRooms.Result.BAD);
            pvp.tick();
            report.check("혼자면 시작 안 함(모이는 중)", ffa.match() == null
                    && ffa.roomOf(a.getUUID()).msLeft(System.currentTimeMillis()) < 0);
            report.check("들어가기 → 2명이 되면 10초 세기 시작", ffa.join(b, roomId, false) == FfaRooms.Result.OK && tickAnd(pvp)
                    && ffa.match() == null && ffa.roomOf(a.getUUID()).msLeft(System.currentTimeMillis()) > 0);
            report.check("세 번째도 들어감 · 나갔다 다시 들어오기",
                    ffa.join(c3, roomId, false) == FfaRooms.Result.OK && ffa.leave(c3) && ffa.roomOf(c3.getUUID()) == null
                            && ffa.join(c3, roomId, false) == FfaRooms.Result.OK && ffa.roomOf(a.getUUID()).size() == 3);

            ffa.startNow(server, roomId, true);
            report.check("시작 — 방 사람 셋 다 난투장으로(방은 사라짐)",
                    ffa.match() != null && ffa.match().aliveCount() == 3 && ffa.rooms().isEmpty()
                            && PvpArena.inFfa(level, a.position()) && PvpArena.inFfa(level, b.position())
                            && PvpArena.inFfa(level, c3.position()));
            hit(level, a, b, 4);
            report.check("경기 중엔 서로 때릴 수 있음", b.getHealth() == b.getMaxHealth() - 4);

            b.getInventory().add(new ItemStack(Items.DIAMOND, 5));
            PvpManager.Stats aBefore = pvp.stats(a.getUUID());
            PvpManager.Stats bBefore = pvp.stats(b.getUUID());
            b.setHealth(2);
            hit(level, a, b, 10);
            PvpManager.Stats aAfter = pvp.stats(a.getUUID());
            report.check("쓰러지면 죽지 않고 시작 직전 자리로 · 들어올 때 체력 · 아이템 그대로 · 경기에서 빠짐",
                    b.isAlive() && b.getHealth() == b.getMaxHealth() && b.position().distanceTo(out.add(1, 0, 0)) < 0.01
                            && SelfTest.count(b, Items.DIAMOND) == 5 && !ffa.inMatch(b.getUUID())
                            && level.getEntitiesOfClass(ItemEntity.class, new AABB(BlockPos.containing(a.position())).inflate(20))
                            .isEmpty());
            report.check("쓰러뜨린 사람 PVP 코인 +" + PvpManager.FFA_KILL + " · 기록(K · D)",
                    aAfter.coins() == aBefore.coins() + PvpManager.FFA_KILL && aAfter.kills() == aBefore.kills() + 1
                            && pvp.stats(b.getUUID()).deaths() == bBefore.deaths() + 1);

            stand(b, PvpArena.ffaSpawn(1));
            hit(level, b, c3, 4);
            report.check("경기에서 빠진 사람은 난투장에 있어도 못 때림", c3.getHealth() == c3.getMaxHealth());
            stand(b, out.add(1, 0, 0));

            Vec3 center = PvpArena.ffaSpawn(0);
            Arrow ffaArrow = new Arrow(level, center.x, center.y + 0.1, center.z, new ItemStack(Items.ARROW), null);
            boolean ffaArrowIn = level.addFreshEntity(ffaArrow);
            c3.setHealth(2);
            hit(level, a, c3, 10);
            pvp.tick();
            report.check("마지막 한 사람 — 이김(+" + FfaRooms.LAST_BONUS + ") · 경기 끝 · 시작 직전 자리로",
                    ffa.match() == null && pvp.coins(a.getUUID()) == aAfter.coins() + PvpManager.FFA_KILL + FfaRooms.LAST_BONUS
                            && a.position().distanceTo(out) < 0.01);
            report.check("난투가 끝나면 난투장의 화살을 치움", ffaArrowIn && ffaArrow.isRemoved());

            // 돌아갈 곳은 사람마다(10-15) · 꽉 차도 10초 · 같은 사람 10분 제한
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            ffa.create(a, 2, false);
            int pairRoom = ffa.roomOf(a.getUUID()).id();
            ffa.join(b, pairRoom, true);
            pvp.tick();
            report.check("2명 방이 꽉 차도 바로 시작하지 않고 10초를 기다림 · 참가자가 고른 돌아갈 곳(스폰)",
                    ffa.match() == null && ffa.roomOf(a.getUUID()).msLeft(System.currentTimeMillis()) > 0
                            && ffa.roomOf(a.getUUID()).toSpawn(b.getUUID()) && !ffa.roomOf(a.getUUID()).toSpawn(a.getUUID()));
            ffa.startNow(server, pairRoom, false);
            hit(level, a, b, 4);
            report.check("시작 신호(3초) 전엔 피해가 안 들어감", b.getHealth() == b.getMaxHealth());
            ffa.skipCountdown();
            long coins = pvp.coins(a.getUUID());
            int kills = pvp.stats(a.getUUID()).kills();
            b.teleports.clear();
            b.setHealth(2);
            hit(level, a, b, 10);
            var spawn = server.overworld().getRespawnData();
            report.check("스폰으로 고른 참가자 — 쓰러지면 본 월드 스폰으로",
                    !b.teleports.isEmpty() && b.teleports.getLast().newLevel() == server.overworld()
                            && b.teleports.getLast().position().distanceTo(Vec3.atBottomCenterOf(spawn.pos())) < 0.01);
            report.check("같은 사람을 10분 안에 또 쓰러뜨리면 K 만 오르고 코인은 그대로(이긴 보너스만)",
                    pvp.stats(a.getUUID()).kills() == kills + 1 && tickAnd(pvp)
                            && pvp.coins(a.getUUID()) == coins + FfaRooms.LAST_BONUS);
            report.check("같은 방이라도 방장은 자기가 고른 대로(시작 직전 자리로)", a.position().distanceTo(out) < 0.01);

            // 금 블록 = 기권 — 싸운 지 5초 안이면 못 나감
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            ffa.create(a, 2, false);
            ffa.startNowAfter(server, b);
            hit(level, a, b, 1);
            stand(a, new Vec3(PvpArena.OX + PvpArena.FFA_R + 0.5, PvpArena.FLOOR_Y + 1, PvpArena.OZ - PvpArena.FFA_R + 0.5));
            for (int i = 0; i < PvpManager.EXIT_TICKS + 10; i++) {
                pvp.tick();
            }
            report.check("싸운 지 5초 안엔 금 블록에 서 있어도 안 나가짐", PvpArena.inFfa(level, a.position()) && ffa.inMatch(a.getUUID()));
            pvp.resetLimits();
            coins = pvp.coins(b.getUUID());
            for (int i = 0; i < PvpManager.EXIT_TICKS + 10; i++) {
                pvp.tick();
            }
            report.check("금 블록 위 3초 → 기권하고 시작 직전 자리로 · 남은 사람이 이김",
                    a.position().distanceTo(out) < 0.01 && ffa.match() == null
                            && pvp.coins(b.getUUID()) == coins + FfaRooms.LAST_BONUS);

            // 방장이 나가면 다음 사람이 방장, 다 나가면 방이 없어짐
            come(pvp, b, out.add(1, 0, 0));
            ffa.create(a, 4, false);
            ffa.join(b, ffa.roomOf(a.getUUID()).id(), false);
            ffa.leave(a);
            boolean passed = ffa.roomOf(b.getUUID()) != null && ffa.roomOf(b.getUUID()).ownerName().equals(b.getName().getString());
            ffa.leave(b);
            report.check("방장이 나가면 다음 사람이 방장 · 다 나가면 방이 없어짐", passed && ffa.rooms().isEmpty());

            // ---- 결투(내 장비) ----
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            // 결투가 끝나면 시작 전 체력으로 돌아가므로 앞 시험에서 맞은 만큼 채워 둔다
            a.setHealth(a.getMaxHealth());
            b.setHealth(b.getMaxHealth());
            a.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
            report.check("나 자신에게는 신청 못 함", pvp.challenge(a, a, PvpManager.MODE_OWN) == PvpManager.ChallengeResult.SELF);
            report.check("결투 신청 → 받은 쪽 목록에 (내 장비)",
                    pvp.challenge(a, b, PvpManager.MODE_OWN) == PvpManager.ChallengeResult.SENT
                            && pvp.incoming(b.getUUID()).size() == 1
                            && pvp.incoming(b.getUUID()).getFirst().mode() == PvpManager.MODE_OWN);
            report.check("같은 사람에게 또 신청은 거절",
                    pvp.challenge(a, b, PvpManager.MODE_OWN) == PvpManager.ChallengeResult.ALREADY);

            aBefore = pvp.stats(a.getUUID());
            bBefore = pvp.stats(b.getUUID());
            int aPass = kr.servermod.pass.SeasonPassManager.instance().points(a);
            int bPass = kr.servermod.pass.SeasonPassManager.instance().points(b);
            report.check("수락 → 결투 시작, 둘 다 결투장 안 · 신청은 치워짐",
                    pvp.accept(b, a.getUUID()) == PvpManager.AcceptResult.STARTED && pvp.duelOf(a.getUUID()) != null
                            && PvpArena.roomAt(level, a.position()) >= 0
                            && PvpArena.roomAt(level, a.position()) == PvpArena.roomAt(level, b.position())
                            && pvp.incoming(b.getUUID()).isEmpty());
            report.check("내 장비 — 들고 있던 것 그대로", a.getMainHandItem().is(Items.STONE_SWORD));
            hit(level, a, b, 4);
            report.check("시작 신호(3초) 전엔 피해가 안 들어감", b.getHealth() == b.getMaxHealth());
            PvpManager.Duel duel = pvp.duelOf(a.getUUID());
            pvp.skipCountdown(duel);
            hit(level, a, b, 4);
            report.check("시작 뒤엔 둘 사이 피해가 들어감", b.getHealth() == b.getMaxHealth() - 4);

            Bot c = bot(level, bots);
            stand(c, PvpArena.spot(duel.room(), true).add(0, 0, 2));
            hit(level, c, b, 4);
            report.check("결투 중인 사람은 다른 사람이 못 때림", b.getHealth() == b.getMaxHealth() - 4);

            // 내 장비 결투에서 버린 것 — 끝나면 못 들어가는 곳이라 버린 사람에게 돌려준다
            a.getInventory().clearContent();
            Vec3 floor = PvpArena.spot(duel.room(), true);
            ItemEntity dropped = new ItemEntity(level, floor.x, floor.y + 0.2, floor.z, new ItemStack(Items.APPLE, 2));
            dropped.setThrower(a);
            level.addFreshEntity(dropped);
            // 결투 중 쏜 화살 — 끝나면 방에 남지 않게 치운다(10-24 사용자 "결투장 끝나고 화살 남아있다")
            Arrow duelArrow = new Arrow(level, floor.x + 1, floor.y + 0.1, floor.z, new ItemStack(Items.ARROW), null);
            boolean duelArrowIn = level.addFreshEntity(duelArrow);

            b.setHealth(2);
            hit(level, a, b, 10);
            report.check("내 장비 결투에서 바닥에 버린 것은 끝나면 버린 사람에게 돌아옴",
                    SelfTest.count(a, Items.APPLE) == 2 && dropped.isRemoved());
            report.check("쓰러지면 결투 끝 — 이긴 쪽 +" + PvpManager.DUEL_WIN + " · 진 쪽 +" + PvpManager.DUEL_LOSE
                            + " · 승패 기록 · 둘 다 밖으로 · 체력 되돌림",
                    pvp.duelOf(a.getUUID()) == null && pvp.coins(a.getUUID()) == aBefore.coins() + PvpManager.DUEL_WIN
                            && pvp.coins(b.getUUID()) == bBefore.coins() + PvpManager.DUEL_LOSE
                            && pvp.stats(a.getUUID()).wins() == aBefore.wins() + 1
                            && pvp.stats(b.getUUID()).losses() == bBefore.losses() + 1
                            && !PvpArena.inside(level, a.position()) && !PvpArena.inside(level, b.position())
                            && b.isAlive() && b.getHealth() == b.getMaxHealth());
            report.check("결투에서 이긴 쪽만 시즌패스 +" + kr.servermod.pass.SeasonPass.DUEL_POINTS,
                    kr.servermod.pass.SeasonPassManager.instance().points(a) == aPass + kr.servermod.pass.SeasonPass.DUEL_POINTS
                            && kr.servermod.pass.SeasonPassManager.instance().points(b) == bPass);
            report.check("결투가 끝나면 방에 떨어진 화살을 치움", duelArrowIn && duelArrow.isRemoved());

            // ---- 결투(같은 장비) — 기권 ----
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            a.getInventory().clearContent();
            a.getInventory().setItem(5, new ItemStack(Items.DIAMOND_PICKAXE));
            a.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            // 손에 든 것 · 2x2 제작 칸은 인벤토리 밖 — 맡기기 전에 창을 닫아 인벤토리로 돌려 같이 맡긴다(10-15)
            a.containerMenu.setCarried(new ItemStack(Items.EMERALD, 3));
            a.inventoryMenu.getCraftSlots().setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
            pvp.challenge(a, b, PvpManager.MODE_KIT);
            pvp.accept(b, a.getUUID());
            duel = pvp.duelOf(a.getUUID());
            report.check("같은 장비 — 내 것은 맡기고(손에 든 것 · 제작 칸까지) 똑같은 장비(표식 있음)",
                    duel != null && duel.mode() == PvpManager.MODE_KIT && SelfTest.count(a, Items.DIAMOND_PICKAXE) == 0
                            && SelfTest.count(a, Items.EMERALD) == 0 && a.containerMenu.getCarried().isEmpty()
                            && a.inventoryMenu.getCraftSlots().isEmpty()
                            && SelfTest.count(a, Items.DIAMOND_SWORD) == 1 && PvpManager.isKit(a.getItemBySlot(EquipmentSlot.HEAD))
                            && a.getItemBySlot(EquipmentSlot.HEAD).is(Items.CHAINMAIL_HELMET)
                            && a.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty() && SelfTest.count(a, Items.SHIELD) == 0);

            // 결투 중에 들어온 진짜 물건(주운 것 등)은 끝날 때 지우지 않는다
            a.getInventory().add(new ItemStack(Items.BREAD, 4));
            stand(a, out);
            pvp.tick();
            report.check("결투장을 벗어나면 기권 — 결투 끝, 맡긴 것 그대로 돌려받음(자리 · 머리 · 손에 든 것 · 제작 칸 · 결투 중 주운 것)",
                    pvp.duelOf(a.getUUID()) == null && a.getInventory().getItem(5).is(Items.DIAMOND_PICKAXE)
                            && a.getItemBySlot(EquipmentSlot.HEAD).is(Items.GOLDEN_HELMET)
                            && SelfTest.count(a, Items.EMERALD) == 3 && SelfTest.count(a, Items.GOLD_INGOT) == 2
                            && SelfTest.count(a, Items.BREAD) == 4
                            && SelfTest.count(a, Items.DIAMOND_SWORD) == 0 && SelfTest.count(b, Items.DIAMOND_SWORD) == 0
                            && !PvpManager.isKit(b.getItemBySlot(EquipmentSlot.OFFHAND)));
            a.getInventory().clearContent();
            a.getInventory().setItem(5, new ItemStack(Items.DIAMOND_PICKAXE));

            // ---- 같은 장비 — 나가면 ----
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            pvp.challenge(a, b, PvpManager.MODE_KIT);
            pvp.accept(b, a.getUUID());
            long bWins = pvp.stats(b.getUUID()).wins();
            pvp.onLeave(a);
            report.check("결투 중 나가면 남은 쪽이 이기고, 나간 쪽 인벤토리는 나가기 전에 돌려줌",
                    pvp.duelOf(b.getUUID()) == null && pvp.stats(b.getUUID()).wins() == bWins + 1
                            && a.getInventory().getItem(5).is(Items.DIAMOND_PICKAXE)
                            && SelfTest.count(a, Items.DIAMOND_SWORD) == 0);
            pvp.onJoin(a);
            report.check("다시 들어오면 대결장 밖", !PvpArena.inside(level, a.position()));

            // ---- 서버가 꺼졌다 켜진 셈 — 맡긴 채로 다시 접속 ----
            pvp.stash(a);
            a.getInventory().add(PvpManagerKit.sword());
            report.check("맡긴 채 서버가 꺼지면 — 다음 접속 때 돌려받고 남은 지급 장비는 지움",
                    SelfTest.count(a, Items.DIAMOND_PICKAXE) == 0 && pvp.restore(a)
                            && a.getInventory().getItem(5).is(Items.DIAMOND_PICKAXE)
                            && SelfTest.count(a, Items.DIAMOND_SWORD) == 0);

            // ---- 결투장이 다 차면 ----
            Bot d = bot(level, bots);
            Bot e = bot(level, bots);
            Bot f = bot(level, bots);
            for (Bot each : List.of(a, b, c, d, e, f)) {
                come(pvp, each, out);
            }
            pvp.challenge(a, b, PvpManager.MODE_OWN);
            pvp.challenge(c, d, PvpManager.MODE_OWN);
            pvp.challenge(e, f, PvpManager.MODE_OWN);
            boolean two = pvp.accept(b, a.getUUID()) == PvpManager.AcceptResult.STARTED
                    && pvp.accept(d, c.getUUID()) == PvpManager.AcceptResult.STARTED;
            report.check("결투장 둘이 다 차면 셋째 수락은 \"다 차 있어요\"(신청은 남음)",
                    two && pvp.accept(f, e.getUUID()) == PvpManager.AcceptResult.FULL && pvp.incoming(f.getUUID()).size() == 1);
            report.check("결투 중엔 난투 방도 신청도 안 됨",
                    pvp.ffa().create(a, 4, false) == FfaRooms.Result.IN_DUEL
                            && pvp.challenge(a, e, PvpManager.MODE_OWN) == PvpManager.ChallengeResult.BUSY
                            && pvp.challenge(e, a, PvpManager.MODE_OWN) == PvpManager.ChallengeResult.THEY_BUSY);
            for (PvpManager.Duel each : pvp.duels()) {
                pvp.onLeave((ServerPlayer) level.getServer().getPlayerList().getPlayer(each.other(e.getUUID())));
            }
            report.check("결투가 다 끝나면 결투장이 빔", pvp.freeRoom() == 0 && pvp.duels().isEmpty());
            pvp.decline(f, e.getUUID());

            // ---- 상점 ----
            Title first = PvpManager.SHOP.getFirst().title();
            styles.revoke(a.getUUID(), first.id());
            long before = pvp.coins(a.getUUID());
            pvp.addCoins(a.getUUID(), "SelfTestBot", PvpManager.SHOP.getFirst().price() - before);
            report.check("PVP 코인 " + PvpManager.SHOP.getFirst().price() + "개로 " + first.text() + " 칭호 → 코인 0",
                    pvp.buy(a, 0) == PvpManager.BuyResult.BOUGHT && styles.owners(first.id()).contains(a.getUUID())
                            && pvp.coins(a.getUUID()) == 0);
            report.check("이미 가진 칭호 · 코인 모자람은 거절",
                    pvp.buy(a, 0) == PvpManager.BuyResult.OWNED && pvp.buy(a, 1) == PvpManager.BuyResult.NOT_ENOUGH
                            && pvp.buy(a, 99) == PvpManager.BuyResult.UNKNOWN);
            report.check("대결장 칭호는 잎으로는 못 삼(값 0 · 얻는 법만)",
                    TitleCatalog.PVP.stream().noneMatch(Title::purchasable));
            styles.revoke(a.getUUID(), first.id());

            // ---- 창 ----
            come(pvp, a, out);
            int session = PvpWindow.begin(a);
            PvpWindow.Payload payload = PvpWindow.payload(a, session, true, "", true);
            ByteBuf buf = Unpooled.buffer();
            PvpWindow.Payload.CODEC.encode(buf, payload);
            PvpWindow.Action action = new PvpWindow.Action(9, PvpWindow.Action.CHALLENGE, "Steve", PvpManager.MODE_KIT);
            ByteBuf actionBuf = Unpooled.buffer();
            PvpWindow.Action.CODEC.encode(actionBuf, action);
            report.check("창 내용(상점 " + payload.shop().size() + "칸 · 결투장 " + payload.freeRooms() + "곳) · 신호를 쓰고 읽어도 같다",
                    payload.shop().size() == PvpManager.SHOP.size() && payload.freeRooms() == PvpArena.ROOMS
                            && payload.equals(PvpWindow.Payload.CODEC.decode(buf))
                            && action.equals(PvpWindow.Action.CODEC.decode(actionBuf)));
            PvpWindow.handle(a, new PvpWindow.Action(session, PvpWindow.Action.CREATE, "", 2 * 10 + 1));
            PvpWindow.Payload made = PvpWindow.payload(a, session, false, "", true);
            report.check("창의 방 만들기(2명 · 스폰으로) → 목록에 내 방",
                    made.rooms().size() == 1 && made.rooms().getFirst().mine() && made.rooms().getFirst().capacity() == 2
                            && made.rooms().getFirst().toSpawn());
            PvpWindow.handle(a, new PvpWindow.Action(session, PvpWindow.Action.LEAVE, "", 0));
            report.check("창의 방 나가기 → 방이 없어짐", pvp.ffa().rooms().isEmpty());

            // ---- 창 단추 소리(10-22 베타 "결투장 탭에서 딸깍 두 번") — 다 되는 누름인데 서버 딸깍은 0번 ----
            Bot ga = new Bot(level, UUID.randomUUID(), "GuardA");
            Bot gb = new Bot(level, UUID.randomUUID(), "GuardB");
            for (Bot g : List.of(ga, gb)) {
                g.vulnerable = true;
                SelfTest.online(g, true);
                bots.add(g);
            }
            come(pvp, ga, out.add(0, 0, 2));
            come(pvp, gb, out.add(2, 0, 2));
            int sa = PvpWindow.begin(ga);
            int sb = PvpWindow.begin(gb);
            int clicksBefore = Sounds.blockedClicks();
            Sounds.duringAction(() -> PvpWindow.handle(ga, new PvpWindow.Action(sa, PvpWindow.Action.CHALLENGE, "GuardB", PvpManager.MODE_OWN)));
            int afterChallenge = status(gb, sb, "GuardA");
            Sounds.duringAction(() -> PvpWindow.handle(ga, new PvpWindow.Action(sa, PvpWindow.Action.CANCEL, "GuardB", 0)));
            int afterCancel = status(gb, sb, "GuardA");
            Sounds.duringAction(() -> PvpWindow.handle(ga, new PvpWindow.Action(sa, PvpWindow.Action.CHALLENGE, "GuardB", PvpManager.MODE_OWN)));
            Sounds.duringAction(() -> PvpWindow.handle(gb, new PvpWindow.Action(sb, PvpWindow.Action.DECLINE, "GuardA", 0)));
            int afterDecline = status(gb, sb, "GuardA");
            Sounds.duringAction(() -> PvpWindow.handle(ga, new PvpWindow.Action(sa, PvpWindow.Action.CREATE, "", 2 * 10 + 1)));
            boolean made2 = pvp.ffa().rooms().size() == 1;
            Sounds.duringAction(() -> PvpWindow.handle(ga, new PvpWindow.Action(sa, PvpWindow.Action.LEAVE, "", 0)));
            int clicks = Sounds.blockedClicks() - clicksBefore;
            report.check("창 단추가 실제로 됨: 신청 → 받는 쪽에 \"받은 신청\"(" + afterChallenge + ") · 거두기 → 없음(" + afterCancel
                            + ") · 거절 → 없음(" + afterDecline + ") · 방 만들기 · 나오기",
                    afterChallenge == PvpWindow.Entry.INCOMING && afterCancel == PvpWindow.Entry.FREE
                            && afterDecline == PvpWindow.Entry.FREE && made2 && pvp.ffa().rooms().isEmpty());
            report.check("그 다섯 가지 누름에 서버 딸깍 " + clicks + "번(0 이어야 — 클라이언트가 이미 딸깍)", clicks == 0);
            PvpWindow.forget(ga);
            PvpWindow.forget(gb);
            stand(a, PvpArena.ffaSpawn(0));
            pvp.onJoin(a);
            report.check("대결장 월드에 있다가 다시 접속하면 밖으로", !PvpArena.inside(level, a.position()));

            // ---- 대결장 월드(10-14 따로 된 월드로 옮김) ----
            come(pvp, a, out);
            come(pvp, b, out.add(1, 0, 0));
            pvp.ffa().create(a, 2, false);
            pvp.ffa().startNowAfter(level.getServer(), b);
            stand(a, PvpArena.outside().add(0, -70, 0));
            a.invulnerableTime = 0;
            a.hurtServer(level, level.damageSources().fellOutOfWorld(), 1000);
            report.check("담을 넘어 허공에 떨어져도 죽지 않고 들어오기 전 자리로",
                    a.isAlive() && a.getHealth() > 0 && a.position().distanceTo(out) < 0.01);

            BlockPos floorBlock = BlockPos.containing(PvpArena.ffaSpawn(0)).below();
            boolean breakDenied = !net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.invoker()
                    .beforeBlockBreak(level, a, floorBlock, level.getBlockState(floorBlock), null);
            a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
            boolean placeDenied = net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(a, level,
                    net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                            Vec3.atCenterOf(floorBlock), net.minecraft.core.Direction.UP, floorBlock, false))
                    == net.minecraft.world.InteractionResult.FAIL;
            a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
            boolean bucketDenied = net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(a, level,
                    net.minecraft.world.InteractionHand.MAIN_HAND) == net.minecraft.world.InteractionResult.FAIL;
            a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
            boolean bowAllowed = net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(a, level,
                    net.minecraft.world.InteractionHand.MAIN_HAND) != net.minecraft.world.InteractionResult.FAIL;
            a.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            report.check("대결장 월드 보호 — 부수기 · 놓기 · 양동이는 막고 활은 그대로",
                    breakDenied && placeDenied && bucketDenied && bowAllowed);

            skins(report, pvp, level, bots);

            // ---- 사람끼리 규칙 — 믹스인 ----
            stand(a, out);
            stand(b, out);
            report.check("믹스인 규칙: 대결장 월드 안이라도 경기 · 결투 밖에선 서로 못 때림(서버 PVP 규칙과 상관없이)",
                    Boolean.FALSE.equals(PvpManager.decide(a, b)) && Boolean.FALSE.equals(PvpManager.decide(b, a)));

            // 본 월드는 서버 PVP 규칙대로(0.9.2 — 대결장이 정하지 않음 = null 이면 바닐라가 gamerule pvp 를 본다)
            ServerLevel overworld = level.getServer().overworld();
            Bot mainA = new Bot(overworld, java.util.UUID.randomUUID());
            Bot mainB = new Bot(overworld, java.util.UUID.randomUUID());
            mainA.setPos(0.5, 200, 0.5);
            mainB.setPos(1.5, 200, 0.5);
            report.check("믹스인 규칙: 본 월드끼리는 정하지 않음(서버 PVP 규칙대로)",
                    PvpManager.decide(mainA, mainB) == null && PvpManager.decide(mainB, mainA) == null);
            report.check("믹스인 규칙: 한쪽이라도 대결장 월드면 대결장 규칙(못 때림)",
                    Boolean.FALSE.equals(PvpManager.decide(mainA, a)) && Boolean.FALSE.equals(PvpManager.decide(a, mainA)));

        } finally {
            for (Bot bot : bots) {
                SelfTest.online(bot, false);
            }
            pvp.resetLimits();
        }

        // 관리자 명령 이름(1.6.0 — 11-18 사용자 "대결장 → pvp, 다시짓기 → rebuild, 정보 → info, 코인 → coin")
        var root = source.getServer().getCommands().getDispatcher().getRoot();
        var pvpNode = root.getChild("pvp");
        var coinNode = pvpNode == null ? null : pvpNode.getChild("coin");
        report.check("관리자 명령 /pvp info · rebuild · coin <name> [amount], 옛 /대결장 은 없음",
                pvpNode != null && pvpNode.getChild("info") != null && pvpNode.getChild("rebuild") != null
                        && coinNode != null && coinNode.getChild("name") != null && coinNode.getChild("name").getChild("amount") != null
                        && root.getChild("대결장") == null);

        return report.finish("대결장");
    }

    /** 창에서 본 이 사람 줄의 상태(FREE · SENT · INCOMING …). 줄이 없으면 -1. */
    private static int status(Bot viewer, int session, String name) {
        return PvpWindow.payload(viewer, session, false, "", true).players().stream()
                .filter(entry -> entry.name().equals(name)).mapToInt(PvpWindow.Entry::status).findFirst().orElse(-1);
    }

    /**
     * 상점의 무기 겉모습 · 트로피(10-24): 사기(코인 빠짐 · 두 번은 안 됨 · 처음 산 건 결투에 바로) · 손에 든 무기에 입히기(맞는 종류만) ·
     * 벗기면 원래 아이템과 똑같음 · 결투에 쓰기 켜고 끄기 · 결투 지급 장비에 입혀짐 · 창 값 · 트로피 사기 · 부수면 그대로 나옴.
     */
    private static void skins(Report report, PvpManager pvp, ServerLevel level, List<Bot> bots) {

        PvpSkins skins = pvp.skins();
        Bot buyer = bot(level, bots);
        UUID id = buyer.getUUID();
        skins.resetForTest(id);
        pvp.addCoins(id, buyer.getName().getString(), 1000);
        int frostSword = PvpSkins.index(WeaponSkin.FROST, false);
        int lavaBow = PvpSkins.index(WeaponSkin.LAVA, true);
        int boneSword = PvpSkins.index(WeaponSkin.BONE, false);

        long before = pvp.coins(id);
        PvpSkins.Result first = skins.buy(buyer, frostSword);
        report.check("겉모습 사기: 서리 검 " + PvpSkins.PRICE + " 코인 빠짐 · 가짐 · 처음 산 검 겉모습은 결투에 바로 씀",
                first == PvpSkins.Result.OK && pvp.coins(id) == before - PvpSkins.PRICE && skins.owns(id, frostSword)
                        && skins.kit(id, false) == frostSword && skins.kit(id, true) == -1);
        report.check("같은 겉모습은 두 번 못 삼(코인 그대로)",
                skins.buy(buyer, frostSword) == PvpSkins.Result.OWNED && pvp.coins(id) == before - PvpSkins.PRICE);
        skins.buy(buyer, lavaBow);
        skins.buy(buyer, boneSword);
        report.check("활 겉모습은 따로 — 용암 활을 사면 활 결투 겉모습이 되고, 둘째 검 겉모습은 결투 겉모습을 안 바꿈",
                skins.kit(id, true) == lavaBow && skins.kit(id, false) == frostSword);

        buyer.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        boolean emptyRefused = skins.apply(buyer, frostSword) == PvpSkins.Result.WRONG_ITEM;
        buyer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        boolean bowOnSword = skins.apply(buyer, lavaBow) == PvpSkins.Result.WRONG_ITEM;
        boolean applied = skins.apply(buyer, frostSword) == PvpSkins.Result.OK
                && WeaponSkin.of(buyer.getMainHandItem()) == WeaponSkin.FROST;
        boolean notOwned = skins.apply(buyer, PvpSkins.index(WeaponSkin.CHERRY, false)) == PvpSkins.Result.NOT_OWNED;
        report.check("입히기: 빈손 · 검에 활 겉모습은 안 됨, 철 검에 서리 → 서리 겉모습, 안 산 벚꽃은 안 됨",
                emptyRefused && bowOnSword && applied && notOwned);

        PvpWindow.Payload shown = PvpWindow.payload(buyer, PvpWindow.begin(buyer), true, "", true);
        report.check("창 값: 가진 겉모습(서리 검 · 해골 검 · 용암 활) · 결투 겉모습 · 손에 든 것(검 · 서리)",
                shown.skinsOwned() == ((1 << frostSword) | (1 << lavaBow) | (1 << boneSword))
                        && shown.kitSword() == frostSword && shown.kitBow() == lavaBow
                        && shown.heldKind() == 1 && shown.heldSkin() == WeaponSkin.FROST.ordinal());
        // 새 칸이 신호로 그대로 오가는지 — 하나라도 어긋나면 대결장 창이 아예 안 열린다
        io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
        PvpWindow.Payload.CODEC.encode(wire, shown);
        report.check("창 신호를 보내고 받으면 그대로(겉모습 칸 포함)",
                PvpWindow.Payload.CODEC.decode(wire).equals(shown) && wire.readableBytes() == 0);
        wire.release();
        PvpWindow.forget(buyer);

        boolean stripped = PvpSkins.strip(buyer) == PvpSkins.Result.OK
                && ItemStack.isSameItemSameComponents(buyer.getMainHandItem(), new ItemStack(Items.IRON_SWORD));
        report.check("벗기기: 원래 철 검과 똑같아짐 · 또 벗기면 \"없음\"",
                stripped && PvpSkins.strip(buyer) == PvpSkins.Result.NOTHING);

        skins.toggleKit(buyer, frostSword);
        boolean off = skins.kit(id, false) == -1;
        skins.toggleKit(buyer, boneSword);
        boolean bone = skins.kit(id, false) == boneSword;
        ItemStack kitSword = skins.dressKit(id, new ItemStack(Items.DIAMOND_SWORD), false);
        ItemStack kitBow = skins.dressKit(id, new ItemStack(Items.BOW), true);
        report.check("결투에 쓰기: 다시 누르면 안 씀 · 해골 검으로 바꿈 · 지급 다이아 검은 해골 · 활은 용암",
                off && bone && WeaponSkin.of(kitSword) == WeaponSkin.BONE && WeaponSkin.of(kitBow) == WeaponSkin.LAVA);

        // 트로피 — 코인 2,000 → 금(400)
        pvp.addCoins(id, null, 2000);
        long coins = pvp.coins(id);
        buyer.getInventory().clearContent();
        boolean bought = skins.buyTrophy(buyer, TrophyBlock.Tier.GOLD.ordinal()) == PvpSkins.Result.OK
                && SelfTest.count(buyer, TrophyBlock.Tier.GOLD.item()) == 1
                && pvp.coins(id) == coins - TrophyBlock.Tier.GOLD.price();
        pvp.addCoins(id, null, -pvp.coins(id));
        boolean poor = skins.buyTrophy(buyer, TrophyBlock.Tier.BRONZE.ordinal()) == PvpSkins.Result.NOT_ENOUGH;
        report.check("트로피: 금 트로피 " + TrophyBlock.Tier.GOLD.price() + " 코인에 가방으로 · 코인이 없으면 못 삼", bought && poor);

        BlockPos spot = BlockPos.containing(PvpArena.outside()).above(3);
        level.setBlockAndUpdate(spot, TrophyBlock.Tier.SILVER.block().defaultBlockState()
                .setValue(TrophyBlock.FACING, net.minecraft.core.Direction.EAST));
        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(spot), level, spot, null);
        report.check("트로피 블록: 방향이 있고 부수면 은 트로피 하나가 그대로 나옴",
                level.getBlockState(spot).getValue(TrophyBlock.FACING) == net.minecraft.core.Direction.EAST
                        && drops.size() == 1 && drops.getFirst().is(TrophyBlock.Tier.SILVER.item()));
        level.setBlockAndUpdate(spot, Blocks.AIR.defaultBlockState());

        skins.resetForTest(id);
        buyer.getInventory().clearContent();
    }

    private static Bot bot(ServerLevel level, List<Bot> bots) {
        Bot bot = new Bot(level, UUID.randomUUID());
        bot.vulnerable = true;
        SelfTest.online(bot, true);
        bots.add(bot);
        return bot;
    }

    /** 틱 한 번 돌리고 true — 확인 식 안에서 쓰려고. */
    private static boolean tickAnd(PvpManager pvp) {
        pvp.tick();
        return true;
    }

    /** 대결장 "밖"에서 온 것처럼 — 그 자리에 세우고 들어오기 전 자리로 적는다(가짜 플레이어는 다른 월드로 실제로 안 간다). */
    private static void come(PvpManager pvp, Bot bot, Vec3 at) {
        stand(bot, at);
        pvp.remember(bot);
    }

    private static void stand(Bot bot, Vec3 at) {
        bot.setPos(at.x, at.y, at.z);
    }

    private static void hit(ServerLevel level, ServerPlayer attacker, ServerPlayer victim, float amount) {
        victim.invulnerableTime = 0;
        victim.hurtServer(level, level.damageSources().playerAttack(attacker), amount);
    }

    /** 지급 장비처럼 표식이 붙은 칼 — 새어 나간 것 지우기 시험용. */
    private static final class PvpManagerKit {

        static ItemStack sword() {
            ItemStack stack = new ItemStack(Items.DIAMOND_SWORD);
            net.minecraft.nbt.CompoundTag mark = new net.minecraft.nbt.CompoundTag();
            mark.putBoolean(kr.servermod.ServerMod.MOD_ID + "_pvp_kit", true);
            net.minecraft.world.item.component.CustomData.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, mark);
            return stack;
        }
    }

    /**
     * 진짜 접속 시험 {@code pvplive} 용 — 접속한 사람에게 PVP 코인 30개를 주고 대결장 관리인 창을 연다. 정품 인증 서버(진짜 서버)에서는
     * 하지 않는다. 결투 상대는 가짜 플레이어(접속 목록에 잠깐)로, 클라이언트가 신청하면 바로 받는다.
     */
    static int openForPlayers(CommandSourceStack source, PvpManager pvp, NameStyleManager styles) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();

        if (server.usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다(진짜 사람에게 코인을 주므로)", false);
            return report.finish("대결장 창 열기");
        }

        // 상대(가짜 플레이어)를 접속 목록에 넣으니 목록을 먼저 베껴 둔다
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {

            if (player instanceof FakePlayer) {
                continue;
            }

            styles.revoke(player.getUUID(), PvpManager.SHOP.getFirst().title().id());
            pvp.addCoins(player.getUUID(), player.getName().getString(),
                    PvpManager.SHOP.getFirst().price() - pvp.coins(player.getUUID()));
            // 같은 장비 결투 뒤 그대로 돌려받는지 볼 표식 — 에메랄드 3개(다른 에메랄드는 치운다)
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                if (player.getInventory().getItem(i).is(Items.EMERALD)) {
                    player.getInventory().setItem(i, ItemStack.EMPTY);
                }
            }
            player.getInventory().setItem(8, new ItemStack(Items.EMERALD, 3));

            // 결투 상대 — 대결장 월드의 가짜 플레이어. 신청이 오면 받고, 시작 3초 뒤 쓰러진다
            ServerLevel arena = pvp.level();
            Bot rival = new Bot(arena, UUID.randomUUID());
            rival.vulnerable = true;
            stand(rival, PvpArena.outside());
            SelfTest.online(rival, true);

            report.check(player.getName().getString() + " 에게 대결장 창 열기(PVP 코인 " + PvpManager.SHOP.getFirst().price() + ")",
                    PvpWindow.open(player));
            watch(pvp, player, rival, arena, new int[4]);
        }

        return report.finish("대결장 창 열기");
    }

    /**
     * 진짜 클라이언트 둘 시험(duoA · duoB, 10-15 사용자 "2개의 클라이언트를 동시에 굴리는 것도 방법") — 접속한 둘에게 다이아 검 ·
     * PVP 코인 0 · 꽉 찬 체력을 주고 대결장 창을 연다. 난투가 시작했다 끝나면 이긴 쪽 코인(쓰러뜨림 +2 · 마지막 +5)과 K/D 를 본다.
     */
    static int duoForPlayers(CommandSourceStack source, PvpManager pvp) {

        Report report = new Report(source);
        MinecraftServer server = source.getServer();

        if (server.usesAuthentication()) {
            report.check("정품 인증 서버에서는 하지 않는다", false);
            return report.finish("대결장 클라이언트 둘");
        }

        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (player instanceof FakePlayer) {
                continue;
            }
            pvp.addCoins(player.getUUID(), player.getName().getString(), -pvp.coins(player.getUUID()));
            player.getInventory().setItem(0, new ItemStack(Items.DIAMOND_SWORD));
            player.getInventory().setSelectedSlot(0);
            player.setHealth(player.getMaxHealth());
            players.add(player);
        }
        pvp.resetLimits();
        report.check("진짜 클라이언트 " + players.size() + "명 — 다이아 검 · 코인 0 · 창 열기",
                players.size() == 2 && players.stream().allMatch(PvpWindow::open));

        List<PvpManager.Stats> before = players.stream().map(each -> pvp.stats(each.getUUID())).toList();
        duoWatch(pvp, players, before, new int[2]);
        return report.finish("대결장 클라이언트 둘");
    }

    /** 1초마다 — 난투가 시작했다(state[1]) 끝나면 결과를 적는다. 3분이 넘으면 그만. */
    private static void duoWatch(PvpManager pvp, List<ServerPlayer> players, List<PvpManager.Stats> before, int[] state) {
        SelfTest.later(20, () -> {
            if (++state[0] > 180) {
                return;
            }
            if (pvp.ffa().match() != null) {
                state[1] = 1;
            } else if (state[1] == 1) {
                Report report = new Report(players.getFirst().level().getServer().createCommandSourceStack());
                StringBuilder line = new StringBuilder();
                int winners = 0;
                int losers = 0;
                for (int i = 0; i < players.size(); i++) {
                    PvpManager.Stats now = pvp.stats(players.get(i).getUUID());
                    long gained = now.coins() - before.get(i).coins();
                    int killed = now.kills() - before.get(i).kills();
                    int died = now.deaths() - before.get(i).deaths();
                    line.append(players.get(i).getName().getString()).append(" 코인 +").append(gained)
                            .append(" · K +").append(killed).append(" · D +").append(died)
                            .append(" · 체력 ").append((int) players.get(i).getHealth()).append("  ");
                    if (gained == PvpManager.FFA_KILL + FfaRooms.LAST_BONUS && killed == 1 && died == 0) {
                        winners++;
                    }
                    if (gained == 0 && killed == 0 && died == 1) {
                        losers++;
                    }
                }
                report.check("난투 끝 — 이긴 쪽 +" + (PvpManager.FFA_KILL + FfaRooms.LAST_BONUS) + "(쓰러뜨림 + 마지막) · 진 쪽 D +1: "
                        + line.toString().trim(), winners == 1 && losers == 1);
                report.finish("대결장 클라이언트 둘(끝난 뒤)");
                return;
            }
            duoWatch(pvp, players, before, state);
        });
    }

    /**
     * pvplive 서버 쪽 — 반 초마다: 상대에게 온 신청은 받고, 결투가 시작 신호 3초 뒤면 상대를 쓰러뜨리고, 사람이 대결장에서 나오면
     * 1초 뒤 창을 다시 연다. 4분이 지나거나 결투 뒤 창을 다시 열면 상대를 접속 목록에서 뺀다.
     *
     * @param state 0 지난 횟수 · 1 대결장 안이었는지 · 2 나온 뒤 기다린 횟수 · 3 결투를 끝냈는지
     */
    private static void watch(PvpManager pvp, ServerPlayer player, Bot rival, ServerLevel arena, int[] state) {

        SelfTest.later(10, () -> {

            if (player.hasDisconnected() || ++state[0] > 480) {
                SelfTest.online(rival, false);
                return;
            }

            // 그 사람이 난투 방을 만들면 상대가 들어간다(2명 방이면 꽉 차 바로 시작)
            FfaRooms.Room room = pvp.ffa().roomOf(player.getUUID());
            if (room != null && !room.has(rival.getUUID()) && !pvp.ffa().inMatch(rival.getUUID())) {
                pvp.ffa().join(rival, room.id(), false);
            }

            for (PvpManager.Challenge each : pvp.incoming(rival.getUUID())) {
                if (each.from().equals(player.getUUID())) {
                    pvp.accept(rival, player.getUUID());
                }
            }

            PvpManager.Duel duel = pvp.duelOf(player.getUUID());
            if (duel != null && duel.fighting(System.currentTimeMillis() - 3_000)) {
                rival.setHealth(1);
                hit(arena, player, rival, 10);
                state[3] = 1;
            }

            boolean inside = PvpArena.inWorld(player.level());
            if (inside) {
                state[1] = 1;
                state[2] = 0;
            } else if (state[1] == 1 && pvp.duelOf(player.getUUID()) == null && ++state[2] >= 2) {
                state[1] = 0;
                PvpWindow.open(player);
                if (state[3] == 1) {
                    SelfTest.later(20 * 10, () -> SelfTest.online(rival, false));
                    return;
                }
            }

            watch(pvp, player, rival, arena, state);
        });
    }
}
