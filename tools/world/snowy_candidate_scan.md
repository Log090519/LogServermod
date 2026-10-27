# 설산 후보 검색기

백업의 원본 서버와 Prism 인스턴스는 건드리지 않고, C 드라이브 작업 사본에서 후보 월드를 찾습니다.

## 기본 동작

- Minecraft 26.2 바닐라 서버를 로컬 전용으로 실행합니다. 현재 모드 목록상 별도 지형 생성 모드가 없어 지형 후보는 바닐라 월드 생성기로 찾습니다.
- 임의 시드를 만들고 `/locate biome minecraft:snowy_slopes`로 설산 지점을 찾습니다.
- 설산 중심의 256×256블록 구역을 생성하고 저장된 높이 지도를 검사합니다.
- 통과 조건은 **최고 지표 Y=220 이상**, **Y=160 이상 지표 4,000칸 이상**, **주변 16블록 테두리의 중앙 높이보다 봉우리가 70블록 이상 높은 것**입니다.
- 통과하면 첫 후보의 월드, 시드 정보와 고도 미리보기를 저장하고 멈춥니다. 후보 저장본에는 명령어 사용도 켜둡니다.
- 실패한 후보는 시드와 결과를 기록한 뒤 임시 월드만 삭제하고 다음 후보를 만듭니다.
- 통과 후에는 자동 진행하지 않습니다. 보존된 월드를 Prism의 `saves`에 복사해 사용자 검토를 진행할 수 있습니다.

## 실행

PowerShell에서 저장소 루트로 이동해 실행합니다.

```powershell
python tools/world/snowy_candidate_scan.py
```

기본 설정은 후보를 찾을 때까지 계속 검색합니다. 중단하려면 `Ctrl+C`를 누르세요. 후보는 `C:\MinecraftLog_ServerMod_Work\snowy_candidates`에 보존됩니다.

조건을 직접 지정하려면:

```powershell
python tools/world/snowy_candidate_scan.py --max-attempts 100 --min-peak-y 220 --min-y 160 --min-high-columns 4000 --min-relief 70
```

`scanner_runtime`은 검사 전용 서버 파일, `snowy_scan_history.jsonl`은 시드별 기록, `snowy_scan_####.log`는 서버 로그입니다. 기존 백업은 수정하거나 삭제하지 않습니다.
