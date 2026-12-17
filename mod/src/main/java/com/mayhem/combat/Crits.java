package com.mayhem.combat;

import com.mayhem.augment.ModAttributes;
import com.mayhem.skill.ModSounds;
import com.mayhem.stealth.Assassin;
import com.mayhem.fx.SkillFx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * 모드 치명타(2026-12-13 결정). 바닐라 낙하 치명타와 별개로 굴리므로 둘이 겹치면 1.5 × 1.5배가 된다.
 * <ul>
 * <li>확률 {@code mayhem:crit_chance}(기본 0.1) + 무기별 보너스({@link #weaponBonus}), 배율 {@code mayhem:crit_damage}(기본 1.5). 플레이어 공격만.</li>
 * <li>대상: 근접 공격(직접 친 {@code player_attack}), 플레이어가 쏜 투사체(화살·삼지창·던진 도끼 등),
 * 일반 공격 판정 증강 피해({@link AugmentDamage}, 킬 오라·쌍검). 그 밖의 증강 피해(스킬)는 치명타가 없다.</li>
 * <li>암살자 3단계 {@code mayhem:backstab}: 등 뒤에서 근접 공격하면 확정 치명타. 처형: 체력 30% 이하 대상 확정 치명타.</li>
 * <li>화살은 {@code mayhem:bow_crit_chance}를 더한다. 약점 타격 6 {@code mayhem:crit_overflow}: 100%를 넘은 확률 10%마다 피해 +값.</li>
 * <li>연출: 대상 위치 치명타·마법 타격 파티클 + 치명타 효과음(주변 모두).</li>
 * </ul>
 */
public final class Crits {
	/** 치명타 월드 이펙트 수명(tick). 2026-12-12: 8 → 13(0.25초 더 유지). */
	public static final int CRIT_FX_TICKS = 13;
	private Crits() {
	}

	/** DamageHooks.modify에서 호출: 치명타면 배율을 곱한 피해 */
	public static float apply(LivingEntity target, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof ServerPlayer attacker) || attacker == target || !eligible(attacker, source)) {
			return amount;
		}
		// 무적 시간에 걸려 무시될 일반 타격은 굴리지 않는다(증강 피해는 무적 시간을 무시한다)
		if (AugmentDamage.current() == null && target.damageCooldownTime > 10) {
			return amount;
		}
		boolean melee = source.getDirectEntity() == attacker;
		boolean arrow = source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow
				&& !(source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.ThrownTrident);
		boolean sure = melee && Assassin.backstabs(attacker, target);
		// 처형: 체력 EXECUTE_RATIO 이하 대상에게 확정 치명타
		if (ModAttributes.value(attacker, ModAttributes.EXECUTION) > 0
				&& target.getHealth() <= target.getMaxHealth() * DamageMods.EXECUTE_RATIO) {
			sure = true;
		}
		double chance = ModAttributes.value(attacker, ModAttributes.CRIT_CHANCE) + weaponBonus(weaponOf(attacker, source))
				+ (arrow ? ModAttributes.value(attacker, ModAttributes.BOW_CRIT_CHANCE) : 0);
		// 약점 타격 6: 100%를 넘은 치명타 확률 10%마다 피해 +값
		double overflow = ModAttributes.value(attacker, ModAttributes.CRIT_OVERFLOW);
		if (overflow > 0 && chance > 1) {
			amount += (float) (Math.floor((chance - 1) * 10 + 1e-6) * overflow);
		}
		if (!sure && attacker.getRandom().nextDouble() >= chance) {
			return amount;
		}
		effects(attacker, target);
		onCrit(attacker, target, melee, source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow shot
				&& Archery.arrowEffects(shot));
		float multiplier = (float) (ModAttributes.value(attacker, ModAttributes.CRIT_DAMAGE)
				+ weaponDamage(weaponOf(attacker, source)));
		DamageCredit.noteCrit(target, multiplier);
		return amount * multiplier;
	}

	/** 기본 치명타 확률(맨손·무기가 아닌 것). 무기별 확률은 여기에 {@link #weaponBonus}를 더한다(2026-12-14). */
	public static final double BASE_CHANCE = 0.1;
	/** 쌍검 추가 타격 중: 보조 손 무기 기준으로 굴린다. */
	private static net.minecraft.world.item.ItemStack weaponOverride;

	public static void register() {
		// 기본 확률을 0.2에서 0.1로 내렸다: 저장된 예전 기본값을 새 값으로 옮긴다
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			var instance = handler.player.getAttribute(ModAttributes.CRIT_CHANCE);
			if (instance != null && Math.abs(instance.getBaseValue() - 0.2) < 1.0E-6) {
				instance.setBaseValue(BASE_CHANCE);
			}
		});
	}

	/** 무기별 치명타 확률 보너스: 철퇴·도끼 +5%, 검·활·쇠뇌 +10%, 창·삼지창 +15%, 단검 +20%, 엑스칼리버 +30%(검 10% + 고유 20%). */
	public static double weaponBonus(net.minecraft.world.item.ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return 0;
		}
		if (stack.is(com.mayhem.item.ModItems.EXCALIBUR)) {
			return 0.30;
		}
		if (stack.is(com.mayhem.item.ModItems.DAGGERS)) {
			return 0.20;
		}
		if (stack.is(net.minecraft.tags.ItemTags.SPEARS) || stack.is(net.minecraft.world.item.Items.TRIDENT)) {
			return 0.15;
		}
		if (stack.is(net.minecraft.tags.ItemTags.SWORDS) || stack.is(net.minecraft.world.item.Items.BOW)
				|| stack.is(net.minecraft.world.item.Items.CROSSBOW)) {
			return 0.10;
		}
		if (stack.is(net.minecraft.world.item.Items.MACE) || stack.is(net.minecraft.tags.ItemTags.AXES)) {
			return 0.05;
		}
		return 0;
	}

	/** 무기별 치명타 피해 배율 보너스(기본 배율 1.5에 더함): 엑스칼리버 +20%. */
	public static double weaponDamage(net.minecraft.world.item.ItemStack stack) {
		return stack != null && stack.is(com.mayhem.item.ModItems.EXCALIBUR) ? 0.20 : 0;
	}

	/** 이번 피해를 낸 무기: 화살·삼지창은 쏜 무기, 근접은 주 손. */
	public static net.minecraft.world.item.ItemStack weaponOf(ServerPlayer attacker, DamageSource source) {
		if (weaponOverride != null) {
			return weaponOverride;
		}
		if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow projectile) {
			return projectile.getWeaponItem() == null ? net.minecraft.world.item.ItemStack.EMPTY : projectile.getWeaponItem();
		}
		return attacker.getMainHandItem();
	}

	/** 쌍검: 보조 손 무기 기준으로 치명타를 굴리며 action을 실행한다. */
	static <T> T withWeapon(net.minecraft.world.item.ItemStack weapon, java.util.function.Supplier<T> action) {
		net.minecraft.world.item.ItemStack previous = weaponOverride;
		weaponOverride = weapon;
		try {
			return action.get();
		} finally {
			weaponOverride = previous;
		}
	}

	private record Pierce(ServerPlayer attacker, int tick) {
	}

	private static final java.util.Map<LivingEntity, Pierce> PIERCE = new java.util.WeakHashMap<>();

	/** 찌르기(근접 치명타·찌르는 무기: 방어력 무시 + 출혈), 톱날 화살(화살, 포세이돈이 있으면 던진 삼지창 치명타: 출혈) */
	private static void onCrit(ServerPlayer attacker, LivingEntity target, boolean melee, boolean arrow) {
		if (melee && attacker.getMainHandItem().is(STAB_WEAPONS)) {
			if (ModAttributes.value(attacker, ModAttributes.CRIT_ARMOR_PIERCE) > 0) {
				PIERCE.put(target, new Pierce(attacker, attacker.level().getServer().getTickCount()));
			}
			double seconds = ModAttributes.value(attacker, ModAttributes.CRIT_BLEED);
			if (seconds > 0) {
				Bleed.apply(target, (int) Math.round(seconds * 20), 0, attacker);
			}
		}
		if (arrow) {
			double seconds = ModAttributes.value(attacker, ModAttributes.ARROW_CRIT_BLEED);
			if (seconds > 0) {
				Bleed.apply(target, (int) Math.round(seconds * 20), 0, attacker);
			}
		}
	}

	/** LivingEntityStealthMixin: 이번 피해가 찌르기 치명타면 무시할 방어력 */
	public static double armorPierce(DamageSource source, LivingEntity target) {
		Pierce pierce = PIERCE.get(target);
		if (pierce == null || source.getEntity() != pierce.attacker()
				|| pierce.attacker().level().getServer().getTickCount() != pierce.tick()) {
			return 0;
		}
		return ModAttributes.value(pierce.attacker(), ModAttributes.CRIT_ARMOR_PIERCE);
	}

	/** 찌르기가 적용되는 무기: 검·창·삼지창·단검 */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> STAB_WEAPONS = net.minecraft.tags.TagKey.create(
			net.minecraft.core.registries.Registries.ITEM, com.mayhem.Mayhem.id("stab_weapons"));

	static boolean eligible(ServerPlayer attacker, DamageSource source) {
		AugmentDamage.Hit hit = AugmentDamage.current();
		if (hit != null) {
			return hit.normalAttack() && hit.attacker() == attacker;
		}
		if (source.getDirectEntity() == attacker) {
			return source.is(DamageTypes.PLAYER_ATTACK);
		}
		return source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof Projectile projectile
				&& projectile.getOwner() == attacker;
	}

	private static void effects(ServerPlayer attacker, LivingEntity target) {
		ServerLevel level = attacker.level();
		double y = target.getY() + target.getBbHeight() * 0.6;
		// 고유 월드 이펙트(별 불꽃·X자 베기·불똥·고리, 클라이언트 SkillFxRenderer "crit"). 크기는 대상 키에 비례
		float size = Math.clamp(target.getBbHeight() * 0.15F, 0.2F, 0.8F);
		// 연속 치명타가 겹쳐 보이지 않게 터지는 자리를 몸통 안에서 살짝씩 흔든다
		var random = attacker.getRandom();
		double spread = target.getBbWidth() * 0.35;
		Vec3 at = new Vec3(target.getX() + (random.nextDouble() - 0.5) * 2 * spread,
				y + (random.nextDouble() - 0.5) * target.getBbHeight() * 0.3,
				target.getZ() + (random.nextDouble() - 0.5) * 2 * spread);
		SkillFx.spawn(level, at, "crit", size, CRIT_FX_TICKS, null);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), ModSounds.SKILL_CRIT, SoundSource.PLAYERS,
				1F, 0.95F + attacker.getRandom().nextFloat() * 0.15F);
	}
}
