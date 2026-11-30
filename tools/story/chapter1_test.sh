#!/usr/bin/env bash
# 1장 직접 해 보기(11-08) — 개발 서버를 띄우고 개발 게임이 접속하면 서버가 진행을 지우고 1장을 연 채 한겨울 앞으로 보낸다
# (selftest chapter1trial → kr.servermod.dev.ChapterOneTest). 배포되지 않는 갈래 story/chapter-1 의 폴더에서 돈다.
# 사람이 게임 창을 닫으면 서버도 끈다. 바탕화면 「1장 시험」.
# 서버는 잠깐 오프라인 접속을 받게 바꾸고, 켜지자마자 파일은 되돌린다(lever_test.sh 와 같다).
ROOT=/c/Users/PC/IdeaProjects/ServerMod-chapter1
S=$ROOT/run/testlogs
mkdir -p "$S"
cd "$ROOT" || exit 1

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' run/server.properties
}
trap restore EXIT

echo "1장 시험 — 개발 서버를 켜는 중(1~2분). 이 창은 닫지 마세요. 게임 창을 닫으면 저절로 끝납니다."
sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' run/server.properties

: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
restore
if ! grep -q "Done (" run.log; then
  echo "서버가 안 켜졌습니다 — Claude 에게 알려 주세요."
  cp run.log "$S/chapter1_server.log"
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  rm -f cmds.txt run.log
  sleep 10
  exit 1
fi
echo "서버 켜짐 — 게임을 켜는 중"

(./gradlew runClient --args="--quickPlayMultiplayer localhost:25565" > "$S/chapter1_client.log" 2>&1 &)
for i in $(seq 1 120); do grep -q "joined the game" run.log && break; sleep 2; done
sleep 4
echo "selftest chapter1trial" >> cmds.txt
# 관리자 권한(11-10 사용자) — 장면만 다시 보기 /원정 장면 1 <단계> 등을 쓸 수 있게. 개발 서버에서만
NAME=$(sed 's/\[[0-9;]*m//g' run.log | grep -o "[A-Za-z0-9_]* joined the game" | tail -1 | cut -d' ' -f1)
[ -n "$NAME" ] && echo "op $NAME" >> cmds.txt
echo "한겨울 앞으로 보냈습니다 — 우클릭해서 시작하세요. 다 보셨으면 게임 창을 닫으세요."

# 게임 창을 닫을 때까지(최대 2시간)
for i in $(seq 1 3600); do
  grep -q "BUILD SUCCESSFUL\|BUILD FAILED" "$S/chapter1_client.log" && break
  sleep 2
done
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done
cp run.log "$S/chapter1_server.log"
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
