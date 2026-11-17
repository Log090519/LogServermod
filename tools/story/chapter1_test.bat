@echo off
rem Chapter 1 trial: dev server + dev game from the unreleased branch folder. Close the game window to finish.
rem Logs: run\testlogs\chapter1_client.log, run\testlogs\chapter1_server.log
set "JAVA_HOME=C:\Program Files\Java\latest\jdk-25"
"C:\Program Files\Git\bin\bash.exe" C:/Users/PC/IdeaProjects/ServerMod-chapter1/tools/story/chapter1_test.sh
