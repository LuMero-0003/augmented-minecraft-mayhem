package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.skill.ModSounds;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;

/**
 * 쌍검 {@code mayhem:dual_blades}(비율): 주 손·보조 손에 모두 검/단검을 들고 근접 공격이 들어가면 {@link #DELAY} tick 뒤
 * 보조 손 무기로 한 번 더 친다: 피해 = 보조 손 무기를 주 손에 든 것처럼 계산한 공격력(무기 조건 증강·인챈트 포함)
 * × 이번 공격의 충전 비율 × 비율, 치명타 확률도 보조 손 무기 기준(2026-12-14).
 * 추가 타격은 일반 공격 판정 증강 피해({@link AugmentDamage})라 무적 시간을 무시하고 치명타가 터질 수 있다.
 * 휩쓸기로 함께 맞은 대상은 제외하고 처음 맞은 대상에게만 나간다. 추가 타격은 밀쳐내지 않는다.
 */
public final class DualBlades {
	public static final int DELAY = 4;
	/** 긴 사거리 증강·밀려남을 감안한 넉넉한 거리(같은 차원이면 사실상 항상 나간다). */
	public static final double MAX_DISTANCE = 32;

	private record Pending(LivingEntity target, float amount, int tick) {
	}

	private record Echo(ServerPlayer attacker, LivingEntity target, float amount, int at) {
	}

	/** 공격자 → 이번 tick 첫 근접 공격의 추가 타격 후보(피해가 실제로 들어가면 예약) */
	private static final Map<UUID, Pending> PENDING = ServerMemory.map();
	private static final List<Echo> ECHOES = ServerMemory.list();

	private DualBlades() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DualBlades::tick);
	}

	public static boolean wielding(ServerPlayer player) {
		return ModAttributes.value(player, ModAttributes.DUAL_BLADES) > 0 && com.mayhem.item.ModItems.isBlade(player.getMainHandItem())
				&& com.mayhem.item.ModItems.isBlade(player.getOffhandItem());
	}

	/** DamageHooks.modify(치명타 전): 직접 친 근접 공격이면 추가 타격 후보로 기억한다. */
	static void onMelee(LivingEntity target, DamageSource source, float amount) {
		if (AugmentDamage.current() != null || !(source.getEntity() instanceof ServerPlayer attacker)
				|| source.getDirectEntity() != attacker || attacker == target || !source.is(DamageTypes.PLAYER_ATTACK)
				|| !wielding(attacker)) {
			return;
		}
		int now = attacker.level().getServer().getTickCount();
		Pending previous = PENDING.get(attacker.getUUID());
		if (previous != null && previous.tick() == now) {
			return; // 같은 tick의 휩쓸기 대상
		}
		float ratio = (float) ModAttributes.value(attacker, ModAttributes.DUAL_BLADES);
		PENDING.put(attacker.getUUID(), new Pending(target, offhandDamage(attacker, target, source, amount) * ratio, now));
	}

	/**
	 * 보조 손 무기로 친 피해: 공격력에서 주 손 무기 몫(아이템 공격력·무기 조건 보너스)을 빼고 보조 손 몫을 더한 뒤 인챈트를 적용하고,
	 * 주 손 공격의 충전 비율(실제 피해 ÷ 같은 계산의 주 손 피해, 0~1.5: 바닐라 낙하 치명타 포함)을 곱한다.
	 */
	static float offhandDamage(ServerPlayer attacker, LivingEntity target, DamageSource source, float mainAmount) {
		net.minecraft.world.item.ItemStack main = attacker.getMainHandItem();
		net.minecraft.world.item.ItemStack off = attacker.getOffhandItem();
		var attack = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
		double base = attacker.getAttributeValue(attack) - itemDamage(main) - com.mayhem.augment.ScaledEffects.heldBonus(attacker, attack, main);
		ServerLevel level = attacker.level();
		float mainFull = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(level, main, target, source,
				(float) (base + itemDamage(main) + com.mayhem.augment.ScaledEffects.heldBonus(attacker, attack, main)));
		float offFull = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(level, off, target, source,
				(float) (base + itemDamage(off) + com.mayhem.augment.ScaledEffects.heldBonus(attacker, attack, off)));
		float charge = mainFull <= 0 ? 1F : Math.clamp(mainAmount / mainFull, 0F, 1.5F);
		return Math.max(0F, offFull * charge);
	}

	/** 아이템 자체 공격력(주 손 ADD_VALUE 모디파이어 합). */
	public static double itemDamage(net.minecraft.world.item.ItemStack stack) {
		double[] sum = {0};
		stack.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.equals(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)
					&& modifier.operation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE) {
				sum[0] += modifier.amount();
			}
		});
		return sum[0];
	}

	/** AFTER_DAMAGE: 후보 공격이 실제로 들어갔으면 추가 타격을 예약한다. */
	static void afterHit(ServerPlayer attacker, LivingEntity target, DamageSource source) {
		Pending pending = PENDING.get(attacker.getUUID());
		if (pending == null || pending.target() != target || AugmentDamage.current() != null) {
			return;
		}
		PENDING.remove(attacker.getUUID());
		ECHOES.add(new Echo(attacker, target, pending.amount(), pending.tick() + DELAY));
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		PENDING.values().removeIf(p -> now - p.tick() > 1);
		if (ECHOES.isEmpty()) {
			return;
		}
		List<Echo> due = new ArrayList<>();
		ECHOES.removeIf(echo -> {
			if (echo.at() <= now) {
				due.add(echo);
				return true;
			}
			return false;
		});
		for (Echo echo : due) {
			strike(echo);
		}
	}

	private static void strike(Echo echo) {
		ServerPlayer attacker = echo.attacker();
		LivingEntity target = echo.target();
		if (attacker.isRemoved() || !attacker.isAlive() || !target.isAlive() || target.level() != attacker.level()
				|| target.distanceTo(attacker) > MAX_DISTANCE || !com.mayhem.item.ModItems.isBlade(attacker.getOffhandItem())) {
			return;
		}
		ServerLevel level = attacker.level();
		attacker.swing(InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY(0.6), target.getZ(), 1, 0, 0, 0, 0);
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 6, 0.25, 0.25, 0.25, 0.1);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), ModSounds.SKILL_DUAL_BLADES, SoundSource.PLAYERS,
				0.8F, 1.4F + attacker.getRandom().nextFloat() * 0.2F);
		// 추가 타격은 밀쳐내지 않는다(2026-12-13): 맞기 전 속도로 되돌린다
		net.minecraft.world.phys.Vec3 motion = target.getDeltaMovement();
		boolean hurt = Crits.withWeapon(attacker.getOffhandItem(), () -> AugmentDamage.deal(attacker, target,
				attacker.damageSources().playerAttack(attacker), echo.amount(), true));
		target.setDeltaMovement(motion);
		if (hurt) {
			// 보조 손 검도 주 손처럼 적중마다 내구도 1(2026-12-12)
			attacker.getOffhandItem().hurtAndBreak(1, attacker, net.minecraft.world.entity.EquipmentSlot.OFFHAND);
		}
		target.needsSync = true;
	}
}
