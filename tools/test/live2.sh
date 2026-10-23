#!/usr/bin/env bash
# 개발 서버 + 진짜 클라이언트 둘(10-15 사용자 "2개의 클라이언트를 동시에 굴리는 것도 방법").
# 사용: MODEA=duoA MODEB=duoB OPEN="selftest pvpduo" bash live2.sh
# B 는 게임 폴더를 run/clientB 로 따로 둔다(설정 · 로그가 안 겹치게). 서버는 잠깐 오프라인 접속을 받고 끝나면 되돌린다.
MODEA=${MODEA:-duoA}; MODEB=${MODEB:-duoB}; OPEN=${OPEN:-selftest pvpduo}
# 로그 꼬리표(끝 줄 "[꼬리표] 끝") — 장면 이름과 같게 둔다. 다른 두 명 시험: MODEA=cosmeticA MODEB=cosmeticB TAGA=cosmeticA TAGB=cosmeticB
TAGA=${TAGA:-$MODEA}; TAGB=${TAGB:-$MODEB}
S=${S:-/c/Users/PC/IdeaProjects/ServerMod/run/testlogs}   # 로그 · 결과 파일(run/ 은 git 밖)
mkdir -p "$S"
R=/c/Users/PC/IdeaProjects/ServerMod
RW='C:\Users\PC\IdeaProjects\ServerMod'

restore() {
  sed -i 's/^online-mode=false$/online-mode=true/; s/^enforce-secure-profile=false$/enforce-secure-profile=true/' $R/run/server.properties
}
trap restore EXIT
sed -i 's/^online-mode=true$/online-mode=false/; s/^enforce-secure-profile=true$/enforce-secure-profile=false/' $R/run/server.properties

mkdir -p $R/run/clientB
cp $R/run/options.txt $R/run/clientB/options.txt

: > $R/cmds.txt
(tail -f $R/cmds.txt | $R/gradlew -p $R runServer > $R/run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" $R/run.log && break; grep -q "BUILD FAILED" $R/run.log && break; sleep 3; done
if ! grep -q "Done (" $R/run.log; then
  echo "SERVER FAILED"
  ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
  exit 1
fi
echo "server up"

(JAVA_TOOL_OPTIONS=-Dservermod.preview=$MODEA $R/gradlew -p $R runClient --args="--quickPlayMultiplayer localhost:25565" > $S/clientA.log 2>&1 &)
sleep 20
(JAVA_TOOL_OPTIONS=-Dservermod.preview=$MODEB $R/gradlew -p $R runClient --args="--quickPlayMultiplayer localhost:25565 --gameDir $RW\\run\\clientB" > $S/clientB.log 2>&1 &)

for i in $(seq 1 120); do [ "$(grep -c 'joined the game' $R/run.log)" -ge 2 ] && break; sleep 2; done
grep -o "[A-Za-z0-9_]* joined the game" $R/run.log
sleep 6
echo "$OPEN" >> $R/cmds.txt

for i in $(seq 1 120); do
  grep -q "\[$TAGA\] 끝\|BUILD SUCCESSFUL\|BUILD FAILED" $S/clientA.log && grep -q "\[$TAGB\] 끝\|BUILD SUCCESSFUL\|BUILD FAILED" $S/clientB.log && break
  sleep 2
done
sleep 5
echo stop >> $R/cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" $R/run.log && break; sleep 2; done

echo "---- server"
sed 's/\[[0-9;]*m//g' $R/run.log | grep "selftest\]\|\[sound\]\|난투\|Exception\|Caused by\|	at kr.servermod" | sed 's/^\[[0-9:]*\] //' | head -30
echo "---- A"
sed 's/\[[0-9;]*m//g' $S/clientA.log | grep "$TAGA]\|Exception in\|	at kr.servermod\|Disconnect" | sed 's/^\[[0-9:]*\] //' | head -20
echo "---- B"
sed 's/\[[0-9;]*m//g' $S/clientB.log | grep "$TAGB]\|Exception in\|	at kr.servermod\|Disconnect" | sed 's/^\[[0-9:]*\] //' | head -20
cp $R/run.log $S/live2_server.log
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f $R/cmds.txt $R/run.log
