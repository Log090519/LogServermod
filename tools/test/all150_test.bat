@echo off
rem 1.5.0 trial: dev server + dev game from the merged test branch folder (update/1.5.0 + chapter 1). Close the game window to finish.
rem Logs: run\testlogs\all150_client.log, run\testlogs\all150_server.log
chcp 65001 > nul
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod-test150/tools/test/all150_test.sh
