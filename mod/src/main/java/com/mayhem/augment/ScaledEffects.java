package com.mayhem.augment;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.effect.AugmentEffect;
import com.mayhem.augment.effect.ScaledAttributeEffect;
import com.mayhem.game.GameState;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * 상태 비례 속성(scaled_attribute)을 {@link #PERIOD} tick마다 다시 계산한다(서버 전용, 저장 안 함).
 * 보유 증강(× 중첩)과 켜진 시너지 단계의 효과를 모두 본다. 배율은 1/20 단위로 맞춰 속성 동기화가 잦지 않게 한다.
 */
public final class ScaledEffects {
	public static final int PERIOD = 5;
	private static final int STEPS = 20;
	/** player → 지금 붙어 있는 모디파이어(속성, id) */
	private static final Map<UUID, Map<Identifier, Holder<Attribute>>> APPLIED = ServerMemory.map();
	/** player → (모디파이어 id → sprint 진행도 0~1) */
	private static final Map<UUID, Map<Identifier, Float>> RAMP = ServerMemory.map();
	/** 주 손 무기 조건 보너스(ADD_VALUE)의 손 비율을 뺀 값. 쌍검 보조 손 피해 계산용(2026-12-14). */
	public record HeldBonus(Holder<Attribute> attribute, com.mayhem.augment.effect.RegistryFilter filter, double amount) {
	}

	private static final Map<UUID, java.util.List<HeldBonus>> HELD = ServerMemory.map();

	private ScaledEffects() {
	}

	public static void register() {
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT
				.register((handler, server) -> forget(handler.player));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				server.getPlayerList().getPlayers().forEach(ScaledEffects::update);
			}
		});
	}

	public static void update(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		PlayerAugmentData data = AugmentService.data(player);
		boolean battleRoyale = GameState.get(server).battleRoyale();
		Map<Identifier, Holder<Attribute>> previous = APPLIED.getOrDefault(player.getUUID(), Map.of());
		Map<Identifier, Holder<Attribute>> now = new HashMap<>();
		Set<Identifier> rampSeen = new HashSet<>();
		HELD.remove(player.getUUID());
		float healthBefore = player.getHealth();

		for (Identifier id : data.owned().keySet()) {
			AugmentDefinition def = AugmentRegistry.get(server, id).orElse(null);
			if (def != null) {
				apply(player, def.effects(), "augment/" + id.getNamespace() + "/" + id.getPath(), data.stacks(id),
						com.mayhem.race.Races.boost(player, def), battleRoyale, now, rampSeen);
			}
		}
		Map<String, Integer> tagCounts = AugmentService.tagCounts(server, data);
		AugmentRegistry.synergies(server).listElements().forEach(holder -> {
			Identifier id = holder.key().identifier();
			SynergyDefinition synergy = holder.value();
			int count = tagCounts.getOrDefault(id.getPath(), 0);
			for (int level = 0; level < synergy.levels().size(); level++) {
				if (synergy.isActive(level, count, battleRoyale)) {
					apply(player, synergy.levels().get(level).effects(),
							"synergy/" + id.getNamespace() + "/" + id.getPath() + "/" + level, 1, 1, battleRoyale, now, rampSeen);
				}
			}
		});
		// 더 이상 해당하지 않는 모디파이어 제거
		previous.forEach((modifierId, attribute) -> {
			if (!now.containsKey(modifierId)) {
				AttributeInstance instance = player.getAttribute(attribute);
				if (instance != null) {
					instance.removeModifier(modifierId);
				}
			}
		});
		if (now.isEmpty()) {
			APPLIED.remove(player.getUUID());
		} else {
			APPLIED.put(player.getUUID(), now);
		}
		Map<Identifier, Float> ramp = RAMP.get(player.getUUID());
		if (ramp != null) {
			ramp.keySet().retainAll(rampSeen);
		}
		if (player.getHealth() > player.getMaxHealth() || healthBefore > player.getMaxHealth()) {
			player.setHealth(Math.min(healthBefore, player.getMaxHealth()));
		}
	}

	private static void apply(ServerPlayer player, List<AugmentEffect> effects, String prefix, int multiplier,
			double scale, boolean battleRoyale, Map<Identifier, Holder<Attribute>> now, Set<Identifier> rampSeen) {
		for (int i = 0; i < effects.size(); i++) {
			if (!(effects.get(i) instanceof ScaledAttributeEffect effect) || !effect.mode().allows(battleRoyale)) {
				continue;
			}
			AttributeInstance instance = player.getAttribute(effect.attribute());
			if (instance == null) {
				continue;
			}
			Identifier modifierId = Mayhem.id("scaled/" + prefix + "/" + i);
			float factor = Math.round(factor(player, effect, modifierId, rampSeen) * STEPS) / (float) STEPS;
			if (factor <= 0) {
				instance.removeModifier(modifierId);
				continue;
			}
			double value = effect.amount() * factor * multiplier * scale;
			if (effect.held().isPresent() && effect.hand() == ScaledAttributeEffect.Hand.MAIN_HAND
					&& effect.operation() == AttributeModifier.Operation.ADD_VALUE) {
				double full = effect.held().get().matches(player.getMainHandItem()) ? value : value / DAGGER_SWORD_SCALE;
				HELD.computeIfAbsent(player.getUUID(), k -> new java.util.ArrayList<>())
						.add(new HeldBonus(effect.attribute(), effect.held().get(), full));
			}
			AttributeModifier current = instance.getModifier(modifierId);
			if (current == null || current.amount() != value) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(modifierId, value, effect.operation()));
			}
			now.put(modifierId, effect.attribute());
		}
	}

	/** 무기 조건 보너스를 stack을 주 손에 든 것처럼 다시 계산한 값(주 손 보너스는 빼고 쓴다). */
	public static double heldBonus(ServerPlayer player, Holder<Attribute> attribute, net.minecraft.world.item.ItemStack stack) {
		double total = 0;
		for (HeldBonus bonus : HELD.getOrDefault(player.getUUID(), java.util.List.of())) {
			if (!bonus.attribute().equals(attribute) || stack.isEmpty()) {
				continue;
			}
			if (bonus.filter().matches(stack)) {
				total += bonus.amount();
			} else if (stack.is(com.mayhem.item.ModItems.DAGGERS) && bonus.filter().matches(swordProbe())) {
				total += bonus.amount() * DAGGER_SWORD_SCALE;
			}
		}
		return total;
	}

	/** 검 전용 보너스를 단검에 줄 때의 비율(2026-12-13 메모: 검 공격력 +1 = 단검 +0.5) */
	public static final float DAGGER_SWORD_SCALE = 0.5F;
	/** 검 조건인지 보는 표본(컴포넌트가 묶인 뒤 처음 쓸 때 만든다: 초기화 중 ItemStack 생성은 실패) */
	private static net.minecraft.world.item.ItemStack swordProbe;

	private static net.minecraft.world.item.ItemStack swordProbe() {
		if (swordProbe == null) {
			swordProbe = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
		}
		return swordProbe;
	}

	static float factor(ServerPlayer player, ScaledAttributeEffect effect, Identifier modifierId, Set<Identifier> rampSeen) {
		float heldScale = 1F;
		if (effect.held().isPresent()) {
			net.minecraft.world.item.ItemStack stack = effect.hand() == ScaledAttributeEffect.Hand.OFF_HAND
					? player.getOffhandItem() : player.getMainHandItem();
			if (stack.isEmpty()) {
				return 0;
			}
			if (!effect.held().get().matches(stack)) {
				// 단검은 검 조건 보너스를 절반만 받는다
				if (stack.is(com.mayhem.item.ModItems.DAGGERS) && effect.held().get().matches(swordProbe())) {
					heldScale = DAGGER_SWORD_SCALE;
				} else {
					return 0;
				}
			}
		}
		return heldScale * baseFactor(player, effect, modifierId, rampSeen);
	}

	private static float baseFactor(ServerPlayer player, ScaledAttributeEffect effect, Identifier modifierId, Set<Identifier> rampSeen) {
		if (effect.drawback() && !ModAttributes.drawback(player)) {
			return 0;
		}
		Conditions.When condition = effect.source().condition();
		if (condition != null) {
			return condition.test(player) ? 1 : 0;
		}
		float healthRatio = player.getMaxHealth() <= 0 ? 1 : player.getHealth() / player.getMaxHealth();
		return switch (effect.source()) {
			case MISSING_HEALTH -> Math.clamp(1 - healthRatio, 0F, 1F);
			case HEALTH_BELOW -> healthRatio < effect.threshold() ? 1 : 0;
			case SCALE -> (float) Math.max(0, player.getAttributeValue(Attributes.SCALE) - 1);
			case COMBAT -> CombatTracker.ticksSince(player) <= effect.seconds() * 20 ? 1 : 0;
			case RAMPAGE -> BuffTimers.ticksSince(player, "rampage") <= effect.seconds() * 20 ? 1 : 0;
			case SHRINK -> BuffTimers.ticksSince(player, "shrink") <= effect.seconds() * 20 ? 1 : 0;
			case TELEPORTED -> BuffTimers.ticksSince(player, "teleport") <= effect.seconds() * 20 ? 1 : 0;
			case RESPAWNED -> BuffTimers.ticksSince(player, "respawn") <= effect.seconds() * 20 ? 1 : 0;
			case LAST_STAND -> BuffTimers.ticksSince(player, "last_stand") <= effect.seconds() * 20 ? 1 : 0;
			case ALWAYS, OUT_OF_COMBAT, NIGHT, DAY, DARK, NIGHT_OR_DARK, ALONE, DRAWBACK, IN_WATER, OUT_OF_WATER, NEAR_LEAVES, MORNING, LOW_HEALTH, SOLO, ON_SOIL, OUTSIDE_BORDER -> 0;
			case SPRINT -> {
				rampSeen.add(modifierId);
				Map<Identifier, Float> ramp = RAMP.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
				float step = PERIOD / (effect.seconds() * 20);
				float value = ramp.getOrDefault(modifierId, 0F) + (player.isSprinting() ? step : -step);
				value = Math.clamp(value, 0F, 1F);
				ramp.put(modifierId, value);
				yield value;
			}
		};
	}

	/** 접속 종료 시 메모리 정리(모디파이어는 transient라 저장되지 않는다). */
	public static void forget(ServerPlayer player) {
		APPLIED.remove(player.getUUID());
		RAMP.remove(player.getUUID());
		HELD.remove(player.getUUID());
	}
}
