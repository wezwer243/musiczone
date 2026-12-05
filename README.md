# ZoneMusic

**English** · [한국어](#한국어)

ZoneMusic is a **client-side** Fabric mod that plays music you choose when you walk into an area defined by coordinates.
Nothing is installed on the server, and only you hear the music.

**What it does**
- Mark two corners (stick wand or `/zm pos1`, `/zm pos2`) and create a zone with `/zm create <name>`.
- Add tracks to a zone: local files (mp3, ogg, wav, flac…), HTTPS links, YouTube videos and playlists. You can also play only part of a track (`song.mp3#1:00-2:30`).
- Zones remember the world they were made in (dimension + world seed), so lobby/channel sub-servers behind a proxy stay separate. You can also set "default music" that plays outside any zone.
- Crossfade between zones, resume where you left off, pause/seek, now-playing toast, mini player (key **I**), in-game editor (`/zm gui`).
- Share zone packs with a clipboard string (`/zm export` / `/zm import`) or a JSON file.

**Why use it**
Give your base, town or server spots their own soundtrack without any server plugin, and share the setup with friends.

**Before you download**
- Requires Minecraft 1.21 – 1.21.11 (pick the file for your version), Fabric Loader, Fabric API, Java 21. ModMenu is optional.
- The in-game interface is available in English and Korean and follows your Minecraft language setting.
- Bundled native audio codecs cover Windows x64, macOS (Intel and Apple Silicon) and Linux x64/arm64. macOS and Linux have not been tested on real hardware yet.
- **Network access**: the mod connects only to the links you add yourself (HTTPS links and YouTube). It contacts them to play tracks, to expand a YouTube playlist into its videos when you add one, to read track titles and lengths for the track list, and to pre-load the first track when you come within 16 blocks of a zone. YouTube playback uses YouTube's public endpoints through the youtube-source library, without login, OAuth or poToken. No account information or personal data is sent, and the mod has no server of its own. Local files never leave your computer.
- YouTube playback depends on YouTube and may stop working without notice. Use it in line with YouTube's Terms of Service. Videos that require login (for example age-restricted ones) may not play.
- Music files and other people's packs are not included.

Quick start: `/zm wand` → left-click a block (pos1) and right-click another (pos2) with a stick → `/zm create room` → stand inside and `/zm add song.mp3` (file in `.minecraft/zonemusic/music/`) or `/zm add https://youtu.be/...`. `/zm help` shows a short command summary.

---

## 한국어

좌표로 지정한 구역에 들어가면 설정한 음악이 재생되는 **클라이언트 전용** Fabric 모드입니다.
서버에 설치할 필요가 없고 소리는 본인에게만 들립니다.

- Minecraft 1.21 ~ 1.21.11(버전에 맞는 파일 사용) / Fabric Loader / Fabric API 필요 / Java 21
- 음원: 로컬 mp3·ogg·wav·flac 등, HTTPS 링크, 유튜브 링크
- 구역은 팩 단위로 저장되며 클립보드 문자열이나 JSON 파일로 다른 사람과 공유할 수 있습니다
- ModMenu는 선택 사항입니다

## 설치

1. 게임 버전에 맞는 `musiczone-<버전>+mc<게임 버전>.jar`를 `mods/` 폴더에 넣습니다. 파일 이름의 게임 버전이 받는 범위: `mc1.21.1` = 1.21~1.21.1, `mc1.21.3` = 1.21.2~1.21.3, `mc1.21.4`, `mc1.21.5`, `mc1.21.8` = 1.21.6~1.21.8, `mc1.21.10` = 1.21.9~1.21.10, `mc1.21.11`. (1.21.9에서는 구역 경계선 표시만 안 됩니다.)
2. 같은 게임 버전용 Fabric API도 `mods/`에 있어야 합니다.
3. 모드는 아래 폴더를 씁니다(`music/`·`packs/`·`settings.json`은 처음 실행 때, 나머지는 처음 쓸 때 생깁니다).

```
.minecraft/zonemusic/
  music/          ← 음악 파일을 여기에 (하위 폴더 가능)
  packs/          ← 팩 파일
  export/ import/ ← 팩 파일 내보내기·가져오기
  settings.json   ← 설정
  titles.json     ← 곡 제목 캐시
```

1.6.1 전 버전에서 쓰던 `config/zonemusic/`의 설정·팩은 처음 실행할 때 자동으로 이 폴더로 옮겨집니다.

포함된 네이티브 코덱은 Windows x64, macOS(Intel·Apple Silicon), Linux x64·arm64용입니다. macOS·Linux는 아직 실기 테스트를 하지 않았습니다.

## 구역 만들기 (전체 흐름)

월드에 들어간 뒤 채팅창에 입력합니다. 모든 명령어는 `/zm`으로 시작하고 서버로 전송되지 않습니다.

```
/zm wand                 막대기 지팡이 켜기 (다시 치면 끔)
                         막대기를 들고 블록 왼쪽 클릭 = pos1, 오른쪽 클릭 = pos2
/zm create 거실           두 점을 모서리로 하는 구역 생성
/zm add 노래.mp3          서 있는 구역에 곡 추가 (zonemusic/music/노래.mp3)
/zm add https://...       링크나 유튜브 주소도 그대로
/zm wand off              다 만들었으면 지팡이 끄기
```

- 지팡이가 켜져 있는 동안은 막대기로 블록을 부수거나 쓸 수 없습니다.
- 지팡이 대신 `/zm pos1`, `/zm pos2`로 서 있는 위치를 찍어도 되고, `/zm pos1 100 64 -20`처럼 좌표를 직접 넣어도 됩니다(`~10 ~ ~-5` 같은 상대 좌표 가능).
- 화면(`/zm gui`)에서도 두 점을 찍은 뒤 이름을 넣고 "생성"을 누르면 구역이 만들어집니다.

### 팩과 월드

- **팩 = 서버 하나.** 멀티 서버에 처음 들어가면 그 서버용 빈 팩이 자동으로 만들어지고(이름 = 서버 주소), 싱글 월드는 첫 구역이나 기본 음악을 만들 때 생깁니다.
- **구역 = 만든 월드에서만.** 각 구역은 만든 곳의 차원과 월드 시드를 기억합니다. 그래서 프록시 뒤의 로비·야생·채널 같은 하위 서버나 Multiverse 월드의 구역을 한 팩에 담아도 섞이지 않습니다(같은 월드의 네더·엔드는 차원으로 구분).
- 서버가 접속할 때마다 다른 시드를 보내서 구역이 재생되지 않으면 `/zm pack seed *`로 그 팩의 모든 구역에서 시드 구분을 끄세요.
- 서버를 옮기면 명령어·화면의 편집 대상 팩도 그 서버의 팩으로 자동으로 바뀝니다.

### 경계선 표시

지팡이가 켜져 있으면 편집 중인 팩의 구역 경계선이 화면에 그려집니다(하늘색: 구역, 초록: 지금 있는 구역, 노랑: pos1·pos2). 지팡이 없이 항상 보려면 `/zm show`.

### 구역 밖 기본 음악

`/zm default add 노래.mp3`를 하면 이 월드에서 어떤 구역에도 없을 때 그 곡이 재생됩니다. 기본 음악은 월드(채널·차원)마다 따로 정합니다.
`/zm default list|remove <번호>|clear|mode <모드>|volume 0~100`로 관리합니다.

## 화면(GUI)

`/zm gui`로 열거나, 설정 → 조작 → ZoneMusic에서 "ZoneMusic 화면 열기" 키를 지정해 엽니다(기본값 없음).
ModMenu가 설치돼 있으면 모드 목록의 ZoneMusic 설정 버튼으로도 열립니다.

- **구역 탭**: 왼쪽에 기본 음악(이 월드) → 이 월드의 구역 → 다른 월드의 구역(흐리게) 목록, 오른쪽에 선택한 구역의 곡 목록.
  곡 추가·삭제·순서 변경, 재생 모드, 우선순위, 볼륨, 구역 이름 변경·범위 다시 잡기(찍어 둔 pos1·pos2로), 구역 삭제(두 번 눌러 확인).
  음악 파일이나 폴더를 창에 끌어다 놓으면 확인 화면을 거쳐 `zonemusic/music/`으로 복사되고 선택한 구역에 추가됩니다.
- **팩 탭**: 팩 목록(● 여기서 재생됨, ◐ 서버는 맞지만 팩의 시드 조건이 달라 재생 안 됨, ○ 다른 서버, × 꺼짐), 새 팩, 팩 파일 다시 읽기, 이름 변경, 켜기·끄기, 이 서버로, 적용 서버, 내보내기, 팩 삭제(두 번 눌러 확인).
- **설정 탭**: 전체 볼륨, 페이드, 퇴장 유예, 나갔다 오면 이어서, 바닐라 음악, 창 비활성 시, 곡 알림, 입장·퇴장 채팅, 막대기 지팡이, 경계선 항상 표시, 미니 플레이어 위치.
  유튜브 허용 여부는 명령어(`/zm set youtube`)로만 바꿉니다.
- **아래 재생 막대**: 지금 곡, 진행 막대(클릭·드래그로 위치 이동), 멈춤/재생, 다음 곡, 가져오기·내보내기.

### 미니 플레이어

게임 중 **I** 키(설정 → 조작 → ZoneMusic에서 변경)로 작은 플레이어를 엽니다. 게임은 멈추지 않습니다.
지금 곡·구역, 진행 막대(클릭·끌어서 이동), 멈춤/재생, 다음 곡, 전체 볼륨, ⚙(전체 화면 열기)가 있고 같은 키·Esc·바깥 클릭으로 닫힙니다.
위치는 `/zm set miniplayer top_right|top_left|bottom_right|bottom_left` 또는 설정 탭에서 바꿉니다.

## 명령어

이름 인자는 현재 팩(편집 대상)의 구역 이름입니다. 한글도 따옴표 없이 쓸 수 있고, 띄어쓰기가 있으면 `"내 방"`처럼 따옴표로 감쌉니다. 탭 키로 자동완성됩니다.

### 재생

| 명령어 | 설명 |
|---|---|
| `/zm` / `/zm status` | 상태 (현재 팩, 위치, 구역, 재생 중인 곡) |
| `/zm help` | 요약 도움말 |
| `/zm gui` | 편집·설정 화면 열기 |
| `/zm now` | 재생 중인 곡 |
| `/zm skip` | 다음 곡 (멈춘 상태면 재생도 다시 시작) |
| `/zm pause` | 멈춤 ↔ 재생 전환 (멈춘 자리에서 이어짐) |
| `/zm play` / `/zm stop` | 재생 / 멈춤 |
| `/zm seek 1:30` | 위치 이동 (`90`, `+10`, `-10` 처럼 초 단위도 가능) |

### 구역

| 명령어 | 설명 |
|---|---|
| `/zm wand [on\|off]` | 막대기 지팡이 (인자 없으면 전환) |
| `/zm pos1` / `/zm pos2` `[<x> <y> <z>]` | 모서리 찍기 (인자 없으면 서 있는 위치) |
| `/zm create <구역> [우선순위]` | 구역 생성 |
| `/zm resize <구역>` | 찍어 둔 pos1·pos2로 범위만 바꾸기 (곡 유지) |
| `/zm rename <구역> <새 이름>` | 구역 이름 변경 |
| `/zm add <음원>` | 서 있는 구역에 곡 추가 |
| `/zm add <구역> <음원>` | 지정한 구역에 곡 추가 |
| `/zm remove <구역>` | 구역 삭제 |
| `/zm remove <구역> <번호>` | 그 구역의 n번 곡 삭제 |
| `/zm mode <구역> loop\|shuffle\|once` | 재생 모드 |
| `/zm priority <구역> <n>` | 우선순위 (겹치면 높은 쪽, 같으면 작은 구역) |
| `/zm volume <구역> 0~100` | 구역 볼륨 (전체 볼륨과 곱해짐, 기본 100) |
| `/zm list` | 현재 팩의 이 월드 구역과 곡 목록 |
| `/zm here` | 서 있는 곳이 어느 구역인지 |
| `/zm show [on\|off]` | 구역 경계선 표시 |
| `/zm default add <음원>` | 이 월드의 구역 밖 기본 음악 추가 (`list`, `remove <번호>`, `clear`, `mode <모드>`, `volume 0~100`) |

### 팩

| 명령어 | 설명 |
|---|---|
| `/zm pack` | 팩 목록 (▶ = 현재 편집 대상) |
| `/zm pack use <팩>` | 편집 대상 팩 바꾸기 |
| `/zm pack create\|delete\|enable\|disable <팩>` | 팩 관리 |
| `/zm pack rename <새 이름>` | 현재 팩 이름 변경 |
| `/zm pack server <주소\|*>` | 현재 팩을 쓸 서버 (`*` = 모든 서버) |
| `/zm pack world *\|here\|<차원 ID>` | 현재 팩의 **모든 구역·기본 음악**의 차원 조건 |
| `/zm pack seed *\|here\|<hex>` | 현재 팩의 **모든 구역·기본 음악**의 시드 조건 (`*` = 시드 구분 끔) |
| `/zm reload` | 팩 파일 다시 읽기 |

### 설정

| 명령어 | 설명 |
|---|---|
| `/zm set` | 설정 보기 |
| `/zm set vanillamusic on\|zone\|off` | 바닐라 배경음악: 허용 / 구역 음악 중 차단(기본) / 항상 차단 |
| `/zm set volume 0~100` | 모드 볼륨 (게임 음악 슬라이더와 곱해짐) |
| `/zm set fade <ms>` | 페이드 시간 (0~10000, 기본 1500) |
| `/zm set exitdelay <ms>` | 퇴장 뒤 곡을 유지하는 시간 (0~30000, 기본 2000) |
| `/zm set resume true\|false` | 나갔다 다시 들어오면 나갈 때 위치부터 이어서 재생 (기본 켬) |
| `/zm set messages true\|false` | 구역 입장·퇴장 채팅 |
| `/zm set notice toast\|chat\|off` | 곡 제목 알림: 화면 카드(기본) / 채팅 / 끔 |
| `/zm set unfocused pause\|mute\|play` | 게임 창이 비활성일 때: 멈춤(기본) / 음소거 / 그대로 |
| `/zm set miniplayer <위치>` | 미니 플레이어 위치 |
| `/zm set youtube true\|false` | 유튜브 허용 (기본 켬) |
| `/zm set debug true\|false` | 디버그 표시 |
| `/zm debug world` | 지금 서버·차원·시드와 적용 팩 |

## 공유

```
/zm export               현재 팩을 ZM1: 문자열로 클립보드에 복사
/zm import               클립보드의 팩을 검증해 미리보기
/zm import confirm       저장
/zm import confirm here  지금 서버용으로 바꿔 저장 (구역이 한 월드에만 있으면 지금 월드로 옮김)
/zm import cancel        가져오기 취소
/zm export file          zonemusic/export/<팩>.json 으로 저장
/zm import file <이름>   zonemusic/import/<이름>.json 에서 읽기
```

GUI의 가져오기 버튼은 미리보기 화면에서 확인합니다.
로컬 파일(`local:`)은 팩에 경로만 들어가므로 받는 사람이 같은 파일을 `zonemusic/music/`에 넣어야 합니다.
가져올 때는 형식 버전, https 아닌 링크, music 폴더 밖 경로, 크기(512KB)·개수(구역 500개, 구역당 50곡) 상한을 검사합니다.

## 곡 지정 방법

| 형식 | 예 |
|---|---|
| 로컬 파일 | `노래.mp3`, `bgm/숲.mp3` (`local:` 접두어 생략 가능) |
| HTTPS 링크 | `https://example.com/song.mp3` |
| 유튜브 영상 | `https://youtu.be/xxxx`, `https://www.youtube.com/watch?v=xxxx` |
| 유튜브 재생목록 | `https://www.youtube.com/playlist?list=xxxx` → 안의 영상이 개별 곡으로 추가됨 (구역당 최대 50곡) |
| 구간 지정 | 뒤에 `#30` (30초부터), `#1:00-2:30` (1분~2분30초 구간만). 예: `노래.mp3#0:45-2:10` |

- 구간이 끝나면 다음 곡으로 넘어가며, 반복 모드에서 곡이 하나면 구간을 반복합니다.
- 구역을 나갔다 다시 들어오면 나갈 때 듣던 곡을 그 위치부터 이어서 재생합니다(1시간 동안 기억). 곡 끝 10초 이내거나 5초도 안 들었으면 처음부터 시작합니다.
- 곡 목록에는 파일 태그·영상 정보에서 읽은 제목이 표시됩니다.

## 동작 방식

- 5틱(0.25초)마다 위치를 확인합니다.
- 퇴장 뒤에도 2초(`/zm set exitdelay <ms>`, GUI "퇴장 유예")까지는 곡이 그대로 흐르고, 그 안에 돌아오면 아무 일도 없던 것처럼 계속됩니다. 페이드아웃이 시작된 뒤 돌아와도 같은 곡의 볼륨을 다시 올립니다. 다른 구역으로 바로 들어가면 즉시 전환합니다.
- 새 구역의 곡 목록에 지금 재생 중인 곡이 있으면 끊지 않고 이어 재생합니다.
- 구역을 바꾸면 이전 곡이 페이드아웃되는 동안 새 곡이 페이드인됩니다(크로스페이드, 등파워 곡선). 새 곡은 0.5초분이 버퍼에 쌓인 뒤 시작해 앞부분 공백이 없습니다.
- 곡이 바뀌면 화면 오른쪽 위에 제목 카드가 4초 동안 뜹니다(`/zm set notice`).
- 게임 창을 벗어나면 그 자리에서 멈췄다가 돌아오면 이어서 재생합니다(`/zm set unfocused`). 마스터 볼륨을 0으로 내려도 위치를 유지했다가 다시 올리면 이어집니다.
- 구역 경계 16블록 안으로 다가가면 링크·유튜브 곡을 미리 해석해 둡니다.
- 재생 실패는 채팅에 한 번만 알리고 다음 곡으로 넘어갑니다. 전부 실패하면 2초부터 최대 60초까지 간격을 늘려 재시도합니다.

## 네트워크 접속

- 사용자가 직접 넣은 링크(HTTPS 링크·유튜브)에만 접속합니다. 접속하는 때는 곡을 재생할 때, 유튜브 재생목록을 추가해 안의 영상 목록을 받을 때, 곡 목록에 제목·길이를 표시하려고 정보를 읽을 때, 구역 16블록 안으로 다가가 첫 곡을 미리 해석할 때입니다.
- 모드 자체 서버는 없고 계정 정보나 개인 정보를 보내지 않습니다. 로컬 파일은 컴퓨터 밖으로 나가지 않습니다.
- 유튜브를 쓰지 않으려면 `/zm set youtube false`.

## 유튜브 관련 주의

- 유튜브는 로그인(OAuth)이나 poToken 없이 공개 엔드포인트만 사용합니다. 계정 정보는 전혀 쓰지 않습니다.
- 유튜브 정책 변경으로 특정 영상이나 전체 재생이 갑자기 안 될 수 있습니다. 그 경우 youtube-source 라이브러리를 올려 다시 빌드해야 합니다.
- 로그인이 필요한 영상(연령 제한 등)은 재생되지 않을 수 있습니다.
- 유튜브 이용약관에 맞게 사용하세요.

## 빌드

Gradle을 JDK 25 이상으로 실행해야 합니다(Stonecutter 요구, 모드 자체는 Java 21용으로 컴파일).

```
./gradlew buildAndCollect      # 전 버전 빌드 → build/libs/<버전>/musiczone-<버전>+mc<게임 버전>.jar
./gradlew :1.21.4:build        # 한 버전만
./gradlew :1.21.4:runClient    # 그 버전 개발용 클라이언트
```

프로젝트 경로에 한글 등 영문이 아닌 글자가 있으면 `runClient`가 시작하지 못할 수 있습니다. 짧은 영문 경로에서 실행하세요.

## 라이선스

모드 본체 라이선스는 `LICENSE.txt`, 포함된 라이브러리 고지는 `THIRD_PARTY_NOTICES.md`를 보세요.
모드 파일에는 음악 파일이나 다른 사람의 팩이 포함되지 않습니다.
