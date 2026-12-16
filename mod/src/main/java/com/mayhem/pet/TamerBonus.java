package com.mayhem.pet;

import com.mayhem.Mayhem;
import com.mayhem.combat.AugmentDamage;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;

/**
 * 조련사 시너지: 주인 속성 {@code mayhem:pet_health}(최대 체력 배율 +)·{@code mayhem:pet_damage}(공격력 배율 +)를
 * 주인이 접속 중일 때 그 플레이어의 길들인 동물(늑대·고양이·앵무새·말 등 바닐라 소유 개체)과 소환수에 transient 모디파이어로 건다.
 * {@link #PERIOD} tick마다 플레이어 {@link #RANGE}칸 안의 개체만 다시 계산한다.
 */
public final class TamerBonus {
	public static final int PERIOD = 20;
	public static final double RANGE = 64;
	public static final Holder<Attribute> HEALTH = attribute("pet_health");
	public static final Holder<Attribute> DAMAGE = attribute("pet_damage");
	/** 조련사 1단계: 길들인 동물끼리 싸우지 않음(어느 한쪽 주인에게 있으면) */
	public static final Holder<Attribute> PEACE = attribute("pet_peace");
	/** 주몽: 길들인 말의 이동 속도·점프력을 바닐라 최대치로 */
	public static final double HORSE_MAX_SPEED = 0.3375;
	public static final double HORSE_MAX_JUMP = 1.0;
	private static final Identifier MODIFIER = Mayhem.id("tamer");

	private TamerBonus() {
	}

	private static Holder<Attribute> attribute(String name) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, 5.0));
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !ownSkillHit(entity, source));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == entity
					|| attacker.level().getServer() == null || !peaceful(attacker.level().getServer(), attacker, entity)) {
				return true;
			}
			if (attacker instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == entity) {
				mob.setTarget(null);
			}
			return false;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PERIOD == 0) {
				update(server);
			}
		});
		// 소환수·길들인 동물이 처치하면 주인이 처치한 것으로(2026-12-12): 처치 이벤트를 주인을 처치자로 한 번 더 보낸다.
		// 증강 경험치·조각, 처치 트리거, 클리어 조건, 결과 통계가 모두 이 이벤트를 쓴다.
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof LivingEntity pet && !(killer instanceof Player)) {
				ServerPlayer owner = creditedPlayer(level.getServer(), pet);
				if (owner != null && owner != killed) {
					ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.invoker().afterKilledOtherEntity(level, owner, killed, source);
				}
			}
		});
	}

	/** 처치·피해를 귀속할 플레이어: 플레이어면 그대로, 소환수·길들인 동물이면 접속 중인 주인. 없으면 null. */
	public static ServerPlayer creditedPlayer(MinecraftServer server, Entity entity) {
		if (entity instanceof ServerPlayer player) {
			return player;
		}
		if (!(entity instanceof LivingEntity living) || entity instanceof Player) {
			return null;
		}
		UUID ownerId = owner(living);
		return ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
	}

	static void update(MinecraftServer server) {
		Set<UUID> done = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class,
					player.getBoundingBox().inflate(RANGE), e -> !(e instanceof Player))) {
				if (done.add(entity.getUUID())) {
					apply(server, entity);
					regenerate(server, entity);
				}
			}
		}
	}

	/**
	 * 주인의 증강·스킬이 자기 소환수·길들인 동물을 맞히면 true(피해 없음, 2026-12-12): 증강 피해({@link AugmentDamage}),
	 * 주인이 쏜 투사체·던진 도끼 등 간접 피해, 주인이 일으킨 폭발. 주인이 손으로 직접 때리는 근접 공격은 바닐라대로 둔다.
	 * 주인이 일으킨 번개는 EntityThunderMixin이 막는다.
	 */
	public static boolean ownSkillHit(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
		if (entity instanceof Player) {
			return false;
		}
		UUID ownerId = owner(entity);
		if (ownerId == null) {
			return false;
		}
		AugmentDamage.Hit augment = AugmentDamage.current();
		if (augment != null) {
			return augment.attacker().getUUID().equals(ownerId);
		}
		if (!(source.getEntity() instanceof Player player) || !player.getUUID().equals(ownerId)) {
			return false;
		}
		return source.getDirectEntity() != player || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION);
	}

	public static UUID owner(LivingEntity entity) {
		Companion companion = Companion.of(entity);
		if (companion != null) {
			return companion.kind().equals("admin") ? null : companion.owner();
		}
		if (entity instanceof OwnableEntity ownable && ownable.getOwnerReference() != null) {
			return ownable.getOwnerReference().getUUID();
		}
		// 벌의 군주가 부른 벌(10초 소환)
		return com.mayhem.skill.MoreSkills.beeOwnerId(entity);
	}

	/** 두 개체가 모두 길들인 동물이고, 어느 한쪽 주인이 조련사 1단계(pet_peace)를 가졌으면 true */
	public static boolean peaceful(MinecraftServer server, LivingEntity attacker, LivingEntity victim) {
		UUID a = attacker instanceof Player ? null : owner(attacker);
		UUID b = victim instanceof Player ? null : owner(victim);
		if (a == null || b == null) {
			return false;
		}
		return hasPeace(server, a) || hasPeace(server, b);
	}

	private static boolean hasPeace(MinecraftServer server, UUID owner) {
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		return player != null && player.getAttributeValue(PEACE) > 0;
	}

	public static void apply(MinecraftServer server, LivingEntity entity) {
		UUID ownerId = owner(entity);
		ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);
		if (owner != null && entity instanceof net.minecraft.world.entity.animal.equine.AbstractHorse horse
				&& owner.getAttributeValue(com.mayhem.combat.Archery.MOUNTED) > 0) {
			raise(horse, Attributes.MOVEMENT_SPEED, HORSE_MAX_SPEED);
			raise(horse, Attributes.JUMP_STRENGTH, HORSE_MAX_JUMP);
		}
		// 소환사 시너지: 소환수(Companion)에만 summon_health·summon_damage를 더한다
		boolean summon = Companion.of(entity) != null;
		set(entity, Attributes.MAX_HEALTH, owner == null ? 0 : owner.getAttributeValue(HEALTH)
				+ (summon ? com.mayhem.augment.ModAttributes.value(owner, com.mayhem.augment.ModAttributes.SUMMON_HEALTH) : 0));
		set(entity, Attributes.ATTACK_DAMAGE, owner == null ? 0 : owner.getAttributeValue(DAMAGE)
				+ (summon ? com.mayhem.augment.ModAttributes.value(owner, com.mayhem.augment.ModAttributes.SUMMON_DAMAGE) : 0));
	}

	/** 활을 쏘는 소환수·동물(해골 기사 등): 화살 피해는 공격력 속성을 쓰지 않으므로 공격력 보너스를 여기서 곱한다 */
	public static float rangedBonus(net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (!(source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile)
				|| !(source.getEntity() instanceof net.minecraft.world.entity.Mob shooter)) {
			return amount;
		}
		AttributeInstance attack = shooter.getAttribute(Attributes.ATTACK_DAMAGE);
		AttributeModifier bonus = attack == null ? null : attack.getModifier(MODIFIER);
		return bonus == null ? amount : amount * (1 + (float) bonus.amount());
	}

	/** 자연 회복(2026-12-12): 주인이 접속 중인 소환수·길들인 동물은 5초 동안 몹에게 맞지 않았으면 1초마다 최대 체력의 2%. */
	static final float REGEN_FRACTION = 0.02F;
	static final int REGEN_DELAY_TICKS = 100;

	private static void regenerate(MinecraftServer server, LivingEntity entity) {
		if (!entity.isAlive() || entity.getHealth() >= entity.getMaxHealth() || creditedPlayer(server, entity) == null
				|| entity.tickCount - entity.getLastHurtByMobTimestamp() < REGEN_DELAY_TICKS && entity.getLastHurtByMobTimestamp() > 0) {
			return;
		}
		entity.heal(entity.getMaxHealth() * REGEN_FRACTION);
	}

	private static void raise(LivingEntity entity, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = entity.getAttribute(attribute);
		if (instance != null && instance.getBaseValue() < value) {
			instance.setBaseValue(value);
		}
	}

	private static void set(LivingEntity entity, Holder<Attribute> attribute, double amount) {
		AttributeInstance instance = entity.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier current = instance.getModifier(MODIFIER);
		if (amount <= 0) {
			if (current != null) {
				instance.removeModifier(MODIFIER);
			}
			return;
		}
		if (current == null || current.amount() != amount) {
			instance.addOrUpdateTransientModifier(
					new AttributeModifier(MODIFIER, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
