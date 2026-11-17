@echo off
rem Opens the dev game on the prologue template (creative, next to the wreck). Desktop shortcut points here.
rem Edits are saved to run\saves\storytest - tell Claude afterwards so they get copied into run\world.
rem Log: run\testlogs\editland.log
rem gradlew.bat by full path - with NoDefaultCurrentDirectoryInExePath set, cmd does not look in the current folder.
cd /d C:\Users\PC\IdeaProjects\ServerMod
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
set "JAVA_TOOL_OPTIONS=-Dservermod.preview=editland"
if not exist run\testlogs mkdir run\testlogs
call "C:\Users\PC\IdeaProjects\ServerMod\gradlew.bat" runClient --args="--quickPlaySingleplayer storytest" > run\testlogs\editland.log 2>&1
