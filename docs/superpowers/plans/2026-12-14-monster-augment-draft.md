# 몬스터 증강 뽑기 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 몹마다 굴리던 몬스터 강화를 "몬스터 진영이 그룹별로 증강을 뽑는" 시스템으로 바꾸고, 뽑기 연출·H 메뉴 몬스터 탭·정예(봉인) 몹을 더한다.

**Architecture:** 진영 상태는 새 SavedData `mayhem:monster_faction`(게임마다 초기화)에 둔다. 몹에는 그룹만 표시하고 효과는 transient 모디파이어로, 스폰·로드·뽑기 때 진영 상태에 맞춘다(실시간 반영). 뽑기 판정·카드 선택·봉인·정예 구성은 서버, 연출·탭은 클라이언트(S2C 패킷 2개).

**Tech Stack:** Minecraft 26.4, Fabric Loader 0.20.1, Fabric API 0.169.3+26.4, Java 25, GameTest(서버·클라이언트).

**Spec:** `docs/superpowers/specs/2026-12-14-monster-augment-draft-design.md`

## Global Constraints

- 26.4 API는 javap로 존재 확인 후 사용(CLAUDE.md §2). javap: `$HOME\.jdks\openjdk-26.0.2\bin\javap.exe`, 공용 jar `~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-common-deobf/26.4/minecraft-common-deobf-26.4.jar`, 클라이언트 `minecraft-clientonly-deobf-26.4.jar`.
- 서버 권위: 뽑기·카드 확정·봉인·정예 생성은 서버, 랜덤은 서버 `RandomSource`. `src/main`에서 클라이언트 클래스 import 금지.
- 배틀로얄·`monster_rules.enabled=false`·평화로움에서는 진영 뽑기·정예·효과 모두 없음. 보스(`mayhem:monster_augment_excluded`) 제외.
- 게임 플레이 판정은 `GameState.isPlaying()`.
- 패킷 형식이 바뀌므로 버전 **0.19.0**(MINOR), `gradle.properties` 한 곳.
- UI는 `MayhemUi`·`MayhemButton`, UI 효과음은 `MayhemSounds`. 리소스 id는 `Mayhem.id`.
- 수치는 모두 임시(아래 기본값), `MonsterRules`에서 바꿀 수 있게.
- 빌드: `mod`에서 `$env:JAVA_HOME="$HOME\.jdks\openjdk-26.0.2"; .\gradlew.bat runGameTest --console=plain` → "All N required tests passed". 클라이언트 변경 후 `.\gradlew.bat runClientGameTest`.
- 커밋 메시지 끝: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. `mod/AugmentGameTests.java`·`mod/ShopGameTests.java`(저장소 루트 아래 mod 폴더의 추적 안 된 파일)는 커밋하지 않는다.

## Review Focus

1. 서버 재시작·청크 재로드 뒤의 몹: 진영 증강이 정확히 한 번만(중복 모디파이어 없이) 다시 붙어야 한다 → Task 5 `reloadedMobMatchesFaction`.
2. 0.18.x 월드의 예전 강화 몹(영구 모디파이어 + `mayhem:monster_augments` 첨부): 로드 시 예전 모디파이어가 지워지고 새 방식으로 맞춰져야 한다 → Task 5 `legacyEliteMobIsCleaned`.
3. 아무도 접속하지 않은 동안·대기실·배틀로얄에서는 뽑기가 일어나지 않아야 한다(시간 바닥값이 대기실에서 쌓이면 안 됨) → Task 4 `noDraftOutsidePlay`.
4. 새 게임 시작 시 이전 게임의 진영 증강·봉인·정예가 남지 않아야 한다 → Task 2 `factionResetsOnNewGame`, Task 7 `elitesRemovedOnNewGame`.
5. 플레이어 기여 없이 죽은 정예(용암·사라짐)는 봉인하지 않아야 한다 → Task 7 `eliteWithoutPlayerCreditDoesNotSeal`.

---

### Task 1: 몬스터 그룹·증강 정의 형식

**Files:**
- Create: `mod/src/main/java/com/mayhem/monster/MonsterGroup.java`
- Modify: `mod/src/main/java/com/mayhem/monster/MonsterAugmentDefinition.java`, `MonsterAugments.java`(레지스트리 등록)
- Create: `mod/src/main/resources/data/mayhem/mayhem/monster_group/{all,zombie,skeleton,spider,creeper,enderman,nether,illager}.json`
- Modify: `mod/src/main/resources/data/mayhem/mayhem/monster_augment/*.json`(8개를 tier·group으로), 새 임시 증강으로 그룹(all 제외)마다 최소 2개, all은 4개 이상
- Modify: `assets/mayhem/lang/ko_kr.json`·`en_us.json`(그룹 이름 `monster_group.mayhem.<id>`, 증강 `monster_augment.mayhem.<id>`·`.desc`)
- Test: `mod/src/gametest/java/com/mayhem/test/MonsterGameTests.java`(기존 롤 테스트는 이 작업에서 지우고 새 테스트로)

**Interfaces:**
- Produces:
  - `record MonsterGroup(String name, List<MonsterTarget> entities, int order)`, `CODEC`; 레지스트리 키 `MonsterGroup.KEY` = `mayhem:monster_group`(reloadable, `DynamicRegistries.registerReloadable`).
  - `MonsterGroup.ALL = Mayhem.id("all")` — 파일 `all.json`은 `entities: []`(= 모든 `Enemy`).
  - `static Optional<Identifier> MonsterGroup.groupOf(MinecraftServer, EntityType<?>)` — `all` 제외, `order` 오름차순 첫 매치, 없으면 empty.
  - `record MonsterAugmentDefinition(AugmentTier tier, Identifier group, int weight, List<AugmentEffect> effects)` — `tier` 필드 `"tier"`(iron/gold/diamond, 기본 iron), `group` 기본 `mayhem:all`. 예전 `targets`·`min_threat` 키는 Codec에서 받지 않고 무시(모르는 키).

- [ ] **Step 1: 실패 테스트 작성** — `MonsterGameTests.groupsResolve`: `groupOf(EntityTypes.HUSK) == mayhem:zombie`, `groupOf(STRAY) == mayhem:skeleton`, `groupOf(CAVE_SPIDER) == mayhem:spider`, `groupOf(PIG).isEmpty()`; 모든 증강 정의의 `group`이 존재하는 그룹이고, `all`이 아닌 각 그룹에 정의 ≥2, `all`에 ≥4.
- [ ] **Step 2: 실행해 실패 확인** — `.\gradlew.bat runGameTest` → 컴파일 오류 또는 `groupsResolve` 실패.
- [ ] **Step 3: 구현** — 위 Interfaces대로. 그룹 구성은 바닐라 엔티티 태그가 있으면 태그(예 `#minecraft:zombies`, `#minecraft:skeletons`, 확인 후), 없으면 id 목록. `nether` = 피글린 브루트·호글린·조글린·블레이즈·위더 스켈레톤·가스트·마그마 큐브, `illager` = 약탈자·변명자·소환사·파괴수·마녀.
- [ ] **Step 4: 통과 확인** — `runGameTest`에서 `groupsResolve` 통과(다른 기존 몬스터 테스트는 Task 5까지 실패해도 됨 → 이 작업에서 `@GameTest` 제거해 둔다).
- [ ] **Step 5: 커밋** — `Monster groups and tiered monster augment definitions`

### Task 2: 진영 상태 저장

**Files:**
- Create: `mod/src/main/java/com/mayhem/monster/MonsterFaction.java`(SavedData, `SavedDataType` + `DataFixTypes.SAVED_DATA_COMMAND_STORAGE`, 오버월드 저장)
- Modify: `game/GameState.start()` 호출부(또는 `MayhemCommand.doStartGame`)에서 `MonsterFaction.get(server).resetFor(gameId)`
- Test: `MonsterGameTests`

**Interfaces:**
- Produces (`MonsterFaction`):
  - `static MonsterFaction get(MinecraftServer)`
  - `int gameId()`, `int rounds()`, `long lastRoundTick()`, `int nextThreshold()`
  - `List<Identifier> owned(Identifier group)` (획득 순서), `int forge(Identifier group)`, `Set<Identifier> sealed(Identifier group)`
  - `int version()` — 변경마다 +1(몹 동기화 비교용)
  - `void resetFor(int gameId)`; `void addOwned(Identifier group, Identifier augment)`; `void addForge(Identifier group)`; `void seal(Identifier group, Identifier augment)`; `void recordRound(long elapsedTicks, int nextThreshold)`
  - 모든 변경은 `setDirty()`.

- [ ] **Step 1: 실패 테스트** — `factionStateRoundTrips`: addOwned(zombie, venomous)·addForge(zombie)·seal(zombie, x)·recordRound(1200, 6) 뒤 Codec 인코드→디코드가 같은 값, `version()` 증가. `factionResetsOnNewGame`: 값을 넣고 게임 시작(`GameState.start()` 경로) → owned 비어 있음, rounds 0, sealed 비어 있음, nextThreshold = `MonsterRules.firstThreshold`.
- [ ] **Step 2: 실패 확인** — `runGameTest`.
- [ ] **Step 3: 구현**.
- [ ] **Step 4: 통과 확인**.
- [ ] **Step 5: 커밋** — `Monster faction saved state`

### Task 3: 새 MonsterRules·관리자 설정

**Files:**
- Modify: `monster/MonsterRules.java`, `network/AdminSettings.java`(StreamCodec·`isValid`), `client/screen/AdminScreen.java`(몬스터 탭 필드), `game/Presets.java`(그대로 Codec 사용), 번역
- Test: `AdminGameTests`, `RulesGameTests`(위협도 관련 테스트를 새 규칙으로 교체)

**Interfaces:**
- Produces: `record MonsterRules(boolean enabled, int firstThreshold, int thresholdGrowth, int minIntervalTicks, int floorTicks, int xpPerRound, float forgeHealth, float forgeDamage, int eliteGraceTicks, float eliteChance, int eliteMax, int eliteLifetimeTicks, float eliteHealthMultiplier, int eliteFragments)`
  - `DEFAULT = (true, 3, 1, 12000, 36000, 1, 0.10F, 0.05F, 24000, 0.05F, 2, 12000, 2.0F, 3)`
  - 저장 키(snake_case) 모두 `optionalFieldOf(키, DEFAULT값)`. 예전 키(`ticks_per_threat` 등)는 무시.
  - `int thresholdAfter(int threshold, int rounds)` — 다음 기준 = threshold + (2 + rounds × thresholdGrowth), rounds = 지금까지 뽑은 라운드 수(0부터). 기준열: 3, 5, 8, 12, 17 (2026-12-14 사용자 결정: 초반을 촘촘하게).
  - `AugmentTier roundTier(int round, RandomSource random)` — 가중치 표(임시): round 1~2 → iron 100; 3~5 → iron 60/gold 40; 6~8 → iron 20/gold 50/diamond 30; 9+ → gold 40/diamond 60.
- Admin 몬스터 탭 필드: 사용, 첫 기준, 기준 증가, 최소 간격(분), 바닥값(분), 라운드당 경험치, 정예 확률(%), 정예 최대 수. (단련·정예 체력 등은 저장 Codec·프리셋으로만)

- [ ] **Step 1: 실패 테스트** — `RulesGameTests.monsterRulesThresholds`: `thresholdAfter` 연쇄가 3→5→8→12→17; 빈 JSON 파싱 = DEFAULT; `{"ticks_per_threat":1200}`만 있는 JSON도 DEFAULT로 파싱. `AdminGameTests`의 MonsterRules 생성자 호출을 새 형태로 바꾸고 `eliteChance` 1.5·NaN 거부 확인.
- [ ] **Step 2: 실패 확인**.
- [ ] **Step 3: 구현** — 기존 `ticksPerThreat`·`maxAugments`·`chancePerRoll`·`xpPerAugment`·`fragmentChancePerAugment`·`threatPerAugment`와 `fragmentChance()` 제거, 쓰던 곳(`AugmentXpSources`, `MayhemCommand`, `AdminNetworking`)은 Task 4·5·6에서 대체할 때까지 컴파일되게 임시 수정(이 작업 안에서 해당 줄을 새 값으로 바꾼다: 처치 경험치는 Task 5 전까지 `MobXp.xp`만).
- [ ] **Step 4: 통과 확인**.
- [ ] **Step 5: 커밋** — `MonsterRules for faction drafting`

### Task 4: 뽑기 엔진

**Files:**
- Create: `mod/src/main/java/com/mayhem/monster/MonsterDraft.java`
- Create: `mod/src/main/java/com/mayhem/network/MonsterDraftPayload.java`(S2C `mayhem:monster_draft`)
- Modify: `Mayhem.java`(등록), `network/` 등록부, 번역(공지 `mayhem.monster.draft.announce` = "%s이(가) 증강 [%s]를 획득했습니다", 단련 이름 `mayhem.monster.forge` = "단련 %s")
- Test: `MonsterGameTests`

**Interfaces:**
- Consumes: Task 1 `MonsterGroup`, `MonsterAugmentDefinition`; Task 2 `MonsterFaction`; Task 3 `MonsterRules`.
- Produces:
  - `static boolean MonsterDraft.due(MonsterRules rules, double averageAugments, int nextThreshold, long elapsed, long lastRoundTick)` — 순수 함수: `elapsed - lastRoundTick >= minIntervalTicks && (averageAugments >= nextThreshold || elapsed - lastRoundTick >= floorTicks)`.
  - `static void MonsterDraft.tick(MinecraftServer)` — 20 tick마다, `isPlaying()`·야생·enabled·평화로움 아님일 때만 `due`면 `drawRound`. 평균 = 이번 게임 접속자(관전 제외) 보유 증강 수(중첩 포함) 평균(기존 `MonsterAugments.augmentThreat` 평균 계산 재사용, 함수 이름은 `averageOwned`로).
  - `static List<Result> MonsterDraft.drawRound(MinecraftServer)` — 라운드 등급 = `roundTier(rounds+1)`, 그룹마다(order순, `all` 먼저): 후보 = 그 그룹 정의 중 등급 일치·미획득·미봉인; 등급 일치가 없으면 등급 무관 미획득·미봉인; 그래도 없으면 단련. 후보 가중치(`weight`)로 3장(중복 없이, 부족하면 있는 만큼), 그중 1장 무작위 확정. `record Result(Identifier group, List<Identifier> cards, int chosen, boolean forge)`(단련이면 cards 빈 목록).
  - `record MonsterDraftPayload(Identifier group, List<Identifier> cards, List<AugmentTier> tiers, int chosen, boolean forge, int forgeLevel)` — S2C, `StreamCodec` 계열.
  - 라운드 뒤 `recordRound(elapsed, thresholdAfter(...))`, 각 결과를 `MonsterDraftPayload`로 전원 전송 + 채팅 공지(그룹 이름, 증강 이름 또는 "단련 N").
  - 적용은 Task 5 `MonsterFactionApply.syncLoaded(server)` 호출(이 작업에서는 빈 훅으로 두고 Task 5가 채운다).

- [ ] **Step 1: 실패 테스트** — `draftDueRules`: `due` 표 — (avg 3, threshold 3, elapsed 12000, last 0) true; (avg 3, threshold 3, elapsed 11999, last 0) false; (avg 0, threshold 3, elapsed 36000, last 0) true; (avg 0, threshold 3, elapsed 35999, last 0) false. `draftRoundOnePerGroup`: `drawRound` 1회 → 결과 수 = 그룹 수, 각 그룹 owned 1개, 카드 ≤3, 확정 카드 ∈ cards. `exhaustedGroupForges`: 한 그룹의 정의를 모두 owned로 채운 뒤 drawRound → 그 그룹 결과 `forge`, `forge(group)==1`. `sealedNeverDrawn`: 그룹 정의 중 하나 빼고 모두 seal → drawRound → 남은 하나 획득. `noDraftOutsidePlay`: 대기실 상태에서 floorTicks 이상 tick 진행 → rounds 0.
- [ ] **Step 2: 실패 확인**.
- [ ] **Step 3: 구현**.
- [ ] **Step 4: 통과 확인**.
- [ ] **Step 5: 커밋** — `Monster faction draft rounds and announcements`

### Task 5: 몹에 진영 증강 적용(실시간)

**Files:**
- Create: `mod/src/main/java/com/mayhem/monster/MonsterFactionApply.java`
- Modify: `MonsterAugments.java`(기존 `onSpawn` 굴림·`roll`·`apply`·`eliteName` 제거, `APPLIED` 첨부는 읽기 전용 레거시로만), `mixin/MobSpawnMixin.java`, `MonsterSkills.java`(증강 목록을 `MonsterFactionApply.augments(mob)`에서), `augment/AugmentXpSources.java`(처치 경험치 = `MobXp.xp + rounds × xpPerRound`, 일반 몹 조각 없음)
- Test: `MonsterGameTests`, `ShopGameTests`(기존 정예 조각 테스트를 새 규칙으로), `AugmentClientGameTest`(정예 허스크 확인 부분을 "진영 증강을 가진 허스크"로)

**Interfaces:**
- Consumes: Task 2·4.
- Produces:
  - 엔티티 첨부 `MonsterFactionApply.MARK`(`mayhem:monster_faction_mark`, 영구): `record Mark(Identifier group, int version)`.
  - `static List<Identifier> augments(Mob)` — 그룹 owned + `all` owned(엘리트 추가분은 Task 7이 더함).
  - `static int forgeStacks(Mob)` — 그룹 forge + all forge.
  - `static void sync(Mob)` — 대상 아님이면 무시. transient 모디파이어 id `mayhem:monster/<ns>/<path>/<i>`(증강 attribute 효과), 단련은 `mayhem:monster_forge`(최대 체력 `forgeHealth×stacks` ADD_MULTIPLIED_BASE, 공격력 `forgeDamage×stacks`). 기존 id가 있으면 지우고 다시 붙인다. 체력 비율 유지. Mark 갱신.
  - `static void syncLoaded(MinecraftServer)` — 모든 차원의 로드된 대상 몹 `sync`.
  - 호출 시점: `MobSpawnMixin`(finalizeSpawn 뒤), 엔티티 로드(`ServerEntityEvents.ENTITY_LOAD`), 뽑기 직후.
  - 레거시: `APPLIED` 첨부가 있으면 그 목록의 예전 영구 모디파이어 id(`mayhem:monster/<ns>/<path>/<i>`)를 제거하고 첨부를 지운 뒤 `sync`, ★ 이름(예전 `eliteName` 형식)이면 커스텀 이름 제거.

- [ ] **Step 1: 실패 테스트** — `spawnedMobGetsFactionAugments`: zombie 그룹에 `toughened`(최대 체력 효과) addOwned → 좀비 스폰 → `augments(zombie)` 포함, 최대 체력 증가. `liveMobUpdatesOnDraft`: 좀비 먼저 스폰 → 그 뒤 addOwned + `syncLoaded` → 같은 좀비 체력 증가. `reloadedMobMatchesFaction`: `sync` 두 번 호출해도 모디파이어 1개(중복 없음). `legacyEliteMobIsCleaned`: 좀비에 예전 영구 모디파이어 + `APPLIED`=[toughened] + ★ 이름 → `sync` → 예전 모디파이어 없음, `APPLIED` 없음, 이름 없음. `forgeStacksApply`: forge 2 → 최대 체력 기본×1.2. `killXpUsesRounds`: rounds 3, xpPerRound 1 → 좀비 처치 경험치 = `MobXp.xp + 3`. `bossesUntouched`: 위더에 `sync` → Mark 없음.
- [ ] **Step 2: 실패 확인**.
- [ ] **Step 3: 구현**.
- [ ] **Step 4: 통과 확인** — 몬스터 스킬 기존 테스트(venomous·enraged)를 `addOwned`+`sync`로 바꿔 통과.
- [ ] **Step 5: 커밋** — `Apply faction augments to mobs live, replace per-mob rolls`

### Task 6: 명령어·관리자 메뉴

**Files:**
- Modify: `command/MayhemCommand.java`(`monster threat` 제거 → `monster round`·`monster draft`·`monster reset`), `network/AdminNetworking.java`·`AdminStatePayload`(위협도 값 → 라운드 수·다음 기준), `AdminActionPayload`(액션 `MONSTER_DRAFT`·`MONSTER_RESET`, 예전 위협도 설정 액션 제거), `client/screen/AdminScreen.java`(게임 탭 위협도 칸 → 라운드 표시 + 즉시 뽑기·진영 초기화 버튼), 번역
- Test: `AdminGameTests`

**Interfaces:**
- Consumes: Task 4 `MonsterDraft.drawRound`, Task 2 `MonsterFaction.resetFor`.
- Produces: 명령어(권한 gamemaster, `Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER))`).

- [ ] **Step 1: 실패 테스트** — `monsterCommands`: `/mayhem monster draft` 실행 → rounds 1; `/mayhem monster reset` → rounds 0, owned 비어 있음. 관리자 액션 `MONSTER_DRAFT`를 권한 없는 플레이어가 보내면 rounds 그대로.
- [ ] **Step 2: 실패 확인**.
- [ ] **Step 3: 구현**.
- [ ] **Step 4: 통과 확인** — `runServer`로 명령어 등록 오류 없는지(람다 `requires` 거부 확인).
- [ ] **Step 5: 커밋** — `Monster round/draft/reset commands and admin controls`

### Task 7: 정예 몹·봉인

**Files:**
- Create: `mod/src/main/java/com/mayhem/monster/Elites.java`
- Modify: `MonsterFactionApply.augments`(정예 추가분 포함), `data/mayhem/mayhem/synergy/cheat.json`(3단계 효과 `mayhem:elite_attract` 2 = 확률 ×3), `MonsterAugments.THREAT_BONUS` 제거 → `augment/ModAttributes`에 `ELITE_ATTRACT`(server, max 10), `mixin/PlayerAttributesMixin`, 번역(시너지 단계 설명, 공지 `mayhem.elite.spawned`·`mayhem.elite.sealed`·`mayhem.elite.vanished`, 보스바 이름)
- Test: `MonsterGameTests`, `CheatTamerGameTests`(threat_bonus 테스트 교체)

**Interfaces:**
- Consumes: Task 2·4·5.
- Produces:
  - 엔티티 첨부 `Elites.ELITE`(`mayhem:elite`, 영구): `record Elite(Identifier group, List<Identifier> extra, int forgeExtra, int gameId, long expireTick)`.
  - `static Elite Elites.compose(MinecraftServer, Identifier group, RandomSource)` — extra = 그 그룹 후보(미획득·미봉인, `roundTier(rounds+1)` 등급 우선) 중 2개, 모자라면 모자란 수 × 2를 `forgeExtra`.
  - `static Mob Elites.spawn(ServerLevel, BlockPos, Identifier group, EntityType<?>)` — 최대 체력 ×`eliteHealthMultiplier`, 이동 속도 상한(기본값 ×0.9 transient, 증강으로 빨라져도 `MOVEMENT_SPEED` 값이 상한을 넘지 않게 tick에서 확인), 이름 "정예 〈몹〉", 서버 보스바(`ServerBossEvent`), 32칸 안 처음 들어온 플레이어에게 경고음 + 보스바 추가.
  - `static void Elites.tick(MinecraftServer)` — 1200 tick마다 생성 판정(게임 시작 후 `eliteGraceTicks` 경과, rounds ≥1, 살아 있는 정예 < `eliteMax`): 플레이어마다 확률 `eliteChance × (1 + ELITE_ATTRACT)`(ELITE_ATTRACT > 0이면 보호 시간 무시), 24~48칸 무작위 지점에서 바닥을 찾아, 그 위치 생물군계 몬스터 스폰 목록의 엔티티 중 진영 그룹(rounds≥1 그룹)에 속하는 타입 무작위, 월드 스폰 64칸 안 제외. 공지 `mayhem.elite.spawned`. 20 tick마다: 빛줄기 입자(위로 32칸), 오라, 목표와 24칸 넘으면 `setTarget(null)`, `expireTick` 지나면 사라짐 + 공지 `mayhem.elite.vanished`(봉인 없음).
  - `static List<Identifier> Elites.onDeath(Mob, DamageSource)` — 크레딧 플레이어(`DamageCredit`/바닐라 마지막 공격 플레이어, 소환수는 주인) 없으면 봉인 없음. 있으면 `extra` 중 아직 owned 아닌 것만 `seal(group, id)`, 처치자에게 선택권 1(`AugmentService.grantTokens`) + 조각 `eliteFragments`, 공지 `mayhem.elite.sealed`. 봉인한 id 목록 반환.
  - 게임 시작 시 로드된 정예 제거, 로드 시 `gameId`가 다르면 제거.

- [ ] **Step 1: 실패 테스트** — `eliteComposition`: zombie 그룹 미획득 3개 → `compose` extra 2개, 모두 미획득·미봉인; 미획득 1개 → extra 1 + forgeExtra 2. `eliteKillSealsGroupOnly`: 정예 좀비(extra=[a,b]) 를 플레이어 공격으로 처치 → zombie sealed ⊇ {a,b}, skeleton sealed 비어 있음, 처치자 선택권 +1·조각 +3. `eliteSealSkipsOwned`: extra=[a,b], 살아 있는 동안 a addOwned → 처치 → sealed = {b}. `eliteWithoutPlayerCreditDoesNotSeal`: 일반 피해(`level.damageSources().lava()`)로 처치 → sealed 비어 있음. `elitesRemovedOnNewGame`: 정예 생성 → 게임 다시 시작 → 그 엔티티 제거됨. `CheatTamerGameTests.cheatAttractsElites`: cheat 3단계 → `ELITE_ATTRACT` == 2.
- [ ] **Step 2: 실패 확인**.
- [ ] **Step 3: 구현** — 26.4 `ServerBossEvent`·생물군계 스폰 목록(`Biome.getMobSettings().getMobs(MobCategory.MONSTER)`) 이름은 javap로 확인.
- [ ] **Step 4: 통과 확인**.
- [ ] **Step 5: 커밋** — `Elite monsters with seals, cheat synergy attracts elites`

### Task 8: 뽑기 연출(클라이언트)

**Files:**
- Create: `mod/src/client/java/com/mayhem/client/hud/MonsterDraftOverlay.java`
- Modify: 클라이언트 네트워킹 등록(`MonsterDraftPayload` 수신 → 대기열), HUD 등록, `client/fx/MayhemSounds`(카드 넘김·확정 소리는 기존 UI 이벤트 재사용)
- Test: `AugmentClientGameTest`(패킷 수신 → 오버레이 활성 확인)

**Interfaces:**
- Consumes: Task 4 `MonsterDraftPayload(Identifier group, List<Identifier> cards, List<AugmentTier> tiers, int chosen, boolean forge, int forgeLevel)`.
- Produces: `static boolean MonsterDraftOverlay.active()`(테스트용), `static void enqueue(MonsterDraftPayload)`.
- 타이밍(tick): 등장 6 → 고르는 중 40(강조가 카드 사이 이동, 6 tick 간격) → 선택 카드가 가운데로 10 → 머묾 20 → 사라짐 6. 왼쪽 가운데 패널(화면 높이 40%), 카드 그림은 증강 선택 화면 카드 그리기와 같은 `MayhemUi` 요소, 등급 색. 단련은 카드 1장 "단련 N". 대기열 순서대로 재생.

- [ ] **Step 1: 실패 테스트** — 클라이언트 테스트에서 서버가 `/mayhem monster draft` 실행 → `waitFor(MonsterDraftOverlay::active)`, 이어서 160 tick 안에 `!active()`.
- [ ] **Step 2: 실패 확인** — `runClientGameTest`.
- [ ] **Step 3: 구현** — 사용자가 승인한 시안(`mod/build/mockups/monster_draft.html`)대로. 시각 확인용으로 임시 스크린샷 단계를 넣고, 확인 뒤 뺀다(CLAUDE.md 규칙).
- [ ] **Step 4: 통과 확인**.
- [ ] **Step 5: 커밋** — `Monster draft overlay animation`

### Task 9: H 메뉴 [플레이어]/[몬스터] 탭

**Files:**
- Create: `mod/src/main/java/com/mayhem/network/MonsterFactionPayload.java`(S2C `mayhem:monster_faction`)
- Modify: `network/AugmentActionPayload`(액션 `FACTION` = 요청), 서버 처리부, `client/screen/AugmentStatusScreen.java`(위쪽 탭 2개, 몬스터 탭 그리기), `client/ClientAugmentState`(진영 현황 보관), 번역
- Test: `AugmentClientGameTest`

**Interfaces:**
- Consumes: Task 2·3.
- Produces: `MonsterFactionPayload(boolean visible, int rounds, double average, int nextThreshold, long ticksToFloor, List<Group> groups)`, `record Group(Identifier id, List<Identifier> owned, List<AugmentTier> tiers, int forge, List<Identifier> sealed)`. `visible` = 야생 모드·enabled·평화로움 아님. 서버는 요청 받을 때마다 보낸다(현황 화면이 2초마다 요청하는 기존 흐름에 같이).
- 화면: 탭 버튼 `MayhemButton` 2개(visible=false면 탭 없이 지금 화면 그대로). 몬스터 탭 = 위 요약줄("라운드 N · 다음 뽑기: 평균 증강 x/y 또는 n분 뒤") + 그룹별 행(이름, 획득 증강 아이콘·이름 등급 색, 툴팁 설명, "단련 ×N", 봉인 증강은 회색 취소선). 스크롤.

- [ ] **Step 1: 실패 테스트** — 야생 게임에서 H 열기 → 탭 2개 존재(`AugmentStatusScreen.hasFactionTabs()`), 몬스터 탭 클릭(`pressMouse(MOUSE_BUTTON_LEFT)`) 뒤 `showingMonsters()` true; `/mayhem monster draft` 뒤 그룹 행에 증강 1개. 배틀로얄로 바꾸고 다시 열기 → `hasFactionTabs()` false.
- [ ] **Step 2: 실패 확인**.
- [ ] **Step 3: 구현**. 임시 스크린샷으로 확인 후 제거.
- [ ] **Step 4: 통과 확인** — `runClientGameTest`, `runGameTest`.
- [ ] **Step 5: 커밋** — `Monster tab in augment status screen`

### Task 10: 마무리(버전·문서·전체 검증)

**Files:**
- Modify: `mod/gradle.properties`(`version=0.19.0`), `CLAUDE.md` §3.5 "몬스터 강화" 항목을 새 구조로(진영 뽑기·그룹·실시간 반영·정예·봉인·단련·명령어·치트 3단계), §3.6 패킷 목록에 2개 추가
- [ ] **Step 1:** `.\gradlew.bat build` → BUILD SUCCESSFUL, 모든 GameTest 통과.
- [ ] **Step 2:** `.\gradlew.bat runClientGameTest` → BUILD SUCCESSFUL.
- [ ] **Step 3:** `.\gradlew.bat runServer` 기동 → `ClassNotFoundException`/`NoClassDefFoundError` 없음, "Done" 뒤 종료.
- [ ] **Step 4: 커밋** — `Monster augment draft (0.19.0)`
