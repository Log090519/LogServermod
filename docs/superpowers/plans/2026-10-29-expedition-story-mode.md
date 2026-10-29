# 원정대장 창 · 스토리 모드 · 판마다 설산 — 구현 계획

> 실행: 이 세션에서 직접(사용자 규칙 — 서브에이전트 · 워크플로 금지, 10-27). 체크박스로 진행 표시.

**Goal:** 원정대장 창에서 싱글/멀티 · 난이도 4단계를 골라 스토리 모드(모험 모드)로 자기만의 설산에 들어가고, 끝나면 원래 자리 · 원래 상태로.

**Architecture:** `kr.servermod.story` 에 판(ExpeditionRun — Fantasy 월드 하나 + 사람들 + 난이도) · 스토리 모드 상태(DB `story_mode`) ·
창(StoryWindow ↔ client StoryScreen) · 방(StoryRooms)을 더하고, 기존 엔진(StoryManager)은 "expedition" 월드를 그 사람의 판 월드로 풀어 쓴다.

**Tech Stack:** Fabric 26.2 · Java 25 · Fantasy 0.8.3+26.2 · SQLite · 우리 창 틀(LeafUi, PvpWindow/VoyageWindow 와 같은 창 번호 규칙)

**Spec:** `docs/superpowers/specs/2026-10-29-expedition-story-mode-design.md`

## Global Constraints

- 시험은 게임 안 자체 시험(`/selftest story`, `/selftest storymode`) + 진짜 접속(live.sh) — JUnit 없음
- 사용자에게 보이는 문구는 짧은 한국어, 화면 안내를 덧붙이지 않는다
- 배포하지 않는다(시험용 1장 — 사용자 1장이 오면 같이, 판 1.1.0). 커밋 · push 만
- 원본 설산 폴더는 읽기만. 진짜 서버 월드 · 백업은 건드리지 않는다

## Review Focus

1. 판 월드 안에서 접속이 끊겼다가 서버가 다시 켜진 뒤 접속 — 판 월드가 없다 → 새 판을 띄워 지금 단계 자리로(갇히거나 빈 하늘에 떨어지면 안 됨)
2. 하드코어 · 일반 죽음 — 물건을 떨어뜨리지 않음, 하드코어는 실제 죽음 화면 없이 본 월드로
3. 스토리 모드인 채 본 월드에 있게 된 경우(관리자 tp 등) — 접속 · 틱 검사에서 원래대로 돌려놓음
4. 같은 사람이 창을 두 번 열어 시작을 두 번 누름 — 판이 둘 생기면 안 됨(창 번호 규칙 + 이미 스토리 모드면 거절)
5. 마지막 사람이 나간 판 월드 — 지워지고 폴더도 사라짐(디스크가 쌓이지 않음)

---

### Task 1: 판 월드 띄우기 · 지우기 (`story/ExpeditionWorlds.java`)

- 만듦: `ExpeditionWorlds` — `static ServerLevel open(MinecraftServer, int id)`(원본 폴더를 `exp_<id>` 로 복사 → Fantasy `getOrOpenPersistentLevel` · 빈 하늘 FlatLevelSource(snowy_slopes) · overworld 차원 종류 · `mirrorOverworldGameState()` · 경계 중심 (-1660, 1880) 640),
  `static void close(MinecraftServer, int id)`(handle.delete), `static boolean isRun(ResourceKey<Level>)`, `static void cleanUp(MinecraftServer)`(켤 때 남은 `exp_*` 지우기), `static Path template(MinecraftServer)`
- 지움: `data/log_servermod/dimension/expedition.json`, `Expedition.setUp` 의 고정 차원 경계(→ 판마다)
- 시험(`/selftest storymode` 첫 묶음): 판 열기 → 그 월드 (-1691, 92, 1979) 가 눈 블록, 경계 640 · 중심 맞음, 원본 폴더 그대로 → 닫기 → 몇 틱 뒤 폴더 없음

### Task 2: 스토리 모드 상태 · 판 (`story/StoryMode.java`, `story/ExpeditionRun.java`)

- `enum Difficulty { EASY("쉬움", 0.5, 1), NORMAL("보통", 1, 1), HARD("어려움", 1.5, 1.5), HARDCORE("하드코어", 3, 4) }` — (받는 피해 ×, 주는 피해 ÷)
- `ExpeditionRun(int id, int chapter, Difficulty, boolean multi, Set<UUID> members)` + 월드
- DB `story_mode(uuid PK, chapter, difficulty, multi, world, x, y, z, yaw, game_mode)` — 들어갈 때 저장, 나올 때 지움
- `StoryMode.enter(List<ServerPlayer>, chapter, Difficulty, multi)` → 판 열고 · 저장 · 모험 모드 · 지금 단계 자리로(장의 단계 warp / 새 `camp`)
- `StoryMode.exit(ServerPlayer, Reason)` → 저장된 자리 · 게임 모드로, 판에 아무도 없으면 판 닫기
- `active(ServerPlayer)`, `runOf(ServerPlayer)`, 접속 시(`JOIN`) 복구: 스토리 모드인데 판이 없으면 새 판(혼자), 스토리 모드 아닌데 판 월드면 스폰으로
- 피해: `LivingEntityDamageMixin` 에서 `StoryMode.scale(target, source, amount)`
- 죽음: `ServerLivingEntityEvents.ALLOW_DEATH` — 스토리 모드면 막고 피 채움 → 하드코어: 진행 그 장 처음 · exit(HARDCORE_DEATH) / 아니면 판의 캠프로
- 시험: 가짜 플레이어로 enter → 모험 모드 · 판 월드 · DB 줄 / 피해 배수 / 일반 죽음 → 캠프 · 물건 그대로 / 하드코어 죽음 → 본 월드 자리 · 진행 처음 · 원래 모드 / exit → 판 닫힘

### Task 3: 엔진을 판에 맞추기 (`StoryManager`, `StoryChapter`)

- "expedition" 논리 월드 = 그 사람의 판 월드: 장소 `contains` · 조사 · 주민/소품 세우기(열린 판마다) · warp 를 판 월드로
- 장 파일 `camp`(장 처음 자리) 추가, 주민 warp 는 빼고 **설산 원정대장 우클릭 = 나가기 확인**(목표가 그 주민이면 이야기 먼저)
- 장 시작은 스토리 모드로만(마을 원정대장 = 창). 장 끝 → 끝 대사 · 보상 → exit(CHAPTER_DONE)
- 멀티 판: 한 사람의 완료를 판 사람 모두에게(각자 진행에 같은 단계)
- 시험용 1장: 마을 원정대장(건물 안 자리는 사용자가 줄 때까지 지금 자리) · 설산 원정대장(캠프) · 단계는 설산 안에서

### Task 4: 막기

- `StoryMode.active(player)` 면 거절 + 한 줄 "스토리 모드에서는 쓸 수 없어요": QuestWindow/QuestGui.open · ShopWindow/ShopGui.open · PvpWindow.open + 결투 신청 · ReturnScroll 사용 · 주민 거래(이야기 주민 빼고)
- 시험: 스토리 모드 가짜 플레이어로 각각 열기 → false

### Task 5: 원정대장 창 (`story/StoryWindow.java`, `client/StoryScreen.java`)

- 그림 2차대로: 싱글/멀티 · 난이도 4 · 설명 한 줄 · 시작 / 멀티면 방 목록 · 방 만들기 · 참가 · 나가기
- 시작 → 확인 화면(같은 창 안 두 번째 장면) → 확인 → `StoryMode.enter`
- 설산 원정대장: 「본 월드로 돌아갈까요? 진행은 남아요」 확인 창 → exit(LEFT)
- 시험: 창 번호 규칙(옛 번호 누름 무시) · 이미 스토리 모드면 시작 거절 · 미리보기 캡처(DevPreview `storywindow`)

### Task 6: 멀티 방 (`story/StoryRooms.java`)

- 방: 방장 · 장(방장의 지금 장) · 난이도 · 2~4명 · 이름 「NNN의 M장 파티 - 난이도」, 서버 메모리
- 참가 조건: 그 장이 열림(앞 장 끝) · 스토리 모드 아님 · 다른 방 아님. 방장 나가면 다음 사람이 방장, 아무도 없으면 방 없음
- 방장 시작(2명 이상) → 방 사람마다 확인 → 확인한 사람들로 한 판(30초 안 확인 안 하면 빠짐)
- 시험: 가짜 2명 방 만들기 · 참가 · 시작 → 한 판 · 같은 월드 · 한 명이 목표 → 둘 다 다음 단계 · 한 명 하드코어 죽음 → 그 사람만 나감

### Task 7: 마무리

- 진짜 접속 시험(storylive 고침): 창 → 싱글 · 보통 → 확인 → 설산(혼자) → 목표 몇 개 → 설산 원정대장으로 나가기 → 원래 자리 · 서바이벌 (캡처)
- 메모리 · 설계 문서 갱신, 커밋 · push(배포 안 함)
