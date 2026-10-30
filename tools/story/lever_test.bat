@echo off
rem Lever test: opens a two-person prologue run with a fake teammate (kr.servermod.dev.LeverTrial). Desktop shortcut points here.
rem The run is a copy of the template - nothing done here changes the original map.
rem Log: run\testlogs\levertest.log
rem gradlew.bat by full path - with NoDefaultCurrentDirectoryInExePath set, cmd does not look in the current folder.
cd /d C:\Users\PC\IdeaProjects\ServerMod
set "JAVA_HOME=C:\Program Files\Java\jdk-25.0.4"
set "JAVA_TOOL_OPTIONS=-Dservermod.preview=levertest"
if not exist run\testlogs mkdir run\testlogs
call "C:\Users\PC\IdeaProjects\ServerMod\gradlew.bat" runClient --args="--quickPlaySingleplayer storytest" > run\testlogs\levertest.log 2>&1
