@echo off
rem Prologue trial: dev server + dev game, you start in front of the rumor fisherman (selftest prologuetrial).
rem Close the game window to finish. Logs: run\testlogs\levertest.log, run\testlogs\levertest_server.log
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
set "CMD=selftest prologuetrial"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod/tools/story/lever_test.sh
