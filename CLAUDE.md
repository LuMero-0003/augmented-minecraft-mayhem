# CLAUDE.md — Augmented Minecraft: Mayhem

증강(Augment) 기반 야생 멀티플레이 Fabric 모드 + 전용 런처 모노레포.
이 문서는 모든 하위 프로젝트에 우선 적용된다. 규칙과 충돌하는 코드는 작성하지 않는다.

---

## 1. 저장소 구조

| 경로 | 역할 | 사이드 |
|---|---|---|
| `/mod` | Fabric 모드 본체. **서버/클라이언트 공용 JAR 1개** + 내장 리소스팩 에셋 | 공용 |
| `/launcher-client` | 유저용 접속 런처. manifest 조회 → 해시 비교 → 모드 자동 설치/교체 | 유저 PC |
| `/launcher-server` | 호스트용 서버 런처. 원클릭 구동·관리, 새 모드 버전 빌드 산출물로 manifest 생성·배포 | 호스트 PC |
| `/shared` | manifest 스키마, 버전/해시 규격 (Single Source of Truth) | — |

- 하위 프로젝트 간 코드 의존은 `/shared` 규격(스키마·문서)으로만 연결한다. 런처가 모드 소스를 직접 참조하지 않는다.
- 빌드 산출물(JAR, EXE)은 커밋하지 않는다. 배포는 GitHub Releases에만 올린다.

---

## 2. 기술 스택 버전 (엄수)

| 항목 | 버전 | 비고 |
|---|---|---|
| Minecraft | **26.4** (정식) | 연도 기반 신규 버전 체계. 난독화 해제 배포 → Mojang 공식 이름(`Identifier` 등) 그대로 사용 |
| Fabric Loader | **0.20.1** | |
| Fabric API | **0.169.3+26.4** | |
| Fabric Loom | **1.19.7** (plugin id `net.fabricmc.fabric-loom`) | Fabric API 26.4 빌드와 동일 버전 |
| Gradle | **9.8.2** (wrapper) | |
| Java | **25** (`options.release = 25`) | 26.4 바닐라 요구 버전(Mojang version json `javaVersion.majorVersion: 25`). Java 21로는 빌드·실행 불가 |
| OS / 빌드 | Windows, `gradlew.bat` | |

- 위 값은 2026-12-10에 meta.fabricmc.net·Fabric API 저장소에서 확인했다. 원본은 `mod/gradle.properties`.
- Gradle 실행 JDK는 25 이상이면 된다. `JAVA_HOME`을 JDK 25+로 지정한다.

### 금지 사항
- **1.20.x / 1.21.x 시절 폐기·변경된 API 사용 금지.** 예: 구 Yarn 매핑 이름으로 작성된 예제(26.x 매핑과 클래스명이 다름), 구 `PacketByteBuf` 기반 raw 패킷, 1.21.2 이전 `shaders/post/*.json` 포스트 체인 포맷, `RenderSystem` 직접 GL 호출 예제.
- 인터넷 예제·기억에 의존한 클래스/메서드명을 그대로 쓰지 않는다. **26.4 매핑의 실제 소스(Loom `genSources` 결과)에서 존재를 확인한 뒤** 사용한다.
- 확신이 없는 API/파일 경로/버전은 지어내지 않고 "확인 필요"로 표시한 뒤 확인 방법을 제시한다.
- 버전 번호를 올릴 때는 `gradle.properties`, `fabric.mod.json`, `/shared` 규격을 한 커밋에서 함께 갱신한다.

---

## 3. 아키텍처: 사이드 분리 + 서버 권위

### 3.1 서버 권위 (Server-Authoritative)
서버에서만 수행한다. 클라이언트는 **요청(intent)만 보내고 결과를 받는다.**
- 증강 획득 조건 판정(레벨업, 몬스터 처치, 시간 경과 등)
- 증강 후보 3개 추첨, 등급(철/금/다이아, 특수 네더라이트) 결정, 리롤 횟수 차감
- 선택 확정 검증: 받은 선택 ID가 **해당 플레이어에게 서버가 제시한 후보 목록에 있는지** 반드시 검사
- 스탯·패시브·액티브 효과 적용, 쿨다운 판정
- 보유 증강 영구 저장 (플레이어 데이터 첨부, 예: Fabric Data Attachment API + persistent codec — 26.4에서 API 확인 후 사용)
- 랜덤은 서버의 `RandomSource`만 사용. 클라이언트 값(난수, 시간, 좌표 등)을 신뢰하지 않는다.

### 3.2 클라이언트 전용
- 증강 선택 GUI(Screen), HUD, 키 바인딩, 사운드 재생
- 렌더링 및 PostEffect(후처리 셰이더) 제어
- 클라이언트 설정(후처리 강도/끄기 등) 저장
- 모드 메뉴(G·H·M·B·K)는 연 단축키를 한 번 더 누르면 닫힌다(`screen/ScreenToggle`, 입력 칸에 포커스가 있으면 입력으로 처리).
- UI 스타일은 `client/ui/MayhemUi`(색·패널·막대·아이콘·이징)와 `MayhemButton`(바닐라 `Button.builder` 대체)만 쓴다. 새 화면도 여기서 색·테두리를 가져온다. 아이콘은 GUI 스프라이트 `assets/mayhem/textures/gui/sprites/icon/*.png`(16×16, id `mayhem:icon/<name>`).
- 메인화면(2026-12-13 시안 A, `client/ui/TitleArt` + `TitleScreenMixin`·`AbstractButtonTitleMixin`): 파노라마 대신 배경 그림(천천히 흐름), 바닐라 로고·스플래시 대신 증강 카드 5장(호, 흔들림)·로고·부제(`mayhem.title.subtitle`)를 첫 버튼(height/4+48) 위 공간에 맞춰 그린다. 메인화면의 바닐라 버튼 배경은 어두운 패널 + 금색 테두리. 그림은 `textures/gui/title/`(Codex 생성, `.png.mcmeta` blur), 크기는 처음 그릴 때 파일에서 읽는다.
- 효과음은 `client/fx/MayhemSounds`(UI)·`skill/ModSounds`(스킬, 서버에서 위치 재생)로만 재생한다. 모드 사운드 이벤트(`mayhem:skill.*`, `mayhem:ui.*`)는 `sounds.json`에서 **바닐라 이벤트를 가리킨다**(`"type": "event"`). 전용 효과음은 바닐라에 맞는 소리가 없을 때만 하나씩 집중해서 만든다(2026-12-10 결정): `mod/tools/gen_sounds_ai.py`(Stable Audio Open, 로컬 GPU, 후보는 `build/sfx_candidates`) 또는 `gen_sounds.py`(합성) → 고른 .ogg를 `assets/mayhem/sounds/`에 넣고 sounds.json 해당 항목만 바꾼다. 위치 소리는 모노. 아직 쓸 곳이 없는 마음에 든 후보는 `design/sfx_library/`(README에 용도, JAR 미포함)에 보관한다. 현재 전용 효과음: `skill.spin_hit` → `sounds/ai/skill/spin_hit.ogg`, `skill.crit` → `sounds/ai/skill/crit.ogg`·`crit_b.ogg` 중 무작위(2026-12-12, AI 후보 crit c3·crit_b c3), `skill.meteor`(meteor c3, 0.94초 폭발 = 착지 `MoreSkills.METEOR_FALL_TICKS` 19, 착지 지점에서 재생), `skill.blizzard`(blizzard c3, 시전) + `skill.blizzard_bed`(blizzard c2, 3초 바람), `skill.rewind`(rewind c2)(2026-12-13).

### 3.3 코드 배치 규칙
- Loom `splitEnvironmentSourceSets()` 사용: 공용/서버 코드는 `src/main`, 클라이언트 코드는 `src/client`.
- `src/main`에서 클라이언트 전용 클래스(`Minecraft`, `Screen`, `GameRenderer` 등)를 import 하지 않는다. 컴파일이 막아주지 않는 경우(리플렉션, 문자열 참조)도 금지.
- 엔트리포인트: `ModInitializer`(공용) / `ClientModInitializer`(클라이언트). 데디케이티드 서버 전용 로직이 필요하면 `DedicatedServerModInitializer`.
- modid `mayhem`. 패키지 루트: `com.mayhem` (공용, `src/main/java`) / `com.mayhem.client` (클라이언트, `src/client/java`).
- 리소스 ID는 `Mayhem.id("path")`로 만든다.

### 3.4 게임 모드·명령어
- 기본은 야생 클리어형이고, 배틀로얄은 시작 전 on/off 옵션이다. 설계: `docs/design/game-modes.md`. 상태: `com.mayhem.game.GameState` (서버 전역 SavedData).
- 명령어 권한은 `Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_*))`로 건다. Fabric Command API는 `requires()`에 람다를 넣으면 런타임에 거부한다(컴파일은 통과하므로 `runServer`로 확인).
- 명령어 인자는 바닐라 래퍼(`net.minecraft.commands.arguments.IntegerArgument` 등)를 쓴다. brigadier `IntegerArgumentType`을 직접 넣으면 런타임에 거부된다.
- `SavedDataType`의 `DataFixTypes`는 null 불가(로드 시 NPE). 모드 데이터에는 `SAVED_DATA_COMMAND_STORAGE`를 쓴다.
- 관리자 메뉴: `/mayhem menu` 또는 키(기본 M). 탭: 게임(시작·대기실 복귀·몬스터 진영 즉시 뽑기·초기화·디버그) / 게임 설정(배틀로얄 on/off·시작 효과·프리셋) / 클리어 / 증강(등급 가중치·경험치 규칙) / 몬스터(몬스터 강화 규칙) / 플레이어(선택권·경험치 지급, 증강 초기화. 목록 맨 위 "전체" 줄 = 모든 플레이어에게 같은 요청) / 배틀로얄(목숨·자기장·평화 시간·경험치·포탈 금지·증강 공개 범위). 게임 시작은 명령어와 같은 `MayhemCommand.startGame` 경로를 쓴다.
- 시작 효과(2026-12-13, `game/StartEffects`, SavedData `mayhem:start_effects`): 관리자 게임 설정 탭에서 켜기/끄기(새 월드 기본 켜기, 클라이언트 GameTest는 끈다) + 효과 목록에서 효과마다 켜고 끄기(= 제외 목록, 켠 효과 중 무작위, 하나도 없으면 효과 없이 시작, 예전 저장값 선택 모드도 무작위로 봄), 대기실에서만(C2S admin_action `START_EFFECT_*`, S2C admin_state `startEffects`). `MayhemCommand.startGame`은 `StartEffects.requestStart`를 거쳐, 켜져 있으면 S2C `mayhem:start_effect`(결과·후보)로 슬롯머신 연출(클라이언트 `StartEffectOverlay`, `SPIN_TICKS` 70 + 결과 표시, 합계 `ROLL_TICKS` 130)을 보낸 뒤 `doStartGame`으로 실제 시작한다. 효과는 게임 id에 묶이고, 시작 지급(기본 템·리롤 파티·선발대·금수저)은 플레이어마다 게임당 1번(`AugmentMarks` `start_effect`, 늦게 들어온 플레이어 포함). 효과 13개(다이아/금 축제 = 처음 2/3번 일반 후보 등급 고정(연금술이 우선), 조각 조각 = `addFragments` 50% +1, 스팀 세일 = `ShopService.price` ×0.5, 상품권 = 10분마다 선택권 3번, 경험치 폭발 = `earnXp` ×1.5, 보물 사냥 시즌·몬스터 사냥 대회 = 상자·몹 경험치 ×2, 풍성한 선택지 = 일반·네더라이트·연금술 후보 +1장 `extraCards`), 수치 임시.
- 클리어 조건(`game/ClearSettings`, GameState `clear`): 협동/개인전, 개인전 1등 시 종료(기본 on), 야생 PVP(기본 off, 배틀로얄 제외), 조건 목록(비우면 클리어 없음). 대기실에서만 변경.
  - 조건 = `ClearCondition(type, target, count)`: `kill_entity` / `collect_item`(한 번 달성하면 유지, 협동은 접속자 합계) / `advancement` / `augment_level`(협동은 최고 레벨). 새 종류는 enum + `ClearService` 판정·`isValid`·`describe`에 추가.
  - 진행도는 GameState `clear_progress`(키: `coop` 또는 플레이어 UUID), 개인전 달성자는 `winners`. 시작 시 초기화. 처치는 이벤트로 즉시, 나머지는 1초마다 확인. 클리어 시 단계 `ENDED`. **야생 모드는 `ENDED`여도 대기실로 돌아가기 전까지 계속 플레이한다**(2026-12-12 결정, 뒤풀이): 게임 플레이 판정은 `GameState.isPlaying()`(RUNNING 또는 배틀로얄이 아닌 ENDED)을 쓴다 — 증강 경험치·선택·상점·스킬·몬스터 강화·위협도 시간·지급 아이템 등. `RUNNING`을 직접 보는 곳은 클리어 판정(`ClearService`)·결과 통계(`GameResults`)·배틀로얄뿐이다. 배틀로얄은 우승자가 나오면 멈춘다.
  - S2C `mayhem:clear_progress`는 1초마다 플레이어별로 만들어 바뀐 경우만 보낸다(우측 중앙 목표 HUD).
- 배틀로얄(`game/BattleRoyale`): 규칙 `BattleRoyaleSettings`(GameState `battle_royale_settings`, 대기실에서만 반영), 1판 상태 `BattleRoyaleRun`(`br_run`: 목숨·이름·시작된 축소 수·중심·시작 전 월드보더 백업).
  - 시작(`MayhemCommand.startGame`): 접속자 전원 참가·서바이벌·자기장 안 분산 이동, 오버월드 월드보더 설정. 자기장 중심은 월드 스폰 근처. 위치 계산(`randomSurface`)은 청크를 먼저 불러온다: 26.4 `Level.getHeight`는 로드되지 않은 청크에서 월드 최저 높이를 돌려준다(야생 월드에서 전원이 바닥 아래로 떨어지던 버그, 2026-12-12 수정). 대기실 복귀는 `MayhemCommand.resetGame`(월드보더 복원·탈락자 서바이벌 복귀)만 쓴다.
  - 자기장은 `elapsed_ticks` 기준 "대기 → 축소" × 단계 수. 평화 시간 동안은 줄지 않는다: n번째 축소 시작 = max(평화, 대기) + n × 주기(`BattleRoyaleSettings.shrinkStartTicks`, 2026-12-14). 평화 시간이 끝나면 화면 가운데 제목 + 채팅 공지(`BattleRoyale.announcePeaceEnd`). 축소마다 피해 배수 증가·생존자 경험치. `WorldBorder.lerpSizeBetween`의 시간 단위는 tick(시작 시각은 `getGameTime`).
  - 사망마다 목숨 -1, 0이면 부활 시 관전, 생존 1명 이하면 종료(`winners`). 부활은 자기장 안 무작위 + 저항 5. 평화 시간 동안 PVP 금지(`ClearService.allowDamage`). 포탈 금지는 `mixin/EntityPortalMixin`.
  - S2C `mayhem:battle_royale_state`(1초마다, 바뀐 경우만) → 우측 중앙 HUD. 배틀로얄에서는 클리어 조건을 쓰지 않는다.
  - 증강 공개 범위(A12): `BattleRoyaleSettings.roster_visibility`(`RosterVisibility` full/names/hidden, 기본 names). 배틀로얄 진행 중 다른 플레이어 현황은 서버가 `AugmentNetworking.visibility`에 맞춰 정보를 빼고 보낸다(names: 증강 이름·등급만, hidden: 없음). 자기 자신·야생·대기실은 항상 전체.
  - GameTest에서는 분산 이동을 하지 않는다(`BattleRoyaleTestAccess.start`): 먼 청크 동기 로드 중 다른 테스트가 끼어 실행된다. mock 플레이어는 `gameMode()`가 크리에이티브로 고정되고 무적이라 사망은 이벤트를 직접 호출한다.
- 결과 화면(`game/GameResults`): 처치(적대 몹·플레이어)·사망 통계 `PlayerStats`를 GameState `stats`(UUID별, RUNNING에서만, 시작 시 초기화)에 모은다. **종료 판정보다 먼저 기록되도록 `ClearService`·`BattleRoyale`보다 먼저 등록한다.** 종료(`ClearService.finish`, 배틀로얄 우승 포함) 시 S2C `mayhem:game_result`(종료 문구·모드·시간, 플레이어별 승자·처치·사망·증강 레벨·보유 증강)를 전원에게 보낸다. 클라이언트 `ClientGameResult`가 `GameResultScreen`을 열되 사망 화면 중이면 부활 뒤에 연다.
- 플레이어 머리 아이콘: `MayhemUi.face(g, 이름, x, y, size)`(26.4 `PlayerFaceExtractor`, 접속 중이 아니면 기본 스킨). 증강 현황·관리자 플레이어 탭·결과 화면에서 쓴다.
- 설정 프리셋(G3, `game/Presets`): 모드·수치(`AdminSettings`)·클리어 조건 묶음을 서버 `config/mayhem/presets/<이름>.json`에 저장/불러오기. 이름 `[a-z0-9_-]{1,32}`(경로 문자 금지), 불러오기는 대기실에서만, 값이 범위를 벗어나면 아무것도 바꾸지 않는다. `/mayhem preset list|save|load <이름>`, 관리자 메뉴 게임 탭. 저장 Codec이 `optionalFieldOf(이름, 기본값)`이라 **기본값과 같은 항목은 파일에 쓰지 않고, 불러올 때 그 시점의 기본값을 쓴다**(기본값을 바꾸면 기존 프리셋에도 반영됨).
- 서버 기본값(G5): 프리셋 이름 `default`(`Presets.SERVER_DEFAULT`)는 **새 월드가 처음 열릴 때 한 번만** 자동 적용된다(`SERVER_STARTED`, GameState `defaults_applied`). 이 필드가 없는 기존 월드는 적용된 것으로 읽어 덮어쓰지 않는다.
- 디버그 도구(G4, 권한 gamemaster): `/mayhem augment give <targets> <augment> [count]`(최대 중첩까지, 단계·선택권·액티브 상한 무시, 선택 시 1회 효과 지급) / `remove <targets> <augment> [count]` / `offer <targets> <tier>`(선택권 없이 후보 강제 제시, 네더라이트 가능, 열린 후보 교체), `/mayhem skill reset [targets]`, `/mayhem br next_shrink|end_peace`(진행 시간 `elapsed_ticks`를 당기므로 위협도도 오르고, 지난 단계가 있으면 바로 따라 시작). 서비스는 `AugmentService.giveAugment/removeAugment/forceOffer`, `BattleRoyale.skipToNextShrink/endPeace`. 증강 id 자동완성은 `command/AugmentIdSuggestion`(26.4 `ServerOnlyCustomSuggestion`, brigadier 람다 suggests는 쓰지 않는다). 관리자 메뉴: 플레이어 탭 증강 선택(버튼 → `AugmentPickerScreen`: 이름·id 검색, 시너지 카테고리(전체·시너지 없음·시너지별 개수), 등급순 목록. S2C `admin_state`의 증강 목록에 등급·태그 포함)·+A/-A/후보, 게임 탭 다음 자기장·평화 종료·쿨다운 초기화.
- 통합 서버(싱글플레이)에는 `op` 명령이 없다. 클라이언트 테스트에서 권한이 필요하면 `PlayerList.op(player.nameAndId())`를 쓴다.

### 3.5 증강 데이터
- 등급: `iron` / `gold` / `diamond` (일반 추첨) + `netherite` (특수, 추첨 제외). 한 번의 제시는 3장 모두 같은 등급.
- 네더라이트 선택권(A4, `augment/NetheriteRewards`, `PlayerAugmentData.netherite_tokens`): 보스(태그 `mayhem:netherite_bosses`) 처치 시 128칸 안 플레이어에게 **보스 종류별 게임당 최초 1회**(`boss_rewards`), 네더라이트 주괴 우클릭은 비용 2^`ingot_uses`개(1→2→4…)를 인벤토리에서 소모. RUNNING에서만. 네더라이트 선택권은 일반 선택권보다 먼저 열리고 후보가 없으면 다이아→금→철. 상한 없음.
- 에메랄드 증강(히든 증강, 2026-12-11 결정·구현): 특수 등급 `emerald`, 일반 추첨·무작위 획득(주사위·꾸러미·폴리모프 `acquirablePool`)·관리자 강제 후보(`forceOffer`)에서 빠지고 폴리모프도 지우지 않는다. 증강 JSON `unlock: {type, target, count}`(`augment/UnlockCondition`): `kill_entity`·`craft_item`·`stat`(바닐라 `minecraft:custom` 통계)은 **이번 게임에 늘어난 양**(게임 중 처음 확인한 통계값이 기준), `collect_item`은 지금 보유 수, `advancement`는 달성 여부. `augment/EmeraldUnlocks`가 RUNNING 중 1초마다 판정해 달성하면 그 증강 카드 1장(`AugmentService.openEmerald`, 리롤 불가 `CANNOT_REROLL`, 가려진 카드 없음)을 제시한다(선택=획득, 포기=조각 다이아×2). 다른 후보가 열려 있거나 전투 중이면 대기열(첨부 `mayhem:emerald`의 `pending`)에서 기다린다. 협동은 플레이어마다 게임당 1번(`unlocked`), 개인전·배틀로얄은 게임마다 선착순 1명(SavedData `mayhem:emerald_claims`, 카드가 정해지는 순간 그 플레이어 몫, 포기해도 넘어가지 않음). 얻기 전에는 존재를 숨기고(달성자에게만 "숨겨진 조건 달성" 알림), 고르면 서버 전체에 이름과 조건을 공지(`EmeraldUnlocks.announce`, 효과 비공개), 증강 현황에서 다른 플레이어의 에메랄드 증강 효과는 "효과 비공개". 편집기(`design/augment-editor.html`)는 등급 `emerald` 선택 시 `unlock` 문구 칸(필수)을 보인다. 검증: `EmeraldGameTests`(테스트 증강 `mayhem_test:emerald_collect`·`emerald_craft`).
- 중복 금지(A7): 한 게임에서 제시된 증강(`seen`, 리롤 포함)은 **중첩형도 다시 후보에 나오지 않는다.** 다시 얻는 경로는 추첨 밖 효과(추후 무작위 획득 증강)로만 만든다.
- 증강 정의는 데이터팩 JSON: `data/<ns>/mayhem/augment/<id>.json` (reloadable 레지스트리, `/reload`로 갱신). 이름·설명은 번역 키 `augment.<ns>.<id>` / `.desc`(줄바꿈 `\n`, 등급 문구는 넣지 않음) / `.desc.br`(선택: 배틀로얄 추가 효과, 배틀로얄 모드에서만 표시). 설명 조립은 클라이언트 `AugmentText`.
- 효과 타입은 `augment/effect/AugmentEffect`에 등록한다. 현재: `attribute`(지속), `reroll_tickets`(선택 시 1회), `trigger`(조건형 패시브: `event` kill/hit/hurt/low_health/mine, `skill`, `chance`, `cooldown`, `threshold`, `power`, 선택 조건 `blocks`(mine 대상)·`held`(주 손 아이템) — `"#ns:tag"` 또는 `"ns:id"`(`RegistryFilter`), 스킬 인자 `item`), `active`(액티브: `skill`, `cooldown` tick, `power`), `scaled_attribute`(상태 비례: `source` missing_health/health_below(`threshold`)/scale/sprint(`seconds`에 걸쳐 증가·감소)/combat(피해를 주고받은 뒤 `seconds`초), amount × 배율 0~1 × 중첩, `augment/ScaledEffects`가 5 tick마다 재계산·1/20 단위), `mob_effect`(지속: 무한 상태 효과 `effect`·`amplifier`·`mode`, `augment/PersistentEffects`가 20 tick마다 다시 붙이고 잃으면 무한인 것만 지움). 증강 JSON `icon`(아이템 id)은 단축바 아이콘.
  - 획득 시 1회 효과(도박꾼, 게임마다 효과 1개당 1회 — `ItemGrants.claim`, `applyEffects` 계산이 끝난 뒤 실행): `random_augment`(`tier` 없으면 네더라이트를 뺀 등급 무관 균등(2026-12-11 결정), `count`. **보유 증강 제외·이미 제시된 증강(seen) 허용**·현재 모드, `AugmentService.grantRandom`. 얻은 증강의 1회 효과는 연쇄된다), `alchemy`(`tier`·`slots`: 다음 **일반** 선택권 후보를 그 등급·장 수로, `PlayerAugmentData.next_offer`. 네더라이트 선택권과 별개, 불운 보정보다 우선), `polymorph`(`tier` 기본 diamond: 폴리모프 효과가 있는 증강을 뺀 보유 증강을 모두 지우고 지운 수(중첩 포함)만큼 `grantRandom`. 지운 증강도 다시 나올 수 있음).
  - `free_rerolls`(지속, `amount`): 후보가 열릴 때마다 어느 카드에나 쓸 수 있는 무료 리롤을 더 준다(`AugmentOffer.bonus_rerolls`, 다음 후보로 넘어가지 않음). 리롤 순서: 카드별 무료 1회 → 후보 공용 무료 → 리롤권.
  - 모드별 효과: `attribute`·`trigger`·`scaled_attribute`에 `mode`(any 기본/survival/battle_royale)를 붙이면 그 모드에서만 켜진다(예: 불타는 곡괭이의 배틀로얄 추가 효과). 몬스터 강화에서는 `scaled_attribute`·`mode`를 쓰지 않는다.
  - 채굴 속성(`mining/MiningBonus`, `mixin/BlockDropsMixin`이 `Block.getDrops`를 감쌈, 플레이어가 캘 때만): `mayhem:mining_fortune`(0~10, 도구 행운 레벨에 더함), `mayhem:auto_smelt`(>0이면 `c:ores` 드롭을 화로 결과물로 바꾸고 화로 경험치를 떨굼, 섬세한 손길 도구·레시피 없는 드롭은 그대로).
  - 스킬 피해(`SkillService.run`/`runGuarded` 중)는 다른 트리거를 연쇄시키지 않지만, 피해를 주지 않는 `CHAIN_SAFE` 스킬(lifesteal)은 발동한다. 돌진 뒤에는 `skill/FallGuard`가 착지할 때까지(최대 10초) 낙하 피해를 막는다.
  - 스킬 id(임시, `Skills`): dash·shockwave·berserk·lifesteal·second_wind·frenzy, teleport(액티브, 시선 위치 최대 20×power칸·벽 앞에서 멈춤·설 자리 없으면 미발동), thorns(근접 피격 시만 반경 3칸 4×power 피해, 투사체·폭발 제외), ignite(대상 3×power초 점화), fever(성급함 II 5×power초), drop_item(mine 블록 자리에 `item` 1~power개), fragment(증강 조각 power개).
  - `grant_item`(`item`, `count`, `components`(바닐라 컴포넌트 패치), `mode`): 효과가 켜지면 게임마다 1회 지급(RUNNING에서만). 기록은 플레이어 첨부 `mayhem:granted_items`(`augment/ItemGrants`, game_id가 바뀌면 비움). 시너지 단계에서도 쓴다(예: 탐험가 5 나침반). 인벤토리가 차면 바닥에 떨구지 않고 대기열(첨부 `mayhem:pending_items`, game_id별)에 두었다가 10 tick마다 들어가는 만큼 넣는다(`ItemGrants.give`, 바닐라 `Inventory.add`는 크리에이티브에서 넘친 양을 지우므로 칸에 직접 넣는다).
  - 귀속(2026-12-12 결정, `item/BoundItems`): 바닐라에서 구할 수 없는 지급 아이템은 `components`에 `"mayhem:bound": {}`를 붙인다(현재 성장하는 곡괭이·간이 대장간·휴대용 모루·탐험가 나침반·겉날개·폭죽. 재료 주머니·선물상자의 책·마법 부여 팩·연금술 가마솥은 제외). 버리기(Q `ServerPlayerBoundMixin`, 창 밖·던지기 칸), 플레이어 인벤토리가 아닌 칸(상자·엔더 상자·제작 칸·모루·마법부여대 등, `ContainerMenuBoundMixin`이 `doClick`에서 양쪽 사이드 같은 판정), 번들(`BundleBoundMixin`), 액자·갑옷 거치대·알레이·장식 단지·선반을 막는다. 그래서 성장하는 곡괭이에 임의 인챈트도 안 된다. 사망 시 `PlayerDeathBoundMixin`이 첨부 `mayhem:bound_stash`로 빼 두었다가 부활·접속 시 돌려준다. 설명줄에 "귀속" 표시(클라이언트).
  - 탐험 속성: `mayhem:air_jumps`(공중 점프 횟수, 클라이언트 동기화. 클라이언트 `AirJumpClient`가 공중에서 점프 키를 새로 누르면 바로 뛰고 C2S `mayhem:air_jump`, 서버 `mobility/AirJump`가 횟수 검사·낙하 거리 초기화, 땅·물·사다리에서 회복. 공중 점프 1회당 바닐라 `safe_fall_distance` +2.5칸(임시, transient `mayhem:air_jump_safe_fall`, 10 tick마다): 평지에서 점프 + 공중 점프로 낙하 피해를 받던 문제), `mayhem:silent_sneak`(>0: 웅크린 동안 모든 진동, 컨테이너 열기·닫기는 항상 차단 — `mixin/ServerLevelGameEventMixin`, 효과음은 그대로), `mayhem:loot_sense`(반경 칸: `loot/LootSense`가 20 tick마다 로드된 청크의 루트 테이블이 남은 컨테이너를 찾아 S2C `mayhem:loot_sense`로 보내고, 클라이언트 `LootSenseClient`가 바닐라 tick 기즈모 `Gizmos.cuboid(...).setAlwaysOnTop()`으로 벽 너머 금색 테두리 표시. 수레 상자 제외), `mayhem:chest_xp_bonus`(상자 경험치 배율 +), `mayhem:lava_swim`(>0: 용암 피해·점화 없음 `mixin/EntityLavaMixin`, 용암 이동을 물 이동 계산으로 `mixin/LivingEntityLavaTravelMixin`, 용암 속 시야 = 화염 저항 클라이언트 `LavaFogMixin`. 동기화 속성).
  - 광부 속성: `mayhem:ore_sense`(반경 칸: `mining/OreSense`가 20 tick마다 로드된 청크 섹션에서 블록 태그 `mayhem:ore_sense`(다이아몬드 광석)를 찾아 S2C `mayhem:ore_sense`, 클라이언트 `OreSenseClient`가 청록 테두리), `mayhem:instant_mine`(>0: 블록 태그 `mayhem:instant_mine`(돌·심층암)을 맞는 도구로 캐면 파괴 진행도 1, `mixin/BlockDestroyProgressMixin`, 클라이언트도 계산하므로 동기화 속성).
  - 치트·전투 속성: `mayhem:esp`(반경 칸: `stealth/Esp`가 10 tick마다 플레이어·갑옷 거치대를 뺀 생명체와 전리품·화물이 남은 상자 수레 id를 S2C `mayhem:esp`로, 클라이언트 `EspClient`+`MinecraftGlowingMixin`이 바닐라 발광 테두리. `esp_players`>0이면 플레이어도), `mayhem:kill_aura`(공격력 배율: `skill/KillAura`가 1초마다 3칸 안·시야 안 가장 가까운 적대 몹 1마리, `kill_aura_players`>0이면 공격 가능한 플레이어 우선, `SkillService.runGuarded`로 트리거 연쇄 없음), `mayhem:status_window`(상태창!, 동기화: 클라이언트 `StatusWindowClient`가 조준선 6°·32칸 안 대상의 체력(+흡수)·방어력(+방어 강도)을 머리 위 tick 기즈모 글자로. 공격력은 바닐라가 보내지 않아 S2C `mayhem:status_attack`(`combat/StatusAttack`, 10 tick마다 32칸 + 자기 동물 48칸)으로 받는다. 증강이 없어도 자기 소환수·길들인 동물 머리 위에는 본인에게만 상태창(같은 대상은 한 번만 그림, 2026-12-14). 배틀로얄 전투 중 띄운 대상은 전투가 끝날 때까지 고정), `mayhem:vein_mine`(최대 블록 수: `mining/VeinMine`, `c:ores`를 캐면 대각선 포함 이어진 같은 블록을 `gameMode.destroyBlock`으로 캠 — 내구도·행운·자동 제련 그대로, 웅크리면 끔).
  - 마법 부여 속성(`enchant/Enchanting`, 서버 전용): `enchant_discount`(소모 레벨·청금석 -N, 요구 레벨 그대로, `EnchantmentMenuMixin` 지역 변수 5), `anvil_discount`(모루 비용 배율 할인, `AnvilMenuMixin`, "너무 비쌈" 판정 뒤), `enchant_optimal`(같은 시드로 24번 굴려 점수 최고 묶음, 태그 `mayhem:situational` 제외 — 미리보기와 실제가 같다), `enchant_reveal`(칸별 전체 인챈트를 S2C `mayhem:enchant_reveal`, 클라이언트 `EnchantmentScreenMixin`이 단서 대신 표시). 클라이언트 툴팁의 청금석·레벨 숫자는 바닐라 값 그대로(할인 미표시). `xp_payback`(배율: 마법 부여 `clickMenuButton`·모루 `onTake` 전후 레벨 차이만큼의 경험치 × 배율을 구슬로, `Enchanting.payback`, 레벨별 경험치는 바닐라 식 `xpForLevel`). 휴대용 모루(`item/PortableAnvilItem`, `mayhem:portable_anvil`): 사용하면 블록 없는 모루 화면(`ContainerLevelAccess.NULL`, 부서지지 않음).
  - 저티어 장비(`gear/LowTierBoost`, 쓰레기를 보물로): `mayhem:low_tier_boost`(배율)만큼 10 tick마다 transient 모디파이어. 주 손 무기(태그 `mayhem:low_tier_weapons`) 공격력 수치 × 배율, 주 손 도구(`low_tier_tools`) 블록 파괴 속도 ×(1+배율), 입은 방어구(`low_tier_armor`) 방어·방어 강도 수치 × 배율. 철 티어 이하 = 나무·돌·구리·철·금(방어구는 가죽·사슬·구리·철·금). 획득 조건 통계 `mayhem:low_tier_enchant`(바닐라 사용자 통계로 등록, `low_tier_gear`에 마법 부여대 3번째 칸으로 부여 시 +1, `EnchantmentMenuMixin`).
  - 작물 성장(`farm/CropGrowth`, 농부 시너지): `mayhem:crop_growth`(+배율, 1=+100%)가 있으면 20 tick마다 주변 8칸(위아래 3칸) 블록 태그 `mayhem:farmer_growable`(농작물·묘목·줄기·달콤한 열매·코코아·네더 사마귀)에 바닐라 무작위 틱 확률 × 배율만큼 추가 무작위 틱. 여러 플레이어 범위는 더해진다.
  - 소환수(`pet/Companions`): `summon_wolf`·`summon_polar_bear`>0이면 RUNNING 동안 주인 곁에 1마리 유지(24칸 넘으면 순간이동, 다른 차원이면 다시 소환), 죽으면 120초 뒤 부활, 증강을 잃거나 나가거나 서버가 멈추면 지움. 표식은 엔티티 첨부 `mayhem:companion`(`pet/Companion`: owner·kind, 영구·전체 동기화), 관리 중이 아닌 표식 개체는 로드 시 지움. 근처 적(크리퍼·관리자 제외) 자동 공격 목표는 로드마다 다시 붙인다. 늑대는 크기 1.6·체력 60, 주인 우클릭으로 탑승(웅크리기·먹이는 바닐라), 말처럼 조종(`MobRidingMixin`·`LivingEntityRidingMixin`·`WolfRideMixin`). 흉포한 북극곰은 체력 90·공격력 15·크기 1.5(2026-12-12 +50%), 원래 목표 선택 제거.
  - 소환수·길들인 동물 공통(2026-12-12, `pet/TamerBonus`): 주인의 증강 피해·간접 피해(투사체·던진 도끼)·폭발·번개(`EntityThunderMixin`)는 자기 동물을 맞히지 않는다(`ownSkillHit`, 손 근접은 바닐라대로). 동물의 처치는 처치 이벤트를 주인으로 한 번 더 보내 주인 처치로 친다(경험치·조각·트리거·클리어·통계, 배틀로얄·관리자 벡스는 `creditedPlayer`). 소환 시 보너스를 붙인 뒤 가득 채우고, 5초 동안 몹에게 맞지 않으면 1초마다 최대 체력 2% 회복.
  - 조련사(`pet/TamerBonus`): 주인의 `pet_health`·`pet_damage`(배율 +)를 접속 중인 주인의 길들인 동물(`OwnableEntity`)·소환수에 1초마다 transient 모디파이어로. `pet_peace`>0이면 길들인 동물끼리 피해를 주지 않는다. `mounted_archery`가 있으면 주인의 길들인 말 속도·점프 기본값을 최대로. 소환수 종류 `swift_wolf`(늑구, 체력 40·속도 0.45). 피리 부는 사나이(`pet/PiedPiper`, 귀속 아이템 `mayhem:piper_horn`, 모델 = 바닐라 염소 뿔): 불면 10초 동안 32칸 안 동물을 끌어오고 그동안 5칸 안에 온 바닐라 길들임 가능 동물(`TamableAnimal`·`AbstractHorse`)을 길들인다. 재사용 = 10초(아이템 쿨다운).
  - 궁술(`combat/Archery`, `ArrowShootMixin`이 활·쇠뇌 `shootProjectile` 뒤에 `onShot`): `arrow_damage`·`arrow_speed`(배율 +), `arrow_gravity`(감소율, 화살 첨부 `mayhem:arrow_gravity`로 동기화), `draw_time`(활 `BowDrawMixin`·쇠뇌 `CrossbowChargeMixin`, 동기화), `arrow_volley`(끝까지 당기면 ±10° 2발 추가), `arrow_split`(±4° 복제), `arrow_bounce`(벽 반사 횟수, 배틀로얄은 24칸 안 적 플레이어로 보정. 횟수 첨부 `mayhem:arrow_bounces`는 동기화되어 클라이언트도 같은 반사를 예측하고, 튕기는 화살은 사수를 맞히지 않는다), `arrow_homing`(조준선 20°·64칸 대상 유도, 배틀로얄은 플레이어 우선), `arrow_freeze`(초: 구속 I + 얼어붙음), `infinite_arrows`(`AmmoUseMixin`, `crossbow_archery`면 폭죽도), `crossbow_archery`(궁수 효과를 쇠뇌에도), `mounted_archery`(길들인 동물 탑승 중 당기기 -50%·피해 +15%, 탈것은 주인 화살 무시). 복제 화살은 주울 수 없다.
  - 암살(`stealth/Assassin`, `LivingEntityStealthMixin`): `detection`·`sneak_detection`(몹 감지 거리 `getVisibilityPercent` 배율), `backstab`(등 뒤 공격 ×1.5), `armor_pierce`(방어력 무시 수치, 방어구 내구도 소모 2배), `sneak_vanish`(50 tick 웅크리면 완전 투명: 장비도 숨김, 2026-12-12). 스킬 `vanish`(3×power초 투명 + 다른 플레이어에게 빈 장비 패킷), `shadow_step`(16칸·15° 안 대상 등 뒤로 순간이동). 정찰병(`stealth/Scout`, `scout`): 망원경 조준선 2.5° 안 생명체를 30초 표시해 S2C `mayhem:scout`, 클라이언트 `ScoutClient`가 발광(배틀로얄 적 플레이어는 `EntityTeamColorMixin`으로 붉게).
  - 연금술(`alchemy/Alchemy`): `potion_duration`(지속 효과 배율 +), `potion_radius`(투척·잔류 범위), `potion_self_immune`(내 물약의 해로운 효과 면역), `potion_amplify`(적에게 건 해로운 효과 레벨 +, 즉시 효과 제외), `potion_save`(마시기·투척 시 소모 안 할 확률), `alchemy_cauldron`(물 가마솥에 재료를 넣으면 바닐라 양조 레시피 `RecipeType.BREWING`로 양조, 물(투척·잔류 포함)에는 어색한 물약 단계를 건너뛰어 어색한 물약에 넣은 결과를 먼저 쓴다(`brewInCauldron`, 물 + 설탕 = 신속, 없으면 바닐라대로), 유리병으로 떠 가며 물 1단계 소모, 위치별 결과·물 칸 수는 레벨 SavedData `mayhem:alchemy_cauldrons`. 칸 수가 기록과 다르면(비·점적석·물병 등 외부 변화) 기록을 지우고, 가득 찬 가마솥을 양동이로 퍼 가거나 가마솥을 부숴도 지운다). 물약 출처는 `Alchemy.push/pop`(마시기·투척·구름 tick 동안)으로 추적한다. 포션 합성(`alchemy/ImbuedGear`, `potion_imbue`): 모루에서 무기(`#minecraft:enchantable/weapon`)·방어구 + 물약 → 컴포넌트 `mayhem:imbued_potion`(5레벨), 장착 중 이로운 지속 효과 유지, 무기의 해로운 효과는 근접 적중 시 5초(즉시 효과 1번).
  - 대장장이(`gear/Blacksmith`): `durability_saving`(`ItemDurabilityMixin`, 소모 단위마다 확률로 되돌림), `anvil_protect`(모루 블록 손상 판정 건너뜀), `anvil_repair_discount`(재료·같은 아이템 수리일 때 비용 할인, 그 밖은 마법부여사 `anvil_discount` — `Blacksmith.anvilCost`), `auto_repair`(1초마다 내구도 10% 이하 장비를 인벤토리 수리 재료 1개로 1/4 수리), `steel_smelting`(그 플레이어가 마지막으로 연 용광로에서 철 주괴 + 연료 태그 `mayhem:steel_fuels` → 강철 주괴, 아니면 철 주괴 굽기 막음 `FurnaceSteelMixin`). 강철 장비(`ModItems`): 다이아 성능 + 내구도 1.5배, 재료 태그 `mayhem:steel_tool_materials`, 장비 에셋 `mayhem:steel`. 간이 대장간(`forge/PortableForge`, 아이템 `mayhem:portable_forge`): 웅크리고 사용 = 모드(모루·대장장이 작업대·용광로 1/2·상자) 변경(클릭음은 본인만), 사용 = 그 화면. 화면 제목이 `mayhem.forge.mode.*`이고 화면에서 휠 위/아래 = 이전/다음 모드(클라이언트 `ForgeScrollClient` → C2S `mayhem:forge_switch`, 서버가 열린 대장간 화면인지 확인, 4 tick 간격). 용광로 굽기 시간은 바닐라처럼 연료의 속도 배율(26.4 `getSpeedMultiplier`)로 나눈다. 상자·용광로 상태는 플레이어 첨부 `mayhem:portable_forge`(사망 시 유지), 용광로는 주인이 접속해 있는 동안 서버 tick마다 바닐라 용광로처럼 굽는다. 모루는 사용마다 12% 확률로 5분 망가짐(대장장이 3단계면 없음).
  - 농부 추가: `farm_range`(농부 효과 반경 배율 +, `CropGrowth.radius`), `twerk_growth`(웅크렸다 일어설 때 주변 작물마다 확률로 뼛가루 효과, `farm/FarmerSkills`), `harvest_xp`(다 자란 작물 수확 시 경험치 구슬 1, 이 확률로 증강 경험치 = 광석 채굴량), `hunger_rate`(허기 소모 배율 +, `farm/Appetite`·`PlayerHungerMixin`).
  - 공용 조건·속성(2026-12-12): 새 서버/동기화 속성은 `augment/ModAttributes`에 모은다(`server`/`synced`, `PlayerAttributesMixin`이 `addTo`). 조건 `augment/Conditions.When`(always/in_combat/out_of_combat/night/day/dark(눈높이 밝기 ≤7)/night_or_dark/alone/drawback): `mob_effect`에 `when`, `scaled_attribute` source로 같은 이름을 쓴다(낮·밤은 하늘빛이 있고 시간이 흐르는 차원만). `scaled_attribute`의 `held`(RegistryFilter)·`hand`(main_hand/off_hand)는 그 손에 맞는 아이템이 있을 때만 켠다(검 공격력 같은 무기별 보너스). alone = 100 − `wanderer_radius_cut`칸 안에 다른 플레이어 없음, `wanderer_unlimited`면 플레이어와 전투 중이 아님(`CombatTracker.inPlayerCombat`). 시너지 효과 `synergy_bonus`(amount): 그 단계가 켜지면 보유한 모든 시너지 수에 더한다(`AugmentService.tagCounts`, 기본 수로 판정한 단계만).
  - 채굴 추가: `area_mine`(곡괭이·웅크리지 않음: 바라보는 축 기준 3×3, 중심보다 단단한 블록·맞는 도구가 없는 블록 제외, `mining/AreaMine`), `tree_fell`(최대 블록 수: 도끼로 `#minecraft:logs`를 캐면 이어진 원목, 붙어 있는 자연 나뭇잎이 없으면 건물로 보고 안 함, 웅크리면 끔, `mining/TreeFell`), `midas`(확률: 태그 `mayhem:midas_blocks` 대신 금 원석, `MiningBonus.drops`), `pickaxe_unbreakable`(`ItemDurabilityMixin`).
  - 전투 추가(`combat/`): 검객 `air_sweep`(클라이언트 `MinecraftAttackMixin`이 검으로 허공을 칠 때 C2S `mayhem:air_sweep`, 서버 `Swordsman.airSweep`이 충전 0.9 이상이면 앞쪽 휩쓸기), 스킬 `spin_slash`(반경 3 검 공격력 × power, 검 필요)·`lightning`(대상에 번개 + 4×power초 신속 II), `lightning_immune`(자기 번개 면역, `EntityThunderMixin`). `DamageHooks`: `retaliation`(맞은 뒤 10초 안 그 공격자에게 다음 1회 피해 ×(1+값)), `nature_immune`(선인장·열매 덤불 피해와 독), `fire_weakness`(단점), `block_absorb`(방패로 막을 때 흡수 +값, 전투 밖에서 1초마다 1 감소, 상한은 `max_absorption`), `shield_unbreakable`(`BlocksAttacksMixin`). 원시인 `primitive`(`combat/Primitive`: 태그 `mayhem:primitive_banned_weapons` 공격·사용 막음, `primitive_banned_armor`는 10 tick마다 벗김). 도끼 투척 `axe_throw`(배율: 웅크리고 도끼 우클릭, 엔티티 `mayhem:thrown_axe` 피해 = 공격력 × (1+값), 떨어진 도끼는 던진 사람만 줍고 배틀로얄은 8초 뒤 누구나, `combat/AxeThrow`·`ThrownAxe`(판정 1×1, 적중 시 `skill.axe_hit`), 렌더러 클라이언트 `ThrownAxeRenderer`(진행 방향으로 세워 앞구르기, 1.4배)).
  - 야생·종족(`wild/Wild`, `race/Races`): `food_safe`(음식이 주는 해로운 효과 차단, `ConsumeEffectMixin`), `food_saturation`(포화도 배율 +, `FoodPropertiesMixin`), `blind_immune`(실명·어둠). 종족: 증강마다 엔티티 태그 `mayhem:race_kin/<증강 id>`, `race_peace`면 그 몹이 대상으로 잡지 않음(`MobTargetMixin`), `race_no_drawback`(동기화)이면 단점(`ModAttributes.drawback`이 false) 제거. `snow_trail`(반경: 눈 쌓기 + 1초마다 적대 몹에 구속·빙결 2초, 배틀로얄은 플레이어도), `water_weakness`(물·비에서 초당 피해), `wall_climb`·`web_immune`(동기화, `LivingEntityClimbMixin`·`EntityWebMixin`), `death_explosion`(위력 3 × 최대 체력/20, 아이템은 부수지 않음), `heavy`(동기화, 클라이언트가 물에서 아래로 당김).
  - 기타(2026-12-12): `potion_dice`(`alchemy/PotionDice`: 10초마다 무작위 효과 I 5초, 즉시 효과 1번, 흉조·습격/시련 징조·공중 부양·즉시 피해·위더 제외), 짐꾼 배낭(`item/BackpackItem`, `mayhem:backpack` 귀속, 내용은 첨부 `mayhem:backpack`, 새 게임 시 비움, 아이콘 임시 = 통), 강태공 `special_fish`(확률로 `mayhem:legendary_fish` 추가, 못 낚을 때마다 다음 확률 + 기본 확률·낚으면 초기화(메모리), `FishingHookMixin`, 아이콘 임시 = 열대어 + 반짝임)·`fishing_lure`(입질 시간 감소 초, 바닐라 미끼와 같은 단위, `FishingRodLureMixin`), 낚시꾼 시너지 `fishing_xp`(낚을 때마다 증강 경험치 = `ore_mined` × 값), 판매 조건 속성 `sell_gold`·`sell_fish`(상점 `sell_gold_block`(3개)·`sell_legendary_fish`, 조각 1). 발견 기록(`explore/Discoveries`, 첨부 `mayhem:discoveries`, game_id별): `structure_xp`(처음 들어간 구조물 종류마다 경험치, 시너지가 없어도 기록해 켜질 때 소급), `collector`(처음 가진 아이템 종류마다 희귀도별 2/5/10/20 × 값, 증강을 얻은 순간 가진 것은 제외).
  - 전투 공용(2026-12-13): **치명타**(`combat/Crits`, 바닐라 낙하 치명타와 별개·곱연산): 속성 `mayhem:crit_chance`(기본 0.1, 2026-12-14에 0.2에서 내림: 접속 시 저장된 0.2를 옮김)·`crit_damage`(기본 1.5). 무기별 확률 보너스 `Crits.weaponBonus`(그 피해를 낸 무기: 근접 = 주 손, 화살·삼지창 = 쏜 무기): 철퇴·도끼 +5%, 검·활·쇠뇌 +10%, 창·삼지창 +15%, 단검 +20%. 무기 툴팁에 아이콘(폰트 `mayhem:icons` 글리프 U+E000)과 함께 표시(클라이언트 `CritTooltip`). 대상은 플레이어의 근접(`PLAYER_ATTACK`)·자기 투사체·일반 공격 판정 증강 피해, 암살자 `backstab`은 뒤에서 근접 시 확정 치명타(`Assassin.backstabs`). **증강 피해**(`combat/AugmentDamage.deal`, 증강이 직접 주는 피해): `augment_damage` 배율, **바닐라 무적 시간 무시**(26.4 판정 필드는 `LivingEntity.damageCooldownTime`+`lastHurt`이며 `invulnerableTime`이 아니다 — 앞뒤로 되돌림). `normalAttack=true`(킬 오라·쌍검·공중 베기)면 치명타·일반 공격 보너스도 받는다. 쌍검(`combat/DualBlades`, `dual_blades` 비율): 양손 검/단검 근접 적중 4 tick 뒤 보조 손 무기로 추가 타격(피해 = 보조 손 무기를 주 손에 든 것처럼 계산한 공격력(무기 조건 증강 `ScaledEffects.heldBonus`·인챈트) × 주 손 충전 비율 × 비율, 치명타도 보조 손 무기 기준 `Crits.withWeapon`, 2026-12-14. 대상이 살아 있으면 32칸 안에서 항상, 넉백 없음 — 속도를 되돌림). 추가 타격이 맞으면 보조 손 검 내구도 1 소모.
  - 피해 귀속·피해량 표시(2026-12-13, `combat/DamageCredit`): `LivingEntityDamageMixin`이 `hurtServer` 전후 체력+흡수 차이(처치 포함)를 재고, 공격자 = 증강 피해 시전자 → 피해 원인 플레이어 → 낙뢰를 일으킨 플레이어(`EntityThunderMixin`, 대상의 바닐라 "마지막으로 때린 플레이어"도 시전자로) → 공격자 없는 화염 피해는 그 "마지막으로 때린 플레이어". 이벤트 `DamageCredit.DEALT`(Hit: 공격자·대상·양·종류 NORMAL/AUGMENT/FIRE/LIGHTNING·증강 치명타 배율·바닐라 치명타)로 알리므로 **피해 누적·콤보 증강은 이 이벤트를 쓴다**. 바닐라 낙하 치명타는 `PlayerCritMixin`(`Player.canCriticalAttack` 참). 기본 수신자: S2C `mayhem:damage_number`(공격자 본인에게만) → 클라이언트 `fx/DamageNumbers`가 tick 기즈모 글자로 주황 숫자, 증강 치명타면 붉은 숫자 + 후처리 `crit`(치명타음은 서버가 대상 위치에서 `skill.crit`으로 재생, 본인 전용 바닐라 소리는 2026-12-12에 뺌), 바닐라 낙하 치명타만이면 일반 주황 숫자(연출 없음). 배율이 1보다 크면 위에 흰 최종 배율(증강 × 바닐라 1.5). 신비 2 `dodge`(피해 무시 확률), 화염술사 `fire_resist`·`fire_duration`(초, 대상마다 100 tick에 1번)·`burning_bonus` — `DamageHooks`.
  - 불사조(`combat/Phoenix`, `phoenix`): 죽을 피해(무적 무시 피해 제외)면 `ALLOW_DEATH`를 막고 불사조 알 엔티티 `mayhem:phoenix_egg`(`PhoenixEgg`, 마그마 큐브 상속·AI 없음·전리품/경험치 없음. 모습은 클라이언트 `PhoenixEggRenderer`의 금 간 불꽃 알: 회전체 메시 + 껍질 텍스처 + 같은 균열의 가산 혼합 빛 층(부화가 가까울수록 밝아짐·맞으면 흔들림), 텍스처 생성기 `mod/tools/gen_phoenix_egg.py`, 둘레 불씨 입자는 서버 `Phoenix.embers`)를 만든다. 알 동안 플레이어는 피해 무시·알 자리에 묶임·투명, 알이 3칸 적을 점화. 2초 버티면 체력 50% 부활, 알이 죽으면 원래 피해로 사망. 재사용 5분(메모리).
  - 시간형 스킬(`combat/Pyromancer`): `melee_ignite`(근접일 때만 점화), `fire_zone`(플레이어 처치 시 불길), `dragon_breath`(3초 원뿔), `ink`(주변 플레이어 실명 II), `body_slam`(조준 대상에게 소환수·길들인 동물이 최대 2초 돌진, 실제로 부딪힌 동물만 피해·적중음 1번 — `Pyromancer.SLAMS`). 피해는 모두 `AugmentDamage`.
  - 종족 4단계 강화: `race_no_drawback`이 켜지면 태그 `race` 증강의 효과를 `Races.boost`(1.5)배 — 속성·scaled 수치·트리거/액티브 power ×1.5, `mob_effect`는 한 단계 위(돌고래의 가호 II). 그래서 `applyEffects`는 **시너지를 먼저** 계산한다. 바닐라 돌고래의 가호는 단계를 보지 않으므로 II 이상은 물속 가속 +50%/단계(`LivingEntityLavaTravelMixin`). `scaled_attribute`의 `drawback: true`는 단점(4단계에서 꺼짐). 조건 `in_water`·`out_of_water`(`Conditions`, scaled source에도).
  - 용암 = 물(화산태생 `lava_swim`): `EntityLavaMixin`이 `isInWater`·`isUnderWater`·`isInSwimmableLiquid`를 용암에서도 참으로, 수영 시작 판정(`updateSwimming`의 눈·발 유체 검사)에 용암을 넣고(달리기 키로 물처럼 수영), 낙하 거리 배율(`EntityFluidInteraction.getFallDistanceMultiplier`, 바닐라 용암 0.5)을 0으로(낙하 피해 없음). `PlayerLavaMiningMixin`이 용암 속 채굴을 물속 채굴로. 숨(익사)과 블레이즈 물 피해는 실제 물만.
  - 음악가·붐박스(`music/Musician`, 아이템 `mayhem:boombox`·컴포넌트 `boombox_track`): 사용 = 재생/정지, 웅크리고 사용 = 다음, 웅크리고 좌클릭 = 이전(C2S `mayhem:boombox_previous`). 엔티티를 따라가는 음반 소리(음량 4), 끝나면 정지(`ClientboundStopSoundPacket`). 목록 = 주크박스 노래 레지스트리 − 태그 `mayhem:boombox_excluded`(5·11·13). 재생 중 16칸: `musician_speed`(아군 이속)·`musician_heal`(5초마다)·`musician_debuff`(적대 몹 공격력)·`musician_weaken`(배틀로얄 적 나약함). 아군 = 본인 + 배틀로얄이 아니면 다른 플레이어.
  - 소환사: `summon_health`·`summon_damage`는 소환수(`Companion`)에만 `TamerBonus`가 더하고, `summon_respawn_cut`은 부활 대기 tick을 줄인다(`Companions.respawnTicks`).
  - 신비 3(`mystic_upgrade`): 철·금 후보면 무작위 1장을 한 등급 위 증강으로(`AugmentOffer.Slot.tier`, 카드별 등급). 리롤은 그 카드 등급, 포기 보상·불운 보정은 후보 등급. 다이아는 오르지 않음.
  - 묘지 부활(효과 `graveyard`, `choose`): 묘지 = 이번 게임 seen − 보유 − no_augment·에메랄드·다른 모드·묘지 효과 증강(`AugmentService.graveyardPool`, 등급·id순). `choose` 없으면 무작위 1개(`AugmentService.revive`), 있으면 **묘지 전용 창**(2026-12-13): `augment/Graveyard`가 첨부 `mayhem:graveyard`(game_id·남은 가져오기 수, 영구·사망 유지)에 1회를 더하고 S2C `mayhem:graveyard_state`(남은 수·묘지 전체·열기)를 보낸다. 클라이언트 `GraveyardScreen`(검색·격자·툴팁, 키 G로 다시 열기)에서 고르면 C2S `mayhem:graveyard_pick`, 서버가 진행 중·남은 수·전투 중·묘지 포함을 검사한다. 상점 품목("증강 카드 무덤 더미" 예정)도 `Graveyard.grant`를 쓰면 된다.
  - 왕관(`item/GoldenCrownItem`, `mayhem:golden_crown`, 장비 에셋 `mayhem:golden_crown`, 착용 모습은 이마 머리띠 2줄 + 위 장식 1줄): 인벤토리에 있으면 투구 칸으로 들어가고(원래 투구는 인벤토리/대기열) 귀속 저주를 붙인다. 착용 중 체력 +4·공격력 +4·구속 II, 착용 5분마다 보호 +1(최대 5, 시간은 메모리). 휴대용 작업대 `mayhem:portable_workbench`(`item/PortableCraftingMenu`: 바닐라 제작 화면은 블록 위치가 없으면 결과 계산·닫을 때 재료 반환을 하지 않아 직접 한다).
  - 치트 3(배틀로얄) `cheat_reveal`: 5분마다 좌표 전체 공지(`cheat/PositionReveal`). 탐험가 9(배틀로얄): 자기장 축소 시작 때 `BuffTimers` "shrink" → scaled source `shrink`. 상점 품목 `requires`(속성, 상인 4 `merchant_special`의 특별 품목 2개).
  - 증강 아이콘: `icon`이 아이템 id가 아니면 아이템 모델 id로 그린다(`augment/AugmentIcons`, 종이 + `item_model`). 전용 아이콘은 `textures/item/augment_icon/<이름>.png` + `items/augment_icon`·`models/item/augment_icon`, JSON은 `"mayhem:augment_icon/<이름>"`. 새 아이콘은 Codex로 만든다.
  - 상점 할인 `mayhem:shop_discount`(0~0.9, `ShopService.price`, 표시 가격도 할인), 짧은 버프 `scaled_attribute` source `rampage`(`BuffTimers`, 스킬 rampage가 켬: 재생 II + 이동 속도), 아이템 표식 컴포넌트 `mayhem:infinite`(폭죽을 써도 줄지 않음, `FireworkInfiniteMixin`).
  - 전리품 상자 경험치: 플레이어가 루트 테이블 컨테이너를 처음 열면 `xp_rules.chest_opened`(임시 15, 관리자 메뉴 증강 탭) × (1 + chest_xp_bonus). `LootTableFillMixin`에서 호출, 큰 상자는 반쪽마다.
  - 탐험가의 나침반(`item/ExplorerCompassItem`, `mayhem:explorer_compass`): 웅크리고 사용 → 목표 종류 변경(컴포넌트 `mayhem:explorer_target`, 설명줄 표시), 사용 → 현재 차원에서 가장 가까운 목표를 `findNearestMapStructure`(100청크)로 찾아 바닐라 `lodestone_tracker`(추적 안 함)를 넣어 바늘이 가리킨다(2초 쿨다운). 목표 종류 = 구조물 태그 `data/mayhem/tags/worldgen/structure/explorer/<이름>.json`(엔드 도시·요새 제외). 모델은 바닐라 나침반 정의 복사(`assets/mayhem/items/explorer_compass.json`, 목표 없으면 회전).
  - GameTest 전용 증강은 `src/gametest/resources/data/mayhem_test/mayhem/augment/`(네더라이트 등급이라 추첨되지 않음, 배포 JAR에 들어가지 않음). 효과 엔진 기능 검증은 여기서 하고 `data/mayhem` 임시 증강은 늘리지 않는다.
  - 2026-12-13 추가 엔진: 빙결 = 바닐라 얼어붙음(`combat/Frost`: 단계별 tick, `freeze_resist`·`freeze_boost`·`frozen_armor_pierce`·`own_fire_damage`, 스킬 freeze·melee_freeze·frost_zone·blizzard, `ice_path`). 조준형 액티브(`skill/Targeting`, S2C `mayhem:skill_aim`/C2S `skill_aim_confirm`, 클라이언트 `SkillAimClient`: 스킬 키 = 조준 시작/취소, 좌클릭 = 시전, 최대 24칸. 범위 표시 = 클라이언트에만 있는 SkillFx `aim_ring`(블리자드 테두리의 가는 선 하나, 층을 겹치면 깨져 보임, `SkillFx.preview`)). 성직자(`combat/Cleric`: 아군 = 본인·배틀로얄이 아니면 다른 플레이어·그들의 소환수·길들인 동물, 회복은 `Cleric.heal`, `LivingEntityHealMixin`, 신성의 의지 `divine_will`, 성수 `holy_water`). 사냥꾼(`combat/Hunter`: 전리품 추가 굴림·무두장이 `LivingEntityLootMixin`, 연속 처치 피해, 추적자의 눈 = `Scout.mark`, 박제사 보스 보상 2배). 기술자(`engineer/`: 포탑 엔티티 `mayhem:turret`(렌더러는 발사기 모델 임시), 블록 `mayhem:trap`·`mayhem:landmine`(보이지 않음, 주인에게만 입자, SavedData `mayhem:landmines`, 기본 3개 + `device_slots`), 갈고리 총, 레시피는 속성(`trap_recipe`·`landmine_recipe`)이 있는 플레이어만 `CraftingMenuRecipeMixin`). 기타 `skill/MoreSkills`(flame_dash·meteor·war_drum·sonic_blast·smoke_bomb·summon_storm·call_trader·time_rewind·bee_lord, 정전기), `augment/MiscPassives`(보험·차원 주머니 = 첨부 `mayhem:kept_slots`, 역행, 대기만성, 모닥불 스폰, 식목일, 이자, 풍년, 허수아비, 독 칼날), 1회 효과 `one_shot`(charges/tokens/mirror/late_bloomer), 증강 `requires`(연계 증강: 그 증강을 가졌을 때만 추첨), 상점 `price_step`(살 때마다 가격 +), 소환수 해골 기사 2(화살이 주인 쪽을 맞히지 않음 `Companions.friendly`)·골렘 경호원(멀수록 빠름). 에디터 `survivalOnly` = 증강 JSON `mode: survival`.
  - 2026-12-13(0.17.0) 추가: **출혈**(`combat/Bleed`, 상태 효과 `mayhem:bleeding`: 단계별 간격 20/15/10/6/4 tick, 최대 체력 2%(0.5~4) 피해, 넉백 없음, 회복 −20%/단계 `Bleed.healScale`, 시전자가 있으면 `AugmentDamage`). 치명타 확장(`Crits`): 처형 대상(체력 `DamageMods.EXECUTE_RATIO` 0.3 이하)은 확정 치명타, 화살은 `bow_crit_chance` 추가, 확률 1 초과분 10%마다 `crit_overflow` 피해, 찌르기 무기(태그 `mayhem:stab_weapons`) 근접 치명타 = `crit_armor_pierce`·`crit_bleed`, 화살 치명타 = `arrow_crit_bleed`. `crit_chance` 상한 5. 카드별 무료 리롤(`AugmentOffer.Slot.extraFree`, 점술가 `free_rerolls` per_card). 시너지 편향(`AugmentService.SYNERGY_BIAS_CHANCE` 0.3: 일반 후보 1장을 보유 시너지 태그 증강에서). 증강 경험치 배율 `xp_rules.multiplier_percent`(`earnXp`만, 명령어·상점·따라잡기는 `addXp`), 상자 첫 발견 경험치 기본 30(저장 키 `chest_first_found`) + 채팅·효과음 `event.treasure`. 상점 `limit`(게임당 구매 제한, 다 사면 목록에서 숨김)·보상 `graveyard`(`Graveyard.grant`, 품목 `graveyard_pile`). H 메뉴 본인 능력치는 서버 값(`AugmentRosterPayload.selfStats`), 증강 툴팁에 시너지 이름. 빙결 처치(`freeze_kill`: 얼어붙음 피해를 시전자 처치로 `Frost.freezeOwner`), 천둥 피해(`thunder_damage`), 몹 처치 경험치(`mob_xp_bonus`). **플레이어 첨부는 모드 초기화 때 등록한다**(`AugmentMarks.init`: 늦게 등록하면 재접속 때 저장값이 사라져 상점 가격이 초기화되던 버그).
  - 2026-12-14 편집기 반영(증강 52개·시너지 8개): 쿨다운 감소 `cooldown_reduction`(상한 75%, `SkillService.cooldownTicks`)·초기화 확률 `cooldown_reset_chance`·처치 시 쿨다운 단축 `time_thief`(초), 시간 효과 지속 `time_duration`(`TimeWarp.durationTicks`), 시간정지(`TimeWarp.frozenMoment`: 몹 전용 구역 배율 0.01). 공허술사 `skill/Voidwalker`(진주 피해·쿨다운, 순간이동 후 BuffTimers "teleport"·미니 중력장, 공허 걸음 = 땅에서 웅크린 채 점프, 블랙홀 화살). 혈귀 `combat/BloodArts`(피의 축제·성장 체력·피 냄새·햇빛 화상(단점)·혈액 마법). 불굴 `combat/Survivor`(최후의 저항·죽음 버티기·기적·기도(행동 없음 = `stillTicks`)·축복, BuffTimers "respawn"/"last_stand"). 천둥 `combat/Storm`(피뢰침·연쇄 번개·뇌신). 분쇄자 `combat/Crusher`(무거운 착지·착지 충격파·슈퍼 히어로 랜딩·철퇴 범위·거인화 착지 폭발). 피해 배율 `combat/NewDamageMods`(철퇴·삼지창·트로피 사냥·질긴 목숨·순간이동 보호). 항해사 `wild/Sailor`(항해사의 삼지창 = custom_data `mayhem_sailor`, 아이템이 되면 주인에게 바로·사망 중이면 귀속 보관함·배틀로얄 탈락이면 소멸). 건축가 `build/Builder`(블록 아끼기·기둥·즉석 요새 블록 `mayhem:fort_wall` 10초). 미식가 `farm/Gourmet`(먹는 속도 `ItemStackUseDurationMixin`·음식 종류 체력·황금 사과 2배(지속·단계)·꿀·스튜·만찬). 랩 그로운 다이아 생산기 `mining/LabDiamond`(블록 `mayhem:lab_diamond_generator`, 1분마다 이름만 다른 다이아 1~16개를 위로 튕김). 통계 해금 `augment/UnlockStats`(`fall_to_one`·`drowned`) + `diamond_smelted`(`FurnaceResultSlotMixin`). 소환수 박쥐·벡스(`Companions`), 임시 하수인 `pet/Minions`(일어나라·늑대 무리·디스코·레퀴엠·박쥐 정찰). 드론 엔티티 `engineer/Drone`(저장 안 함, 렌더러 `DroneRenderer` = 아이템 모델 `mayhem:drone`). 배틀로얄 `game/BrPerks`(위장 = 동기화 첨부 `mayhem:camouflaged` + 클라이언트 `CamouflageNameMixin`(정지 판정은 위치·이동 입력·공격·아이템 사용만, 시선은 무시 `BrPerks.idleTicks`, 켜지면 본인 액션바 알림), 보급 투하 = 축소마다 통 + 루트 `mayhem:chests/supply_drop`, 현상금 사냥꾼). 노숙 `wild/Vagabond`(`LivingEntityBedMixin`). 타로(`AugmentService.tarot`, 카드 1장 등급 ±1)·운명의 실(리롤권 환급). 신의 가호: 증강 효과 `synergy_bonus`도 `tagCounts`에 더한다. 조건 `low_health`(30%)·`solo`(32칸 안 다른 플레이어 없음), scaled source `teleported`·`respawned`·`last_stand`. 액티브 `NatureSkills`(미끼·지진·해일). 새 SkillFx kind(`fx/SkillFxBatch`, 텍스처 `mod/tools/gen_fx_textures_d.py`): earthquake·tidal_wave·time_stop·blood_ring. 먹물 주머니는 실명 대신 후처리 `ink`(`shaders/post/ink_splat.fsh`). 수치는 모두 임시.  - 단검(0.17.0, `ModItems.dagger`, 태그 `mayhem:daggers`): 나무·돌·철·금·다이아·강철(막대 + 재료 1개 세로), 네더라이트는 대장장이 형판. 같은 재료 검의 피해 절반·공격 속도 2배(3.2)·엔티티 상호작용 거리 −1. 검 조건(`held` 검) `scaled_attribute` 보너스는 단검에 50%(`ScaledEffects.DAGGER_SWORD_SCALE`), 쌍검·공중 베기·회전 베기는 `ModItems.isBlade`(검 또는 단검)로 그대로. 텍스처는 임시(바닐라 검 축소).
- 스킬 연출 원칙(2026-12-13): 스킬마다 ① 판정 범위와 같은 크기의 파티클(원은 반경, 원뿔은 거리 × tan(각))을 모두에게 ② 시전자 화면 후처리 연출(`Skills.cue`, 생성기 `SKILL_CUES` + `VisualCueManager.CUES`, 번쩍임 없이) ③ 시전음과 적중음(여러 대상이어도 한 번)을 같이 낸다. 지속 스킬(브레스)은 첫 피해를 쓰는 즉시 주고 소리를 반복한다. 새 스킬도 이 방식으로 만든다.
  - 월드 이펙트(2026-12-12 회전 베기부터): 서버가 저장되지 않는 엔티티 `mayhem:skill_fx`(`fx/SkillFx.spawn(level, 위치, kind, 반경, 수명 tick, 따라갈 엔티티)`)를 만들면 근처 모두에게 보이고, 클라이언트 `fx/SkillFxRenderer`가 kind별로 그린다(`submitCustomGeometry` + 렌더러 `additive()` = `RenderTypes.energySwirl(텍스처, 0, 0)`(BlendFunction.ADDITIVE, 최대 밝기). **26.4 `RenderTypes.eyes`는 반투명(TRANSLUCENT) 혼합이라 옅어질 때 배경을 어둡게 가리므로 쓰지 않는다**(먼지 벽만 반투명 `entityTranslucentEmissive`)). 텍스처는 `assets/mayhem/textures/fx/`, 생성기 `mod/tools/gen_fx_textures.ps1`(System.Drawing, **UTF-8 BOM 필수**: 없으면 PowerShell 5.1이 한글 주석에서 코드를 잘못 읽는다). 가산 혼합 텍스처는 RGB에 세기를 미리 곱한다. 화질(2026-12-12): 텍스처는 고해상도(256~1024px)로 만들고 생성기가 `.png.mcmeta` `{"texture":{"blur":true}}`(선형 필터, 26.4 `TextureProvider2d`가 읽음)를 같이 쓴다 — 둘레를 감는 텍스처는 반복, 가장자리가 비거나 끝이 이어지지 않는 텍스처(균열·빛·회전 베기 띠)는 `clamp`. 메시도 곡선 분할을 넉넉히(원 96~128, 원뿔 둘레 20~32). 렌더 거리는 판정 상자 크기가 아니라 64칸(`SkillFx.shouldRenderAtSqrDistance`, 바닐라는 0.1칸 상자라 6.4칸에서 사라졌다). 텍스처는 빈 공간이 없게 바닥값·옅은 채움 층을 둔다(2026-12-12 요청: 밋밋하지 않게 꽉 차게). 단 가산 혼합에서는 겹친 층이 더해져 눈부시므로 밝기를 낮게 둔다(브레스 껍질 0.12·덩어리 0.28·심지 0.45, 회전 베기 ×0.6, 충격파 링 ×0.7, 2026-12-12 "반짝이 태풍" 피드백). 클라이언트 테스트는 이펙트 엔티티가 클라이언트에 도착하는지만 본다(2026-12-12: 모양 확인이 끝난 시각 확인용 단계 — 월드 이펙트·피해량 숫자·등장 연출·정예 오라 스크린샷 — 는 테스트에서 뺐다. 새 이펙트를 다듬을 때만 임시로 스크린샷 단계를 넣고 끝나면 뺀다). 충격파(`Skills.shockwave`, 2026-12-12부터 `skill/GroundSlam`: 시선 쪽 앞·위로 도약 → 8 tick에 아래로 내리꽂기 → 착지(`onGround`·물·사다리, 최대 60 tick)한 자리에서 `Skills.shockwaveSlam`이 범위 피해·연출, 낙하 피해 없음(착지 순간 낙하 거리를 지우고 `FallGuard`를 다시 건다). kind `shockwave`, 34 tick): 0.25초에 퍼지는 바닥 링 + 링 안 채움 + 방사형 균열(`ground_crack`) + 먼지 벽 + 발밑 블록 조각 입자, 기존 화면 연출·입자 유지. 드래곤 브레스(`Pyromancer.dragonBreath`, kind `dragon_breath`, 시전자를 따라가고 시선 방향): 원뿔 전체 껍질 + 흘러가는 불꽃 덩어리 8개 + 밝은 심지 + 입 앞 빛, 1인칭 본인은 흐리게·1.2칸 앞부터, 숨소리 `skill.breath_loop`는 5 tick마다, 발사음 `skill.breath`는 2 tick마다, 피해는 5 tick마다 1.5 × power, 적대 몹(`Enemy`)은 2배(3초 12번, `Pyromancer.BREATH_HIT_*`·`BREATH_MONSTER_MULTIPLIER`). 입자는 용의 숨결 17개/tick(화염 입자 없음). 치명타(`Crits.effects`, kind `crit`, 8 tick, 대상 가슴 높이, 크기 = 키 × 0.15, 터질 때마다 몸통 안에서 위치를 살짝 흔듦: 연속 치명타가 구분되게): 카메라를 향한 판(`CameraRenderState.orientation`)에 8갈래 별 불꽃(0.1초에 터짐) + X자 베기 + 불똥 10개 + 퍼지는 고리, 카메라 쪽으로 0.6칸 당김. 바닐라 치명타 입자는 쓰지 않는다. 텔레포트·그림자 밟기는 화면 후처리 `teleport`·`shadow_step`. 회전 베기는 화면 후처리를 쓰지 않는다(옅은 원호가 시야를 가림, 2026-12-12 결정): 반경 3.75칸, 소용돌이 11 tick·한 바퀴(2026-12-12 2배속), 시전음 `skill.spin_slash`(삼지창 투척 고음) + 높은 휘두름, 적중음 `skill.spin_hit`은 맞힌 수와 관계없이 1번. 2026-12-13 추가 kind(클라이언트 `fx/SkillFxExtra`, 텍스처 생성기 `mod/tools/gen_fx_textures_b.ps1`): `blizzard`(서리 바닥·얼음 고리·눈 소용돌이 띠)·`frost_zone`(시전자 따라감)·`meteor`(낙하 불덩이 + 착지 고리·균열, 낙하 위치·속도는 `MoreSkills.METEOR_OFFSET`/`METEOR_SPEED`와 공유)·`sonic_blast`(시선 방향 음파 고리 4겹, 판정 원뿔 각)·`heal_bell`·`divine`(금빛 육각 보호막)·`rewind`(되돌아간 자리)·`grapple`(걸린 지점에 고정하고 따라갈 대상 = 밧줄 시작점, `SkillFx.tick`이 위치를 옮기지 않음). 바닥 고리·원판은 이펙트 중심 높이의 평면에 그린다(지형을 따라가게 하지 않음, 2026-12-13 결정). 따라가는 이펙트는 렌더러가 대상의 보간 위치에 그린다(떨림 방지). 그 밖의 스킬·발동(서리 갑옷 = freeze 얼음 조각, 독 칼날, 추적자의 눈(본인에게만), 덫·지뢰, 화염 돌진, 폭풍 소환, 벌의 군주 등)은 입자만.
  - 증강 대상(2026-12-13 결정, `combat/Targets`): 증강 효과·액티브는 **모든 생명체**를 맞힌다. 제외 = 자신·관전자·갑옷 거치대·크리에이티브·PVP가 꺼진 상황의 다른 플레이어·자기 소환수/길들인 동물·PVP가 꺼진 상황의 다른 플레이어(아군) 동물. 새 스킬의 대상 필터는 `Targets.canHit`(`Frost.enemy`도 이것). 하나를 고르는 스킬(폭풍 소환·꿀벌 군주·킬 오라 — 킬 오라는 적대 몹·플레이어 외에는 그 플레이어가 먼저 때린 대상만, `KillAura.PROVOKED`)은 `Targets.PRIORITY`: 적 플레이어 → 적대 몹 → 평화 몹 → 중립 몹(`NeutralMob`). 폭풍 소환은 10초(`STORM_DURATION`)가 지나면 남은 낙뢰가 있어도 끝나고, 그동안 시전자 위에 먹구름 입자. 머리 위 아이콘: SkillFx kind `icon:<아이콘 이름>`(대상을 따라가고 대상이 죽으면 사라짐, 전쟁의 북).
  - 지속 피해 넉백: 증강 지대·브레스처럼 주기적으로 주는 증강 피해는 `AugmentDamage.dealOverTime`(넉백 15%, `DOT_KNOCKBACK`).
  - 2026-12-13 단순 패시브 묶음(0.15.0): `augment/SimplePassives`(추가 원목·수확의 손(다 자란 작물 우클릭 수확·다시 심기)·자석(`magnet` 칸만큼 줍기 범위)·광부의 등불(어두우면 눈높이에 바닐라 `light` 블록을 두고 옮기면 지움, 서버가 강제 종료되면 남을 수 있음)·귀소 본능(액션바 화살표)·빠른 회복·보호막 발생기·광역 강타·육감(나를 노리면 본인에게만 경고음)·고기·숙면·부활 저항·해독제·방패 밀기). 피해 배율은 `combat/DamageMods`(`DamageHooks.modify` 끝): 받는 피해 `damage_taken`·`explosion_resist`·`projectile_resist`·`sneak_guard`·`hunger_guard`(허기 6칸 이하), 주는 피해 `damage_dealt`·`execution`(15% 이하 ×(1+값))·`giant_slayer`·`combo_strike`(같은 대상 3초 안 연속, 5중첩)·`first_strike`(대상마다 첫 타, 전투가 끝나면 초기화). 기타 믹스인: `keep_xp`(`PlayerXpMixin`·리스폰 시 복사), `xp_bonus`(`ExperienceOrbBonusMixin`), `furnace_master`(8칸 안 화로류가 tick을 한 번 더·경험치 배율, `FurnaceMasterMixin`), `climb_speed`·`acrobat`·`crouch_leap`·`cart_driver`(동기화, 클라이언트 `MovementPerksClient`·`LocalPlayerJumpMixin`, 보트 `BoatDriverMixin`·수레 `MinecartDriverMixin`), `keep_inventory`(보험 II, `MiscPassives.stashOnDeath`), 무한 횃불 = `mayhem:infinite`를 `BlockItemPlaceMixin`이 되돌림, 조건 `morning`(하루 0~6000). **치명타 속성 `crit_chance`·`crit_damage`는 동기화 속성**(H 메뉴 본인 능력치 패널 `AugmentStatusScreen.drawStats`).
  - 시간 감속(`combat/TimeWarp`, 0.15.0, 규칙은 메모 time-slow-rules): 시간 감속(체력 25% 이하 트리거)·산데비스탄(액티브, 본인 가속) 구역은 시전자를 따라가고 안의 대상은 `ServerLevelTimeWarpMixin`이 tick을 건너뛴다(1/3). 제외 = 시전자·아군·보스(`netherite_bosses`)·가속 중인 대상·구역이 끝난 뒤 3초 면역. 건너뛴 tick에도 불·무적 시간·상태 효과 시간은 실제 시간대로 흐른다. 플레이어는 tick을 건너뛰지 않고 S2C `mayhem:time_warp`(배율)로 클라이언트 tick 속도를 낮추며(`TimeWarpClient`), 서버는 공격 충전·아이템 사용 시간만 늦춘다. 2026-12-13(0.16.0) 추가: 감속 중인 플레이어는 서버가 10 tick 이동 거리를 (이동 속도 × 배율) 상한으로 검사해 넘으면 되돌린다(`TimeWarp.capSpeed`, 탑승·겉날개·크리에이티브·피격 중 제외), 클라이언트는 새로 나는 소리 음높이를 √배율로(`SoundEngineTimeWarpMixin`, 음악·UI 제외), 영역 목록 S2C `mayhem:time_zones`(시전자 id·반경·배율, 바뀔 때만)로 영역 안 비플레이어 생명체의 보간 길이(`AbstractInterpolationHandler.interpolationSteps`, `InterpolationStepsAccessor`)를 1/배율배(최대 12)로 늘린다. 산데비스탄 연출 = 후처리 `sandevistan`(청록 물들임·바깥으로 가속 흐림·색수차·속도선) + 시작/종료 `sandevistan_start`/`_end`(굴절 파동), 잔상 = SkillFx `sandevistan_ghost`(청록 반투명 입체 사람 모형: 머리·몸·팔·다리 상자, 몸 방향·팔다리 흔들림은 생성 시 yRot·xRot, 크기 = 플레이어 키, 수평으로 움직일 때만 매 tick, 32 tick, 생긴 뒤 4 tick은 숨김: 1인칭 화면을 가리지 않게), 효과음 `skill.sandevistan`·`skill.sandevistan_end`(사용자가 지정한 원본 게임 소리의 스펙트로그램 층 구조(쿵·내려가는 음 줄·잡음 꼬리 / 맥박치는 웅웅거림·끝 차오름·뚝 끊김)를 옮겨 합성, `mod/tools/gen_sandevistan.py`가 후보·비교 페이지·스펙트로그램을 `build/sfx_candidates/sandevistan`에 만들고 사용자가 고르면 `--pick`. 원본 음원은 저장소에 넣지 않는다. 현재 적용: 활성화 = c1을 피치 0.9로(재생 속도), 해제 = m4(c2에서 킥 제거 + 처음 해제음의 되감기 스윕(끝 펑 없음, `--tail`) + 앞 1초 피치 0.9 + 가운데 600Hz 순음 제거), 2026-12-13).
  - 중력장(`ExtraSkills.gravityWell`, 2026-12-13 조준형): 지정 위치 1.6칸 위에 블랙홀(SkillFx `gravity_well`: 우주 구·강착 원반·검은 핵·광자 고리·별빛 줄기, 클라이언트 `fx/SkillFxCosmic`, 텍스처 `mod/tools/gen_fx_textures_c.py`), 0.5초 형성 뒤 2.5초 동안 8칸 안 대상을 끌어당기고 핵에 닿으면 대상마다 1번 8 × power 피해 + 구속 III 2초. 광역 강타 적중 = SkillFx `cleave`(원호 + 고리) + 전용음 `skill.cleave`.
  - 포탑 모델: 아이템 정의 `items/turret_model.json` → `models/item/turret.json`, `TurretRenderer`가 `item_model` 컴포넌트로 그린다. **아이템 모델 텍스처는 `textures/item/`·`block/`에만 둔다**(`textures/entity/`는 아이템 아틀라스에 없어 누락 텍스처가 된다).
- 스킬 엔진(`com.mayhem.skill`): 스킬 구현은 `Skills`(id → `Skill`), 발동·쿨다운·검증은 `SkillService`만 쓴다. RUNNING·생존·비관전에서만, 쿨다운은 서버 tick 기준 메모리(저장 안 함, 새 게임 시 초기화). 스킬 피해로 다른 트리거가 연쇄되지 않게 막는다. 액티브 증강 수는 제한 없음(2026-12-12). 슬롯 3칸(키 R/V/Z, `extra_active_slot`이 있으면 4칸째 키 Y, `SkillService.MAX_ACTIVE_SLOTS` 4)에 장착한 것만 쓰고 나머지는 **액티브 보관함**(`skill/ActiveLoadout`, 첨부 `mayhem:active_loadout`: game_id·칸별 id·이미 배치한 액티브 `known`). 새로 얻은 액티브는 첫 빈 칸, 없으면 보관함. 교체·해제는 `ActiveLoadout.move`만(C2S `mayhem:active_loadout` augment+slot, 0~2 장착/교환, -1 해제, -2 상태 갱신 요청): **전투 중이거나 옮겨지는 스킬(밀려나는 것 포함)이 쿨다운 중이면 거부.** 클라이언트 `ActiveLoadoutScreen`(키 K): 보관함 스킬 클릭 → 슬롯 클릭 = 장착, 슬롯 스킬 클릭 = 보관함으로, 드래그 앤 드롭(슬롯↔슬롯 교환 포함). 마우스 버튼은 `event.isLeftMouse()`로 본다. **26.4는 SDL3 버튼 번호(왼쪽 = 1)**라 `button() == 0`은 실제 왼쪽 클릭을 놓친다(0.7.0~0.8.0 버그). 클라이언트 GameTest도 `pressMouse(InputConstants.MOUSE_BUTTON_LEFT)`로 누른다.
  - 패킷: S2C `mayhem:active_state`(슬롯 3칸 위치 고정·빈 칸 `Slot.EMPTY`, 보관함, 전투 여부, 쿨다운. 증강 저장·접속·교체 시), S2C `mayhem:visual_cue`(연출 id·tick), C2S `mayhem:use_active`(slot). 클라이언트 `ClientSkillState`·`ActiveBarHud`(바닐라 단축바 오른쪽, 아이콘 아래 키, 이름 없음), 키 R/V/Z.
  - 성장하는 곡괭이(`mining/GrowingPickaxe`, 증강 `pickaxe_upgrade`): `grant_item` components에 표식 `mayhem:growing_pickaxe`를 붙인 곡괭이로 광석을 캐면 5%(임시) 확률로 효율·행운 중 상한 미달인 것 +1. 다이아 상한 효율 5·행운 3을 채우면 컴포넌트를 유지한 채 네더라이트로 바뀌고 상한 8·6.
  - 시너지 단계에도 `trigger` 효과를 쓸 수 있다(`SkillService.fire`가 켜진 단계까지 확인, 예: 광부 6·8).
- 상자 전리품 행운(`loot/ChestLootBonus`): 플레이어 속성 `mayhem:chest_loot_luck`(기본 0, **상한 3**, 서버 전용). 바닐라가 플레이어가 상자(피라미드·난파선 등, 수레 상자 포함)를 처음 열 때 부르는 `LootTable.fill`을 감싸(`mixin/LootTableFillMixin`, MixinExtras `@WrapMethod`) 적용한다. 호퍼 등 플레이어 없이 열면 바닐라 그대로. 바닐라 `minecraft:luck`은 상자 테이블이 `quality`·`bonus_rolls`를 안 써서 사실상 무효다.
  - 밸런스 기준은 기획(탐험가)의 최대치 1.5(트레저 헌터 +0.5 + 탐험가 7시너지 +1). 계수는 `ChestLootBonus` 상수(임시): 개수 `QUANTITY_PER_LUCK`=0.5(같은 테이블을 기대 0.5L회 더 굴림), 등장 확률 `WEIGHT_PER_LUCK`=0.5(가중치 w^(1/(1+0.5L)) 평탄화, `mixin/LootEntryWeightMixin`), 품질 `UPGRADE_PER_LUCK`=0.4(확률 0.4L로 바닐라 값을 한 번 더 굴려 높은 쪽: `enchant_with_levels` 레벨·`enchant_randomly` 인챈트 레벨·`set_damage` 내구도, `mixin/EnchantWithLevelsMixin`·`EnchantRandomlyMixin`·`SetItemDamageMixin`). **품질은 바닐라 범위를 넘지 않는다.**
  - 진행을 건너뛰게 하는 아이템은 태그 `mayhem:chest_luck_excluded`(마법이 부여된 황금 사과·네더라이트 관련·무거운 핵·겉날개·불사의 토템): 추가 굴림에서 빼고, 평탄화하지 않으며 `mixin/LootPoolMixin`이 풀마다 배율을 맞춰 바닐라 비율을 유지한다.
  - 증강에서는 `{"type":"attribute","attribute":"mayhem:chest_loot_luck","amount":0.5}`로 올린다. 플레이어 속성 추가는 `mixin/PlayerAttributesMixin`.
- 증강 JSON `mode`: `any`(기본) / `survival` / `battle_royale`(전용). 추첨 후보에서 현재 모드로 거른다. 배틀로얄 전용 증강: `hedgehog`·`blood_rage`.
- 플레이어 상태는 Fabric 첨부 `mayhem:player_augments`(영구, 사망 시 복사). 추첨·리롤·선택은 `AugmentService`만 통해 수행한다(명령어·패킷 공통 경로).
- 속성 효과는 transient 모디파이어로 붙이고 접속·리스폰·변경 시 `applyEffects`로 재계산한다.
- 시너지 정의: `data/<ns>/mayhem/synergy/<tag>.json` (`levels: [{count, effects, mode}]`). 파일 이름이 증강 `tags` 값과 일치하는 **서로 다른 보유 증강 수**(중첩 무시)를 세고, **달성한 단계를 모두 누적 적용한다**(2026-12-11 결정). 단계 `mode`(`any` 기본 / `survival` / `battle_royale`)는 증강 `mode`와 같은 값이며 해당 모드에서만 켜진다. 모드를 바꾸면(명령어·관리자 메뉴·프리셋) `AugmentService.reapplyAll`로 다시 계산한다. 이름 키 `synergy.<ns>.<tag>`, 단계 설명 `synergy.<ns>.<tag>.step.<i>`(현황 툴팁에서 한 줄씩, 켜진 단계 초록·꺼진 단계 회색, 현재 모드에서 켜질 수 없는 모드 전용 단계는 숨김). 현재 `miner`·`guardian`·`warrior`·`explorer`·`gambler`·`cheat`·`enchanter`·`tamer`·`merchant`·`farmer`·`archer`·`alchemist`·`assassin`·`blacksmith`·`wild`·`race`·`swordsman`·`thunder`·`lumberjack`·`wanderer`·`summoner`·`musician`·`mystic`·`pyromancer`·`fisher`·`cryomancer`·`cleric`·`hunter`·`engineer`·`weak_point`·`chronomancer`·`voidwalker`·`blood`·`sailor`·`crusher`·`builder`·`gourmet`·`survivor` 38개. 전용 시너지(`fisher`, 강태공 하나로 켜짐)는 연보라·현황 맨 위(클라이언트 `AugmentText.EXCLUSIVE_SYNERGIES`). 불이익 시너지(`cheat`)는 카드 태그·현황에서 붉게 표시(클라이언트 `AugmentText.PENALTY_SYNERGIES`). 태그 `cheat`는 시너지가 켜지면 **불이익**을 주는 태그(2026-12-11 확정·구현): 2 `hidden_cards`(후보 1장 가림 — `AugmentOffer.Slot.hidden`, 서버가 id 대신 `mayhem:hidden`을 보냄, 리롤해도 가려진 채, 고르면 실제 증강) · 3 `elite_attract`(근처 정예 생성 확률 ×3, 보호 시간 무시, `monster/Elites`, 2026-12-14) · 4 `ban_wave`(`cheat/BanWave`: 1분마다 10%로 대상만 쫓는 관리자 벡스, 3분·대상 사망·이탈 시 퇴장 후 10분 쿨다운, 처치자 조각 2, 수치 임시). 전사 7단계(배틀로얄)는 처치 시 스킬 `rampage`(6초 재생 II + 이동 속도 +30%, 쿨다운 10초). 탐험가 9단계는 구조물 발견 경험치, 11단계는 부서지지 않는 겉날개와 `mayhem:infinite` 폭죽 지급.
- 증강 경험치: `PlayerAugmentData.xp`(누적, 줄지 않음)·`level`. `AugmentService.addXp`만 통해 지급하며 RUNNING에서만 쌓인다. 레벨업마다 선택권 1개.
  - 획득 경로(`AugmentXpSources`):
    - 몹 처치(`MobXp`, 처치 난이도 = **기본** 최대 체력 비례): 적대 몹(`Enemy`) = 체력/20 × `hostile_kill`(좀비 10, 엔더맨 20, 워든 250), 평화·중립 몹 = 체력/20 × `passive_kill`(소 1, 철 골렘 10), 최소 1. 평화·중립 몹은 **자연 스폰(NATURAL·CHUNK_GENERATION·STRUCTURE)만** 준다(엔티티 첨부 `mayhem:natural_spawn`, `MobSpawnMixin`): 번식·스폰알·생성기·소환(마을 철 골렘) 무한 획득 방지. 이 표식이 생기기 전(0.8.0 이전)에 생성된 동물은 경험치 없음. 데이터팩 `data/<ns>/mayhem/mob_xp/<id>.json`(`entities`, `xp`)이 있으면 공식 대신 그 값(개별 id가 태그보다 우선, 현재 파일 없음). 강화 몹 보너스(강화 1개당 `xp_per_augment`)는 그대로 더한다.
    - 광석 채굴(`c:ores`, `OreXp`): 데이터팩 `data/<ns>/mayhem/ore_xp/<id>.json`(`blocks`, `xp`, 개별 id가 태그보다 우선) — 석탄·구리·석영·네더 금 1 / 철·레드스톤·청금석 2 / 금 3 / 다이아 4 / 에메랄드 5 / 고대 잔해 10(심층암도 같은 값, 2026-12-12 결정). 없는 광석은 `ore_mined`(작물 수확 경험치도 이 값). **플레이어가 놓은 광석은 경험치 없음**(`mining/PlacedOres`, 차원별 SavedData `mayhem:placed_ores`: `BlockItemPlaceMixin`이 기록, 캐면 지움, `PistonMoveMixin`이 피스톤으로 밀린 기록을 옮김) — 섬세한 손길·고대 잔해 복사 방지.
    - 화면에 표시되는 발전과제 최초 완료(`mixin/PlayerAdvancementsMixin`): `advancement`, 도전(보라색, `AdvancementType.CHALLENGE`)은 `advancement_challenge`(100). 모드 탭 뿌리는 제외.
  - 수치·곡선은 `XpRules`(GameState `xp_rules`, 임시 기본값 적대 10/평화 2/기타 광석 3/발전과제 25/도전 100/상자 15, 레벨 L→L+1 필요량 50+25L). 테스트용 `/mayhem augment xp <targets> <amount>`.
  - 시작 선택권(`xp_rules.start_tokens`, 기본 1, 0~3): 게임 시작 시 접속자 전원, 진행 중 처음 들어온 플레이어(`AugmentService.grantStartTokens`).
- 모드 발전과제(`augment/ModAdvancements`, `data/mayhem/advancement/`): 탭 "마인크래프트: 아수라장"(뿌리 `mayhem:root`, 조건 tick). 자식은 조건 `minecraft:impossible`("done")이고 증강 상태 저장(`AugmentService.save`) 때 RUNNING이면 판정해 준다: `diamond_augment`(다이아 등급 증강 첫 보유, 목표), `emerald_augment`(에메랄드 증강, 도전·숨김), `miner_synergy`(광부 시너지 첫 단계 켜짐). 새 게임마다 발전과제가 초기화되므로 다시 얻는다. 새 발전과제는 JSON + 번역(`advancements.mayhem.<id>.title/.description`) + 판정 추가.
- 추첨·선택 규칙(임시 값, `AugmentService` 상수): 불운 보정 A5(철이 `PITY_STREAK`=2번 연속이면(2026-12-13 3→2) 다음은 금 이상, `PlayerAugmentData.iron_streak`), 선택권 보유 상한은 없다(2026-12-13 결정, 예전 A6 상한 3·넘친 레벨업 조각 전환 폐지), 전투 잠금 A6(`CombatTracker`: 생명체와 주고받은 피해 후 5초 동안 OPEN·PICK 거부 `IN_COMBAT`), 늦은 합류 A13(진행 중 처음 접속해 초기화된 플레이어에게 다른 접속자 평균 경험치까지 `AugmentService.catchUp`). 보유 증강 수는 무제한(A10, 결정). A7로 그 등급 후보가 정한 장 수보다 적게 남으면 남은 만큼만 제시하고 채팅으로 알린다(`mayhem.augment.short_offer`, 연금술로 줄인 장 수는 제외). 제시할 일반 증강이 하나도 없으면 선택권 1개를 쓰고 카드 1장 `mayhem:no_augment`("증강이 없습니다!!!", `AugmentService.NO_AUGMENT`, 잠김·리롤 불가)를 가운데에 연다: 골라도 아무것도 얻지 않고 seen에도 넣지 않아 다음에 또 나온다. 이 증강은 추첨·무작위 획득·묘지에서 항상 빠진다. 폴리모프 효과 증강은 보유 증강(중첩 포함) 10개 이상이면 추첨·무작위 획득에서 빠진다(`POLYMORPH_MAX_OWNED`, `AugmentService.drawable`). 증강 선택 화면은 카드 수에 맞춰 가운데 정렬하고 4장 이상이면 카드 폭을 줄인다.
- 증강 조각(`PlayerAugmentData.fragments`, 상점 화폐): 열린 후보를 포기(`AugmentService.forfeit`)하면 등급별 조각(`FragmentRules`, GameState `fragment_rules`, 임시 기본값 철 1/금 2/다이아 4, 네더라이트는 다이아×2). 증감은 `addFragments`/`spendFragments`만 쓴다.
  - 정예 몹 처치 시 조각 1개 확률 = 1 - (1 - `MonsterRules.fragment_chance_per_augment`)^강화 수(임시 0.2). 보유 증강 되팔기는 하지 않는다(결정).
- 리롤권(`PlayerAugmentData.rerolls`): 카드마다 무료 리롤 1회, 그 뒤 후보 공용 무료 리롤(`free_rerolls`), 그 뒤 리롤권 1장(`Result.NO_REROLL_TICKETS`). 획득: 상점 보상 `reroll`, 증강 효과 `reroll_tickets`(선택 시 1회 지급, 지속 효과 아님). 증강 `lucky_dice`(도박꾼)·상점 `reroll_ticket`.
- 새 게임 초기화: `GameState.game_id`가 시작마다 1 증가. `AugmentService.resetIfNewGame`이 데이터의 `game_id`가 다르면 증강·선택권·경험치·조각·리롤권을 모두 비우고, 그때 `game/PlayerReset`(2026-12-12 결정: 전부)이 인벤토리·엔더 상자·제작 칸·체력·허기·상태 효과·바닐라 경험치·스폰 지점·발전과제·통계·귀속 보관함·지급 대기열을 비운다(레시피 책은 유지). 시작 시 접속자 전원, 미접속자는 진행 중 접속 시(대기실 접속은 지난 게임 결과 유지). 월드·이미 스폰된 강화 몹은 초기화하지 않는다(월드는 서버 런처 "월드 초기화").
- 상점(`com.mayhem.shop`): 품목은 데이터팩 `data/<ns>/mayhem/shop/<id>.json` (`cost`, `sort`, `reward: {type: token|xp|reroll|item|fragment, amount, item}`, 선택 `sell: {item | potion_grade 1~2, count, requires}` = 판매 품목: 아이템을 내고 보상을 받으며 `requires` 속성(`sell_hay`·`sell_potions`)이 있는 플레이어에게만 보임), 이름 키 `shop.<ns>.<id>`. 구매는 `ShopService.buy`(RUNNING에서만, 조각 부족·없는 품목 거부). 키 B로 열고 S2C `mayhem:shop_state` / C2S `mayhem:shop_action`(OPEN/BUY). 현재 4개(`augment_token`·`xp_bundle`·`golden_apple`·`reroll_ticket`)는 전부 임시. 품목별 재고·구매 제한은 정식 품목을 정한 뒤 결정.
- 몬스터 진영(`com.mayhem.monster`, 2026-12-14, 0.19.0, 설계 `docs/superpowers/specs/2026-12-14-monster-augment-draft-design.md`): 몹마다 굴리던 강화를 없애고, **진영이 라운드마다 그룹별로 증강을 뽑아 그 그룹 몹 전부가 가진다.** 배틀로얄·`monster_rules.enabled=false`·평화로움이면 꺼짐(`MonsterDraft.active`/`visible`). 보스(`mayhem:monster_augment_excluded`) 제외.
  - 그룹: 데이터팩 `data/<ns>/mayhem/monster_group/<id>.json`(`entities` 태그/id, `order`), 이름 `monster_group.<ns>.<id>`. 한 몹은 `order`가 가장 앞선 그룹 하나 + 공용 `all`. 현재 5개(2026-12-14 사용자 요청으로 압축): `all` / `nether`(1) / `undead`(10, 좀비·스켈레톤류) / `creature`(12, 거미·크리퍼·엔더맨·엔더마이트·셜커·좀벌레·슬라임) / `illager`(15, `#minecraft:raiders`). 대표 얼굴은 클라이언트 `ui/MonsterFaces`(바닐라 엔티티 텍스처의 머리 앞면).
  - 증강: `data/<ns>/mayhem/monster_augment/<id>.json`(`tier` iron/gold/diamond, `group`, `weight`, `effects` — 효과 타입은 플레이어 증강과 공용), 번역 `monster_augment.<ns>.<id>`/`.desc`. 현재 그룹마다 20개(100개, 2026-12-14, 수치 전부 임시, 테스트 `monsterAugmentContentValid`가 그룹당 20개·스킬 id를 검사). 스킬(`MonsterSkills`, 약 45개): 트리거 hit(대상 = 맞은 쪽)/hurt(때린 쪽)/low_health/`death`(몬스터 전용 이벤트: `undying`은 `ALLOW_DEATH`에서 죽음을 막고, 나머지는 죽은 뒤), 액티브(대상이 있을 때 쿨다운마다), `mob_effect`는 플레이어 근처에서 짧게 계속 갱신. 지원군·분열·벡스로 생긴 몹은 태그 `mayhem_summoned`(다시 소환하지 않음). 스킬이 맞히는 대상 = 생존 모드 플레이어와 그 몹의 목표, 아군 = 같은 진영·같은 그룹 몹(`MonsterFactionApply.sameGroup`, 2026-12-14).
  - 진영 상태: SavedData `mayhem:monster_faction`(`MonsterFaction`: 그룹별 획득·단련·봉인, 라운드, 마지막 라운드 tick, 다음 기준, 버전). 게임 id가 바뀌면 처음 읽을 때 초기화.
  - 뽑기(`MonsterDraft`, 1초마다): 접속자 평균 보유 증강 수(`MonsterAugments.averageOwned`)가 다음 기준(3, 5, 8, 12, 17… = `first_threshold` + 2, 3, 4…)을 넘고 직전 라운드 뒤 `min_interval`(10분)이 지났거나, `floor`(30분) 동안 뽑지 않았으면 1라운드. **한 번에 1라운드만**(밀린 기준은 다음 간격 뒤). 등급은 `MonsterRules.roundTier`(1~2 철, 3~5 철/금, 6~8 철/금/다이아, 9+ 금/다이아). 그룹마다 미획득·미봉인 후보 3장(라운드 등급 우선) 중 1장 확정, 고르지 않은 카드는 다시 후보가 된다. 후보가 없으면 단련(그룹 최대 체력 +`forge_health`·공격력 +`forge_damage` 중첩). 공지 채팅 + S2C `mayhem:monster_draft`(그룹별) → 클라이언트 `MonsterDraftOverlay`(왼쪽 가운데 패널, 화면 23%×33%, 등장 3·고르는 중 20·패널 가운데로 5·머묾 10·사라짐 3 tick, 대기열).
  - 적용(`MonsterFactionApply`): 몹에는 표식 첨부 `mayhem:monster_faction_mark`(그룹·진영 버전)만, 효과는 진영 상태에서 계산해 **영구 모디파이어**(뗄 때는 `mayhem:monster/` 접두사 전부, `/reload` 뒤 로드된 몹 다시 맞춤)(id `mayhem:monster/<ns>/<path>/<i>`, 단련 `mayhem:monster_forge`)로 붙인다. 스폰(`MobSpawnMixin`)·엔티티 로드(버전이 다를 때)·뽑기 직후 로드된 몹 전부. 0.18 이하의 `mayhem:monster_augments` 기록·★ 이름은 로드 시 지운다. 몬스터 스킬(`MonsterSkills`)도 진영 증강을 읽는다.
  - 처치 경험치: 적대 몹 = 기본 + 라운드 수 × `xp_per_round`. 일반 몹 조각 확률 없음.
  - 정예(`Elites`, 첨부 `mayhem:elite`): 1분마다 플레이어마다 `elite_chance` × (1 + `mayhem:elite_attract`)로, 시작 후 `elite_grace`(20분) 뒤(유인 속성이 있으면 무시)·1라운드 이상·동시 `elite_max` 미만이면 24~48칸(로드된 청크만, 월드 스폰 64칸 밖)에 그 생물군계 몬스터 중 하나를 정예로. 그룹 증강 + 그 그룹 후보 2개(다음 라운드 등급 우선, 모자라면 단련 2씩), 체력 ×`elite_health_multiplier`, 이동 속도 상한 기본 ×0.9, 목표와 24칸 넘으면 추적 해제, 붉은 빛줄기·화염 오라·이름 "정예 〈몹〉"·32칸 안 보스바+경고음(`event.elite`), `elite_lifetime`(10분) 뒤 사라짐(언로드된 동안 수명이 지났거나 다시 불려올 때 동시 상한을 넘으면 공지 없이 지움, 로드된 정예는 로드·언로드 이벤트로 추적). 플레이어 기여 처치(소환수는 주인, 바닐라 마지막 공격자 포함) 시 추가 증강 중 미획득분을 **그 그룹에서 이번 게임 봉인**, 처치자 선택권 1 + 조각 `elite_fragments`. 게임이 바뀌거나 진영이 꺼지면 제거.
  - 명령어 `/mayhem monster round`(누구나)·`draft`·`reset`(gamemaster), 관리자 메뉴 게임 탭 버튼(`MONSTER_DRAFT`·`MONSTER_RESET`), 몬스터 탭 = `MonsterRules` 수치. H 메뉴 [플레이어]/[몬스터] 탭: S2C `mayhem:monster_faction`(ROSTER 요청마다), 진영이 꺼진 상황에서는 탭 없음.
- **기획 데이터(2026-12-11, memo 폴더 대체):** 증강·시너지 기획 원본은 `design/augments.json`, 편집은 사용자가 `design/augment-editor.html`(Edge/Chrome, File System Access로 파일에 바로 저장)로 한다. 증강 = 이름·등급·내용·시너지(id 목록, 비면 없음)·배틀로얄 전용·배틀로얄 추가 효과, 시너지 = 이름·조건(`count`, `battleRoyale`, `effect` 문구)·메모. 편집마다 `log`에 `{seq, time, action add/edit/delete, kind augment/synergy, id, name, changes|data, affected, applied:false}`가 쌓인다.
  - **사용자가 증강 구현을 요청하면** `log`에서 `applied:false`인 항목만 게임에 반영한다(데이터팩 JSON·번역·필요한 엔진). 반영 후 해당 항목을 `applied:true`로 바꾸고, 편집기가 새로 만든 임시 id(`new_…`)는 실제 증강 id(데이터팩 파일 이름, 영어 snake_case)로 바꿔 `augments`·`synergies`·관련 `log` 항목에 맞춘다. 수치·효과 구현이 문구와 다르게 정해지면 사용자에게 알리고 문구도 맞춘다.
  - 편집기는 저장 직전에 파일을 다시 읽으므로 편집기가 열려 있어도 Claude가 파일을 고쳐도 된다.
  - **메모장**(2026-12-13): 최상위 `memo: {text, updated, checkedText}`. 구현 요청을 받으면 `memo.text`가 `checkedText`와 다를 때만 읽고 반영한 뒤 `checkedText = text`로 맞춘다(같으면 건너뜀). 증강·시너지의 `note`(메모)도 구현할 때 참고한다(게임 설명에는 쓰지 않음).
- **콘텐츠 방침(2026-12-10 결정):** 정식 증강·시너지·몬스터 강화·상점 품목 목록과 수치는 모든 기능 개발이 끝난 뒤 마지막에 추가한다. **2026-12-11 변경:** 임시 증강을 지우고 기획 메모(`memo/`)의 증강 29개·시너지 4개를 넣었다(같은 날 도박꾼·광부 추가로 38개·5개, 편집기 반영 후 45개·9개, 에메랄드·마법부여사·농부 반영 후 49개·10개, 궁수·연금술사·암살자·대장장이 반영 후 75개·14개, 2026-12-12 야생·종족·검사 등 반영 후 101개·20개, 2026-12-13 쌍검·불사조 등 반영 후 112개·24개, 냉기술사·성직자·사냥꾼·기술자 등 반영 후 165개·29개, 단순 패시브 52개·약점 타격 반영 후 217개·30개, 찌르기·절개·톱니 화살·치명상 반영 후 223개·30개, 2026-12-14 시간술사·공허술사·혈귀·항해사·분쇄자·건축가·미식가·불굴 반영 후 276개·38개)(수치는 아직 임시, 아이콘은 바닐라 아이템). 최종 목표는 **증강 수백 개**(매 판 다른 조합). 새 증강은 기획 데이터(`design/augments.json`)에 적힌 것부터 추가하고, 엔진 기능 검증은 `mayhem_test` 전용 증강으로 한다.

### 3.6 네트워킹
- Fabric Networking API의 타입드 페이로드(`CustomPacketPayload` + `StreamCodec` 계열, 26.4 이름 확인)만 사용. raw ByteBuf 직접 파싱 금지.
- 모든 C2S 패킷은 서버 스레드에서 처리하고, 수신 즉시 권한·상태·범위 검증 후 실패 시 조용히 무시 + 로그.
- 패킷 정의는 공용 소스셋 `network/` 패키지에 모아 둔다. 핸들러만 사이드별로 분리.
- 구현된 패킷 (`network/`):
  - S2C `mayhem:augment_state` (선택권 수, 네더라이트 선택권 수, 다음 주괴 비용, 열린 후보: 등급·남은 공용 무료 리롤·칸별 id·리롤 여부·태그). `AugmentService` 저장 시와 접속 시 자동 전송.
  - C2S `mayhem:augment_action` (OPEN / REROLL / PICK + slot) → `AugmentService`로 처리, 실패 시 액션바 메시지. `ROSTER`는 현황 요청.
  - S2C `mayhem:augment_roster` (접속 플레이어별 레벨·경험치·보유 증강·시너지 단계, 서버 계산). 현황 화면이 열려 있는 동안 2초마다 요청.
  - `augment_state`에는 경험치(`XpView`: 레벨, 누적, 현재/다음 레벨 누적치)와 조각·리롤권 수, 후보의 포기 보상(`forfeitValue`)도 포함한다. 클라이언트의 열기 요청 플래그는 후보가 도착했을 때만 해제한다(그 전 다른 상태 패킷으로 지우지 않음). `augment_action`에 `FORFEIT` 추가.
  - S2C `mayhem:admin_state` / C2S `mayhem:admin_action` (관리자 메뉴). 서버는 매 요청마다 `Permissions.COMMANDS_GAMEMASTER`를 확인하고, 권한·범위 실패는 무시 + 로그, 성공한 변경은 변경 전/후를 로그로 남긴다. 수치 묶음 `AdminSettings`는 원시 값으로 전송하고 서버가 저장 Codec으로 범위를 다시 검사한다(`isValid`).
  - S2C `mayhem:graveyard_state` / C2S `mayhem:graveyard_pick`(묘지 창), S2C `mayhem:damage_number`(피해량 표시, 공격자에게만), S2C `mayhem:status_attack`(상태창 공격력·자기 동물 목록, 0.20.0).
  - S2C `mayhem:monster_draft`(뽑기 연출, 그룹마다) / S2C `mayhem:monster_faction`(몬스터 탭 현황, ROSTER 요청마다). `admin_state`의 위협도 필드는 `rounds`(0.19.0).

---

## 4. PostEffect (후처리 셰이더) 파이프라인

Minecraft 26.3+ 표준 후처리 셰이더 시스템을 모드 내장 리소스팩에 구축한다.

### 4.1 에셋 배치
```
mod/src/main/resources/assets/<modid>/
├── post_effect/          # 포스트 체인 정의 JSON (targets / passes)
│   ├── augment_reveal/<tier>_<low|medium|high>_f<0..15>.json   # 구현됨: 등장 연출 키프레임(생성기 mod/tools/gen_post_effects.py, 손으로 고치지 않음)
│   ├── skill/<cue>_<low|medium|high>_f<n>.json   # 구현됨: dash·shockwave·crit·thorns·lightning·teleport(보라 워프 터널)·shadow_step(그림자 연기 장막)(진행도), rage·frenzy·lifesteal·second_wind·breath(세기). 같은 생성기
│   └── (예정) stealth / low_health / hit_impact
└── shaders/post/         # 커스텀 vertex/fragment 셰이더 (.vsh / .fsh)
```
- JSON 필드 구조·유니폼 선언 방식은 **26.4 바닐라 JAR의 `assets/minecraft/post_effect/` 추출본을 기준**으로 맞춘다. 구버전(1.21.1 이하) 포맷 금지.
- 리소스 ID는 전부 소문자 snake_case, `<modid>:` 네임스페이스 사용.

### 4.2 제어 방식
1. **기본: 클라이언트 직접 제어.** `client/fx/VisualCueManager`가 연출 ID와 남은 tick을 관리하고, 믹스인 `LocalPlayerPostEffectsMixin`이 `LocalPlayer.getActivePostEffects()` 반환값 **뒤에 덧붙인다**. 서버가 보낸 바닐라 목록(`/posteffect`)은 수정하지 않으므로 복원 처리가 필요 없다.
   - 26.4 post_effect JSON의 유니폼은 고정값이고 런타임 갱신 API가 없다(`PostPass.customUniforms`는 로드 시 만든 고정 버퍼). 강도는 강도별 JSON, **시간 진행은 진행도별 키프레임 JSON을 tick마다 바꿔 끼워서** 만든다(`VisualCueManager.REVEAL_FRAMES` = 생성기 `FRAMES`).
   - 연속 움직임(회전·물결)은 `#include <minecraft:globals.glsl>`의 `GameTime`·`ScreenSize`를 쓴다. 시작 시각을 모르므로 시작과 무관한 반복 움직임에만 쓴다.
   - 노하우·실험 기록: `docs/design/post-effect-notes.md`.
2. **보조: `/posteffect` 명령어 연동.** 운영자 테스트·맵 연출용. 게임플레이 로직은 명령어에 의존하지 않는다.
- 우선순위: 동시에 여러 연출이 요청되면 `hit_impact`(단발) > `augment_*`(등장) > `rage`/`stealth`/`buff`(지속) > `low_health`(상태) 순으로 하나만 활성화하거나, 체인 합성이 확인된 경우에만 합성한다.
- 다른 모드/바닐라가 이미 적용한 후처리를 덮어쓸 때는 이전 상태를 저장했다가 복원한다.

### 4.3 접근성 (필수)
- 클라이언트 설정 `config/mayhem-client.json`의 `postEffectLevel`: `OFF` / `LOW` / `MEDIUM`(기본) / `HIGH`. 증강 선택 화면 우하단 버튼으로 바꾼다.
- 모든 셰이더는 강도 유니폼(`Strength`)을 받아 0이면 원본 화면과 동일해야 한다.
- `OFF`면 연출을 요청해도 효과를 붙이지 않는다. (게임플레이 정보는 HUD/화면/사운드로 별도 전달)
- 번쩍임 계열 연출(예: `hit_impact`)을 추가할 때는 별도 차단 옵션을 함께 만든다. 현재 연출(비네트)은 번쩍임이 없다.

---

## 5. 자동 업데이트 매니페스트 규격

원본 규격은 `/shared/README.md`·`manifest.schema.json`, 생성·검증 도구는 `shared/tools/manifest.py`(표준 라이브러리만, 테스트 `python -m unittest discover -s shared/tools`). 아래는 요약이다.
- `files[].type`: `mod`(이 모드 JAR, 정확히 1개) / `dependency`(Fabric API 등 함께 설치할 모드). 런처는 자기가 설치한 파일만 정리한다.

```json
{
  "schemaVersion": 1,
  "modId": "<modid>",
  "version": "0.1.0",
  "minecraft": "26.4",
  "fabricLoader": "<x.y.z>",
  "releasedAt": "2026-12-10T00:00:00Z",
  "files": [
    {
      "type": "mod",
      "name": "<modid>-0.1.0.jar",
      "url": "https://github.com/<owner>/<repo>/releases/download/v0.1.0/<modid>-0.1.0.jar",
      "sha256": "<64자 소문자 hex>",
      "size": 123456,
      "required": true
    }
  ],
  "changelog": "..."
}
```

- 버전: SemVer `MAJOR.MINOR.PATCH`. 프로토콜(패킷·저장 데이터) 비호환 변경 시 MAJOR 증가. 서버는 접속 시 클라이언트 모드 버전을 확인해 MAJOR.MINOR가 다르면 접속 거부 + 안내 메시지.
  - 구현: `network/VersionCheck`(설정 단계 작업). 서버가 S2C `mayhem:version_check`를 보내고 클라이언트가 C2S `mayhem:version_reply`로 답한다. 채널이 없으면(모드 없음) 바로 거부. **패킷 형식이 바뀌면 최소 MINOR를 올린다**(같은 MINOR끼리는 패킷 호환 전제). 검증: 클라이언트 GameTest `VersionCheckClientGameTest`(데디케이티드 서버, `VersionCheck.testClientVersion`으로 버전 위장).
- 해시: 파일 전체 바이트의 SHA-256, 소문자 hex. 런처는 **다운로드 후 해시 검증 성공 시에만** 원자적으로 교체(임시 파일 → rename). 실패 시 기존 파일 유지.
- 배포 경로: GitHub Releases. `manifest.json`은 고정 URL(예: `releases/latest/download/manifest.json`)로 조회.
- `url`은 HTTPS만 허용. 런처는 manifest에 적힌 경로 외의 위치에 파일을 쓰지 않는다(경로 조작 방지: `name`에 `/`, `\`, `..` 금지).
- 서버 런처의 배포 기능은 빌드 산출물에서 해시·크기를 계산해 manifest를 생성한다. 손으로 해시를 적지 않는다.
- 토큰(GitHub PAT 등)은 환경 변수 또는 OS 자격 증명 저장소에만 둔다. 저장소·manifest·로그에 남기지 않는다.

---

## 6. 빌드·검증 규칙 (Windows)

모드(`/mod`) 변경 후 반드시 실행하고, 실제 결과를 보고한다.

```powershell
cd mod
.\gradlew.bat compileJava        # 최소 검증 (모든 변경 후 필수)
.\gradlew.bat build              # 리소스·JAR 포함 전체 빌드 (릴리스 전 필수)
.\gradlew.bat runClient          # 셰이더·GUI 변경 시 실제 실행 확인
.\gradlew.bat runServer          # 서버 권위 로직 변경 시 데디케이티드 서버 기동 확인
.\gradlew.bat runGameTest        # 서버 GameTest(src/gametest). 서버 로직 변경 시 테스트 추가·실행
.\gradlew.bat runClientGameTest  # 클라이언트 GameTest(키 입력·화면·후처리 자동 검증, 스크린샷: build/run/clientGameTest/screenshots). 데디케이티드 서버 테스트용 EULA 동의는 사용자 허락(2026-12-11)으로 `build.gradle` `eula = true`. 창 1920×1080(build.gradle 시작 인자)·GUI 배율 3. 실행 중 resizeWindow는 VK_ERROR_DEVICE_LOST로 멈추므로 쓰지 않는다
```

- `compileJava` 실패 상태로 작업 완료를 선언하지 않는다.
- 클라이언트 전용 코드 누수는 `runServer` 기동 시 `ClassNotFoundException`/`NoClassDefFoundError`로 드러난다. 사이드 관련 변경 후에는 반드시 확인한다.
- 셰이더/post_effect JSON 오류는 컴파일로 잡히지 않는다. `runClient` 로그의 리소스 로드 에러를 확인한다.
- 런처(.NET 11 SDK, WPF): 공용 로직은 `shared/dotnet/Mayhem.Launcher.Core`(매니페스트 검사·`ModSync`·Fabric meta·공식 런처 프로필·Java 찾기·서버 프로세스), 화면은 `launcher-client`·`launcher-server`. NuGet 패키지 없이 BCL만 쓴다.
  ```powershell
  dotnet build Mayhem.Launchers.slnx                              # 런처 변경 후 필수
  dotnet run --project shared/dotnet/Mayhem.Launcher.Core.Tests   # Core 테스트(패키지 없는 실행기, 실패 시 종료 코드 1)
  dotnet run --project shared/dotnet/Mayhem.Launcher.Core.Tests -- --online <mayhem JAR> <fabric-api JAR>  # 실제 meta·Java로 서버 기동 점검(EULA 미동의로 멈추는 것까지)
  dotnet run --project shared/dotnet/Mayhem.Launcher.Core.Tests -- --release <manifest URL> [이전 manifest URL]  # 실제 Release에서 받아 해시 검증·재실행 시 최신 확인, 이전 URL을 주면 업데이트 교체·정리까지(임시 폴더)
  ```
  - 저장소: https://github.com/LuMero-0003/augmented-minecraft-mayhem (공개). 릴리스마다 모드 JAR·Fabric API JAR(`+`→`-`)·manifest.json을 같은 Release에 올린다.
  - 런처 배포: 두 런처를 자체 포함 단일 EXE로 게시해 같은 Release에 `Mayhem-Launcher.exe`·`Mayhem-Server-Launcher.exe`로 올린다. 런처는 시작할 때 `launcher.json`(규격 `shared/README.md` §5, 생성 `shared/tools/launcher_manifest.py`)으로 자기 업데이트를 확인하므로 **모든 Release에 `launcher.json`을 올린다**(런처가 그대로면 직전 것을 다시 올림). 런처 버전은 루트 `Directory.Build.props`의 `Version`. WPF의 `DirectWriteForwarder.dll`(C++/CLI)은 묶음 안에서 로드되지 않으므로 `IncludeAllContentForSelfExtract=true`가 필수(빠지면 시작 즉시 BadImageFormatException).
    ```powershell
    dotnet publish launcher-client/Mayhem.Launcher.Client -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeAllContentForSelfExtract=true -p:EnableCompressionInSingleFile=true -p:DebugType=none -o <출력 폴더>
    ```
  - 테스트는 임시 폴더만 쓴다. 실제 `%APPDATA%\.minecraft`(launcher_profiles.json·versions)는 사용자 확인 없이 건드리지 않는다.

---

## 7. 작업 규칙

- 요청 범위만 최소 수정. 무관한 리팩토링 금지.
- 새 의존성(Gradle/npm/NuGet 등) 추가 전 이유와 대안을 먼저 제시한다.
- 증강 데이터(이름, 등급, 수치)는 코드 하드코딩 대신 데이터 정의(레지스트리 또는 데이터팩 JSON)로 관리하는 방향을 우선한다.
- 저장 데이터 포맷을 바꿀 때는 마이그레이션(구 데이터 읽기) 경로를 함께 작성한다.
