#!/usr/bin/env bash
# 개발 서버를 띄워 인자로 준 명령을 차례로 넣는다(명령마다 WAIT 초). 결과 줄만 걸러 보여 준다.
# 사용: selftest.sh "selftest shop" "selftest pass"   (WAIT=12 기본, FULL=1 이면 PASS 줄도)
cd /c/Users/PC/IdeaProjects/ServerMod || exit 1
WAIT=${WAIT:-12}
: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
n=$(wc -l < run.log)
for c in "$@"; do echo "$c" >> cmds.txt; sleep "$WAIT"; done
# 몇 초 뒤 확인(귀환 주문서 19초·도를 넘은 행운 20초)이 끝나도록 마지막에 더 기다린다
sleep "${TAIL:-12}"
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done
if [ "${FULL:-0}" = 1 ]; then
  tail -n +$n run.log | sed 's/\x1b\[[0-9;]*m//g' | grep "selftest\]\|Exception\|ERROR\|Caused by" | sed 's/^\[[0-9:]*\] //'
else
  tail -n +$n run.log | sed 's/\x1b\[[0-9;]*m//g' | grep "selftest\] FAIL\|끝: \|Exception\|ERROR\|Caused by\|\tat kr.servermod" | sed 's/^\[[0-9:]*\] //' | head -200
fi
mkdir -p /c/Users/PC/IdeaProjects/ServerMod/run/testlogs && cp run.log /c/Users/PC/IdeaProjects/ServerMod/run/testlogs/last_run.log
ps aux | grep "tail -f cmds.txt" | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
ps aux | grep tail | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
