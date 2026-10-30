@echo off
rem Prologue trial: dev server + dev game, you start in front of the rumor fisherman (selftest prologuetrial).
rem Close the game window to finish. Logs: run	estlogs\levertest.log, run	estlogs\levertest_server.log
set "JAVA_HOME=C:\Program Files\Java\jdk-25.0.4"
set "CMD=selftest prologuetrial"
"C:\Program Files\Gitinash.exe" C:/Users/PC/IdeaProjects/ServerMod/tools/story/lever_test.sh
