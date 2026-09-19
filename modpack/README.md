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

## 호스팅

`pack/` 안의 파일을 **그대로** 서빙하기만 하면 된다. 정적이면 뭐든 된다.

- **GitHub Pages** — 저장소 하나 파서 `pack/` 내용을 넣고 Pages 를 켜면
  `https://<계정>.github.io/<저장소>/pack.toml` 이 팩 주소가 된다. 무료.
- 이미 쓰는 웹서버가 있으면 그냥 정적 경로에 복사해도 된다.

> ⚠️ 우리 jar 이 14MB 쯤 된다(SQLite JDBC 포함). 판올림마다 저장소에 쌓이므로
> **모드 소스 저장소와는 분리**하는 편이 낫다. `modpack/.gitignore` 가 소스 쪽에서는
> jar 을 빼두고 있다.

---

## 유저 설치 (1회)

1. [Prism Launcher](https://prismlauncher.org/) 설치
2. 우리가 만든 인스턴스 zip 을 임포트
3. 실행

이후로는 **켤 때마다 자동으로 최신**이 된다.

### 인스턴스 zip 만들기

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

바닐라 마인크래프트 런처로는 자동 업데이트가 안 된다. 실행 전 훅이 없어서다.

---

## 서버

서버에도 같은 팩을 쓸 수 있다. 서버 폴더에서:

```
java -jar packwiz-installer-bootstrap.jar -g -s server <pack.toml 주소>
```

`side = "both"` 라 세 모드가 다 깔린다. 지금은 손으로 올리고 있으니 굳이 바꿀 필요는
없지만, 클라와 서버 버전이 어긋나 접속이 막히는 사고는 이 방식이 원천적으로 막아준다.
