# 사람이 여는 시험 창(bat → play.sh 같은 것)에서 새로 띄운 Gradle 백그라운드 프로세스(daemon)는 창에서 떨어진 뒤에도 창을 붙잡는다.
# 그래서 bat 가 끝나도 창이 몇 시간(daemon 이 쉬다 꺼질 때까지) 안 닫혔다 — 11-26 재현: 그 daemon 을 끄자마자 창이 닫혔다.
# 서버와 게임을 같이 빌드하면 쉬는 daemon 이 모자라 시험 창에서 새로 띄우게 된다.
# 시작할 때 있던 daemon 을 적어 두고(daemons_mark), 끝날 때 그 뒤에 생긴 것만 끈다(daemons_stop_new) — 빌드가 다 끝난 뒤라 꺼도 된다.
#   . tools/test/gradle_daemons.sh; daemons_mark; trap '...; daemons_stop_new' EXIT
PS_EXE=/c/Windows/System32/WindowsPowerShell/v1.0/powershell.exe

gradle_daemons() {
  "$PS_EXE" -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -match 'GradleDaemon' } | ForEach-Object { \$_.ProcessId }" 2>/dev/null | tr -d '\r'
}

daemons_mark() {
  DAEMONS_BEFORE=" $(gradle_daemons | tr '\n' ' ') "
}

daemons_stop_new() {
  local p
  for p in $(gradle_daemons); do
    case "$DAEMONS_BEFORE" in
      *" $p "*) ;;
      *) taskkill //F //PID "$p" > /dev/null 2>&1 ;;
    esac
  done
}
