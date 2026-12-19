# Log ServerMod

Log Server 전용 마인크래프트 Fabric 모드입니다.
잎(화폐) · 상점 · 퀘스트 · 특별 마법 부여 · 강화 · 시즌패스 · 대결장 · 낚시 · 설산 원정 스토리 등
서버 콘텐츠 전반을 담고 있으며, Farmer's Delight 와 연계됩니다.

- 현재 버전: **1.8.0**
- 업데이트 내역: [`docs/업데이트_내역.md`](docs/업데이트_내역.md)

## 주요 기능

| 분야 | 내용 |
| --- | --- |
| 경제 | 잎 화폐, 상점(판매 · 구매 · 가공), 코인 |
| 성장 | 특별 마법 부여, 추가 강화 · 강화석 가공, 시즌패스(40단계) |
| 콘텐츠 | 퀘스트, 낚시 미니게임 · 대어, 선장 여행, 설산 원정 스토리(프롤로그 ~ 6장) |
| 대결 | 1:1 · 자유 대결장(PvP), 무기 겉모습 |
| 꾸미기 | 칭호 · 이름 색, 장식품(모자 · 날개 · 겨울 옷 등), 발자국 |
| 서버 관리 | 로비 보호, 관리자 기록, 디스코드 봇 연동(서버 켜짐 알림 등), SQLite 저장 |
| 기타 | 개인 땅(plot), 가방, 순위표, 튜토리얼 |

## 요구 사항

| 항목 | 버전 |
| --- | --- |
| Minecraft | 26.2 |
| Fabric Loader | 0.19.5 이상 |
| Fabric API | 0.160.0+26.2 |
| Farmer's Delight Refabricated | 26.2-3.6.26 |
| Java | 25 |

SQLite JDBC 드라이버와 [Fantasy](https://github.com/NucleoidMC/fantasy) 는 jar 안에 포함(jar-in-jar)되어 있어
따로 설치할 필요가 없습니다.

## 빌드

```bash
./gradlew build
```

결과물은 `build/libs/Log_ServerMod-<버전>.jar` 에 생깁니다.
JDK 25 툴체인을 Gradle 이 자동으로 찾아 쓰므로 `JAVA_HOME` 설정과 무관하게 빌드됩니다.

개발용 서버 · 클라이언트 실행:

```bash
./gradlew runServer
./gradlew runClient
```

## 디렉터리 구조

```
src/main/java/kr/servermod/   모드 소스 (기능별 패키지: shop, quest, pass, fishing, story, pvp ...)
src/main/resources/           fabric.mod.json, 믹스인 설정, 텍스처 · 모델 · 언어 파일
modpack/                      유저 배포용 모드팩(packwiz) 과 배포 스크립트 — modpack/README.md 참고
tools/                        텍스처 · GUI 생성 스크립트, 테스트 스크립트
docs/                         패치노트, 기획 문서, 스토리 대본
trailer/                      예고편 영상 작업물
backup.py                     저장소 전체를 git bundle 로 백업
```

## 배포

모드팩 갱신 절차는 [`modpack/README.md`](modpack/README.md) 에 정리되어 있습니다.

```bash
./gradlew build
python modpack/tools/release.py
```

## 라이선스

이 저장소의 소스 코드는 [MIT 라이선스](LICENSE) 로 배포됩니다.

Minecraft 는 Mojang Studios 의 상표이며, 이 프로젝트는 Mojang · Microsoft 와 관련이 없습니다.
Fabric API, Farmer's Delight Refabricated 등 의존하는 다른 모드와 라이브러리는 각자의 라이선스를 따릅니다.
