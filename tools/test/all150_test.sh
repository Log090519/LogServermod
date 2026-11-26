#!/usr/bin/env bash
# 1.5.0 전부 직접 해 보기(11-13 사용자 "1장 시험처럼 테스트 환경을") — 개발 서버를 띄우고 개발 게임이 접속한다.
# 1.5.0 묶음 + 1장을 합친 갈래 test/1.5.0-all 의 폴더(ServerMod-test150)에서 돈다. 바탕화면 「1.5.0 시험」.
# 1장 시험(tools/story/chapter1_test.sh)과 같은 틀 — 다른 점: 진행을 지우지 않고 로비에서 자유롭게, 이름을 LogTester 로 고정해
# 다음에 켜도 진행이 이어진다(처음 한 번만 환영 튜토리얼). 들어오면 관리자 · 시즌패스 유료 줄 · 잎 · 원정 조건을 준다.
# 사람이 게임 창을 닫으면 서버도 끈다. 서버는 잠깐 오프라인 접속을 받게 바꾸고, 켜지자마자 파일은 되돌린다.
# run 폴더는 ServerMod\run 과 같은 곳이다 — 「1장 시험」 · 자체 시험과 동시에 돌리지 말 것.
ROOT=/c/Users/PC/IdeaProjects/ServerMod-test150
NAME=LogTester
S=$ROOT/run/testlogs
mkdir -p "$S"
cd "$ROOT" || { echo "시험 폴더가 없습니다 — Claude 에게 알려 주세요."; sleep 10; exit 1; }

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' run/server.properties
}
trap restore EXIT

echo "1.5.0 시험 — 개발 서버를 켜는 중(1~3분, 처음엔 더 걸립니다). 이 창은 닫지 마세요. 게임 창을 닫으면 저절로 끝납니다."
sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' run/server.properties

: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 200); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
restore
if ! grep -q "Done (" run.log; then
  echo "서버가 안 켜졌습니다 — Claude 에게 알려 주세요."
  cp run.log "$S/all150_server.log"
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  rm -f cmds.txt run.log
  sleep 10
  exit 1
fi
echo "서버 켜짐 — 게임을 켜는 중"

(./gradlew runClient --args="--quickPlayMultiplayer localhost:25565 --username $NAME" > "$S/all150_client.log" 2>&1 &)
for i in $(seq 1 150); do grep -q "joined the game" run.log && break; grep -q "BUILD FAILED" "$S/all150_client.log" && break; sleep 2; done
sleep 4
# 시험 준비 — 관리자 · 시즌패스 유료 줄 · 잎 · 원정을 떠날 조건(다이아몬드 갑옷 도전 과제) · 귀환 주문서(월드 이동에 필요)
{
  echo "op $NAME"
  echo "시즌패스 지급 $NAME"
  echo "coin add $NAME 300000"
  echo "advancement grant $NAME only minecraft:story/shiny_gear"
  echo "give $NAME log_servermod:return_scroll 3"
} >> cmds.txt
cat <<'TIP'

들어왔습니다 — 관리자 권한 · 시즌패스 유료 줄 · 잎 30만 · 귀환 주문서 3장을 드렸습니다.
  시즌패스 창        인벤토리(E)의 선물 상자 단추 → 아래 오른쪽 「내 부지로」
  퀘스트             퀘스트 주민 → 「모두 수락」 · 화면 오른쪽 도우미 창(K)
  월드 이동          로비 남쪽 입구의 「월드 이동」 주민
  1장                원정대장 한겨울(임시 자리 -56.5 71 132.5)  →  /tp -56 71 134
  튜토리얼 무대      /튜토리얼        (옛 설명 창은 /튜토리얼 설명)
  시즌패스 점수      /시즌패스 점수 LogTester 1500      유료 줄 빼기  /시즌패스 회수 LogTester
  운영자 기록        run\logs\admin\admin-날짜.log
다 보셨으면 게임 창을 닫으세요.
TIP

# 게임 창을 닫을 때까지(최대 3시간)
for i in $(seq 1 5400); do
  grep -q "BUILD SUCCESSFUL\|BUILD FAILED" "$S/all150_client.log" && break
  sleep 2
done
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done
cp run.log "$S/all150_server.log"
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
