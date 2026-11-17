@echo off
rem Lever test: starts the dev server, then the dev game joins it and gets put into a two-person prologue run with a fake teammate.
rem Singleplayer cannot do it - story runs are off in the client-side integrated server. Desktop shortcut points here.
rem The run is a copy of the template - nothing done here changes the original map. Close the game window to finish.
rem Logs: run\testlogs\levertest.log (game), run\testlogs\levertest_server.log (server)
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod/tools/story/lever_test.sh
