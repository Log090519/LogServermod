# 준비만 해 둔 모드

여기 있는 `.pw.toml` 은 **아직 팩에 안 들어간 것**이다. `refresh.py`·`publish.py` 는 `pack/` 만 보므로
여기 둬도 유저에게 가지 않는다. 들일 날 `pack/mods/` 로 옮긴다.

## Simple Voice Chat (`simple-voice-chat.pw.toml`)

`voicechat-fabric-2.6.24+26.2.jar` — Modrinth 의 MC 26.2 Fabric 최신판(2026-09-20). 클라·서버 둘 다 필요하다.
**클라(팩)와 서버의 판이 다르면 음성 연결이 안 된다.** 그래서 팩 배포와 서버 설치를 같은 날 한다.

### 미리 할 것 — 호스팅(WeirdHost)

- 게임 포트(25912)와 **별도로 포트 1개**를 받는다. 24454 를 지정해 받을 수는 없다고 했다.
  음성 채팅은 UDP 만 쓰므로 "TCP+UDP 둘 다" 포트여도 된다(UDP 전용일 필요 없음). 패널에서 직접 만들 수 있다(10-06).
- 받은 포트가 바깥에서도 같은 번호로 열리는지, 같은 주소(IP)인지 확인한다.
  다르면 아래 `voice_host` 를 써야 한다.

### 들이는 날

1. `pending/simple-voice-chat.pw.toml` 을 `pack/mods/` 로 옮기고 `python modpack/tools/refresh.py` → 커밋 →
   `python modpack/tools/publish.py --push` → 팩 메타데이터 커밋.
   더 새 판이 나왔으면 `filename`·`url`·`hash` 세 줄을 그 판으로 바꾼다(해시는 Modrinth API 의 sha512).
2. 서버 `mods/` 에 **같은 jar** 을 올리고 한 번 켠다 → `config/voicechat/voicechat-server.properties` 가 생긴다.
3. 서버를 끄고 그 파일의 `port=24454` 를 받은 포트로 바꾼 뒤 다시 켠다(켜 둔 채 고치면 되돌아간다).
   - 바깥 주소나 포트가 다르면 `voice_host=주소:포트`. 같으면 비워 둔다.
   - `port=-1` 은 게임 포트를 같이 쓰는 것 — 되긴 하지만 공식 안내가 권하지 않는다.
4. 게임에서 `/voicechat test <닉네임>` 으로 연결을 확인한다.
5. `유저안내.md` 에 아래 절을 넣는다.

### 유저안내.md 에 넣을 절

```markdown
## 음성 채팅

가까이 있는 사람(48칸 안)과 목소리로 이야기할 수 있습니다.

- 처음 접속하면 안내가 뜹니다. **V** 를 눌러 마이크·스피커를 고르고, 말하는 방식
  (키를 누르는 동안만 / 소리가 나면 자동)을 정하세요.
- **M** 마이크 끄기·켜기, **N** 음성 채팅 전체 끄기·켜기, **H** 머리 위 아이콘 숨기기.
```

기본 키는 공식 위키 `key_bindings` 기준(V·M·N·H, 누르고 말하기 키는 처음 안내에서 정한다).
나머지 설정 항목(`max_voice_distance=48`, `enable_groups=true` 등)은 기본값 그대로 둔다.
