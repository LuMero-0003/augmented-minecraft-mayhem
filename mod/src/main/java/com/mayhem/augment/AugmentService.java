package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.AttributeEffect;
import com.mayhem.augment.effect.AugmentEffect;
import com.mayhem.augment.effect.RerollTicketsEffect;
import com.mayhem.game.GameState;
import com.mayhem.network.AugmentNetworking;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * 증강 추첨·리롤·선택·효과 적용. 모든 판정은 서버에서만 수행한다.
 * 명령어와 이후의 C2S 패킷 핸들러가 이 클래스를 공통으로 호출한다.
 */
public final class AugmentService {
	public static final int OFFER_SIZE = 3;

	private AugmentService() {
	}

	public enum Result {
		OK,
		NOT_RUNNING,
		NO_TOKENS,
		NO_CANDIDATES,
		NO_OFFER,
		INVALID_SLOT,
		NOT_ENOUGH_FRAGMENTS,
		NO_REROLL_TICKETS,
		UNKNOWN_ITEM,
		IN_COMBAT,
		TOKEN_CAP,
		CANNOT_REROLL,
		NOT_ENOUGH_ITEMS,
		SOLD_OUT,
		EMPTY_GRAVEYARD;

		public String translationKey() {
			return "mayhem.augment.result." + name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/**
	 * "증강이 없습니다!!!": 제시할 수 있는 증강이 하나도 없을 때만 1장 나오는 카드. 추첨·무작위 획득·묘지에 나오지 않고,
	 * 골라도 지급되지 않으며 이미 제시된 증강(seen)으로 기록하지 않는다.
	 */
	public static final Identifier NO_AUGMENT = Mayhem.id("no_augment");
	/** 보유 증강(중첩 포함)이 이 수 이상이면 폴리모프 효과가 있는 증강은 추첨·무작위 획득에서 빠진다. */
	public static final int POLYMORPH_MAX_OWNED = 10;
	/** A5: 철 등급이 이 횟수만큼 연속으로 나오면 다음은 금 이상. (임시 값) */
	public static final int PITY_STREAK = 2;

	public static PlayerAugmentData data(ServerPlayer player) {
		return player.getAttachedOrCreate(ModAttachments.PLAYER_AUGMENTS);
	}

	/** 저장과 동시에 클라이언트에 상태를 동기화한다. */
	private static void save(ServerPlayer player, PlayerAugmentData data) {
		player.setAttached(ModAttachments.PLAYER_AUGMENTS, data);
		ModAdvancements.check(player, data);
		AugmentNetworking.sync(player);
		// 보유 증강이 바뀌면 액티브 슬롯도 다시 보낸다
		com.mayhem.skill.SkillService.sync(player);
	}

	/** A4: 네더라이트 등급 선택권 지급(보스 최초 처치·네더라이트 주괴). 상한 없음. */
	public static void grantNetheriteTokens(ServerPlayer player, int count) {
		PlayerAugmentData data = data(player);
		save(player, data.withNetheriteTokens(addClamped(data.netheriteTokens(), count)));
	}

	/** 저장 후 동기화하는 범용 갱신(네더라이트 보상 처리용). */
	public static void update(ServerPlayer player, java.util.function.UnaryOperator<PlayerAugmentData> change) {
		save(player, change.apply(data(player)));
	}

	public static void grantTokens(ServerPlayer player, int count) {
		PlayerAugmentData data = data(player);
		save(player, data.withTokens(data.tokens() + count));
	}

	/** 시작 선택권(xp_rules.start_tokens): 게임 시작 때 접속자 전원, 진행 중 처음 들어온 플레이어. 상한 무시. */
	public static void grantStartTokens(ServerPlayer player) {
		int count = GameState.get(player.level().getServer()).xpRules().startTokens();
		if (count > 0) {
			grantTokens(player, count);
		}
	}

	/**
	 * 증강 경험치를 더하고, 레벨 임계값을 넘을 때마다 선택권을 1개씩 지급한다. 진행 중(RUNNING)에만 쌓인다.
	 * @return 오른 레벨 수
	 */
	/** 게임 플레이로 얻는 증강 경험치: 관리자 배율(xp_rules.multiplier_percent)을 곱해 {@link #addXp}. 명령어·상점·따라잡기는 addXp 그대로. */
	public static int earnXp(ServerPlayer player, int amount) {
		int percent = GameState.get(player.level().getServer()).xpRules().multiplierPercent();
		return addXp(player, (int) Math.round(amount * percent / 100.0
				* (1 + ModAttributes.value(player, ModAttributes.AUGMENT_XP_BONUS))
				* com.mayhem.game.StartEffects.xpScale(player.level().getServer())));
	}

	public static int addXp(ServerPlayer player, int amount) {
		MinecraftServer server = player.level().getServer();
		GameState state = GameState.get(server);
		if (amount <= 0 || !state.isPlaying()) {
			return 0;
		}
		XpRules rules = state.xpRules();
		PlayerAugmentData data = data(player);
		int xp = (int) Math.min(Integer.MAX_VALUE, (long) data.xp() + amount);
		int level = data.level();
		while (xp >= rules.totalXpForLevel(level + 1)) {
			level++;
		}
		int gained = level - data.level();
		// 선택권 보유 상한 없음(2026-12-13 결정)
		save(player, data.withXp(xp, level).withTokens(addClamped(data.tokens(), gained)));
		if (gained > 0) {
			player.sendSystemMessage(Component.translatable("mayhem.augment.level_up", level, gained), true);
			player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS,
					0.6F, 1.4F);
		}
		return gained;
	}

	/** 열린 후보가 있으면 그대로 두고, 없으면 선택권 1개를 써서 새 후보를 만든다. 대기실·게임 종료 뒤에도 할 수 있다(2026-12-15). */
	public static Result open(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		PlayerAugmentData data = data(player);
		if (data.offer().isPresent()) {
			return Result.OK;
		}
		if (data.tokens() <= 0 && data.netheriteTokens() <= 0) {
			return Result.NO_TOKENS;
		}
		if (CombatTracker.inCombat(player)) {
			return Result.IN_COMBAT;
		}
		RandomSource random = player.getRandom();
		if (data.netheriteTokens() > 0) {
			// A4: 네더라이트 선택권이 먼저 열린다. 네더라이트 후보가 다 떨어졌으면 다이아 → 금 → 철 순으로 대신 제시한다.
			int netheriteSize = OFFER_SIZE + com.mayhem.game.StartEffects.extraCards(server);
			for (AugmentTier tier : fallbackOrder(AugmentTier.NETHERITE)) {
				List<Identifier> picked = pickRandom(server, candidates(server, data, tier, Set.of()), netheriteSize, random);
				if (!picked.isEmpty()) {
					List<AugmentOffer.Slot> slots = withPerCardRerolls(server, data,
							tarot(player, data, tier, mysticUpgrade(player, data, tier, slotsFor(player, picked))));
					save(player, data.withNetheriteTokens(data.netheriteTokens() - 1).withSeen(slots.stream().map(AugmentOffer.Slot::augment).collect(java.util.stream.Collectors.toSet()))
							.withOffer(Optional.of(new AugmentOffer(tier, slots, freeRerollBonus(server, data, slots.size())))));
					noticeShortOffer(player, tier, picked.size(), netheriteSize);
					return Result.OK;
				}
			}
			return openNoAugment(player, data.withNetheriteTokens(data.netheriteTokens() - 1));
		}
		TierWeights weights = GameState.get(server).tierWeights();
		AugmentTier rolled = weights.roll(random);
		int size = OFFER_SIZE;
		if (data.nextOffer().isPresent()) {
			// 연금술: 장 수를 줄이는 대신 등급을 정한다
			rolled = data.nextOffer().get().tier();
			size = data.nextOffer().get().slots();
		} else if (com.mayhem.game.StartEffects.forcedTier(player) instanceof AugmentTier forced) {
			// 시작 효과 다이아·금 축제: 첫 N번째 일반 후보까지 등급 고정
			rolled = forced;
		} else if (rolled == AugmentTier.IRON && data.ironStreak() >= PITY_STREAK) {
			// 불운 보정: 금·다이아 가중치 비율로 다시 굴린다
			rolled = new TierWeights(0, Math.max(1, weights.gold()), weights.diamond()).roll(random);
		}
		// 시작 효과 풍성한 선택지: 후보 +1장
		size += com.mayhem.game.StartEffects.extraCards(server);
		for (AugmentTier tier : fallbackOrder(rolled)) {
			// 이 후보가 열린 뒤의 연속 철 횟수로 뽑는다(다음이 금 이상 확정이면 연금술 I 제외, drawable)
			PlayerAugmentData after = data.withIronStreak(tier == AugmentTier.IRON ? data.ironStreak() + 1 : 0);
			List<Identifier> picked = pickWithSynergyBias(server, after, candidates(server, after, tier, Set.of()), size, random);
			if (!picked.isEmpty()) {
				List<AugmentOffer.Slot> slots = withPerCardRerolls(server, after,
						tarot(player, after, tier, mysticUpgrade(player, after, tier, slotsFor(player, picked))));
				save(player, after.withTokens(data.tokens() - 1)
						.withSeen(slots.stream().map(AugmentOffer.Slot::augment).collect(java.util.stream.Collectors.toSet()))
						.withNextOffer(Optional.empty())
						.withOffer(Optional.of(new AugmentOffer(tier, slots, freeRerollBonus(server, data, slots.size())))));
				noticeShortOffer(player, tier, picked.size(), size);
				return Result.OK;
			}
		}
		return openNoAugment(player, data.withTokens(data.tokens() - 1).withNextOffer(Optional.empty()));
	}

	/** 어느 등급에도 후보가 없으면 "증강이 없습니다!!!" 카드 1장(리롤 불가)을 연다. 선택권은 소모한다. */
	private static Result openNoAugment(ServerPlayer player, PlayerAugmentData spent) {
		if (AugmentRegistry.get(player.level().getServer(), NO_AUGMENT).isEmpty()) {
			return Result.NO_CANDIDATES;
		}
		save(player, spent.withOffer(Optional.of(new AugmentOffer(AugmentTier.IRON,
				List.of(new AugmentOffer.Slot(NO_AUGMENT, false)), 0, true))));
		return Result.OK;
	}

	/**
	 * A7(제시된 증강은 다시 나오지 않음)로 그 등급 후보가 모자라 정한 장 수보다 적게 제시하면 채팅으로 알린다.
	 * 연금술처럼 장 수 자체를 줄인 경우는 size가 이미 작으므로 알리지 않는다.
	 */
	private static void noticeShortOffer(ServerPlayer player, AugmentTier tier, int shown, int size) {
		if (shown < size) {
			player.sendSystemMessage(Component.translatable("mayhem.augment.short_offer",
					Component.translatable(tier.translationKey()), shown).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
	}

	/**
	 * 에메랄드(히든) 증강 카드 1장을 제시한다(조건 달성 시 {@link EmeraldUnlocks}가 부른다).
	 * 다른 후보가 열려 있거나 진행 중이 아니거나 전투 중이면 열지 않는다. 리롤할 수 없고, 포기하면 조각을 받는다.
	 */
	public static boolean openEmerald(ServerPlayer player, Identifier augment) {
		PlayerAugmentData data = data(player);
		if (data.offer().isPresent() || CombatTracker.inCombat(player)
				|| !GameState.get(player.level().getServer()).isPlaying()) {
			return false;
		}
		save(player, data.withSeen(Set.of(augment)).withOffer(Optional.of(
				new AugmentOffer(AugmentTier.EMERALD, List.of(new AugmentOffer.Slot(augment, false))))));
		Mayhem.LOGGER.info("{} was offered emerald augment {}", player.getPlainTextName(), augment);
		return true;
	}

	/** 카드 1장을 같은 등급의 다른 증강으로 교체한다. 카드마다 1회 무료, 그 뒤로는 리롤권 1장씩. */
	public static Result reroll(ServerPlayer player, int slotIndex) {
		PlayerAugmentData data = data(player);
		if (data.offer().isEmpty()) {
			return Result.NO_OFFER;
		}
		AugmentOffer offer = data.offer().get();
		if (slotIndex < 0 || slotIndex >= offer.slots().size()) {
			return Result.INVALID_SLOT;
		}
		if (!offer.canReroll()) {
			return Result.CANNOT_REROLL;
		}
		AugmentOffer.Slot before = offer.slots().get(slotIndex);
		// 카드별 무료(기본 1회 + 점술가 추가)를 다 쓴 카드는 후보 공용 무료 리롤 → 리롤권 순으로 쓴다
		boolean useExtra = before.rerolled() && before.extraFree() > 0;
		boolean paid = before.freeUsedUp();
		boolean useBonus = paid && offer.bonusRerolls() > 0;
		boolean useTicket = paid && !useBonus;
		if (useTicket && data.rerolls() <= 0) {
			return Result.NO_REROLL_TICKETS;
		}
		Set<Identifier> exclude = new HashSet<>();
		offer.slots().forEach(slot -> exclude.add(slot.augment()));
		AugmentOffer.Slot current = offer.slots().get(slotIndex);
		List<Identifier> picked = pickRandom(player.level().getServer(),
				candidates(player.level().getServer(), data, current.tierOr(offer.tier()), exclude), 1, player.getRandom());
		if (picked.isEmpty()) {
			return Result.NO_CANDIDATES;
		}
		Identifier replacement = picked.getFirst();
		// 운명의 실(2026-12-14): 리롤권을 쓰면 reroll_refund 확률로 돌려받는다
		boolean refund = useTicket && player.getRandom().nextDouble() < ModAttributes.value(player, ModAttributes.REROLL_REFUND);
		if (refund) {
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mayhem.augment.reroll_refund"), true);
		}
		save(player, data.withRerolls(data.rerolls() - (useTicket && !refund ? 1 : 0)).withSeen(Set.of(replacement))
				.withOffer(Optional.of(offer.withSlot(slotIndex, new AugmentOffer.Slot(replacement, true, current.hidden(), current.tier(),
						current.extraFree() - (useExtra ? 1 : 0)))
						.withBonusRerolls(offer.bonusRerolls() - (useBonus ? 1 : 0)))));
		return Result.OK;
	}

	/** 후보 중 하나를 확정한다. 서버가 제시한 후보 안에서만 선택할 수 있다. */
	public static Result pick(ServerPlayer player, int slotIndex) {
		PlayerAugmentData data = data(player);
		if (data.offer().isEmpty()) {
			return Result.NO_OFFER;
		}
		AugmentOffer offer = data.offer().get();
		if (slotIndex < 0 || slotIndex >= offer.slots().size()) {
			return Result.INVALID_SLOT;
		}
		if (CombatTracker.inCombat(player)) {
			return Result.IN_COMBAT;
		}
		Identifier chosen = offer.slots().get(slotIndex).augment();
		if (chosen.equals(NO_AUGMENT)) {
			// 지급하지 않는다: 다음 선택에서도 후보가 없으면 다시 나온다
			save(player, data.withOffer(Optional.empty()));
			return Result.OK;
		}
		if (offer.slots().get(slotIndex).hidden()) {
			// 치트 2단계의 가려진 카드: 무엇을 얻었는지 무작위 획득처럼 채팅으로 알린다(2026-12-13)
			announceGain(player, chosen);
		}
		addAugment(player, data.withOffer(Optional.empty()), chosen);
		if (offer.tier() == AugmentTier.EMERALD) {
			EmeraldUnlocks.announce(player, chosen);
		}
		Mayhem.LOGGER.info("{} picked augment {}", player.getName().getString(), chosen);
		return Result.OK;
	}

	/** 증강 1중첩을 더하고 선택 시 1회 효과(리롤권)를 준 뒤 효과를 다시 계산한다. pick·디버그 지급 공용. */
	private static void addAugment(ServerPlayer player, PlayerAugmentData data, Identifier augment) {
		int tickets = AugmentRegistry.get(player.level().getServer(), augment).map(def -> def.effects().stream()
				.filter(e -> e instanceof RerollTicketsEffect).mapToInt(e -> ((RerollTicketsEffect) e).amount()).sum())
				.orElse(0);
		save(player, data.withAddedStack(augment).withSeen(Set.of(augment))
				.withRerolls(addClamped(data.rerolls(), tickets)));
		applyEffects(player);
	}

	/**
	 * G4 디버그: 특정 증강을 바로 지급한다(진행 단계·선택권·액티브 슬롯 제한 무시, 최대 중첩만 지킴).
	 * @return 지급한 중첩 수
	 */
	public static int giveAugment(ServerPlayer player, Identifier augment, int count) {
		Optional<AugmentDefinition> def = AugmentRegistry.get(player.level().getServer(), augment);
		if (def.isEmpty()) {
			return 0;
		}
		int given = 0;
		while (given < count && data(player).stacks(augment) < def.get().maxStacks()) {
			addAugment(player, data(player), augment);
			given++;
		}
		if (given > 0) {
			Mayhem.LOGGER.info("[debug] gave {} x{} to {}", augment, given, player.getPlainTextName());
		}
		return given;
	}

	/** G4 디버그: 보유 증강 중첩을 줄인다. @return 제거한 중첩 수 */
	public static int removeAugment(ServerPlayer player, Identifier augment, int count) {
		PlayerAugmentData data = data(player);
		int removed = Math.min(count, data.stacks(augment));
		if (removed > 0) {
			save(player, data.withRemovedStacks(augment, removed));
			applyEffects(player);
			Mayhem.LOGGER.info("[debug] removed {} x{} from {}", augment, removed, player.getPlainTextName());
		}
		return removed;
	}

	/**
	 * G4 디버그: 선택권 없이 지정 등급 후보를 바로 연다(기존 후보는 대체). 네더라이트도 가능.
	 * 진행 단계·전투 잠금·불운 보정은 무시하고 추첨 규칙(모드·중첩·이미 본 증강·액티브 상한)은 그대로 쓴다.
	 */
	public static Result forceOffer(ServerPlayer player, AugmentTier tier) {
		if (tier == AugmentTier.EMERALD) {
			// 에메랄드(히든)는 조건 달성으로만 제시한다(무작위 3장은 숨겨진 증강을 드러냄)
			return Result.NO_CANDIDATES;
		}
		PlayerAugmentData data = data(player);
		List<Identifier> picked = pickRandom(player.level().getServer(), candidates(player.level().getServer(), data, tier, Set.of()), OFFER_SIZE,
				player.getRandom());
		if (picked.isEmpty()) {
			return Result.NO_CANDIDATES;
		}
		List<AugmentOffer.Slot> slots = slotsFor(player, picked);
		save(player, data.withSeen(slots.stream().map(AugmentOffer.Slot::augment).collect(java.util.stream.Collectors.toSet())).withOffer(Optional.of(new AugmentOffer(tier, slots))));
		Mayhem.LOGGER.info("[debug] forced {} offer for {}: {}", tier.getSerializedName(), player.getPlainTextName(), picked);
		return Result.OK;
	}

	/** 열린 후보를 포기하고 등급에 따른 증강 조각을 받는다(선택권은 이미 사용됨). */
	public static Result forfeit(ServerPlayer player) {
		PlayerAugmentData data = data(player);
		if (data.offer().isEmpty()) {
			return Result.NO_OFFER;
		}
		AugmentOffer offer = data.offer().get();
		int gained = GameState.get(player.level().getServer()).fragmentRules().forTier(offer.tier());
		save(player, data.withOffer(Optional.empty()).withFragments(addClamped(data.fragments(), gained)));
		player.sendSystemMessage(Component.translatable("mayhem.augment.forfeited", gained), true);
		Mayhem.LOGGER.info("{} forfeited a {} offer for {} fragments", player.getName().getString(),
				offer.tier().getSerializedName(), gained);
		return Result.OK;
	}

	public static void addRerolls(ServerPlayer player, int amount) {
		PlayerAugmentData data = data(player);
		save(player, data.withRerolls(addClamped(data.rerolls(), amount)));
	}

	public static void addFragments(ServerPlayer player, int amount) {
		amount = com.mayhem.game.StartEffects.fragmentBonus(player, amount);
		PlayerAugmentData data = data(player);
		save(player, data.withFragments(addClamped(data.fragments(), amount)));
	}

	/** @return 조각이 충분해 차감했으면 true */
	public static boolean spendFragments(ServerPlayer player, int amount) {
		PlayerAugmentData data = data(player);
		if (amount < 0 || data.fragments() < amount) {
			return false;
		}
		save(player, data.withFragments(data.fragments() - amount));
		return true;
	}

	private static int addClamped(int value, int amount) {
		return (int) Math.max(0, Math.min(Integer.MAX_VALUE, (long) value + amount));
	}

	/** 보유 증강을 초기화한다(디버그용). 효과도 제거한다. 게임 번호는 유지한다. */
	public static void clear(ServerPlayer player) {
		save(player, PlayerAugmentData.fresh(data(player).gameId()));
		applyEffects(player);
	}

	/**
	 * 새 게임이면 증강·선택권·경험치·조각·리롤권을 모두 초기화한다. 시작 시 접속자 전원, 이후 접속 시 각자 호출된다.
	 * @return 초기화했으면 true
	 */
	public static boolean resetIfNewGame(ServerPlayer player) {
		int gameId = GameState.get(player.level().getServer()).gameId();
		if (data(player).gameId() == gameId) {
			return false;
		}
		boolean hadData = !data(player).equals(PlayerAugmentData.fresh(data(player).gameId()));
		com.mayhem.skill.SkillService.resetCooldowns(player);
		save(player, PlayerAugmentData.fresh(gameId));
		applyEffects(player);
		if (hadData) {
			player.sendSystemMessage(Component.translatable("mayhem.augment.new_game"));
		}
		return true;
	}

	/**
	 * A13: 진행 중인 게임에 새로 들어온 플레이어에게 다른 접속자 평균 경험치만큼 지급한다(선택권도 레벨만큼, 상한 적용).
	 * @return 지급한 경험치
	 */
	public static int catchUp(ServerPlayer player) {
		return catchUp(player, player.level().getServer().getPlayerList().getPlayers());
	}

	/** @param others 평균을 낼 접속자(자기 자신은 자동으로 뺀다) */
	public static int catchUp(ServerPlayer player, java.util.Collection<ServerPlayer> others) {
		MinecraftServer server = player.level().getServer();
		GameState state = GameState.get(server);
		if (!state.isPlaying()) {
			return 0;
		}
		int average = (int) others.stream()
				.filter(other -> other != player && data(other).gameId() == state.gameId())
				.mapToInt(other -> data(other).xp()).average().orElse(0);
		int amount = average - data(player).xp();
		if (amount <= 0) {
			return 0;
		}
		addXp(player, amount);
		player.sendSystemMessage(Component.translatable("mayhem.augment.catch_up", amount));
		Mayhem.LOGGER.info("Catch-up: gave {} augment xp to {}", amount, player.getName().getString());
		return amount;
	}

	/**
	 * 보유 증강·시너지 기준으로 속성 모디파이어를 다시 계산한다. 접속·리스폰·변경 시 호출한다.
	 * 모디파이어는 transient로 붙이고 매번 재계산하므로 데이터와 어긋나지 않는다.
	 */
	public static void applyEffects(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		PlayerAugmentData data = data(player);
		// 획득 시 1회 효과(무작위 증강 등)는 보유 목록을 바꾸므로 계산이 끝난 뒤에 실행한다
		List<Runnable> deferred = new ArrayList<>();
		PersistentEffects.begin(player);
		// 시너지를 먼저 계산한다: 종족 4단계(단점 제거·효과 강화)가 증강 효과 계산에 쓰인다
		Map<String, Integer> tagCounts = tagCounts(server, data);
		boolean battleRoyale = GameState.get(server).battleRoyale();
		AugmentRegistry.synergies(server).listElements().forEach(holder -> {
			Identifier id = holder.key().identifier();
			SynergyDefinition synergy = holder.value();
			int count = tagCounts.getOrDefault(id.getPath(), 0);
			for (int level = 0; level < synergy.levels().size(); level++) {
				int on = synergy.isActive(level, count, battleRoyale) ? 1 : 0;
				List<AugmentEffect> effects = synergy.levels().get(level).effects();
				for (int i = 0; i < effects.size(); i++) {
					applyEffect(player, effects.get(i), modifierId("synergy", id, level + "/" + i), on, 1, deferred);
				}
			}
		});
		AugmentRegistry.lookup(server).listElements().forEach(holder -> {
			Identifier id = holder.key().identifier();
			int stacks = data.stacks(id);
			double scale = com.mayhem.race.Races.boost(player, holder.value());
			List<AugmentEffect> effects = holder.value().effects();
			for (int i = 0; i < effects.size(); i++) {
				applyEffect(player, effects.get(i), modifierId("augment", id, i), stacks, scale, deferred);
			}
		});
		player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
		PersistentEffects.finish(player);
		deferred.forEach(Runnable::run);
	}

	/** 모드가 바뀌면(모드별 시너지 단계) 접속자 전원의 효과를 다시 계산한다. */
	public static void reapplyAll(MinecraftServer server) {
		server.getPlayerList().getPlayers().forEach(AugmentService::applyEffects);
	}

	/** 치트 시너지 2단계: 후보 중 가려서 보낼 카드 수(속성, 서버 전용). */
	public static final Holder<net.minecraft.world.entity.ai.attributes.Attribute> HIDDEN_CARDS =
			net.minecraft.core.Registry.registerForHolder(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE,
					Mayhem.id("hidden_cards"), new net.minecraft.world.entity.ai.attributes.RangedAttribute(
							"attribute.name.mayhem.hidden_cards", 0.0, 0.0, 3.0));

	/** 후보 칸을 만들고, 가릴 카드 수만큼 무작위 칸을 가린다. */
	private static List<AugmentOffer.Slot> slotsFor(ServerPlayer player, List<Identifier> picked) {
		AttributeInstance attr = player.getAttribute(HIDDEN_CARDS);
		int hide = Math.min(picked.size(), attr == null ? 0 : (int) Math.floor(attr.getValue()));
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < picked.size(); i++) {
			order.add(i);
		}
		RandomSource random = player.getRandom();
		for (int i = order.size() - 1; i > 0; i--) {
			java.util.Collections.swap(order, i, random.nextInt(i + 1));
		}
		Set<Integer> hidden = new HashSet<>(order.subList(0, hide));
		List<AugmentOffer.Slot> slots = new ArrayList<>();
		for (int i = 0; i < picked.size(); i++) {
			slots.add(new AugmentOffer.Slot(picked.get(i), false, hidden.contains(i)));
		}
		return slots;
	}

	/**
	 * 신비 3단계({@code mayhem:mystic_upgrade}): 철·금 후보면 무작위 카드 1장을 한 등급 위(철→금, 금→다이아) 증강으로 바꾼다.
	 * 다이아 후보는 오르지 않는다(네더라이트 없음). 위 등급 후보가 없으면 그대로. 바뀐 증강도 제시된 것(seen)으로 기록된다.
	 */
	private static List<AugmentOffer.Slot> mysticUpgrade(ServerPlayer player, PlayerAugmentData data, AugmentTier tier,
			List<AugmentOffer.Slot> slots) {
		AugmentTier upper = tier == AugmentTier.IRON ? AugmentTier.GOLD : tier == AugmentTier.GOLD ? AugmentTier.DIAMOND : null;
		if (upper == null || slots.isEmpty() || ModAttributes.value(player, ModAttributes.MYSTIC_UPGRADE) <= 0) {
			return slots;
		}
		Set<Identifier> exclude = new HashSet<>();
		slots.forEach(slot -> exclude.add(slot.augment()));
		List<Identifier> picked = pickRandom(player.level().getServer(), candidates(player.level().getServer(), data, upper, exclude), 1, player.getRandom());
		if (picked.isEmpty()) {
			return slots;
		}
		int index = player.getRandom().nextInt(slots.size());
		List<AugmentOffer.Slot> copy = new ArrayList<>(slots);
		copy.set(index, new AugmentOffer.Slot(picked.getFirst(), false, slots.get(index).hidden(), Optional.of(upper)));
		return copy;
	}

	/**
	 * 타로(2026-12-14, {@code mayhem:tarot}): 일반 후보 중 무작위 1장의 등급을 50%로 한 단계 올리거나 내린다.
	 * 철은 내릴 수 없어 올리고, 다이아는 올릴 수 없어 내린다. 바뀐 등급에 후보가 없으면 그대로.
	 */
	private static List<AugmentOffer.Slot> tarot(ServerPlayer player, PlayerAugmentData data, AugmentTier tier,
			List<AugmentOffer.Slot> slots) {
		if (slots.isEmpty() || ModAttributes.value(player, ModAttributes.TAROT) <= 0
				|| tier != AugmentTier.IRON && tier != AugmentTier.GOLD && tier != AugmentTier.DIAMOND) {
			return slots;
		}
		int index = player.getRandom().nextInt(slots.size());
		AugmentTier current = slots.get(index).tierOr(tier);
		boolean up = current == AugmentTier.IRON || current != AugmentTier.DIAMOND && player.getRandom().nextBoolean();
		AugmentTier target = up ? (current == AugmentTier.IRON ? AugmentTier.GOLD : AugmentTier.DIAMOND)
				: (current == AugmentTier.DIAMOND ? AugmentTier.GOLD : AugmentTier.IRON);
		Set<Identifier> exclude = new HashSet<>();
		slots.forEach(slot -> exclude.add(slot.augment()));
		List<Identifier> picked = pickRandom(player.level().getServer(), candidates(player.level().getServer(), data, target, exclude), 1, player.getRandom());
		if (picked.isEmpty()) {
			return slots;
		}
		List<AugmentOffer.Slot> copy = new ArrayList<>(slots);
		copy.set(index, new AugmentOffer.Slot(picked.getFirst(), false, slots.get(index).hidden(), Optional.of(target)));
		player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(up ? "mayhem.augment.tarot_up"
				: "mayhem.augment.tarot_down"), true);
		return copy;
	}

	/** 카드마다 추가 무료 리롤(점술가 per_card)을 붙인다. */
	private static List<AugmentOffer.Slot> withPerCardRerolls(MinecraftServer server, PlayerAugmentData data, List<AugmentOffer.Slot> slots) {
		int extra = 0;
		for (Map.Entry<Identifier, Integer> owned : data.owned().entrySet()) {
			extra += AugmentRegistry.get(server, owned.getKey()).map(def -> def.effects().stream()
					.filter(e -> e instanceof com.mayhem.augment.effect.FreeRerollsEffect)
					.mapToInt(e -> ((com.mayhem.augment.effect.FreeRerollsEffect) e).perCardAmount()).sum()).orElse(0)
					* owned.getValue();
		}
		if (extra <= 0) {
			return slots;
		}
		int perCard = extra;
		return slots.stream().map(slot -> slot.withExtraFree(perCard)).toList();
	}

	/** 후보 1회에 더해지는 공용 무료 리롤 수(보유 증강 중첩 × amount + 켜진 시너지 단계). */
	public static int freeRerollBonus(MinecraftServer server, PlayerAugmentData data, int slotCount) {
		boolean battleRoyale = GameState.get(server).battleRoyale();
		int total = 0;
		for (Map.Entry<Identifier, Integer> owned : data.owned().entrySet()) {
			total += AugmentRegistry.get(server, owned.getKey()).map(def -> def.effects().stream()
					.filter(e -> e instanceof com.mayhem.augment.effect.FreeRerollsEffect)
					.mapToInt(e -> ((com.mayhem.augment.effect.FreeRerollsEffect) e).total(slotCount)).sum()).orElse(0)
					* owned.getValue();
		}
		Map<String, Integer> tagCounts = tagCounts(server, data);
		for (var holder : AugmentRegistry.synergies(server).listElements().toList()) {
			SynergyDefinition synergy = holder.value();
			int count = tagCounts.getOrDefault(holder.key().identifier().getPath(), 0);
			for (int level = 0; level < synergy.levels().size(); level++) {
				if (synergy.isActive(level, count, battleRoyale)) {
					total += synergy.levels().get(level).effects().stream()
							.filter(e -> e instanceof com.mayhem.augment.effect.FreeRerollsEffect)
							.mapToInt(e -> ((com.mayhem.augment.effect.FreeRerollsEffect) e).total(slotCount)).sum();
				}
			}
		}
		return Math.min(total, 100);
	}

	/**
	 * 무작위 증강 획득: tier가 비었으면 등급 무관 균등. 보유 증강 제외, 이미 제시된 증강(seen)은 허용,
	 * 현재 모드에서 나오는 것만, 액티브 상한 유지. @return 얻은 증강
	 */
	public static List<Identifier> grantRandom(ServerPlayer player, Optional<AugmentTier> tier, int count) {
		MinecraftServer server = player.level().getServer();
		List<Identifier> gained = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			List<Identifier> pool = acquirablePool(server, data(player), tier);
			if (pool.isEmpty()) {
				break;
			}
			Identifier chosen = pool.get(player.getRandom().nextInt(pool.size()));
			gained.add(chosen);
			announceGain(player, chosen);
			addAugment(player, data(player), chosen);
		}
		Mayhem.LOGGER.info("{} gained random augments {}", player.getPlainTextName(), gained);
		return gained;
	}

	/**
	 * 폴리모프: 폴리모프 효과가 있는 증강을 뺀 보유 증강을 모두 지우고, 지운 수(중첩 포함)만큼 tier 등급 무작위 증강을 준다.
	 * 지운 증강도 다시 나올 수 있다. @return 새로 얻은 증강
	 */
	public static List<Identifier> polymorph(ServerPlayer player, AugmentTier tier) {
		MinecraftServer server = player.level().getServer();
		PlayerAugmentData data = data(player);
		Map<Identifier, Integer> kept = new java.util.LinkedHashMap<>();
		int removed = 0;
		for (Map.Entry<Identifier, Integer> owned : data.owned().entrySet()) {
			// 폴리모프 증강과 에메랄드(히든) 증강은 지우지 않는다
			boolean keep = AugmentRegistry.get(server, owned.getKey()).map(def -> def.tier() == AugmentTier.EMERALD
					|| def.effects().stream().anyMatch(e -> e instanceof com.mayhem.augment.effect.PolymorphEffect))
					.orElse(false);
			if (keep) {
				kept.put(owned.getKey(), owned.getValue());
			} else {
				removed += owned.getValue();
			}
		}
		save(player, data.withOwned(kept));
		applyEffects(player);
		player.sendSystemMessage(Component.translatable("mayhem.augment.polymorph", removed));
		Mayhem.LOGGER.info("{} polymorphed {} augments {}", player.getPlainTextName(), removed, data.owned().keySet());
		if (removed <= 0) {
			return List.of();
		}
		ModAdvancements.award(player, ModAdvancements.POLYMORPH);
		return grantRandom(player, Optional.of(tier), removed);
	}

	/**
	 * 묘지: 이번 게임에 제시됐지만 보유하지 않은 증강(에메랄드·묘지 효과 증강·다른 모드 전용 제외), 등급 → id 순.
	 */
	public static List<Identifier> graveyardPool(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		PlayerAugmentData data = data(player);
		boolean battleRoyale = GameState.get(server).battleRoyale();
		return data.seen().stream()
				.filter(id -> data.stacks(id) == 0 && !id.equals(NO_AUGMENT))
				.filter(id -> AugmentRegistry.get(server, id).map(def -> def.tier() != AugmentTier.EMERALD
						&& def.mode().allows(battleRoyale) && (!def.teamOnly() || teamGame(server))
						&& def.effects().stream().noneMatch(e -> e instanceof com.mayhem.augment.effect.GraveyardEffect))
						.orElse(false))
				.sorted(java.util.Comparator.<Identifier, Integer>comparing(id -> AugmentRegistry.get(server, id)
						.map(def -> def.tier().ordinal()).orElse(0)).thenComparing(Identifier::toString))
				.toList();
	}

	/**
	 * 묘지 부활({@link com.mayhem.augment.effect.GraveyardEffect}): choose면 묘지 전체 목록 창({@link Graveyard}),
	 * 아니면 무작위 1개. @return 얻었거나 창을 열었으면 true
	 */
	public static boolean graveyard(ServerPlayer player, com.mayhem.augment.effect.GraveyardEffect effect) {
		if (effect.choose()) {
			return Graveyard.grant(player);
		}
		List<Identifier> pool = graveyardPool(player);
		if (pool.isEmpty()) {
			player.sendSystemMessage(Component.translatable("mayhem.augment.graveyard_empty"));
			return false;
		}
		revive(player, pool.get(player.getRandom().nextInt(pool.size())));
		return true;
	}

	/** 묘지에서 증강 1개를 되살린다(알림 + 1중첩 추가). 호출 쪽이 묘지 목록에 있는지 확인한다. */
	public static void revive(ServerPlayer player, Identifier augment) {
		announceGain(player, augment);
		addAugment(player, data(player), augment);
		Mayhem.LOGGER.info("{} revived augment {} from the graveyard", player.getPlainTextName(), augment);
	}

	private static void announceGain(ServerPlayer player, Identifier augment) {
		AugmentRegistry.get(player.level().getServer(), augment).ifPresent(def -> player.sendSystemMessage(
				Component.translatable("mayhem.augment.random_gained",
						Component.translatable("augment." + augment.getNamespace() + "." + augment.getPath())
								.withStyle(style -> style.withColor(tierTextColor(def.tier()))))));
		player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.8F);
	}

	private static int tierTextColor(AugmentTier tier) {
		return switch (tier) {
			case IRON -> 0xD6DCE4;
			case GOLD -> 0xFFC83D;
			case DIAMOND -> 0x4DEBE6;
			case NETHERITE -> 0xC77DFF;
			case EMERALD -> 0x3DDC84;
		};
	}

	/** 무작위 획득 후보: 해당 등급(없으면 네더라이트를 뺀 전체), 현재 모드, 보유하지 않음. seen은 따지지 않는다. */
	private static List<Identifier> acquirablePool(MinecraftServer server, PlayerAugmentData data,
			Optional<AugmentTier> tier) {
		boolean battleRoyale = GameState.get(server).battleRoyale();
		return AugmentRegistry.lookup(server).listElements()
				// 등급을 정하지 않은 무작위 획득(증강 꾸러미)은 일반 추첨처럼 특수 등급(네더라이트)을 뺀다.
				// 에메랄드(히든)는 조건 달성으로만 얻으므로 무작위 획득에서 항상 뺀다.
				.filter(holder -> holder.value().tier() != AugmentTier.EMERALD)
				.filter(holder -> tier.map(t -> holder.value().tier() == t)
						.orElse(holder.value().tier() != AugmentTier.NETHERITE))
				.filter(holder -> holder.value().mode().allows(battleRoyale))
				.filter(holder -> data.stacks(holder.key().identifier()) == 0)
				.filter(holder -> drawable(server, data, holder))
				.map(holder -> holder.key().identifier())
				.toList();
	}

	/** 추첨·무작위 획득 공통 제외: "증강이 없습니다!!!", 보유 증강이 많을 때의 폴리모프, 불운 보정이 확정됐을 때의 금 연금술. */
	private static boolean drawable(MinecraftServer server, PlayerAugmentData data, Holder.Reference<AugmentDefinition> holder) {
		if (holder.key().identifier().equals(NO_AUGMENT)) {
			return false;
		}
		// 초반 전용: 증강 레벨(대기만성)·게임 진행 시간(초심자의 행운)
		if (holder.value().maxLevel().filter(max -> data.level() > max).isPresent()
				|| holder.value().beforeTicks() > 0 && GameState.get(server).elapsedTicks() >= holder.value().beforeTicks()) {
			return false;
		}
		if (holder.value().teamOnly() && !teamGame(server)) {
			return false;
		}
		// 연계 증강: requires의 증강을 모두 가지고 있어야 나온다
		if (holder.value().requires().stream().anyMatch(id -> data.stacks(id) == 0)) {
			return false;
		}
		// 불운 보정으로 다음 후보가 이미 금 이상이면 금을 정해 주는 연금술(연금술 I)은 손해뿐이다
		if (data.ironStreak() >= PITY_STREAK && holder.value().effects().stream().anyMatch(
				e -> e instanceof com.mayhem.augment.effect.AlchemyEffect alchemy && alchemy.tier().ordinal() <= AugmentTier.GOLD.ordinal())) {
			return false;
		}
		return data.owned().values().stream().mapToInt(Integer::intValue).sum() < POLYMORPH_MAX_OWNED
				|| holder.value().effects().stream().noneMatch(e -> e instanceof com.mayhem.augment.effect.PolymorphEffect);
	}

	private static boolean teamGame(MinecraftServer server) {
		GameState state = GameState.get(server);
		return state.battleRoyale() && state.battleRoyaleRun().teamGame();
	}

	/**
	 * 태그별 보유 증강 수(서로 다른 증강 기준, 중첩 수는 세지 않음).
	 * 켜진 시너지 단계에 synergy_bonus가 있으면(도박꾼 6단계) 1개 이상인 모든 태그에 더한다 — 가산 전 개수로 판정.
	 */
	public static Map<String, Integer> tagCounts(MinecraftServer server, PlayerAugmentData data) {
		Map<String, Integer> counts = new HashMap<>();
		for (Identifier owned : data.owned().keySet()) {
			AugmentRegistry.get(server, owned).ifPresent(def -> def.tags()
					.forEach(tag -> counts.merge(tag, 1, Integer::sum)));
		}
		boolean battleRoyale = GameState.get(server).battleRoyale();
		int bonus = 0;
		// 보유 증강 자체의 synergy_bonus(신의 가호, 2026-12-14)
		for (Identifier owned : data.owned().keySet()) {
			bonus += AugmentRegistry.get(server, owned).map(def -> def.effects().stream()
					.filter(e -> e instanceof com.mayhem.augment.effect.SynergyBonusEffect)
					.mapToInt(e -> ((com.mayhem.augment.effect.SynergyBonusEffect) e).amount()).sum()).orElse(0);
		}
		for (var holder : AugmentRegistry.synergies(server).listElements().toList()) {
			SynergyDefinition synergy = holder.value();
			int count = counts.getOrDefault(holder.key().identifier().getPath(), 0);
			for (int level = 0; level < synergy.levels().size(); level++) {
				if (synergy.isActive(level, count, battleRoyale)) {
					bonus += synergy.levels().get(level).effects().stream()
							.filter(e -> e instanceof com.mayhem.augment.effect.SynergyBonusEffect)
							.mapToInt(e -> ((com.mayhem.augment.effect.SynergyBonusEffect) e).amount()).sum();
				}
			}
		}
		if (bonus > 0) {
			int add = bonus;
			counts.replaceAll((tag, count) -> count + add);
		}
		return counts;
	}

	private static void applyEffect(ServerPlayer player, AugmentEffect effect, Identifier modifierId, int multiplier,
			double scale, List<Runnable> deferred) {
		boolean battleRoyale = GameState.get(player.level().getServer()).battleRoyale();
		switch (effect) {
			case com.mayhem.augment.effect.RandomAugmentEffect random -> {
				if (multiplier > 0 && ItemGrants.claim(player, modifierId.toString())) {
					deferred.add(() -> grantRandom(player, random.tier(), random.count()));
				}
				return;
			}
			case com.mayhem.augment.effect.AlchemyEffect alchemy -> {
				if (multiplier > 0 && ItemGrants.claim(player, modifierId.toString())) {
					deferred.add(() -> {
						save(player, data(player).withNextOffer(Optional.of(
								new PlayerAugmentData.NextOffer(alchemy.tier(), alchemy.slots()))));
						player.sendSystemMessage(Component.translatable("mayhem.augment.alchemy",
								Component.translatable(alchemy.tier().translationKey()), alchemy.slots()));
					});
				}
				return;
			}
			case com.mayhem.augment.effect.GraveyardEffect graveyard -> {
				if (multiplier > 0 && ItemGrants.claim(player, modifierId.toString())) {
					deferred.add(() -> graveyard(player, graveyard));
				}
				return;
			}
			case com.mayhem.augment.effect.OneShotEffect shot -> {
				if (multiplier > 0 && ItemGrants.claim(player, modifierId.toString())) {
					deferred.add(() -> oneShot(player, shot));
				}
				return;
			}
			case com.mayhem.augment.effect.PolymorphEffect polymorph -> {
				if (multiplier > 0 && ItemGrants.claim(player, modifierId.toString())) {
					deferred.add(() -> polymorph(player, polymorph.tier()));
				}
				return;
			}
			case com.mayhem.augment.effect.MobEffectEffect mob -> {
				// 종족 4단계 강화: 상태 효과는 한 단계 높게(예: 돌고래의 가호 II)
				com.mayhem.augment.effect.MobEffectEffect boosted = scale > 1 ? new com.mayhem.augment.effect.MobEffectEffect(
						mob.effect(), Math.min(9, mob.amplifier() + 1), mob.mode(), mob.when()) : mob;
				PersistentEffects.apply(player, boosted, multiplier > 0 && mob.mode().allows(battleRoyale));
				return;
			}
			default -> {
			}
		}
		if (effect instanceof com.mayhem.augment.effect.GrantItemEffect grant) {
			if (multiplier > 0 && grant.mode().allows(GameState.get(player.level().getServer()).battleRoyale())) {
				ItemGrants.grant(player, modifierId.toString(), grant);
			}
			return;
		}
		if (effect instanceof AttributeEffect attribute) {
			AttributeInstance instance = player.getAttribute(attribute.attribute());
			if (instance == null) {
				return;
			}
			if (multiplier > 0 && attribute.mode().allows(GameState.get(player.level().getServer()).battleRoyale())) {
				instance.addOrUpdateTransientModifier(
						new AttributeModifier(modifierId, attribute.amount() * multiplier * scale, attribute.operation()));
			} else {
				instance.removeModifier(modifierId);
			}
		}
	}

	/** 획득 시 1회 동작(effect/OneShotEffect) */
	private static void oneShot(ServerPlayer player, com.mayhem.augment.effect.OneShotEffect shot) {
		MinecraftServer server = player.level().getServer();
		switch (shot.action()) {
			case "charges" -> AugmentMarks.add(player, shot.key(), shot.amount());
			case "tokens" -> {
				boolean early = shot.earlyTicks() > 0 && GameState.get(server).elapsedTicks() < shot.earlyTicks();
				int tokens = early ? shot.earlyAmount() : shot.amount();
				update(player, d -> d.withTokens(d.tokens() + tokens));
				player.sendSystemMessage(Component.translatable("mayhem.augment.bonus_tokens", tokens));
			}
			case "mirror" -> {
				// 거울상(2026-12-13 변경): 보유 증강이 가장 많은 시너지에서 아직 없는 증강 1개(다이아 이하, 에메랄드·네더라이트 제외).
				// 그 시너지에 남은 증강이 없으면 다음으로 많은 시너지로 넘어간다.
				PlayerAugmentData owned = data(player);
				List<Identifier> pool = acquirablePool(server, owned, Optional.empty());
				List<Map.Entry<String, Integer>> ranked = new ArrayList<>(tagCounts(server, owned).entrySet());
				ranked.removeIf(e -> e.getValue() <= 0);
				java.util.Collections.shuffle(ranked, new java.util.Random(player.getRandom().nextLong()));
				ranked.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
				List<Identifier> candidates = List.of();
				for (Map.Entry<String, Integer> tag : ranked) {
					candidates = pool.stream().filter(id -> AugmentRegistry.get(server, id)
							.map(d -> d.tags().contains(tag.getKey())).orElse(false)).sorted().toList();
					if (!candidates.isEmpty()) {
						break;
					}
				}
				if (candidates.isEmpty()) {
					player.sendSystemMessage(Component.translatable("mayhem.augment.mirror_none"));
					return;
				}
				Identifier pick = candidates.get(player.getRandom().nextInt(candidates.size()));
				giveAugment(player, pick, 1);
				player.sendSystemMessage(Component.translatable("mayhem.augment.mirror", Component.translatable(
						"augment." + pick.getNamespace() + "." + pick.getPath())));
			}
			case "late_bloomer" -> AugmentMarks.set(player, "late_bloomer_start", data(player).level());
			default -> Mayhem.LOGGER.warn("Unknown one_shot action {}", shot.action());
		}
	}

	private static Identifier modifierId(String kind, Identifier source, Object suffix) {
		return Mayhem.id(kind + "/" + source.getNamespace() + "/" + source.getPath() + "/" + suffix);
	}

	/** 등급 대체 순서: 뽑힌 등급 → 낮은 등급 → 높은 등급. */
	private static List<AugmentTier> fallbackOrder(AugmentTier rolled) {
		List<AugmentTier> order = new ArrayList<>();
		order.add(rolled);
		for (int i = rolled.ordinal() - 1; i >= 0; i--) {
			order.add(AugmentTier.values()[i]);
		}
		for (AugmentTier tier : AugmentTier.values()) {
			if (tier.ordinal() > rolled.ordinal() && tier.rollable()) {
				order.add(tier);
			}
		}
		return order;
	}

	/**
	 * 후보 조건: 해당 등급, 현재 게임 모드에서 등장 가능, 최대 중첩 미만, 이번 게임에서 아직 제시되지 않음(A7).
	 * 액티브 증강 수는 제한하지 않는다(슬롯 밖은 액티브 보관함, SkillService·ActiveLoadout).
	 */
	private static List<Identifier> candidates(MinecraftServer server, PlayerAugmentData data, AugmentTier tier,
			Set<Identifier> exclude) {
		boolean battleRoyale = GameState.get(server).battleRoyale();
		return AugmentRegistry.lookup(server).listElements()
				.filter(holder -> holder.value().tier() == tier && holder.value().mode().allows(battleRoyale))
				.filter(holder -> {
					Identifier id = holder.key().identifier();
					AugmentDefinition def = holder.value();
					// A7: 이번 게임에서 한 번이라도 제시된 증강은 다시 나오지 않는다(중첩형 포함).
					// 다시 얻으려면 무작위 획득 효과 등 추첨 밖의 경로를 쓴다.
					return !exclude.contains(id) && data.stacks(id) < def.maxStacks() && !data.seen().contains(id);
				})
				.filter(holder -> drawable(server, data, holder))
				.map(Holder.Reference::key)
				.map(key -> key.identifier())
				.toList();
	}

	public static int ownedActiveCount(MinecraftServer server, PlayerAugmentData data) {
		return (int) data.owned().keySet().stream()
				.filter(id -> AugmentRegistry.get(server, id).map(AugmentDefinition::isActive).orElse(false)).count();
	}

	/** 시너지 보정(2026-12-13, 임시 값): 일반 후보의 첫 카드가 이 확률로 보유 시너지 태그의 증강 중에서 뽑힌다. */
	public static final double SYNERGY_BIAS_CHANCE = 0.3;

	/**
	 * 일반 후보 추첨. 첫 카드만 {@link #SYNERGY_BIAS_CHANCE} 확률로 "보유 증강의 시너지 태그를 가진 증강" 중에서 뽑고(없으면 보통),
	 * 나머지는 보통 추첨이다.
	 */
	private static List<Identifier> pickWithSynergyBias(MinecraftServer server, PlayerAugmentData data, List<Identifier> pool,
			int count, RandomSource random) {
		if (pool.isEmpty() || count <= 0 || random.nextDouble() >= SYNERGY_BIAS_CHANCE) {
			return pickRandom(server, pool, count, random);
		}
		Set<String> synergyTags = new HashSet<>();
		AugmentRegistry.synergies(server).listElements().forEach(h -> synergyTags.add(h.key().identifier().getPath()));
		Set<String> ownedTags = new HashSet<>();
		for (Identifier owned : data.owned().keySet()) {
			AugmentRegistry.get(server, owned).ifPresent(def -> def.tags().stream().filter(synergyTags::contains)
					.forEach(ownedTags::add));
		}
		List<Identifier> matching = pool.stream().filter(id -> AugmentRegistry.get(server, id)
				.map(def -> def.tags().stream().anyMatch(ownedTags::contains)).orElse(false)).toList();
		if (matching.isEmpty()) {
			return pickRandom(server, pool, count, random);
		}
		Identifier first = matching.get(random.nextInt(matching.size()));
		List<Identifier> rest = new ArrayList<>(pool);
		rest.remove(first);
		List<Identifier> result = new ArrayList<>();
		result.add(first);
		result.addAll(pickRandom(server, rest, count - 1, random));
		// 보정 카드가 늘 같은 자리에 있지 않게 섞는다
		java.util.Collections.swap(result, 0, random.nextInt(result.size()));
		return result;
	}

	/** 서로 다른 count개를 증강 가중치(weight, 기본 1)에 비례해 뽑는다. */
	private static List<Identifier> pickRandom(MinecraftServer server, List<Identifier> pool, int count, RandomSource random) {
		List<Identifier> copy = new ArrayList<>(pool);
		List<Identifier> result = new ArrayList<>();
		while (!copy.isEmpty() && result.size() < count) {
			double[] weights = copy.stream().mapToDouble(id -> AugmentRegistry.get(server, id).map(AugmentDefinition::weight).orElse(1.0))
					.toArray();
			double roll = random.nextDouble() * java.util.Arrays.stream(weights).sum();
			int index = 0;
			while (index < weights.length - 1 && (roll -= weights[index]) >= 0) {
				index++;
			}
			result.add(copy.remove(index));
		}
		return result;
	}
}
