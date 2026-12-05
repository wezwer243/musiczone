# ZoneMusic (musiczone)

좌표로 지정한 구역에 들어가면 설정한 음악이 재생되는 **클라이언트 전용** Fabric 모드.
서버 설치 불필요, 본인에게만 들림. 계획서 v3 기준 (월드 구분은 **월드 이름 + 해시 시드**, 블록 지문 방식은 제거됨).

## 환경

- Minecraft **1.21 ~ 1.21.11**(1.7.0부터, Stonecutter로 버전별 jar 7개) / Fabric Loader / Fabric API / Java 21 / Yarn 매핑
- 빌드 도구: Gradle 9.7.1 + Loom 1.17 + **Stonecutter 0.10.1**(Gradle을 **JDK 25 이상**으로 실행해야 함, 컴파일 대상은 Java 21). 빌드 스크립트는 Kotlin DSL(`settings.gradle.kts`·`stonecutter.gradle.kts`·`build.gradle.kts`)
- 소스셋 분리 템플릿: `src/main`(공용, 사실상 빈 진입점), `src/client`(실제 코드 전부 여기)
- 패키지 루트: `com.gradientnick.musiczone.client`

## 빌드·실행

```
./gradlew buildAndCollect        # 7개 버전 전부 빌드 → build/libs/<모드 버전>/musiczone-<버전>+mc<노드>.jar
./gradlew :1.21.4:build          # 한 버전만
./gradlew :1.21.11:runClient     # 그 버전 개발용 클라이언트 (실행 폴더: 1.21.4 는 run/, 나머지는 versions/<노드>/run/)
./gradlew :1.21.11:tryClient     # 그 버전 배포 jar + Fabric API 만 넣은 일회용 실행 (실행 폴더 build/try/<노드>/, 오프라인이라 싱글만)
```

**runClient 는 지금 경로에서 실패한다**: 프로젝트 경로에 한글이 있으면 Loom 이 클래스패스 argfile 을 못 쓰고, 명령줄이 Windows 한도(32,767자)를 넘어 Gradle 이 클래스패스를 jar 하나로 줄이는데 그러면 Fabric Loader 가 "trying to load FabricLoaderImpl from target class loader"로 죽는다. 짧은 영문 경로에서 돌리면 된다(예: `subst M: <프로젝트 폴더>` 후 `M:`에서 실행, 끝나면 `subst M: /D`. **드라이브 매핑은 사용자에게 먼저 말하고 만들 것**). 빌드(`buildAndCollect`)와 `tryClient`(클래스패스가 짧음)는 지금 경로에서 문제없음. 인게임 확인은 `tryClient`로 버전마다 창을 띄우고 사용자가 만져 본 뒤 끄면 `build/try/<노드>/logs/latest.log`를 읽는 흐름.

## 멀티버전 (Stonecutter, 1.7.0)

소스는 하나(`src/`)이고 커밋 기준은 1.21.4. 노드마다 `versions/<노드>/build/generated/stonecutter/`에 그 버전용 소스가 만들어져 컴파일된다(`versions/`는 전부 생성물, 커밋 안 함).

| 노드(빌드 기준) | jar 가 받는 범위 | 비고 |
|---|---|---|
| 1.21.1 | 1.21 ~ 1.21.1 | jackson 포함(MC 미동봉) |
| 1.21.3 | 1.21.2 ~ 1.21.3 | |
| 1.21.4 | 1.21.4 | 커밋 기준(`vcsVersion`) |
| 1.21.5 | 1.21.5 | |
| 1.21.8 | 1.21.6 ~ 1.21.8 | |
| 1.21.10 | 1.21.9 ~ 1.21.10 | 1.21.9 는 Fabric API 에 월드 렌더 이벤트가 없어 **구역 경계선만 안 그림**(`ZoneRenderer.register` 가 `LinkageError` 를 잡음) |
| 1.21.11 | 1.21.11 | jackson·httpclient·httpcore·commons-logging 포함(MC 미동봉) |

- 버전마다 다른 값(Yarn·Fabric API·ModMenu·`minecraft` 범위·로더 최소)은 `stonecutter.properties.toml`, 공통 값(`mod_version`, lavaplayer 등)은 `gradle.properties`. 노드 추가는 `settings.gradle.kts`의 `versions(...)`와 toml 두 곳
- 버전 분기는 주석으로: `//? if >=1.21.9 {` … `//?} else {` … `//?}`. 지금 기준(1.21.4)에서 꺼진 쪽은 `/* … */`로 주석 처리된 채 커밋된다(그 안에는 `/* */`·javadoc 을 못 씀, `//` 만). 한 줄만이면 `//? if <1.21.6` 다음 줄
- **분기를 줄이는 규칙**: 버전마다 시그니처가 다른 오버라이드는 껍데기만 두 벌 두고 본문은 버전 무관 메서드로 뺀다(`handleKey`·`seekPress`·`pressAt`·`keyDown` 등). 새 입력 처리를 넣을 때도 이 방식으로
- 버전별 차이(전부 컴파일로 확인): 파일 끌어다 놓기 `filesDragged`(≤1.21.3) → `onFilesDropped`; GUI 행렬 z 이동은 <1.21.6 만(1.21.6+ 는 2D 행렬, 나중에 그린 것이 위); 입력 메서드 `Click`·`KeyInput`(1.21.9+), `KeyBinding.Category`(1.21.9+, 번역 키 `key.category.musiczone.main`, 옛 키 `key.categories.musiczone` 도 유지); 월드 렌더 이벤트 `rendering.v1.WorldRenderEvents.AFTER_TRANSLUCENT`(≤1.21.8) → `rendering.v1.world.WorldRenderEvents.BEFORE_TRANSLUCENT`(1.21.10+, 카메라 위치는 `gameRenderer.getCamera().getCameraPos()`); 선 레이어 `RenderLayer.getLines()` → `RenderLayers.lines()` + 정점 `lineWidth`(1.21.11)
- 구역 상자는 `ZoneRenderer.drawBox`가 12변을 직접 그린다(바닐라 `WorldRenderer.drawBox` → `VertexRendering.drawBox` → 1.21.11 삭제). `FlatButton`·`ToggleRow`는 `ClickableWidget` 기반(1.21.11 에서 `PressableWidget.renderWidget` 이 final), Enter·Space 누르기는 `pressByKey`
- 믹스인 대상(`MusicTracker.tick`·`current`·`stop`, `SoundManager.soundSystem`, `SoundSystem.sources`, `BiomeAccess.seed`, `Source.pause`·`resume`)은 7개 버전 모두 같은 이름(jar 로 확인) → 믹스인은 분기 없음
- `HudRenderCallback`은 1.21.11 까지 있어(deprecated) 그대로 씀. 플레이어 좌표는 `getX()/getY()/getZ()`(`Entity.getPos()` 는 1.21.9+ 에 없음)
- 검증 상태(2026-12-05): 7개 노드 빌드 성공. 7개 모두 `tryClient`(배포 jar + Fabric API 만, 실제 난독화 게임)로 사용자가 싱글 월드에서 직접 돌림 — 지팡이 pos1·pos2, `/zm create`, 유튜브 링크 추가, 재생 시작까지 로그에 오류 없음, 화면 쪽(경계선·GUI·미니 플레이어)은 사용자가 문제를 말하지 않음(항목별로 확인받은 것은 아님). **아직 안 한 것**: 구간 jar 를 범위의 다른 버전(1.21, 1.21.2, 1.21.6·7, 1.21.9)에서 돌리기, 실제 런처·멀티 서버에서 돌리기

## 확정된 결정사항

- 구분 단위: 서버 주소 → 해시 시드 → 월드(차원) 이름 → 구역 좌표 → 트랙 (2026-09-12 시드 추가, 같은 날 인게임에서 시드 읽기·판정 동작 확인됨, 프록시 하위 서버 구분도 실서버에서 확인됨)
- **팩 = 서버 단위, 구역 = 월드 단위** (2026-11-07, 1.3.0, 팩 formatVersion 2): 팩은 서버 주소로 고르고, 각 구역(`Zone.world`·`Zone.seed`)과 기본 음악은 만든 월드(차원·시드)를 기억한다. 프록시 서버의 로비·채널 구역을 한 팩에 담음. 기본 음악은 월드별(`ZonePack.defaults`, Zone 형식, 좌표 미사용). 옛 팩(v1: 팩에 차원·시드, `defaultTracks`)은 읽을 때 `ZonePack.migrateFromV1`이 구역·기본 음악으로 내리고 팩은 `*`로 넓힘(배포된 옛 팩 없음, 사용자 확인). 같은 날 dose.kr 로비·채널에서 인게임 동작 확인됨
- 오디오: **lavaplayer 2.x** (`dev.arbjerg:lavaplayer`) + **youtube-source v2** (`dev.lavalink.youtube:v2`)
- 재생 파이프라인: lavaplayer(별도 스레드) → `PcmRingBuffer` → `LavaAudioStream`(MC `AudioStream` 구현) → `ZoneSoundInstance`(`TickableSoundInstance` + `FabricSoundInstance`, 카테고리 `MUSIC`)
- PCM: 48kHz 스테레오 16bit 리틀엔디언. 버퍼 비면 **무음 반환** (빈 버퍼 = 스트림 종료로 처리될 수 있음)
- 유튜브 기능 포함, 기본값 **켬**. OAuth·poToken 안 씀
- 음원 소스: `local:상대경로`(**`.minecraft/zonemusic/music/` 안만 허용, 하위 폴더 가능, `..` 금지**), HTTPS 링크만, 유튜브 링크
- 구역 판정: 5틱마다, 블록 좌표 min·max 양쪽 포함, priority 높은 쪽 → 같으면 부피 작은 쪽, 퇴장은 다음 판정(5틱)에도 밖이면(기본 음악이 있으면 그 판정에 바로 기본 음악으로, 곡 유지는 `exitDelayMs`가 담당)
- 새 구역 트랙 목록에 재생 중인 곡이 있으면 끊지 않고 이어 재생
- 명령어: `/zm` — Fabric **클라이언트 명령어**로만 등록 (서버 전송 금지)
- 공유: 팩 JSON 파일 또는 `ZM1:` + Base64(압축 JSON) 클립보드 문자열. 가져오기는 미리보기 → `confirm` 2단계
- 설정·데이터 위치: **`.minecraft/zonemusic/` 한 곳**(settings.json, packs/, titles.json, export/, import/, music/). 1.6.1 전에는 음악만 여기, 나머지는 `config/zonemusic/`였고, 처음 실행 때 `ConfigIO.migrateLegacy`가 옛 폴더 내용을 옮김(같은 이름이 이미 있으면 옛 자리에 남김, 빈 옛 폴더는 삭제). 팩 파일 이름은 팩 이름을 소문자로 바꾸고 `[a-z0-9가-힣_-]` 밖 문자(이어지면 한 덩어리)를 `_` 하나로 바꾼 것(비거나 `_`뿐이면 `pack`, 겹치면 `_2`). 음악 파일은 `zonemusic/music/` (2026-09-11 config 밖으로, 2026-11-08 1.6.1에서 나머지도 합침)
- 만들지 않는 것: 서버 연동, 플레이어 간 동기화, 유튜브 OAuth. 프록시 하위 서버 구분은 해시 시드로만 하고(시드가 같은 복사 월드는 구분 못 함) 그 이상은 안 만듦

## 클래스 배치

| 패키지 | 클래스 |
|---|---|
| (루트) | `ZoneMusicClient` (진입점), `Lang`(번역 문구 `Lang.t`), `MusiczoneDataGenerator`(템플릿에서 남은 빈 datagen 진입점) |
| `config` | `Settings`, `ConfigIO` |
| `pack` | `ZonePack`, `Zone`, `PackManager`, `PackCodec`, `ImportPreview`, `TrackSpec`(`#시작-끝` 구간 해석·시간 형식) |
| `world` | `WorldContext` |
| `zone` | `ZoneTracker`, `SelectionWand`(막대기 지팡이, `AttackBlockCallback`·`UseBlockCallback`), `ZoneRenderer`(경계선) |
| `audio` | `MusicController`, `LavaBridge`, `PcmRingBuffer`, `LavaAudioStream`, `ZoneSoundInstance`, `TrackTitles`(음원 제목 캐시), `PcmSource`(PCM 공급 인터페이스), `SinePcmSource`(`/zm debug sine` 사인파) |
| `command` | `ZmCommand`, `NameArgumentType`, `CoordArgumentType`(`/zm pos1 x y z`, `~` 상대 좌표) |
| `gui` | `ZoneMusicScreen`(구역/설정 탭), `ImportConfirmScreen`, `DropConfirmScreen`(파일 끌어다 놓기 확인), `NowPlayingToast`(곡 제목 화면 알림, HUD), `MiniPlayerScreen`(단축키 미니 플레이어), `ModMenuIntegration`(ModMenu 있을 때만 로드, 선택 의존성) |
| `gui.widget` | `Theme`(색·그리기), `FlatButton`, `ToggleRow`, `SliderRow`, `CycleRow`, `FlatTextField`, `FlatList` — 바닐라 텍스처 없는 직접 그린 위젯 |
| `mixin` | `MusicTrackerMixin` (구역 음악 중 바닐라 BGM 차단), `BiomeAccessAccessor` (해시 시드 읽기), `SoundManagerAccessor`·`SoundSystemAccessor` (재생 소스 일시정지, 1.5.6) |

`src/main`에는 빈 `Musiczone`(main 진입점)과 빈 믹스인 설정 `musiczone.mixins.json`만 있다. 실제 믹스인은 `src/client/resources/musiczone.client.mixins.json`(client 환경 전용).

## 개발 단계 진행 상황

- [x] 0. 환경·검증 — 빌드 확인 + 사인파 PCM 재생 실험 (2026-09-11 인게임에서 사인파 청취 확인됨)
- [x] 1. 팩·구역 시스템 — `/zm debug world`, 팩 로드, `ZoneTracker`, 채팅으로 입장/퇴장 표시 (코드 완료, 인게임 확인 필요)
- [x] 2. 로컬 재생 — lavaplayer, 링 버퍼, MP3, 페이드, 바닐라 음악 차단 (코드 완료·빌드 성공, **인게임 MP3 재생 확인 필요**)
- [x] 3. HTTPS 링크 — 오류 처리, 경계 `preloadDistance`(기본 16) 블록 접근 시 첫 트랙 사전 해석(링크·유튜브만, 캐시 8개·10분)
- [x] 4. 유튜브 — youtube-source **스냅샷 f45bbb7a(2026-08-19)** 사용. 정식 1.18.2는 "로그인 필요" 영상(ANDROID_VR 거부)을 못 틀지만 스냅샷은 IOS·ANDROID로 재생됨(MC 밖 테스트로 확인). 클라이언트 순서 ANDROID_VR → IOS → ANDROID → TVHTML5_SIMPLY → WEB → WEB_EMBEDDED → MUSIC. WEB은 SABR(URL 없는 형식)·MWEB은 sig 추출 실패로 사실상 못 씀. 2026-09-11 인게임에서 66분짜리 플레이리스트 영상 재생 확인됨
- [x] 5. 공유 — `/zm export`(클립보드 ZM1:)·`/zm export file`, `/zm import`(클립보드)·`/zm import file <이름>`(zonemusic/import/), 미리보기 → `confirm [here]`
- [x] 6. 편의 — 재생 모드, 막대기 지팡이, 구역 경계선 표시(`ZoneRenderer`, 지팡이 켜짐 또는 `/zm show`), 팩 기본 음악(처음엔 `ZonePack.defaultTracks`, 1.3.0부터 월드별 `ZonePack.defaults`. 구역 밖에서 가상 구역 `(기본)`으로 재생, `/zm default ...`)
- [x] 7. 배포 준비 — README.md, THIRD_PARTY_NOTICES.md(jar에 포함), 버전 1.7.0(로더 요구는 노드별, 1.21.4 는 >=0.16.9), 아이콘 없음(AI 생성이라 1.6.2에서 삭제, Modrinth 규칙), 네이티브 축소(29MB→14MB). **macOS(Apple Silicon)·Linux 실기 테스트는 미완**(darwin 유니버설·linux-x86-64·linux-aarch64 네이티브만 포함)

단계가 끝나면 위 체크박스를 갱신할 것.

**버전 규칙**: 코드를 수정할 때마다 `gradle.properties`의 `mod_version`을 하나씩 올린다(기능 추가·버그 수정 → 패치 자리 +1, 큰 변화면 마이너 +1). 위 7단계 항목의 버전 표기도 같이 갱신.

## 구현 메모 (0·1단계에서 확정)

- 사운드 등록: `assets/musiczone/sounds.json`의 `zone_music`이 `fabric-sound-api-v1:empty`를 `stream: true`로 가리킴. `ZoneSoundInstance.getAudioStream`이 `LavaAudioStream`을 돌려줌
- 바닐라 `Source.setStream`은 **1초 버퍼 4개**를 즉시 요청 → `LavaAudioStream.read`는 요청 크기와 무관하게 최대 0.25초만 반환(지연 ≤1초), 부족하면 0.1초 무음으로 채움
- `WorldContext`: server = 멀티는 주소(소문자, `:25565` 제거), 싱글은 `local:<월드 이름>`(`getLevelName`, 대소문자 그대로. 이름이 같은 세이브는 같은 팩); world = 차원 ID (`minecraft:overworld`); seed = 해시 시드 16자리 hex
- 해시 시드: 서버가 `CommonPlayerSpawnInfo.seed()`로 보낸 값을 `ClientWorld`가 `BiomeAccess.hashSeed()`로 한 번 더 해시해 `BiomeAccess.seed`(private)에만 둔다. `BiomeAccessAccessor`로 읽음(`client.world.getBiomeAccess()`). 이중 해시지만 같은 월드면 항상 같음. 읽기 실패 시 `0000000000000000`. 네더·엔드는 오버월드와 같은 시드라 차원 ID와 함께 판정. 접속마다 시드를 바꿔 보내는 서버는 `/zm pack seed *`로 끔. 팩 JSON에 `seed` 필드 없으면 `*`(옛 팩 호환)
- 팩 `server`/`world`/`seed` 필드와 구역 `world`/`seed` 필드는 `*` 와일드카드 허용. **1.3.0부터 팩은 서버만 정한다**: 팩 생성·`import confirm here` 때 `ZonePack.targetTo`가 `server`만 지금 서버로 채우고 팩의 `world`·`seed`는 `*`(팩 전체 추가 조건으로 남아 있을 뿐 보통 안 씀). 차원·시드는 구역마다(`Zone.bindTo`). 구역 JSON에 `world`/`seed`가 없으면 `Zone.normalize`가 `*`로 채움. GUI 팩 탭 "적용 대상"은 서버 줄 하나(`targetRow`, 선택지는 지금 값·`*`·팩의 기존 값, 실제 값은 툴팁)와 "구역별 월드" 안내. 임의 주소 입력은 명령어(`/zm pack server`)로만. 팩 전체 `seed`가 따로 걸려 서버·차원은 맞는데 시드만 다르면(`matchesExceptSeed`) 팩 상태가 ◐
- 편집 대상 팩(1.2.0): `ZoneMusicClient.followWorld`가 월드(서버·차원·시드, 1.3.0부터 팩은 서버만 보므로 사실상 서버)가 바뀔 때마다 `settings.activePack`을 그 월드에 맞는 팩(`packFor`: 켜진 팩 우선)으로 바꾸고, 맞는 팩이 없으면 비운다 → GUI·명령어가 "이 월드용 팩 없음"으로 보임(예전엔 고정돼서 프록시 로비 채널에서도 다른 채널 팩이 보였음). 같은 월드 안에서 사용자가 고른 팩은 다음 전환까지 유지. 새 팩은 `createPackHere`(이름=서버 주소, 겹치면 `이름 (2)`, `PackManager.uniqueName`). `PackManager.rename`은 파일도 새 이름으로 옮김(`/zm pack rename`)
- 구역별 월드(1.3.0): 판정(`ZoneTracker.find`)·경계선(`ZoneRenderer`)·사전 로딩은 `zone.appliesIn(ctx)`인 구역만. 경계선은 **편집 중인 팩(`activePack`)의 구역만**, 카메라에서 160블록 안만 그림(하늘색 구역·초록 지금 구역·노랑 pos1·pos2). 기본 음악은 `pack.defaultFor(ctx)`(정확히 이 월드 → 와일드카드), 편집은 `defaultForEdit(ctx)`(정확히 묶인 항목 → 이 월드에 적용되는 `*` 항목 → 없으면 이 월드에 묶인 빈 항목 생성, 곡 없는 항목은 로드 시 삭제). 구역 생성 시 `zone.bindTo(ctx)`. 구역 이름은 팩 전체에서 유일(명령어가 이름으로 찾음). GUI 구역 목록은 기본 음악(이 월드) → 이 월드 구역 → 다른 월드 구역(○, 흐리게, "다른 월드"). `/zm pack seed|world *|here|값`은 팩의 **모든 구역·기본 음악**에 적용(시드를 매번 바꾸는 서버는 `/zm pack seed *`). `targetTo`는 서버만 바꾸고, 가져오기 "이 서버용"은 구역이 한 월드뿐이면 `rebindSingleWorld`로 지금 월드로 옮김. 이어 재생 키·`sameZone`에 구역 월드 포함
- GUI 팩 관리(1.2.0, 1.3.0에서 서버 단위로 정리): 탭 구역/**팩**/설정. 팩 탭 = 왼쪽 팩 목록(상태 점 ● 이 서버 팩·재생됨/◐ 팩 전체 시드 조건만 달라 재생 안 됨/○ 다른 서버/× 꺼짐, 짧은 적용 대상) + "+ 이 서버용 새 팩"·"팩 파일 다시 읽기", 오른쪽 = 이름 변경·상태·"이 서버로"(맞지 않을 때만)·팩 켜기·적용 대상(서버 줄만, 설정 탭에서 옮김)·구역 편집 →/내보내기/팩 삭제(두 번). 머리줄 팩 버튼은 드롭다운(z 400으로 위에 그림, 열려 있으면 `mouseClicked`가 먼저 가로챔, Esc로 닫기). 구역 탭은 편집 중인 팩이 여기서 재생 안 되면 "구역" 제목 옆에 "⚠ 다른 서버 팩"(꺼진 팩이면 "⚠ 꺼진 팩", 시드 조건만 다르면 "⚠ 시드 조건이 다른 팩") + 이 서버 팩이 있으면 "전환", 없으면 "새 팩" 버튼. 화면이 열린 채 편집 대상이 바뀌면 `tick`에서 다시 짬(`builtForPack`)
- 명령어는 "현재 팩"(`settings.activePack`, 없으면 현재 월드에 맞는 팩 자동 선택) 기준. 명령어 출력에서 팩의 적용 대상은 `ZonePack.describeTarget()`으로만 표시(팩의 `world`·`seed`는 1.3.0부터 보통 `*`라 직접 찍지 않음, `/zm pack create` 메시지 1.5.7에서 정리). `/zm pos1`·`/zm pos2`(인자 없으면 서 있는 위치, `<x> <y> <z>` 지정 가능·`~` 상대 좌표는 `CoordArgumentType`, 바닐라 `BlockPosArgumentType`은 ServerCommandSource가 필요해 못 씀) → `/zm create <구역>` → `/zm add <음원>`(서 있는 구역) 순. 팩이 없으면 `/zm create` 시 자동 생성
- 이름 인자는 `NameArgumentType`(공백까지 아무 문자, 한글 OK, 따옴표 선택). 바닐라 `string()`은 한글을 따옴표 없이 못 읽으므로 쓰지 말 것. `/zm add`는 첫 단어가 현재 팩의 구역 이름이면 구역 지정, 아니면 전체를 음원으로 해석
- 라이브러리 번들: Loom `include`(jar-in-jar)로 lavaplayer 2.2.7, lava-common, youtube-source v2·common(스냅샷 `f45bbb7a…-SNAPSHOT`, `gradle.properties`의 `youtube_source_version`, 저장소 `maven.lavalink.dev/snapshots`), nanojson 1.7, rhino·rhino-engine 1.7.15, jsoup 1.16.1, org.json 20240303, jetbrains-annotations 24.0.0. **lavaplayer-natives는 `include`가 아니라** `trimLavaNatives` 작업이 win-x86-64·darwin·linux-x86-64·linux-aarch64만 남긴 jar(`gradle/lavaplayer-natives.fabric.mod.json`을 넣어 모드로 만듦)를 `jar` 블록에서 `META-INF/jars`에 직접 넣고 `fabric.mod.json`의 `jars`에 등록. **jackson·httpclient·httpcore·commons-*·slf4j는 MC 동봉분을 사용**(동봉하지 않는 1.21~1.21.1·1.21.11 노드만 `build.gradle.kts`의 `bundleJackson`·`bundleHttpClient`로 포함)하며, 개발 실행에서도 같은 jackson 2.13.4(databind는 2.13.4.2)로 `force` 고정. jar 크기 약 14MB(축소 전 29MB). ModMenu는 `modImplementation`(번들 안 함, `suggests`, 버전은 노드별 `deps.modmenu`). 개발 로더는 0.19.3이지만 `fabric.mod.json` 요구는 노드별 `mod.loader_min`
- 재생 흐름: `MusicController`(클라이언트 스레드) → lavaplayer `AudioPlayer` → 피더 스레드가 `PcmRingBuffer`(5초)에 기록 → `ZoneSoundInstance`. 곡 끝 판정은 링이 빈 뒤 24틱 대기(OpenAL 큐 잔여분). 사운드 인스턴스가 엔진에서 사라지면 최대 3회 재생성. **마스터 볼륨 0이면 바닐라 `SoundSystem.play`가 조용히 재생을 건너뛰고(0으로 내릴 때 `stopAll`도 함)** → 이때는 인스턴스만 내리고 링이 찬 채 대기, 볼륨이 돌아오면 그 위치에서 페이드인(재시작 횟수 안 셈, 1.1.1)
- GUI: 외부 UI 라이브러리 없음(Cloth Config·owo 없음). 1.1.0부터 `gui.widget`의 직접 그린 위젯(`Theme` 색, 강조색 초록 `0xFF3DDC84`)으로 전면 교체. 구성은 머리줄(제목·탭·팩 선택·닫기) / 본문 / 아래 재생 막대(지금 곡·진행 막대·멈춤/재생·다음·내보내기·가져오기, 상태 메시지는 5초 동안 지금 곡 자리에). **480×270(1080p 자동 배율 4)에서 겹치지 않게** 맞춤. 패널은 `renderBackground`에서 그려야 위젯 아래에 깔림. 구역 삭제·기본 음악 비우기·범위·팩 삭제는 두 번 눌러야 실행(3초). `FlatList` 스크롤바는 4px 막대지만 오른쪽 10px를 잡는 영역으로, 손잡이를 잡은 지점 유지(1.5.2). `FlatTextField`는 바닐라 배경을 끄고 위젯을 글자 줄 크기로 둔 뒤 클릭 판정만 바깥 상자로 넓힘. 열기: `/zm gui`(채팅 닫힘 뒤 열리도록 `client.send`로 지연), 키바인드 `key.musiczone.open`(기본 미지정), ModMenu 설정 버튼. 편집은 즉시 `PackManager.save` + `tracker.invalidate`. **유튜브 허용 설정은 GUI에 넣지 않기로 함(사용자 요청)** — 명령어 `/zm set youtube` 만
- 트랙 문자열 뒤 `#시작` / `#시작-끝`(`TrackSpec`)으로 구간 지정. 검증·식별자 변환·파일 존재 확인은 모두 `TrackSpec.stripFragment` 후에. 재생 위치는 `PcmRingBuffer.totalReadBytes`로 계산(스피커보다 ≤1초 앞섬)
- OGG 탐색: lavaplayer 2.2.7의 OGG는 재생 전 `setPosition` 시 `downstream` NPE로 실패 → OGG(`LocalAudioTrack`/`HttpAudioTrack`의 컨테이너 probe 이름 `ogg`)는 피더 탐색 요청으로 처리
- 위치 이동(1.1.2): `MusicController.seek(ms)` — GUI 진행 막대 클릭·드래그(놓을 때 이동, 호버 시 툴팁), `/zm seek 1:30|+10|-10`. `Session.seekTargetMs`+`seekGen`을 올리면 피더가 다음 프레임에서 `setPosition`, 타임코드가 [목표-1초, 목표+3초] 밖인 프레임은 버리다가(최대 8초, **프레임 개수로 세면 안 됨**) 맞는 프레임이 오면 링 비우고 `startPositionMs` 재계산 후 `seekAppliedGen` 맞춤. 대기 중엔 사운드 인스턴스를 내리고 새 데이터가 쌓이면 0.25초 페이드인. 피더가 곡 끝까지 읽어 끝났으면 `makeClone`으로 다시 염. 15초 안에 안 되면 실패 처리. 구간(`#시작-끝`) 안으로 제한, 탐색 불가 스트림은 거부. **`LavaBridge`에서 `setUseSeekGhosting(false)` 필수**(1.1.3): 켜져 있으면 탐색 중에 5초 버퍼의 옛 프레임을 계속 내보내 유튜브처럼 느린 탐색에서 옛 위치가 재생됨
- **`LavaAudioStream.close()`는 링을 닫으면 안 됨**(1.1.4): 사운드 인스턴스를 내리면 엔진이 스트림을 닫는데, 위치 이동·마스터 볼륨 0·인스턴스 재생성은 같은 링을 계속 쓴다. 링 수명은 `Session.release()`만 관리
- 파일 끌어다 놓기(1.1.3): `ZoneMusicScreen.onFilesDropped` — 음악 확장자(mp3·ogg·oga·opus·wav·flac·m4a·mp4·aac·webm·mka) 파일·폴더(깊이 4)를 작업 스레드에서 `zonemusic/music/` 바로 아래로 복사(이미 music 폴더 안이면 그 경로 사용, 같은 이름은 내용 같으면 재사용·다르면 `이름 (2).확장자`), GUI에서 선택한 구역(또는 기본 음악)에 `local:` 로 추가. 중복·50곡 상한·음악 아닌 파일은 상태줄에 개수 표시. 1.1.5부터 놓으면 바로 넣지 않고 `DropConfirmScreen`(파일명·크기 목록, "N곡 추가"/취소) → 확인 후 복사, 복사 중엔 본문 가운데 진행 카드(파일 n/N·이름·바이트 기준 막대). 복사는 `.part` 임시 파일에 쓴 뒤 이름 변경
- 퇴장 유예(`exitDelayMs`, 기본 2초): 실제 구역→밖/기본음악 전환은 `MusicController.exitPending`으로 미루고, 그 안에 같은 구역에 돌아오면 그대로 계속. 페이드아웃 중(`fadingOut`)인 같은 구역 세션도 되살림. 다른 실제 구역 입장은 즉시 전환
- 곡 알림(1.4.0): `settings.songNotice` = `toast`(기본, 화면 오른쪽 위 카드 4초, 상태 효과가 있으면 그 아래)·`chat`(예전 "▶ 제목")·`off`. 명령어 `/zm set notice toast|chat|off`, 설정 탭 "곡 알림". `MusicController.startPlayback` → `ZoneMusicClient.announceSong`. `HudRenderCallback`으로 그림. `showZoneMessages`는 이제 입장·퇴장 채팅만
- 구역 범위·이름 수정(1.4.0): GUI 구역 머리줄 [이름](누르면 이름 자리가 입력 칸, Enter 확인·Esc 취소)·[범위](찍어 둔 pos1·pos2로, 두 번 눌러 확인, 곡 유지, 지금 월드로 다시 묶음). 머리줄 버튼은 높이 14, 아래 설명 줄은 전체 폭. 명령어 `/zm resize <구역>`, `/zm rename <구역> <새 이름>`. 이름 검사는 `ZoneMusicScreen.zoneNameProblem`(빈 이름·길이·"(기본)"·중복)
- 미니 플레이어(1.5.0): 키 `key.musiczone.mini`(기본 I, 1.5.1. 조작 설정 ZoneMusic 항목. 사용자 환경에서 한글 패치 IME 전환 키도 I)로 여는 작은 `Screen`(210×64, 위치는 `settings.miniPlayerPos` 네 모서리·기본 오른쪽 위, `/zm set miniplayer`, 1.5.3. 오른쪽 위는 상태 효과 있으면 그 아래). 게임 안 멈춤·배경 흐림 없음(`renderBackground`에서 패널만). 상태·구역 / 제목 / 진행 막대(클릭·꾹 눌러 끌기로 위치 이동, 1.5.2) / 멈춤·재생, 다음, 전체 볼륨, ⚙(전체 GUI). 같은 키·Esc·바깥 클릭으로 닫힘. 게임 중엔 마우스가 시점에 묶여 있어 HUD는 클릭 불가 → 화면 방식
- 서버 팩 자동 생성(1.5.0): `followWorld`에서 멀티 서버(싱글 제외)에 그 서버용 팩(꺼진 팩 포함)이 없으면 `createPackHere`로 빈 팩 생성
- 일시정지(1.4.1): 재생 막대의 "■ 정지"(곡을 끄고 구역을 나갔다 와야 다시 재생 → 기본 음악은 다시 켤 방법이 없어 불편)를 "|| 멈춤 / ▶ 재생" 토글로 교체. `MusicController.userPaused`(메모리만). 멈춤은 `setPaused` → `holdSource(true)`로 바로 소스를 일시정지한다(focusGain을 거치지 않음, 크로스페이드 중이던 이전 곡은 바로 정리). **1.5.6부터 멈춤은 OpenAL 소스 일시정지**: `SoundManagerAccessor`·`SoundSystemAccessor`로 `sources`에서 `Channel.SourceManager`를 찾아 `Source::pause`·`resume`. 인스턴스·엔진 큐를 버리지 않아 멈춘 지점에서 페이드·건너뜀 없이 이어짐. 바닐라 resumeAll 대비로 멈춤 중 매 틱 다시 pause. 창 비활성 일시정지도 0.3초 페이드 후 같은 소스 일시정지(돌아오면 resume + 0.3초 페이드인). 마스터 볼륨 0만 예전처럼 인스턴스 정지. 멈춘 동안 구역이 바뀌면 새 곡은 불러만 두고 알림도 안 띄움. 명령어 `/zm pause`(전환)·`/zm play`·`/zm stop`(=멈춤). 멈춘 상태에서 다음 곡(`skip`)을 누르면 재생도 다시 시작(1.5.3). 재생 중인 곡이 없으면(곡 없는 구역에 들어온 뒤 곡 추가 등, 구역 안이라 입장 이벤트가 다시 안 옴) `skip`이 `tracker.current()`(또는 재시도 대기 구역)를 처음부터 시작(1.5.4)
- 창 비활성(1.3.1): `settings.unfocused` = `pause`(기본)·`mute`·`play`, `/zm set unfocused`, 설정 탭 "창 비활성 시". `MusicController.tickFocus`가 매 틱 `isWindowFocused()`(필드 읽기라 부담 없음)로 `focusGain`(0.3초 램프)을 옮기고 모든 세션 볼륨에 곱함. pause는 gain이 0이 되면 OpenAL 소스 일시정지(`holdWanted`, 인스턴스 유지, 1.5.6), 돌아오면 resume 후 focusGain이 0.3초에 걸쳐 올라감. mute는 인스턴스 유지·볼륨만 0(곡은 흘러감)
- 이어 재생: `MusicController.resumePositions`(메모리, 팩/구역|음원 키, 1시간·64개). 곡 끝 10초 이내·5초 미만이면 저장 안 함. skip·자연 종료 시 삭제. 설정 `resumePlayback`. 구역에 다시 들어오면 그 구역에서 가장 최근에 위치를 기억한 곡부터 시작(`resumeIndex`, 1.6.3. 전에는 늘 0번·셔플 곡부터라 2번째 곡 이후는 이어지지 않았음)
- 크로스페이드: 이전 세션 `fadingOut` + 새 세션 동시 진행, 게인은 sin(fade·π/2). 새 사운드 인스턴스는 링에 0.5초 쌓인 뒤(최대 2초 대기) 생성해 앞부분 무음 제거
- 곡 제목: `TrackTitles`가 lavaplayer로 메타데이터만 읽어(재생 안 함, 동시 2개) 제목·작성자·길이를 GUI 곡 목록과 `/zm list`에 표시. 링크·유튜브 결과는 `zonemusic/titles.json`(최대 2000개)에 저장, 로컬 파일은 메모리만. 재생 시작·재생목록 확장 때 얻은 정보도 기록. 태그 없으면 파일명·링크 끝부분. 유튜브가 꺼져 있으면 유튜브는 조회 안 함
- 유튜브 재생목록(`list=` 또는 `/playlist`)은 추가 시점에 `MusicController.expandPlaylist`로 개별 영상 링크로 풀어 저장(구역당 50곡 상한)
- 믹스인 refmap 없음: Loom 1.17이 remapJar 시 믹스인 타깃 문자열을 intermediary로 직접 바꿔 넣는다(빌드 jar에서 `method_18669` 등 확인됨). 별도 refmap 설정 불필요
- **다국어(1.6.0)**: 화면·채팅·명령어·오류 문구는 전부 `assets/musiczone/lang/en_us.json`·`ko_kr.json`(키 `musiczone.*`)에 있고 게임 언어 설정을 따른다(그 밖의 언어는 영어). 코드에서는 `Lang.t("키 뒷부분", 인자…)`(내부적으로 `I18n.translate`, `String.format` 형식: `%s`, 순서 바꿀 땐 `%1$s`, 글자 `%`는 `%%`), 켬/끔은 `Lang.onOff`. 클래스 로딩 때 만드는 문구(예외 타입·화면 제목)는 `Text.translatable("musiczone.…")`. **새 문구를 넣을 때는 두 json 모두에 같은 키·같은 자리표시자 수로 추가**하고 한국어 문자열을 코드에 직접 쓰지 않는다. 로그(`LOGGER`)는 한국어 그대로. 영어가 길어서 버튼이 잘리지 않게 `ZoneMusicScreen.btnW(글자, 최소폭)`로 폭을 잡는다. 기본 음악 항목의 내부 이름 `"(기본)"`(`ZonePack.DEFAULT_ZONE_NAME`)은 팩 데이터라 바꾸지 않고, 표시는 `Zone.displayName()`. 초기화 때는 번역이 아직 없어 팩 로드 오류가 키로 남으므로 `CLIENT_STARTED`에서 팩을 다시 읽음
- 1.6.3 수정: `/zm pack seed`가 `word()`라 `*`를 못 받던 것 → `greedyString`. `/zm add <음원>`의 서 있는 구역 찾기(`zoneAtPlayer`)가 다른 월드 구역도 고르던 것 → `appliesIn`. 지팡이 왼쪽 클릭은 마지막 클릭 블록이 아니라 지금 pos1과 비교(명령어로 pos1을 바꾼 뒤 같은 블록 다시 찍기 가능). 구역 탭 경고는 시드만 다를 때 "⚠ 시드 조건이 다른 팩". 미니 플레이어 아래쪽 위치는 핫바와 가로로 겹치면 40 올림. 곡 추가 안내에 `/zm skip`. 명령어 허용 범위: fade 0~10000ms·exitdelay 0~30000ms(GUI 슬라이더는 0~5초·0~10초)
- 디버그: `/zm debug world`(서버·차원·시드·적용 팩), `/zm debug sine [초]`·`/zm debug stop`(0단계 사인파, `SinePcmSource`), `/zm set debug true`(월드 변경 채팅). `settings.preloadDistance`(0~64)는 명령어·GUI 없이 settings.json에서만
- 진입점 클래스 이름은 `ZoneMusicClient` (템플릿의 `MusiczoneClient` 삭제됨). 클라이언트 믹스인 패키지는 `com.gradientnick.musiczone.client.mixin`

## 주의사항

- 가져오기 검증 필수: formatVersion 1~2만(1은 `normalize` 전에 범위 검사 후 2로 이관), 구역 이름 중복(대소문자 무시) 거부, HTTPS 아닌 링크(host 필수)·상위 폴더 `local:` 경로 거부, 상한(512KB·구역 500·기본 음악 항목 500·구역당 50곡·이름 64자·음원 1024자). 팩 파일 읽기(`PackManager`)도 같은 검증
- 로드 실패 시 채팅 오류는 **한 번만**, 다음 트랙으로 넘어가고 목록 전체가 실패하면 2초부터 두 배씩 최대 60초 간격으로 재시도. 사운드 인스턴스 재생성 3회를 다 쓰면 알림 없이 다음 곡
- lavaplayer 네이티브 라이브러리는 OS별 호환 확인 필요 (특히 Apple Silicon)
- 배포 시 라이브러리 라이선스 고지 포함, 음원·타인의 팩은 모드 파일에 포함 금지
- Modrinth 규칙 대응(1.5.8): 작성자는 **Lv55**로 통일(`LICENSE.txt`·`fabric.mod.json` authors, 라이선스 All-Rights-Reserved, `contact`는 링크 생길 때까지 비움. `maven_group`·패키지 `com.gradientnick`은 코드 식별자라 그대로). `fabric.mod.json` description은 영어. README 맨 앞에 영어 설명(기능·이유·필수 정보·UI 언어·네트워크 접속 고지·유튜브 약관 주의), 한국어 본문에도 "네트워크 접속" 절. 외부 접속 동작(재생·재생목록 풀기·제목 조회·사전 해석)을 바꾸면 README 두 언어의 고지도 같이 고칠 것. Modrinth 페이지에서 직접 할 것: Client Required / Server Unsupported, 의존성 Fabric API Required·ModMenu Optional, AI 생성물 공개 표시 판단
