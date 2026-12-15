package com.mayhem.game;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentMarks;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.AugmentTier;
import com.mayhem.network.StartEffectPayload;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * 시작 효과(2026-12-13 메모 6): 게임 시작 전에 효과 하나를 정해 이번 게임 내내 적용한다.
 * <ul>
 * <li>관리자 설정(대기실에서만): 끄기 / 무작위(제외 목록 빼고) / 선택. SavedData {@code mayhem:start_effects}.</li>
 * <li>시작하면 S2C {@code mayhem:start_effect}로 슬롯머신 연출({@link #ROLL_TICKS})을 보여 주고, 연출이 끝나면 실제로 게임을 시작한다
 * ({@code MayhemCommand.doStartGame}). 연출 동안 다시 시작할 수 없다.</li>
 * <li>효과는 게임 id에 묶인다(새 게임이면 사라짐). 시작 때 주는 아이템·선택권은 늦게 들어온 플레이어도 한 번 받는다.</li>
 * </ul>
 * 수치는 임시.
 */
public final class StartEffects {
	/** 연출 길이: 슬롯이 도는 시간 + 결과 표시. 클라이언트 StartEffectOverlay와 맞춘다. */
	public static final int SPIN_TICKS = 70;
	public static final int ROLL_TICKS = 130;
	public static final int VOUCHER_INTERVAL = 20 * 60 * 10;
	public static final int VOUCHER_COUNT = 3;

	public enum Effect {
		// 2026-12-14: 기본템(BASIC_KIT) 삭제 — 배틀로얄 기본템 설정이 대신한다. 예전 저장값의 basic_kit은 무시된다.
		DIAMOND_FESTIVAL, GOLD_FESTIVAL, FRAGMENT_BONUS, STEAM_SALE, GIFT_VOUCHER,
		XP_BOOM, REROLL_PARTY, HEAD_START, RICH_START, TREASURE_SEASON, MONSTER_HUNT, EXTRA_CARD;

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Optional<Effect> of(String id) {
			for (Effect effect : values()) {
				if (effect.id().equals(id)) {
					return Optional.of(effect);
				}
			}
			return Optional.empty();
		}
	}

	public enum Mode {
		OFF, RANDOM, SELECTED
	}

	public static final class Data extends SavedData {
		public static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("mode", 0).forGetter(d -> d.mode.ordinal()),
				Codec.STRING.optionalFieldOf("selected", "").forGetter(d -> d.selected),
				Codec.STRING.listOf().optionalFieldOf("excluded", List.of()).forGetter(d -> List.copyOf(d.excluded)),
				Codec.STRING.optionalFieldOf("active", "").forGetter(d -> d.active),
				Codec.INT.optionalFieldOf("game_id", -1).forGetter(d -> d.gameId),
				Codec.INT.optionalFieldOf("vouchers", 0).forGetter(d -> d.vouchers),
				// 2026-12-14: 한 번에 걸리는 효과 수(1~3). active는 쉼표로 이은 id 목록
				Codec.intRange(MIN_COUNT, MAX_COUNT).optionalFieldOf("count", 1).forGetter(d -> d.count)
		).apply(instance, Data::new));
		public static final SavedDataType<Data> TYPE = new SavedDataType<>(Mayhem.id("start_effects"), Data::new, CODEC,
				DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

		private Mode mode;
		private String selected;
		private final Set<String> excluded;
		private String active;
		private int gameId;
		private int vouchers;
		private int count;

		/** 새 월드는 시작 효과 켜짐(2026-12-13 결정). 저장 Codec 기본값은 끄기(0) 그대로라 예전에 끈 월드는 꺼진 채 읽힌다. */
		private Data() {
			this(Mode.RANDOM.ordinal(), "", List.of(), "", -1, 0, 1);
		}

		private Data(int mode, String selected, List<String> excluded, String active, int gameId, int vouchers, int count) {
			this.count = count;
			this.mode = Mode.values()[Math.floorMod(mode, Mode.values().length)];
			this.selected = selected;
			this.excluded = new LinkedHashSet<>(excluded);
			this.active = active;
			this.gameId = gameId;
			this.vouchers = vouchers;
		}

		public Mode mode() {
			return mode;
		}

		public String selected() {
			return selected;
		}

		public List<String> excluded() {
			return List.copyOf(excluded);
		}

		public int count() {
			return count;
		}
	}

	public static final int MIN_COUNT = 1;
	public static final int MAX_COUNT = 3;

	/** 연출 중인 시작(서버 메모리): 실제 시작할 tick과 정해진 효과들 */
	private static int startAt = -1;
	private static @Nullable List<Effect> pending;

	private StartEffects() {
	}

	public static Data data(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(Data.TYPE);
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(StartEffectPayload.TYPE, StartEffectPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(StartEffects::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			startAt = -1;
			pending = null;
		});
	}

	public static boolean rolling() {
		return pending != null;
	}

	/** 관리자 설정 변경(대기실에서만, AdminNetworking). */
	public static void setMode(MinecraftServer server, Mode mode) {
		Data data = data(server);
		data.mode = mode;
		data.setDirty();
	}

	public static void setSelected(MinecraftServer server, Effect effect) {
		Data data = data(server);
		data.selected = effect.id();
		data.setDirty();
	}

	/** 한 번에 걸리는 효과 수(대기실에서만, AdminNetworking). */
	public static void setCount(MinecraftServer server, int count) {
		Data data = data(server);
		data.count = Math.clamp(count, MIN_COUNT, MAX_COUNT);
		data.setDirty();
	}

	public static void toggleExcluded(MinecraftServer server, Effect effect) {
		Data data = data(server);
		if (!data.excluded.remove(effect.id())) {
			data.excluded.add(effect.id());
		}
		data.setDirty();
	}

	/**
	 * 시작 요청(명령어·관리자 메뉴 공통, MayhemCommand.startGame). 시작 효과가 꺼져 있으면 바로 시작하고,
	 * 켜져 있으면 효과를 정해 연출을 보내고 연출이 끝난 뒤 시작한다.
	 */
	public static boolean requestStart(MinecraftServer server) {
		if (rolling() || !GameState.get(server).isConfigurable()) {
			return false;
		}
		List<Effect> effects = choose(server);
		if (effects.isEmpty()) {
			return com.mayhem.command.MayhemCommand.doStartGame(server);
		}
		pending = effects;
		startAt = server.getTickCount() + ROLL_TICKS;
		List<String> pool = new ArrayList<>();
		for (Effect e : candidates(server)) {
			pool.add(e.id());
		}
		StartEffectPayload payload = new StartEffectPayload(effects.stream().map(Effect::id).toList(), pool);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (ServerPlayNetworking.canSend(player, StartEffectPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
		Mayhem.LOGGER.info("Start effects rolled: {}", effects);
		return true;
	}

	private static List<Effect> candidates(MinecraftServer server) {
		Data data = data(server);
		List<Effect> list = new ArrayList<>();
		for (Effect effect : Effect.values()) {
			if (!data.excluded.contains(effect.id())) {
				list.add(effect);
			}
		}
		return list;
	}

	/** 켠 효과 중 count개를 겹치지 않게(모자라면 있는 만큼). 꺼져 있거나 켠 효과가 없으면 빈 목록. */
	static List<Effect> choose(MinecraftServer server) {
		Data data = data(server);
		return switch (data.mode) {
			case OFF -> List.of();
			// 2026-12-13: 관리자 메뉴가 켜기/끄기 + 효과 목록 켜고 끄기로 바뀌어 예전 저장값 SELECTED도 무작위로 본다.
			// 켠 효과가 하나도 없으면 효과 없이 시작한다.
			case RANDOM, SELECTED -> {
				yield pick(candidates(server), data.count, server.overworld().getRandom());
			}
		};
	}

	/** pool에서 서로 다른 효과를 count개까지 뽑는다. 다이아 축제와 금 축제는 같이 뽑지 않는다(2026-12-15). */
	public static List<Effect> pick(List<Effect> pool, int count, RandomSource random) {
		List<Effect> list = new ArrayList<>(pool);
		List<Effect> picked = new ArrayList<>();
		while (picked.size() < count && !list.isEmpty()) {
			Effect effect = list.remove(random.nextInt(list.size()));
			picked.add(effect);
			if (effect == Effect.DIAMOND_FESTIVAL || effect == Effect.GOLD_FESTIVAL) {
				list.remove(Effect.DIAMOND_FESTIVAL);
				list.remove(Effect.GOLD_FESTIVAL);
			}
		}
		return picked;
	}

	private static void tick(MinecraftServer server) {
		if (pending != null && server.getTickCount() >= startAt) {
			List<Effect> effects = pending;
			pending = null;
			startAt = -1;
			if (com.mayhem.command.MayhemCommand.doStartGame(server)) {
				Data data = data(server);
				data.active = String.join(",", effects.stream().map(Effect::id).toList());
				data.gameId = GameState.get(server).gameId();
				data.vouchers = 0;
				data.setDirty();
				for (Effect effect : effects) {
					server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.start_effect.broadcast",
							Component.translatable(nameKey(effect)), Component.translatable(descKey(effect))), false);
				}
				server.getPlayerList().getPlayers().forEach(StartEffects::applyTo);
			}
		}
		if (server.getTickCount() % 20 == 0 && has(server, Effect.GIFT_VOUCHER)
				&& GameState.get(server).phase() == GamePhase.RUNNING) {
			Data data = data(server);
			long due = Math.min(VOUCHER_COUNT, GameState.get(server).elapsedTicks() / VOUCHER_INTERVAL);
			while (data.vouchers < due) {
				data.vouchers++;
				data.setDirty();
				server.getPlayerList().getPlayers().forEach(p -> AugmentService.grantTokens(p, 1));
				server.getPlayerList().broadcastSystemMessage(Component.translatable("mayhem.start_effect.voucher",
						data.vouchers, VOUCHER_COUNT), false);
			}
		}
	}

	public static String nameKey(Effect effect) {
		return "mayhem.start_effect." + effect.id();
	}

	public static String descKey(Effect effect) {
		return "mayhem.start_effect." + effect.id() + ".desc";
	}

	/** 이번 게임의 시작 효과들(없으면 빈 목록) */
	public static List<Effect> active(MinecraftServer server) {
		Data data = data(server);
		if (data.gameId != GameState.get(server).gameId() || !GameState.get(server).isPlaying() || data.active.isEmpty()) {
			return List.of();
		}
		List<Effect> list = new ArrayList<>();
		for (String id : data.active.split(",")) {
			Effect.of(id).ifPresent(list::add);
		}
		return list;
	}

	public static boolean has(MinecraftServer server, Effect effect) {
		return active(server).contains(effect);
	}

	/** 시작 때 주는 것(아이템·리롤권·선택권·조각): 플레이어마다 게임당 한 번(늦게 들어온 플레이어 포함). */
	public static void applyTo(ServerPlayer player) {
		List<Effect> effects = active(player.level().getServer());
		if (effects.isEmpty() || AugmentMarks.has(player, "start_effect")) {
			return;
		}
		AugmentMarks.set(player, "start_effect", 1);
		for (Effect effect : effects) {
			switch (effect) {
				case REROLL_PARTY -> AugmentService.addRerolls(player, 3);
				case HEAD_START -> AugmentService.grantTokens(player, 1);
				case RICH_START -> AugmentService.addFragments(player, 10);
				default -> {
				}
			}
		}
	}

	// ---- 효과 훅 ----

	/** 다이아/금 축제: 이번 게임 첫 N번째 일반 후보까지 등급 고정. 호출할 때마다 센다(일반 후보를 열 때만 부른다). */
	public static @Nullable AugmentTier forcedTier(ServerPlayer player) {
		// 둘 다 걸리면 다이아 2번 뒤 금 1번(금 축제 3번 중 남은 횟수)
		MinecraftServer server = player.level().getServer();
		boolean diamond = has(server, Effect.DIAMOND_FESTIVAL);
		boolean gold = has(server, Effect.GOLD_FESTIVAL);
		int limit = Math.max(diamond ? 2 : 0, gold ? 3 : 0);
		if (limit == 0) {
			return null;
		}
		int opened = AugmentMarks.get(player, "start_effect_offers", 0);
		if (opened >= limit) {
			return null;
		}
		AugmentMarks.set(player, "start_effect_offers", opened + 1);
		return diamond && opened < 2 ? AugmentTier.DIAMOND : AugmentTier.GOLD;
	}

	/** 조각 조각: 조각을 얻을 때 50%로 1개 더 */
	public static int fragmentBonus(ServerPlayer player, int amount) {
		if (amount > 0 && has(player.level().getServer(), Effect.FRAGMENT_BONUS) && player.getRandom().nextBoolean()) {
			return amount + 1;
		}
		return amount;
	}

	/** 스팀 세일: 상점 가격 배율 */
	public static double shopScale(MinecraftServer server) {
		return has(server, Effect.STEAM_SALE) ? 0.5 : 1;
	}

	/** 경험치 폭발: 게임 플레이 증강 경험치 배율 */
	public static double xpScale(MinecraftServer server) {
		return has(server, Effect.XP_BOOM) ? 1.5 : 1;
	}

	/** 보물 사냥 시즌: 전리품 상자 첫 발견 경험치 배율 */
	public static double treasureScale(MinecraftServer server) {
		return has(server, Effect.TREASURE_SEASON) ? 2 : 1;
	}

	/** 풍성한 선택지: 증강 후보 장 수 추가(일반·네더라이트·연금술 후보) */
	public static int extraCards(MinecraftServer server) {
		return has(server, Effect.EXTRA_CARD) ? 1 : 0;
	}

	/** 몬스터 사냥 대회: 몹 처치 경험치 배율 */
	public static double monsterScale(MinecraftServer server) {
		return has(server, Effect.MONSTER_HUNT) ? 2 : 1;
	}

}
