@echo off
rem Chapter 2 play test (1.7.0): starts the dev server, then the dev game joins it as Tester.
rem On join the player gets op and "selftest chapter2trial" runs: progress is cleared, the prologue and chapter 1
rem count as finished, chapter 2 is opened, and you stand in front of the rumor fisherman.
rem Talk to the fisherman, pick chapter 2 in the expedition window and set off.
rem Close the game window to finish - the server stops by itself and server.properties is restored.
rem Do not run this while Claude is running dev-server tests (they share the run folder).
rem Logs: run\testlogs\client_play.log (game), run\testlogs\play_server.log (server)
title Chapter 2 test
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
set "SETUP=selftest chapter2trial"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod/tools/test/play.sh
rem Close by itself (11-26: the window did not close on a key press). Stop a leftover tail, if any.
taskkill /F /IM tail.exe >nul 2>&1
echo.
echo Done. This window closes by itself in 3 seconds.
timeout /t 3 /nobreak >nul
exit
