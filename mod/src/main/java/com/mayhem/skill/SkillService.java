package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentDefinition;
import com.mayhem.augment.AugmentRegistry;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.effect.ActiveEffect;
import com.mayhem.augment.effect.AugmentEffect;
import com.mayhem.augment.effect.TriggerEffect;
import com.mayhem.game.GameState;
import com.mayhem.network.ActiveStatePayload;
import com.mayhem.network.UseActivePayload;
import com.mayhem.network.VisualCuePayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * 증강 스킬 실행(서버 권위). 조건형 패시브(trigger)는 이벤트에서, 액티브(active)는 C2S 요청에서 발동한다.
 * 쿨다운은 서버 tick 기준이며 저장하지 않는다(재접속·재시작 시 초기화).
 */
public final class SkillService {
	/** 액티브 슬롯(키) 수. 보유 액티브 수에는 제한이 없다(나머지는 보관함, ActiveLoadout). */
	public static final int MAX_ACTIVE_SLOTS = 4;
	/** player → (키 → 사용 가능해지는 서버 tick). 키: 액티브 "증강id", 트리거 "증강id#순번" */
	private static final Map<UUID, Map<String, Integer>> READY_AT = ServerMemory.map();
	/** 스킬이 낸 피해로 다시 트리거가 발동하는 연쇄를 막는다. */
	private static boolean running;
	/** 스킬 피해로 발동하는 중: {@link #CHAIN_SAFE} 스킬만 */
	private static boolean chainSafeOnly;
	/** 스킬 피해로도 발동해도 되는 스킬(피해를 주지 않아 연쇄가 없다) */
	private static final java.util.Set<String> CHAIN_SAFE = java.util.Set.of("lifesteal");

	private SkillService() {
	}

	public static void register() {
		ModSounds.init();
		PayloadTypeRegistry.clientboundPlay().register(ActiveStatePayload.TYPE, ActiveStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(VisualCuePayload.TYPE, VisualCuePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(UseActivePayload.TYPE, UseActivePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(UseActivePayload.TYPE,
				(payload, context) -> useActive(context.player(), payload.slot()));
		PayloadTypeRegistry.serverboundPlay().register(com.mayhem.network.ActiveLoadoutPayload.TYPE,
				com.mayhem.network.ActiveLoadoutPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.mayhem.network.ActiveLoadoutPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (payload.slot() == com.mayhem.network.ActiveLoadoutPayload.REFRESH) {
				sync(player);
				return;
			}
			ActiveLoadout.Result result = ActiveLoadout.move(player, payload.augment(), payload.slot());
			if (result != ActiveLoadout.Result.OK) {
				Mayhem.LOGGER.debug("Rejected active loadout change from {}: {}", player.getPlainTextName(), result);
				player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
						"mayhem.active.loadout." + result.name().toLowerCase(java.util.Locale.ROOT)), true);
				sync(player);
			}
		});
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player) {
				fire(player, TriggerEffect.Event.KILL, killed, 0);
			}
		});
		FallGuard.register();
		Targeting.register();
		GroundSlam.register(Skills::shockwaveSlam);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0) {
				return;
			}
			if (running) {
				// 스킬 피해: 연쇄를 막되, 피해를 주지 않아 연쇄가 생기지 않는 스킬(흡혈)만 적용한다
				if (source.getEntity() instanceof ServerPlayer attacker && attacker != entity) {
					chainSafeOnly = true;
					try {
						fire(attacker, TriggerEffect.Event.HIT, null,
								new Skill.Context(attacker, 1, entity, damageTaken, source, null, null));
					} finally {
						chainSafeOnly = false;
					}
				}
				// 맞은 쪽의 낮은 체력 조건은 스킬 피해에도 발동한다(시간 감속·재정비·먹물: 피해를 주지 않아 연쇄가 생기지 않음)
				if (entity instanceof ServerPlayer victim && victim.isAlive()) {
					LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
					fire(victim, TriggerEffect.Event.LOW_HEALTH, null,
							new Skill.Context(victim, 1, attacker, damageTaken, source, null, null));
				}
				return;
			}
			if (source.getEntity() instanceof ServerPlayer attacker && attacker != entity) {
				fire(attacker, TriggerEffect.Event.HIT, null, new Skill.Context(attacker, 1, entity, damageTaken, source, null, null));
			}
			if (entity instanceof ServerPlayer victim && victim.isAlive()) {
				LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
				Skill.Context context = new Skill.Context(victim, 1, attacker, damageTaken, source, null, null);
				fire(victim, TriggerEffect.Event.HURT, null, context);
				fire(victim, TriggerEffect.Event.LOW_HEALTH, null, context);
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (player instanceof ServerPlayer serverPlayer) {
				fire(serverPlayer, TriggerEffect.Event.MINE, state, new Skill.Context(serverPlayer, 1, null, 0, null, pos, null));
			}
		});
	}

	/** 무기로 친 근접 공격(일반 공격으로 치는 증강 피해 포함)인가. 스킬 피해는 아니다. */
	public static boolean isMeleeHit(DamageSource source) {
		if (!source.is(DamageTypes.PLAYER_ATTACK) && !source.is(DamageTypes.MACE_SMASH) && !source.is(DamageTypes.SPEAR)) {
			return false;
		}
		com.mayhem.combat.AugmentDamage.Hit hit = com.mayhem.combat.AugmentDamage.current();
		return hit != null ? hit.normalAttack() : !running;
	}

	private static boolean active(ServerPlayer player) {
		return GameState.get(player.level().getServer()).allowsSkills() && !player.isSpectator()
				&& player.isAlive();
	}

	private static int now(ServerPlayer player) {
		return player.level().getServer().getTickCount();
	}

	private static Map<String, Integer> cooldowns(ServerPlayer player) {
		return READY_AT.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
	}

	/** 보유 증강의 조건형 패시브를 사건에 맞춰 발동한다. */
	public static void fire(ServerPlayer player, TriggerEffect.Event event, @Nullable LivingEntity target, float amount) {
		fire(player, event, null, new Skill.Context(player, 1, target, amount));
	}

	/**
	 * @param block MINE 사건의 블록(blocks 조건 확인용). 다른 사건은 null
	 * @param base  사건 정보(power·item은 트리거마다 바꿔 넣는다)
	 */
	public static void fire(ServerPlayer player, TriggerEffect.Event event, @Nullable BlockState block,
			Skill.Context base) {
		if (!active(player)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		boolean battleRoyale = GameState.get(server).battleRoyale();
		var data = AugmentService.data(player);
		for (Identifier id : List.copyOf(data.owned().keySet())) {
			AugmentDefinition definition = AugmentRegistry.get(server, id).orElse(null);
			if (definition != null) {
				fireEffects(player, event, block, base, definition.effects(), id.toString(), battleRoyale,
						(float) com.mayhem.race.Races.boost(player, definition));
			}
		}
		// 켜진 시너지 단계의 조건형 효과(예: 광부 6 — 광석 채굴 시 다이아몬드)
		Map<String, Integer> tagCounts = AugmentService.tagCounts(server, data);
		AugmentRegistry.synergies(server).listElements().forEach(holder -> {
			var synergy = holder.value();
			int count = tagCounts.getOrDefault(holder.key().identifier().getPath(), 0);
			for (int level = 0; level < synergy.levels().size(); level++) {
				if (synergy.isActive(level, count, battleRoyale)) {
					fireEffects(player, event, block, base, synergy.levels().get(level).effects(),
							"synergy/" + holder.key().identifier() + "/" + level, battleRoyale, 1F);
				}
			}
		});
	}

	private static void fireEffects(ServerPlayer player, TriggerEffect.Event event, @Nullable BlockState block,
			Skill.Context base, List<AugmentEffect> effects, String keyPrefix, boolean battleRoyale, float scale) {
		for (int i = 0; i < effects.size(); i++) {
			if (!(effects.get(i) instanceof TriggerEffect trigger) || trigger.event() != event
					|| !trigger.mode().allows(battleRoyale)) {
				continue;
			}
			if (chainSafeOnly && !CHAIN_SAFE.contains(trigger.skill())) {
				continue;
			}
			if (event == TriggerEffect.Event.LOW_HEALTH
					&& player.getHealth() > player.getMaxHealth() * trigger.threshold()) {
				continue;
			}
			if (trigger.blocks().isPresent() && (block == null || !trigger.blocks().get().matches(block))) {
				continue;
			}
			if (trigger.held().isPresent() && !trigger.held().get().matches(player.getMainHandItem())) {
				continue;
			}
			String key = keyPrefix + "#" + i;
			if (cooldowns(player).getOrDefault(key, 0) > now(player)
					|| player.getRandom().nextFloat() >= trigger.chance()) {
				continue;
			}
			Skill.Context context = new Skill.Context(player, trigger.power() * scale, base.target(), base.amount(),
					base.source(), base.pos(), trigger.item().orElse(null));
			if (run(trigger.skill(), context) && trigger.cooldown() > 0) {
				cooldowns(player).put(key, now(player) + trigger.cooldown());
			}
		}
	}

	/** 스킬·증강 효과 실행 중인지(연쇄 방지 확인용) */
	public static boolean isRunning() {
		return running;
	}

	/** 스킬처럼 다른 트리거 연쇄 없이 실행한다(킬 오라 등 주기 효과). */
	public static void runGuarded(Runnable action) {
		boolean previous = running;
		running = true;
		try {
			action.run();
		} finally {
			running = previous;
		}
	}

	private static boolean run(String skillId, Skill.Context context) {
		Skill skill = Skills.get(skillId);
		if (skill == null) {
			Mayhem.LOGGER.warn("Unknown skill '{}'", skillId);
			return false;
		}
		boolean previous = running;
		running = true;
		try {
			return skill.run(context);
		} finally {
			running = previous;
		}
	}

	/** 장착된 액티브(빈 칸 제외, 칸 순서). 칸 위치가 필요하면 {@link #loadout}. */
	public static List<Map.Entry<Identifier, ActiveEffect>> activeSlots(ServerPlayer player) {
		List<Map.Entry<Identifier, ActiveEffect>> slots = new ArrayList<>();
		for (Map.Entry<Identifier, ActiveEffect> entry : loadout(player)) {
			if (entry != null) {
				slots.add(entry);
			}
		}
		return slots;
	}

	/** 액티브 슬롯 3칸(빈 칸 null). 배치는 ActiveLoadout(보관함)이 정한다. */
	public static List<Map.@Nullable Entry<Identifier, ActiveEffect>> loadout(ServerPlayer player) {
		List<Map.@Nullable Entry<Identifier, ActiveEffect>> slots = new ArrayList<>();
		for (Identifier id : ActiveLoadout.slots(player)) {
			slots.add(id == null ? null : activeEffect(player.level().getServer(), id).map(e -> Map.entry(id, e)).orElse(null));
		}
		return slots;
	}

	private static java.util.Optional<ActiveEffect> activeEffect(MinecraftServer server, Identifier id) {
		return AugmentRegistry.get(server, id).flatMap(def -> def.effects().stream()
				.filter(e -> e instanceof ActiveEffect).map(e -> (ActiveEffect) e).findFirst());
	}

	/** 그 액티브 증강이 쿨다운 중인가 */
	public static boolean onCooldown(ServerPlayer player, Identifier augment) {
		return cooldowns(player).getOrDefault(augment.toString(), 0) > now(player);
	}

	public enum Result {
		OK, NOT_RUNNING, NO_SLOT, COOLDOWN, NO_EFFECT
	}

	/** C2S 처리: 검증 실패는 조용히 무시하고 로그만 남긴다(클라이언트가 쿨다운을 미리 표시한다). */
	public static Result useActive(ServerPlayer player, int slot) {
		if (!active(player)) {
			return Result.NOT_RUNNING;
		}
		List<Map.@Nullable Entry<Identifier, ActiveEffect>> slots = loadout(player);
		if (slot < 0 || slot >= slots.size() || slots.get(slot) == null) {
			Mayhem.LOGGER.debug("{} used invalid active slot {}", player.getName().getString(), slot);
			return Result.NO_SLOT;
		}
		Identifier id = slots.get(slot).getKey();
		ActiveEffect effect = slots.get(slot).getValue();
		if (cooldowns(player).getOrDefault(id.toString(), 0) > now(player)) {
			return Result.COOLDOWN;
		}
		// 얼음 껍질·위상 이동 중에는 다른 스킬도 쓸 수 없다
		if (DefenseSkills.locked(player)) {
			return Result.NO_EFFECT;
		}
		float scale = AugmentRegistry.get(player.level().getServer(), id)
				.map(def -> (float) com.mayhem.race.Races.boost(player, def)).orElse(1F);
		if (Targeting.targeted(effect.skill())) {
			// 지점 지정 스킬: 조준을 시작(다시 누르면 취소)하고, 좌클릭 확정 때 runTargeted가 시전·쿨다운
			Targeting.toggle(player, id, effect, scale);
			return Result.OK;
		}
		if (!run(effect.skill(), new Skill.Context(player, effect.power() * scale, null, 0))) {
			return Result.NO_EFFECT;
		}
		startCooldown(player, id, effect.cooldown());
		sync(player);
		return Result.OK;
	}

	/** 지점 지정 스킬 확정(skill/Targeting): 아직 장착 중이고 쿨다운이 아니면 pos에 시전한다. */
	static boolean runTargeted(ServerPlayer player, Identifier id, ActiveEffect effect, float scale,
			net.minecraft.core.BlockPos pos) {
		if (!active(player) || activeSlots(player).stream().noneMatch(e -> e.getKey().equals(id))
				|| cooldowns(player).getOrDefault(id.toString(), 0) > now(player)) {
			return false;
		}
		if (!run(effect.skill(), new Skill.Context(player, effect.power() * scale, null, 0, null, pos, null))) {
			return false;
		}
		startCooldown(player, id, effect.cooldown());
		sync(player);
		return true;
	}

	/** 액티브 쿨다운: 시간술사 2·모래시계·무한의 건틀릿 {@code cooldown_reduction}만큼 줄인다(최대 {@link #MAX_COOLDOWN_CUT}). */
	public static int cooldownTicks(ServerPlayer player, int base) {
		double cut = Math.min(MAX_COOLDOWN_CUT, com.mayhem.augment.ModAttributes.value(player,
				com.mayhem.augment.ModAttributes.COOLDOWN_REDUCTION));
		return (int) Math.round(base * (1 - cut));
	}

	public static final double MAX_COOLDOWN_CUT = 0.75;

	/** 시간술사 4 {@code cooldown_reset_chance}: 확률로 쿨다운이 걸리지 않는다. */
	private static void startCooldown(ServerPlayer player, Identifier id, int base) {
		if (base > 0 && player.getRandom().nextDouble() < com.mayhem.augment.ModAttributes.value(player,
				com.mayhem.augment.ModAttributes.COOLDOWN_RESET_CHANCE)) {
			player.level().sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1,
					player.getZ(), 20, 0.4, 0.6, 0.4, 0.05);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_TIME_END,
					net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.6F);
			player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mayhem.chronomancer.reset"), true);
			return;
		}
		cooldowns(player).put(id.toString(), now(player) + cooldownTicks(player, base));
	}

	/** 시간 도둑: 보유 액티브의 남은 쿨다운을 ticks만큼 줄인다. */
	public static void reduceActiveCooldowns(ServerPlayer player, int ticks) {
		Map<String, Integer> map = cooldowns(player);
		int now = now(player);
		boolean changed = false;
		for (Identifier id : ActiveLoadout.ownedActives(player)) {
			Integer at = map.get(id.toString());
			if (at != null && at > now) {
				map.put(id.toString(), at - ticks);
				changed = true;
			}
		}
		if (changed) {
			sync(player);
		}
	}

	/** 쿨다운 초기화(새 게임·디버그). */
	public static void resetCooldowns(ServerPlayer player) {
		READY_AT.remove(player.getUUID());
		// 대기실에서도 쓸 수 있어(2026-12-16) 긴 재사용 대기가 새 게임에 남지 않게 같이 지운다
		Voidwalker.clear(player.getUUID());
		com.mayhem.combat.Phoenix.reset(player);
		com.mayhem.combat.Survivor.resetCooldowns(player);
		com.mayhem.combat.Guards.reset(player);
		DefenseSkills.reset(player);
		com.mayhem.combat.Crusher.resetCooldowns(player);
		com.mayhem.pet.Companions.resetRespawn(player);
		sync(player);
	}

	public static ActiveStatePayload view(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		List<ActiveStatePayload.Slot> slots = new ArrayList<>();
		for (Map.Entry<Identifier, ActiveEffect> entry : loadout(player)) {
			slots.add(entry == null ? ActiveStatePayload.Slot.EMPTY : slotView(player, server, entry.getKey(), entry.getValue()));
		}
		List<ActiveStatePayload.Slot> storage = new ArrayList<>();
		for (Identifier id : ActiveLoadout.storage(player)) {
			activeEffect(server, id).ifPresent(effect -> storage.add(slotView(player, server, id, effect)));
		}
		return new ActiveStatePayload(slots, storage, com.mayhem.augment.CombatTracker.inCombat(player));
	}

	private static ActiveStatePayload.Slot slotView(ServerPlayer player, MinecraftServer server, Identifier id,
			ActiveEffect effect) {
		int remaining = Math.max(0, cooldowns(player).getOrDefault(id.toString(), 0) - now(player));
		ItemStack icon = com.mayhem.augment.AugmentIcons.stack(AugmentRegistry.get(server, id).flatMap(AugmentDefinition::icon));
		return new ActiveStatePayload.Slot(id, icon, cooldownTicks(player, effect.cooldown()), remaining);
	}

	public static void sync(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, ActiveStatePayload.TYPE)) {
			ServerPlayNetworking.send(player, view(player));
		}
	}
}
