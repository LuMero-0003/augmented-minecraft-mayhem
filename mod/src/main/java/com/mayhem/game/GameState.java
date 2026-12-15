package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.augment.FragmentRules;
import com.mayhem.augment.TierWeights;
import com.mayhem.augment.XpRules;
import com.mayhem.monster.MonsterRules;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * 서버 전역 게임 상태(단계 + 시작 전 설정). 서버 권위 데이터이며 클라이언트에서 직접 수정하지 않는다.
 * 저장 위치: world/data/mayhem/game.dat
 */
public final class GameState extends SavedData {
	public static final Codec<GameState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			GamePhase.CODEC.optionalFieldOf("phase", GamePhase.LOBBY).forGetter(s -> s.phase),
			Codec.BOOL.optionalFieldOf("battle_royale", false).forGetter(s -> s.battleRoyale),
			TierWeights.CODEC.optionalFieldOf("tier_weights", TierWeights.DEFAULT).forGetter(s -> s.tierWeights),
			XpRules.CODEC.optionalFieldOf("xp_rules", XpRules.DEFAULT).forGetter(s -> s.xpRules),
			MonsterRules.CODEC.optionalFieldOf("monster_rules", MonsterRules.DEFAULT).forGetter(s -> s.monsterRules),
			Codec.LONG.optionalFieldOf("elapsed_ticks", 0L).forGetter(s -> s.elapsedTicks),
			ClearSettings.CODEC.optionalFieldOf("clear", ClearSettings.DEFAULT).forGetter(s -> s.clear),
			Codec.unboundedMap(Codec.STRING, Codec.INT.listOf()).optionalFieldOf("clear_progress", Map.of())
					.forGetter(s -> s.clearProgress),
			Codec.STRING.listOf().optionalFieldOf("winners", List.of()).forGetter(s -> s.winners),
			BattleRoyaleSettings.CODEC.optionalFieldOf("battle_royale_settings", BattleRoyaleSettings.DEFAULT)
					.forGetter(s -> s.brSettings),
			BattleRoyaleRun.CODEC.optionalFieldOf("br_run", BattleRoyaleRun.EMPTY).forGetter(s -> s.brRun),
			FragmentRules.CODEC.optionalFieldOf("fragment_rules", FragmentRules.DEFAULT).forGetter(s -> s.fragmentRules),
			Codec.INT.optionalFieldOf("game_id", 0).forGetter(s -> s.gameId),
			Codec.unboundedMap(Codec.STRING, PlayerStats.CODEC).optionalFieldOf("stats", Map.of()).forGetter(s -> s.stats),
			// G5: 이 필드가 없는 기존 월드는 이미 설정된 것으로 보고 서버 기본값을 덮어쓰지 않는다.
			Codec.BOOL.optionalFieldOf("defaults_applied", true).forGetter(s -> s.defaultsApplied)
	).apply(instance, GameState::new));

	// DataFixTypes는 null을 허용하지 않아(로드 시 update 호출) 키 변환이 없는 범용 타입을 사용한다.
	public static final SavedDataType<GameState> TYPE = new SavedDataType<>(
			Mayhem.id("game"), GameState::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

	private GamePhase phase;
	private boolean battleRoyale;
	private TierWeights tierWeights;
	private XpRules xpRules;
	private MonsterRules monsterRules;
	/** RUNNING 동안 흐른 tick. 몬스터 위협도의 기준. */
	private long elapsedTicks;
	private ClearSettings clear;
	/** 클리어 진행도: 키("coop" 또는 플레이어 UUID) → 조건 순서별 진행값. */
	private final Map<String, List<Integer>> clearProgress;
	/** 개인전 달성자(달성 순서). */
	private final List<String> winners;
	private BattleRoyaleSettings brSettings;
	private BattleRoyaleRun brRun;
	private FragmentRules fragmentRules;
	/** 시작할 때마다 1 증가. 플레이어 데이터의 game_id와 다르면 이전 게임 데이터로 보고 초기화한다. */
	private int gameId;
	/** 이번 판 통계: 플레이어 UUID → 처치·사망. 시작 시 초기화. */
	private final Map<String, PlayerStats> stats;
	/** G5: 서버 기본값(config/mayhem/presets/default.json)을 이 월드에 적용했는지. 새 월드만 false로 시작한다. */
	private boolean defaultsApplied;

	public GameState() {
		this(GamePhase.LOBBY, false, TierWeights.DEFAULT, XpRules.DEFAULT, MonsterRules.DEFAULT, 0L,
				ClearSettings.DEFAULT, Map.of(), List.of(), BattleRoyaleSettings.DEFAULT, BattleRoyaleRun.EMPTY,
				FragmentRules.DEFAULT, 0, Map.of(), false);
	}

	private GameState(GamePhase phase, boolean battleRoyale, TierWeights tierWeights, XpRules xpRules,
			MonsterRules monsterRules, long elapsedTicks, ClearSettings clear, Map<String, List<Integer>> clearProgress,
			List<String> winners, BattleRoyaleSettings brSettings, BattleRoyaleRun brRun, FragmentRules fragmentRules, int gameId,
			Map<String, PlayerStats> stats, boolean defaultsApplied) {
		this.defaultsApplied = defaultsApplied;
		this.gameId = gameId;
		this.stats = new HashMap<>(stats);
		this.fragmentRules = fragmentRules;
		this.brSettings = brSettings;
		this.brRun = brRun;
		this.clear = clear;
		this.clearProgress = new HashMap<>();
		clearProgress.forEach((key, values) -> this.clearProgress.put(key, new ArrayList<>(values)));
		this.winners = new ArrayList<>(winners);
		this.phase = phase;
		this.battleRoyale = battleRoyale;
		this.tierWeights = tierWeights;
		this.xpRules = xpRules;
		this.monsterRules = monsterRules;
		this.elapsedTicks = elapsedTicks;
	}

	public boolean defaultsApplied() {
		return defaultsApplied;
	}

	public void markDefaultsApplied() {
		setDefaultsApplied(true);
	}

	/** false로 되돌리는 것은 GameTest(새 월드 흉내)에서만 쓴다. */
	public void setDefaultsApplied(boolean applied) {
		defaultsApplied = applied;
		setDirty();
	}

	public static GameState get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	public GamePhase phase() {
		return phase;
	}

	public boolean battleRoyale() {
		return battleRoyale;
	}

	public TierWeights tierWeights() {
		return tierWeights;
	}

	/** 수치 설정이므로 진행 중에도 변경할 수 있다. */
	public void setTierWeights(TierWeights tierWeights) {
		this.tierWeights = tierWeights;
		setDirty();
	}

	public XpRules xpRules() {
		return xpRules;
	}

	/** 수치 설정이므로 진행 중에도 변경할 수 있다. */
	public void setXpRules(XpRules xpRules) {
		this.xpRules = xpRules;
		setDirty();
	}

	public MonsterRules monsterRules() {
		return monsterRules;
	}

	/** 수치 설정이므로 진행 중에도 변경할 수 있다. */
	public void setMonsterRules(MonsterRules monsterRules) {
		this.monsterRules = monsterRules;
		setDirty();
	}

	public long elapsedTicks() {
		return elapsedTicks;
	}

	/** 관리자 조정·테스트용. */
	public void setElapsedTicks(long elapsedTicks) {
		this.elapsedTicks = Math.max(0, elapsedTicks);
		setDirty();
	}

	/**
	 * 게임 플레이(증강·경험치·스킬·상점·몬스터 강화)가 동작하는지. 진행 중이거나, 야생 모드에서 클리어로
	 * 끝났지만 아직 대기실로 돌아가지 않은 뒤풀이(2026-12-12 결정). 배틀로얄은 우승자가 나오면 멈춘다.
	 * 클리어 판정·결과 통계는 RUNNING만 본다.
	 */
	public boolean isPlaying() {
		return phase == GamePhase.RUNNING || (phase == GamePhase.ENDED && !battleRoyale);
	}

	/**
	 * 스킬·소환수·전투 증강 효과가 동작하는지: 게임 플레이 중 + 대기실(2026-12-16 결정, 미리 써 볼 수 있게).
	 * 배틀로얄에서 우승자가 나온 뒤에만 멈춘다. 경험치·조각·지급 아이템 같은 성장은 {@link #isPlaying}을 본다.
	 */
	public boolean allowsSkills() {
		return phase == GamePhase.LOBBY || isPlaying();
	}

	/** 매 서버 tick 호출. 게임 플레이 중일 때만 시간이 흐른다. */
	public void tickRunning() {
		if (isPlaying()) {
			elapsedTicks++;
			setDirty();
		}
	}

	public ClearSettings clearSettings() {
		return clear;
	}

	/** 규칙이므로 대기실에서만 변경 가능. */
	public void setClearSettings(ClearSettings clear) {
		requireLobby();
		this.clear = clear;
		clearProgress.clear();
		setDirty();
	}

	/** 조건 순서별 진행값(조건 수만큼, 없으면 0). */
	public List<Integer> clearProgress(String key) {
		List<Integer> values = new ArrayList<>(clearProgress.getOrDefault(key, List.of()));
		while (values.size() < clear.conditions().size()) {
			values.add(0);
		}
		return values.subList(0, clear.conditions().size());
	}

	/** @return 값이 바뀌었으면 true */
	public boolean setClearProgress(String key, int index, int value) {
		List<Integer> values = new ArrayList<>(clearProgress(key));
		if (values.get(index) == value) {
			return false;
		}
		values.set(index, value);
		clearProgress.put(key, values);
		setDirty();
		return true;
	}

	public int gameId() {
		return gameId;
	}

	public FragmentRules fragmentRules() {
		return fragmentRules;
	}

	public void setFragmentRules(FragmentRules rules) {
		this.fragmentRules = rules;
		setDirty();
	}

	public BattleRoyaleSettings battleRoyaleSettings() {
		return brSettings;
	}

	/** 규칙이므로 대기실에서만 변경 가능. */
	public void setBattleRoyaleSettings(BattleRoyaleSettings settings) {
		requireLobby();
		this.brSettings = settings;
		setDirty();
	}

	public BattleRoyaleRun battleRoyaleRun() {
		return brRun;
	}

	public void setBattleRoyaleRun(BattleRoyaleRun run) {
		this.brRun = run;
		setDirty();
	}

	public List<String> winners() {
		return List.copyOf(winners);
	}

	public void addWinner(String name) {
		winners.add(name);
		setDirty();
	}

	/** 클리어로 게임 종료. 클리어 판정은 멈추고, 야생 모드는 대기실로 돌아갈 때까지 계속 플레이한다({@link #isPlaying}). */
	public void end() {
		phase = GamePhase.ENDED;
		setDirty();
	}

	public boolean isConfigurable() {
		return phase == GamePhase.LOBBY;
	}

	/** @return 변경되었으면 true. LOBBY가 아니면 IllegalStateException. */
	public boolean setBattleRoyale(boolean enabled) {
		requireLobby();
		if (battleRoyale == enabled) {
			return false;
		}
		battleRoyale = enabled;
		setDirty();
		return true;
	}

	public void start() {
		requireLobby();
		phase = GamePhase.RUNNING;
		gameId++;
		elapsedTicks = 0;
		clearProgress.clear();
		winners.clear();
		stats.clear();
		setDirty();
	}

	public Map<String, PlayerStats> stats() {
		return Map.copyOf(stats);
	}

	public void updateStats(java.util.UUID player, String name, java.util.function.UnaryOperator<PlayerStats> change) {
		stats.put(player.toString(), change.apply(stats.getOrDefault(player.toString(), PlayerStats.empty(name))));
		setDirty();
	}

	/** 단계만 LOBBY로 되돌린다. 시작 전 설정은 유지한다. */
	public void reset() {
		phase = GamePhase.LOBBY;
		setDirty();
	}

	private void requireLobby() {
		if (!isConfigurable()) {
			throw new IllegalStateException("Game settings are locked in phase " + phase);
		}
	}
}
