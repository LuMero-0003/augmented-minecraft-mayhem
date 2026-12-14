package com.mayhem.game;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.mayhem.Mayhem;
import com.mayhem.augment.FragmentRules;
import com.mayhem.augment.TierWeights;
import com.mayhem.augment.XpRules;
import com.mayhem.monster.MonsterRules;
import com.mayhem.network.AdminSettings;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

/**
 * G3: 관리자 설정 프리셋. 게임 모드·수치 설정·클리어 조건 묶음을 서버 config/mayhem/presets/&lt;이름&gt;.json 으로
 * 저장하고 불러온다. 불러오기는 대기실에서만(G2), 저장된 값은 저장 Codec 범위 검사를 다시 거친다.
 * G5: 이름이 {@link #SERVER_DEFAULT}인 프리셋은 서버 기본값이다. 새 월드가 처음 열릴 때 한 번 자동으로 적용된다
 * (월드별 설정은 그 뒤 월드 데이터에 따로 저장되고, 기본값 파일을 바꿔도 이미 만든 월드는 바뀌지 않는다).
 */
public final class Presets {
	/** 파일 이름으로 그대로 쓰므로 경로 문자를 막는다. */
	public static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,32}");

	public record Preset(boolean battleRoyale, TierWeights tierWeights, XpRules xpRules, MonsterRules monsterRules,
			BattleRoyaleSettings battleRoyaleSettings, FragmentRules fragmentRules, ClearSettings clear,
			List<net.minecraft.world.item.ItemStack> kit, Optional<Boolean> minimap, Optional<Integer> startEffectCount) {
		public static final Codec<Preset> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.BOOL.optionalFieldOf("battle_royale", false).forGetter(Preset::battleRoyale),
				TierWeights.CODEC.optionalFieldOf("tier_weights", TierWeights.DEFAULT).forGetter(Preset::tierWeights),
				XpRules.CODEC.optionalFieldOf("xp_rules", XpRules.DEFAULT).forGetter(Preset::xpRules),
				MonsterRules.CODEC.optionalFieldOf("monster_rules", MonsterRules.DEFAULT).forGetter(Preset::monsterRules),
				BattleRoyaleSettings.CODEC.optionalFieldOf("battle_royale_settings", BattleRoyaleSettings.DEFAULT)
						.forGetter(Preset::battleRoyaleSettings),
				FragmentRules.CODEC.optionalFieldOf("fragment_rules", FragmentRules.DEFAULT).forGetter(Preset::fragmentRules),
				ClearSettings.CODEC.optionalFieldOf("clear", ClearSettings.DEFAULT).forGetter(Preset::clear),
				// 2026-12-14: 배틀로얄 기본템·미니맵·시작 효과 동시 개수(없으면 그대로 둔다: 기본템은 비움)
				net.minecraft.world.item.ItemStack.CODEC.listOf().optionalFieldOf("kit", List.of()).forGetter(Preset::kit),
				Codec.BOOL.optionalFieldOf("minimap").forGetter(Preset::minimap),
				Codec.intRange(StartEffects.MIN_COUNT, StartEffects.MAX_COUNT).optionalFieldOf("start_effect_count")
						.forGetter(Preset::startEffectCount)
		).apply(instance, Preset::new));

		public static Preset of(MinecraftServer server) {
			GameState state = GameState.get(server);
			return new Preset(state.battleRoyale(), state.tierWeights(), state.xpRules(), state.monsterRules(),
					state.battleRoyaleSettings(), state.fragmentRules(), state.clearSettings(), MatchSettings.get(server).kit(),
					Optional.of(MatchSettings.get(server).minimap()), Optional.of(StartEffects.data(server).count()));
		}

		public AdminSettings settings() {
			return new AdminSettings(tierWeights, xpRules, monsterRules, battleRoyaleSettings, fragmentRules);
		}
	}

	public enum Result {
		OK, INVALID_NAME, NOT_FOUND, LOCKED, INVALID, IO_ERROR;

		public String translationKey() {
			return "mayhem.preset.result." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public static final String SERVER_DEFAULT = "default";

	private static Path dir = FabricLoader.getInstance().getConfigDir().resolve("mayhem").resolve("presets");

	private Presets() {
	}

	/** 테스트용: 저장 위치를 바꾼다. */
	public static void setDirectory(Path directory) {
		dir = directory;
	}

	public static boolean validName(String name) {
		return name != null && NAME.matcher(name).matches();
	}

	/** 모드에 들어 있는 읽기 전용 프리셋(2026-12-14). 이름 앞에 {@link #BUILT_IN_PREFIX}를 붙여 부른다. */
	public static final List<String> BUILT_IN = List.of("arena", "classic", "sudden_death", "chaos", "speedrun");
	public static final String BUILT_IN_PREFIX = "@";

	public static boolean builtIn(String name) {
		return name != null && name.startsWith(BUILT_IN_PREFIX) && BUILT_IN.contains(name.substring(1));
	}

	/** 내장 프리셋(@이름) 다음에 저장된 프리셋. */
	public static List<String> list() {
		List<String> result = new java.util.ArrayList<>(BUILT_IN.stream().map(n -> BUILT_IN_PREFIX + n).toList());
		if (!Files.isDirectory(dir)) {
			return result;
		}
		try (Stream<Path> files = Files.list(dir)) {
			result.addAll(files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
					.map(n -> n.substring(0, n.length() - 5)).filter(Presets::validName).sorted().toList());
		} catch (IOException e) {
			Mayhem.LOGGER.warn("Could not list presets in {}", dir, e);
		}
		return result;
	}

	private static com.mojang.serialization.DynamicOps<com.google.gson.JsonElement> ops(MinecraftServer server) {
		return server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
	}

	public static Result save(MinecraftServer server, String name) {
		if (!validName(name)) {
			return Result.INVALID_NAME;
		}
		var json = Preset.CODEC.encodeStart(ops(server), Preset.of(server)).getOrThrow();
		try {
			Files.createDirectories(dir);
			Files.writeString(dir.resolve(name + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(json),
					StandardCharsets.UTF_8);
			return Result.OK;
		} catch (IOException e) {
			Mayhem.LOGGER.warn("Could not save preset {}", name, e);
			return Result.IO_ERROR;
		}
	}

	public static Optional<Preset> read(MinecraftServer server, String name) {
		try {
			String text;
			if (builtIn(name)) {
				try (var in = Presets.class.getResourceAsStream("/mayhem/presets/" + name.substring(1) + ".json")) {
					if (in == null) {
						return Optional.empty();
					}
					text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
				}
			} else {
				Path file = dir.resolve(name + ".json");
				if (!validName(name) || !Files.isRegularFile(file)) {
					return Optional.empty();
				}
				text = Files.readString(file, StandardCharsets.UTF_8);
			}
			return Preset.CODEC.parse(ops(server), JsonParser.parseString(text))
					.resultOrPartial(error -> Mayhem.LOGGER.warn("Invalid preset {}: {}", name, error));
		} catch (IOException | RuntimeException e) {
			Mayhem.LOGGER.warn("Could not read preset {}", name, e);
			return Optional.empty();
		}
	}

	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(Presets::applyServerDefault);
	}

	/** G5: 새 월드면 서버 기본값 프리셋을 적용한다(없거나 잘못됐으면 내장 기본값 유지, 로그). 한 번만 시도한다. */
	public static void applyServerDefault(MinecraftServer server) {
		GameState state = GameState.get(server);
		if (state.defaultsApplied()) {
			return;
		}
		state.markDefaultsApplied();
		if (!Files.isRegularFile(dir.resolve(SERVER_DEFAULT + ".json"))) {
			return;
		}
		Result result = load(server, SERVER_DEFAULT);
		if (result == Result.OK) {
			Mayhem.LOGGER.info("Applied server default settings ({}.json) to the new world", SERVER_DEFAULT);
		} else {
			Mayhem.LOGGER.warn("Server default settings {}.json not applied: {}", SERVER_DEFAULT, result);
		}
	}

	/** 대기실에서만 전체를 바꾼다. 하나라도 범위를 벗어나면 아무것도 바꾸지 않는다. */
	public static Result load(MinecraftServer server, String name) {
		if (!validName(name) && !builtIn(name)) {
			return Result.INVALID_NAME;
		}
		GameState state = GameState.get(server);
		if (!state.isConfigurable()) {
			return Result.LOCKED;
		}
		Optional<Preset> preset = read(server, name);
		if (preset.isEmpty()) {
			return builtIn(name) || Files.isRegularFile(dir.resolve(name + ".json")) ? Result.INVALID : Result.NOT_FOUND;
		}
		Preset p = preset.get();
		if (!p.settings().isValid() || !p.clear().isValid(server)) {
			return Result.INVALID;
		}
		state.setBattleRoyale(p.battleRoyale());
		state.setTierWeights(p.tierWeights());
		state.setXpRules(p.xpRules());
		state.setMonsterRules(p.monsterRules());
		state.setBattleRoyaleSettings(p.battleRoyaleSettings());
		state.setFragmentRules(p.fragmentRules());
		state.setClearSettings(p.clear());
		MatchSettings.get(server).setKit(p.kit());
		p.minimap().ifPresent(on -> MatchSettings.get(server).setMinimap(on));
		p.startEffectCount().ifPresent(count -> StartEffects.setCount(server, count));
		com.mayhem.augment.AugmentService.reapplyAll(server);
		Minimap.syncAll(server);
		return Result.OK;
	}
}
