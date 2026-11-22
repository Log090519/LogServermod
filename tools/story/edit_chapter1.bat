@echo off
rem Opens the dev game on the chapter 1 snow mountain template (creative + night vision, above the first stray fight).
rem While it is open the chapter's props, 3D models, characters and step labels are shown (servermod.edit.chapter=1)
rem plus the hole labels from edit_chapter1_notes.txt. They are all removed before the world saves on quit,
rem so only your own edits stay in the template.
rem Edits are saved to run\saves\storytest\dimensions\log_servermod\expedition - tell Claude afterwards
rem so they get copied into run\world and zipped for the real server.
rem Log: run\testlogs\editland_ch1.log
cd /d C:\Users\PC\IdeaProjects\ServerMod
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
set "JAVA_TOOL_OPTIONS=-Dservermod.preview=editland -Dservermod.edit=expedition:-1624.5:172:1856.5:180 -Dservermod.edit.chapter=1 -Dservermod.edit.notes=C:\Users\PC\IdeaProjects\ServerMod\tools\story\edit_chapter1_notes.txt"
if not exist run\testlogs mkdir run\testlogs
call "C:\Users\PC\IdeaProjects\ServerMod\gradlew.bat" runClient --args="--quickPlaySingleplayer storytest" > run\testlogs\editland_ch1.log 2>&1
