# Log Server 모드팩

유저가 게임을 켤 때마다 서버와 모드 목록을 자동으로 맞춘다. 유저는 아무것도 안 한다.

```
pack/                 ← 이 폴더를 통째로 정적 호스팅에 올린다
  pack.toml           팩 정의. 유저 쪽에서 이 주소를 바라본다
  index.toml          파일 목록 + 해시 (refresh.py 가 자동 생성)
  mods/
    Log_ServerMod-*.jar        우리 모드 — 팩에 직접 담는다
    fabric-api.pw.toml         공식 주소에서 받아가게 링크만
    farmers-delight.pw.toml    〃
prism/                유저에게 배포할 Prism 인스턴스 뼈대
tools/
  refresh.py          packwiz refresh 대체 (해시 재계산)
  release.py          빌드된 jar 을 팩에 반영 + refresh
```

Fabric API 와 Farmer's Delight 는 **링크만** 걸어둔다. 남의 모드를 재배포하지 않기
위해서고, 그 편이 갱신도 쉽다.

---

## 새 버전 배포 (우리가 할 일)

```
./gradlew build
python modpack/tools/release.py
```

그리고 `modpack/pack/` 을 호스팅에 올린다. 끝이다. 유저는 다음 실행 때 자동으로 받는다.

`release.py` 가 옛 jar 을 지우고 새 jar 을 넣고 `pack.toml` 의 버전을 맞추고 해시까지
다시 계산한다. **해시를 안 고치면 유저 쪽에서 갱신이 안 되므로** 직접 파일을 건드렸다면
반드시 `python modpack/tools/refresh.py` 를 돌릴 것.

### 서드파티 모드를 올릴 때

`pack/mods/*.pw.toml` 의 `filename` / `url` / `hash` 세 줄을 새 버전으로 바꾸고
`refresh.py` 를 돌린다. 해시는 이렇게 구한다:

```bash
curl -sL -o /tmp/x.jar "<새 url>" && sha512sum /tmp/x.jar
```

---

## 호스팅 — GitHub Pages (2026-09-19 결정)

배포용 저장소는 `../ServerModPack` 에 따로 있다. 모드 소스와 섞지 않는다 —
우리 jar 이 14MB 라 판올림마다 히스토리에 쌓이기 때문이다.

### 처음 한 번

1. GitHub 에서 **public** 저장소를 하나 만든다 (예: `log-servermod-pack`).
   Pages 는 무료 계정에서 public 저장소만 지원한다.
2. 로컬 저장소에 연결하고 올린다:
   ```bash
   git -C ../ServerModPack remote add origin https://github.com/<계정>/<저장소>.git
   git -C ../ServerModPack push -u origin main
   ```
3. 저장소 **Settings → Pages** 에서 Source 를 `Deploy from a branch`,
   브랜치를 `main` / `/ (root)` 로 둔다.
4. 1~2분 뒤 팩 주소가 열린다:
   ```
   https://<계정>.github.io/<저장소>/pack.toml
   ```
   브라우저로 열어서 TOML 내용이 그대로 보이면 성공이다.
5. 그 주소를 `prism/instance.cfg` 에 넣는다. → **완료됨 (2026-09-20)**

실제 주소:
```
저장소  https://github.com/Log090519/Log-servermodpack
팩      https://log090519.github.io/Log-servermodpack/pack.toml
```
Pages 주소는 계정명이 소문자로 바뀐다(`Log090519` → `log090519`). 저장소 이름은 그대로.

### 그 뒤로는

```bash
./gradlew build
python modpack/tools/release.py
python modpack/tools/publish.py --push
```

`publish.py` 가 `pack/` 을 배포 저장소로 복사하고(빠진 파일은 지운다) 커밋·푸시한다.
`--push` 를 빼면 커밋만 하고 멈춘다.

> ⚠️ 저장소가 public 이라 jar 이 누구나 받을 수 있다. 어차피 유저 전원에게 배포하는
> 파일이라 문제는 없지만, 비공개로 두고 싶으면 Pages 대신 다른 정적 호스팅을 써야 한다.

## 유저 설치 (1회)

1. [Prism Launcher](https://prismlauncher.org/) 설치
2. 우리가 만든 인스턴스 zip 을 임포트
3. 실행

이후로는 **켤 때마다 자동으로 최신**이 된다.

### 인스턴스 zip 만들기

```bash
python modpack/tools/instance.py
```

`modpack/dist/Log_Server.zip` 이 나온다. 팩 주소는 `prism/instance.cfg` 에서 읽어오므로
두 군데를 따로 고칠 일이 없다. `packwiz-installer-bootstrap.jar` 은 외부 파일이라
저장소에 두지 않고 `~/Downloads` 나 `modpack/` 에서 찾아 쓴다.

유저에게 줄 설명은 `유저안내.md` 에 있다.

<details><summary>손으로 만들 때의 구조</summary>

`prism/` 의 두 파일과 `.minecraft/packwiz-installer-bootstrap.jar` 을 담은 폴더를
zip 으로 묶으면 된다.

```
Log Server/
  instance.cfg
  mmc-pack.json
  .minecraft/
    packwiz-installer-bootstrap.jar
```

- `packwiz-installer-bootstrap.jar` 은 packwiz-installer 프로젝트의 릴리스에서 받는다.
- `instance.cfg` 의 `PACK_URL` 을 실제 `pack.toml` 주소로 바꿔야 한다.
  예: `PreLaunchCommand="$INST_JAVA" -jar packwiz-installer-bootstrap.jar https://example.github.io/logpack/pack.toml`
- 창 없이 조용히 돌리려면 주소 앞에 `-g` 를 붙인다.

</details>

바닐라 마인크래프트 런처로는 자동 업데이트가 안 된다. 실행 전 훅이 없어서다.

---

## 서버

서버에도 같은 팩을 쓸 수 있다. 서버 폴더에서:

```
java -jar packwiz-installer-bootstrap.jar -g -s server <pack.toml 주소>
```

`side = "both"` 라 세 모드가 다 깔린다. 지금은 손으로 올리고 있으니 굳이 바꿀 필요는
없지만, 클라와 서버 버전이 어긋나 접속이 막히는 사고는 이 방식이 원천적으로 막아준다.

### 음성 채팅 (Simple Voice Chat, 2026-10-06)

`pack/mods/simple-voice-chat.pw.toml` — 클라·서버 둘 다 필요하다. **팩과 서버의 판이 다르면 음성 연결이 안 된다**
(게임 접속은 된다). 판을 올릴 땐 서버 `mods/` 의 jar 도 같은 날 같은 판으로 바꾼다.

- 음성 포트: 패널 네트워크 탭의 **서브 포트 `play.wrd.kr:25668`**(게임은 메인 25912). 음성 채팅은 UDP 만 쓴다.
- 서버 설정: `server/config/voicechat/voicechat-server.properties` 를 서버의 같은 경로에 올린다(`port=25668` 만,
  나머지는 서버가 기본값으로 채운다). 서버를 켜 둔 채 고치면 되돌아가니 끈 상태에서 고칠 것.
- 주소가 같아서 `voice_host` 는 비워 둔다. `/voicechat test <닉네임>` 이 실패하면 `voice_host=play.wrd.kr:25668`.
