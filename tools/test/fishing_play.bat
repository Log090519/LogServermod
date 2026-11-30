@echo off
rem Fishing play test (1.7.0): starts the dev server, then the dev game joins it as Tester.
rem On join the player gets op and "selftest fishstage" runs: a yacht (or a platform in the dev world)
rem with fishing spots, plus a fishing rod and a Luck of the Sea III rod.
rem Close the game window to finish - the server stops by itself and server.properties is restored.
rem Do not run this while Claude is running dev-server tests (they share the run folder).
rem Logs: run\testlogs\client_play.log (game), run\testlogs\play_server.log (server)
title Fishing test
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
set "SETUP=selftest fishstage"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod/tools/test/play.sh
rem Close by itself (11-26: the window did not close on a key press). Stop a leftover tail, if any.
taskkill /F /IM tail.exe >nul 2>&1
echo.
echo Done. This window closes by itself in 3 seconds.
timeout /t 3 /nobreak >nul
exit
