@echo off
rem Tutorial play test: starts the dev server, then the dev game joins it as a first-time player (tutorial start / skip window).
rem The player gets op so /tutorial stage commands work. Close the game window to finish.
rem Logs: run\testlogs\tutorialplay.log (game), run\testlogs\tutorialplay_server.log (server)
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod/tools/test/tutorial_play.sh
