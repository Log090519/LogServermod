#!/usr/bin/env bash
# 튜토리얼 직접 해 보기(11-04) — 개발 서버를 켜고 개발 게임이 거기에 접속한다. 개발 게임은 늘 처음 온 사람이라 "튜토리얼 시작 / 건너뛰기"
# 창부터 뜬다. 들어온 사람에게 관리자 권한을 줘서 /튜토리얼무대 시작 · 끝 · 다시짓기 로 다시 해 볼 수 있다. 게임 창을 닫으면 서버도 끈다.
# 바탕화면 「튜토리얼 시험」 → tutorial_play.bat → 이 파일. 짜임은 tools/story/lever_test.sh 와 같다.
# 서버는 잠깐 오프라인 접속을 받게 바꾼다(개발 게임은 정품 로그인이 없다) — 서버가 켜지자마자 파일은 되돌린다(켜진 서버는 이미 읽었다).
S=/c/Users/PC/IdeaProjects/ServerMod/run/testlogs
mkdir -p "$S"
cd /c/Users/PC/IdeaProjects/ServerMod || exit 1
. tools/test/gradle_daemons.sh
daemons_mark

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' run/server.properties
}
trap 'restore; daemons_stop_new' EXIT

echo "튜토리얼 시험 — 개발 서버를 켜는 중(1~2분). 이 창은 닫지 마세요. 게임 창을 닫으면 저절로 끝납니다."
sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' run/server.properties

: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
restore
if ! grep -q "Done (" run.log; then
  echo "서버가 안 켜졌습니다 — Claude 에게 알려 주세요."
  cp run.log "$S/tutorialplay_server.log"
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  rm -f cmds.txt run.log
  sleep 10
  exit 1
fi
echo "서버 켜짐 — 게임을 켜는 중"

(./gradlew runClient --args="--quickPlayMultiplayer localhost:25565" > "$S/tutorialplay.log" 2>&1 &)
for i in $(seq 1 120); do grep -q "joined the game" run.log && break; sleep 2; done
NAME=$(sed 's/\x1b\[[0-9;]*m//g' run.log | grep -o "[A-Za-z0-9_]* joined the game" | tail -1 | cut -d' ' -f1)
[ -n "$NAME" ] && echo "op $NAME" >> cmds.txt
echo "들어감($NAME) — 다 보셨으면 게임 창을 닫으세요"

# 게임 창을 닫을 때까지(최대 2시간)
for i in $(seq 1 3600); do
  grep -q "BUILD SUCCESSFUL\|BUILD FAILED" "$S/tutorialplay.log" && break
  sleep 2
done
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done
cp run.log "$S/tutorialplay_server.log"
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
