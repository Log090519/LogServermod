#!/usr/bin/env bash
# 개발 서버를 띄워 파일의 콘솔 명령을 차례로 넣는다(10-30 — 원정 원본 땅 손보기). "#sleep N" 줄은 그만큼 기다린다.
# 사용: bash tools/story/console.sh build/prologue_ice.txt   → 결과 줄은 run/testlogs/console_last.log
cd /c/Users/PC/IdeaProjects/ServerMod || exit 1
FILE="$1"
: > cmds.txt
(tail -f --pid=$$ cmds.txt | ./gradlew runServer > run.log 2>&1 &)
for i in $(seq 1 100); do grep -q "Done (" run.log && break; grep -q "BUILD FAILED" run.log && break; sleep 3; done
while IFS= read -r line || [ -n "$line" ]; do
  line="${line%$'\r'}"
  case "$line" in
    "#sleep "*) sleep "${line#\#sleep }" ;;
    "#"*|"") ;;
    *) echo "$line" >> cmds.txt; sleep "${SLEEP:-0.3}" ;;
  esac
done < "$FILE"
sleep 5
echo stop >> cmds.txt
for i in $(seq 1 40); do grep -q "BUILD SUCCESSFUL\|BUILD FAILED" run.log && break; sleep 2; done
mkdir -p run/testlogs && sed 's/\x1b\[[0-9;]*m//g' run.log > run/testlogs/console_last.log
ps aux | grep "tail -f cmds.txt" | grep -v grep | awk '{print $1}' | xargs -r kill 2>/dev/null
rm -f cmds.txt run.log
