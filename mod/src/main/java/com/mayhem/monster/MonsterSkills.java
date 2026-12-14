package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.ActiveEffect;
import com.mayhem.augment.effect.AugmentEffect;
import com.mayhem.augment.effect.MobEffectEffect;
import com.mayhem.augment.effect.TriggerEffect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 몬스터 강화 스킬(서버 전용). 몬스터 강화 JSON의 {@code trigger}·{@code active}·{@code mob_effect} 효과를 몬스터 쪽에서 실행한다.
 * 성능(M6): 플레이어 주변 {@link #RANGE}칸 안의 진영 몹만 10 tick마다 살핀다(액티브·지속 상태 효과). 쿨다운은 저장하지 않는다.
 * 트리거: hit(때림, 대상 = 맞은 쪽) / hurt(맞음, 대상 = 때린 쪽) / low_health / death(undying은 죽기 직전, 나머지는 죽은 뒤).
 * 스킬마다 범위만큼의 입자와 소리를 낸다. 소환된 몹(태그 {@link #SUMMONED})은 다시 소환하지 않는다.
 */
public final class MonsterSkills {
	public static final double RANGE = 32;
	private static final int INTERVAL = 10;
	/** 지원군·분열·벡스로 생긴 몹 표식(연쇄 소환 방지) */
	public static final String SUMMONED = "mayhem_summoned";
	private static final String UNDYING_USED = "mayhem_undying_used";
	private static final String UNDYING = "undying";

	/** 몬스터 스킬: 실행했으면 true(쿨다운 시작). */
	@FunctionalInterface
	public interface Skill {
		boolean run(Mob mob, float power, @Nullable LivingEntity target);
	}

	private static final Map<String, Skill> SKILLS = Map.ofEntries(
			// 때릴 때(대상 = 맞은 쪽)
			Map.entry("venom", (m, p, t) -> afflict(m, t, MobEffects.POISON, Math.round(100 * p), 0, ParticleTypes.ITEM_SLIME)),
			Map.entry("wither", (m, p, t) -> afflict(m, t, MobEffects.WITHER, Math.round(60 * p), 0, ParticleTypes.SMOKE)),
			Map.entry("slow", (m, p, t) -> afflict(m, t, MobEffects.SLOWNESS, Math.round(60 * p), 1, ParticleTypes.ITEM_SLIME)),
			Map.entry("weaken", (m, p, t) -> afflict(m, t, MobEffects.WEAKNESS, Math.round(80 * p), 0, ParticleTypes.WITCH)),
			Map.entry("blind", (m, p, t) -> afflict(m, t, MobEffects.BLINDNESS, Math.round(40 * p), 0, ParticleTypes.SQUID_INK)),
			Map.entry("starve", (m, p, t) -> afflict(m, t, MobEffects.HUNGER, Math.round(100 * p), 1, ParticleTypes.ITEM_SLIME)),
			Map.entry("nausea", (m, p, t) -> afflict(m, t, MobEffects.NAUSEA, Math.round(100 * p), 0, ParticleTypes.WITCH)),
			Map.entry("levitate", (m, p, t) -> afflict(m, t, MobEffects.LEVITATION, Math.round(30 * p), 0, ParticleTypes.END_ROD)),
			Map.entry("mark", (m, p, t) -> afflict(m, t, MobEffects.GLOWING, Math.round(200 * p), 0, ParticleTypes.GLOW)),
			Map.entry("bleed", (m, p, t) -> afflict(m, t, com.mayhem.combat.Bleed.BLEEDING, 80,
					Math.clamp(Math.round(p) - 1, 0, 4), ParticleTypes.DAMAGE_INDICATOR)),
			Map.entry("ignite", MonsterSkills::ignite),
			Map.entry("frost", MonsterSkills::frost),
			Map.entry("bash", MonsterSkills::bash),
			Map.entry("drain", MonsterSkills::drain),
			// 맞을 때(대상 = 때린 쪽, 없을 수 있음)
			Map.entry("spikes", MonsterSkills::spikes),
			Map.entry("burn_back", MonsterSkills::burnBack),
			Map.entry("blink", MonsterSkills::blink),
			Map.entry("harden", (m, p, t) -> self(m, MobEffects.RESISTANCE, Math.round(60 * p), 1, ParticleTypes.ENCHANTED_HIT,
					SoundEvents.ANVIL_LAND, 0.3F, 1.6F)),
			Map.entry("smoke", MonsterSkills::smoke),
			Map.entry("reinforce", MonsterSkills::reinforce),
			// 체력이 낮을 때
			Map.entry("enrage", MonsterSkills::enrage),
			Map.entry("regen", (m, p, t) -> self(m, MobEffects.REGENERATION, Math.round(80 * p), 1, ParticleTypes.HEART,
					SoundEvents.BREWING_STAND_BREW, 0.6F, 1.4F)),
			Map.entry("fortify", (m, p, t) -> self(m, MobEffects.RESISTANCE, Math.round(100 * p), 2, ParticleTypes.ENCHANTED_HIT,
					SoundEvents.SHIELD_BLOCK.value(), 0.8F, 0.8F)),
			// 죽을 때
			Map.entry(UNDYING, MonsterSkills::undying),
			Map.entry("death_blast", MonsterSkills::deathBlast),
			Map.entry("split", MonsterSkills::split),
			Map.entry("death_cloud", MonsterSkills::deathCloud),
			// 액티브(대상이 있을 때 쿨다운마다)
			Map.entry("pounce", MonsterSkills::pounce),
			Map.entry("charge", MonsterSkills::charge),
			Map.entry("heat_wave", MonsterSkills::heatWave),
			Map.entry("flame_burst", MonsterSkills::flameBurst),
			Map.entry("fireball", MonsterSkills::fireball),
			Map.entry("bone_volley", MonsterSkills::boneVolley),
			Map.entry("pull", MonsterSkills::pull),
			Map.entry("shadow_step", MonsterSkills::shadowStep),
			Map.entry("war_cry", MonsterSkills::warCry),
			Map.entry("heal_allies", MonsterSkills::healAllies),
			Map.entry("shield_allies", MonsterSkills::shieldAllies),
			Map.entry("lightning", MonsterSkills::lightning),
			Map.entry("fangs", MonsterSkills::fangs),
			Map.entry("summon_vex", MonsterSkills::summonVex),
			Map.entry("darkness_pulse", MonsterSkills::darknessPulse),
			Map.entry("sonic", MonsterSkills::sonic),
			Map.entry("web", MonsterSkills::web),
			Map.entry("toxic_cloud", MonsterSkills::toxicCloud));

	/** mob → (키 → 사용 가능 tick). 몹이 사라지면 함께 사라진다. */
	private static final Map<Mob, Map<String, Integer>> READY_AT = new WeakHashMap<>();
	private static boolean running;
	/** undying이 이번 죽음을 막았는지(ALLOW_DEATH 안에서만) */
	private static boolean deathPrevented;

	private MonsterSkills() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % INTERVAL == 0) {
				tick(server);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0 || running) {
				return;
			}
			if (source.getEntity() instanceof Mob attacker && attacker != entity && MonsterFactionApply.isMember(attacker)) {
				fire(attacker, TriggerEffect.Event.HIT, entity);
			}
			if (entity instanceof Mob victim && victim.isAlive() && MonsterFactionApply.isMember(victim)) {
				LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
				fire(victim, TriggerEffect.Event.HURT, attacker);
				fire(victim, TriggerEffect.Event.LOW_HEALTH, attacker);
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof Mob mob) || !MonsterFactionApply.isMember(mob)) {
				return true;
			}
			deathPrevented = false;
			fire(mob, TriggerEffect.Event.DEATH, null, UNDYING::equals);
			return !deathPrevented;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob mob && MonsterFactionApply.isMember(mob)) {
				LivingEntity killer = source.getEntity() instanceof LivingEntity living ? living : null;
				fire(mob, TriggerEffect.Event.DEATH, killer, skill -> !UNDYING.equals(skill));
			}
		});
	}

	public static @Nullable Skill get(String id) {
		return SKILLS.get(id);
	}

	private static void tick(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			Set<Mob> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(RANGE),
						m -> m.isAlive() && MonsterFactionApply.isMember(m))) {
					if (seen.add(mob)) {
						applyPassives(mob);
						useActives(mob);
					}
				}
			}
		}
	}

	/** 지속 상태 효과(mob_effect): 플레이어 근처에 있는 동안 짧게 계속 갱신한다. */
	private static void applyPassives(Mob mob) {
		forEachEffect(mob, (key, effect) -> {
			if (effect instanceof MobEffectEffect passive) {
				MobEffectInstance current = mob.getEffect(passive.effect());
				if (current == null || current.getDuration() < 30 || current.getAmplifier() < passive.amplifier()) {
					mob.addEffect(new MobEffectInstance(passive.effect(), 60, passive.amplifier(), true, false));
				}
			}
		});
	}

	private static void useActives(Mob mob) {
		LivingEntity target = mob.getTarget();
		if (target == null || !target.isAlive()) {
			return;
		}
		forEachEffect(mob, (key, effect) -> {
			if (effect instanceof ActiveEffect active) {
				tryRun(mob, key, active.skill(), active.power(), active.cooldown(), target);
			}
		});
	}

	public static void fire(Mob mob, TriggerEffect.Event event, @Nullable LivingEntity target) {
		fire(mob, event, target, skill -> true);
	}

	private static void fire(Mob mob, TriggerEffect.Event event, @Nullable LivingEntity target, Predicate<String> skills) {
		forEachEffect(mob, (key, effect) -> {
			if (!(effect instanceof TriggerEffect trigger) || trigger.event() != event || !skills.test(trigger.skill())) {
				return;
			}
			if (event == TriggerEffect.Event.LOW_HEALTH && mob.getHealth() > mob.getMaxHealth() * trigger.threshold()) {
				return;
			}
			if (mob.getRandom().nextFloat() < trigger.chance()) {
				tryRun(mob, key, trigger.skill(), trigger.power(), trigger.cooldown(), target);
			}
		});
	}

	private static void forEachEffect(Mob mob, java.util.function.BiConsumer<String, AugmentEffect> action) {
		MinecraftServer server = mob.level().getServer();
		if (server == null || !MonsterDraft.active(server)) {
			return;
		}
		for (Identifier id : MonsterFactionApply.augments(mob)) {
			Optional<MonsterAugmentDefinition> def = MonsterAugments.lookup(server)
					.get(ResourceKey.create(MonsterAugments.KEY, id)).map(Holder::value);
			if (def.isEmpty()) {
				continue;
			}
			List<AugmentEffect> effects = def.get().effects();
			for (int i = 0; i < effects.size(); i++) {
				action.accept(id + "#" + i, effects.get(i));
			}
		}
	}

	private static void tryRun(Mob mob, String key, String skillId, float power, int cooldown,
			@Nullable LivingEntity target) {
		int now = mob.level().getServer().getTickCount();
		Map<String, Integer> cooldowns = READY_AT.computeIfAbsent(mob, m -> new HashMap<>());
		if (cooldowns.getOrDefault(key, 0) > now) {
			return;
		}
		Skill skill = SKILLS.get(skillId);
		if (skill == null) {
			Mayhem.LOGGER.warn("Unknown monster skill '{}'", skillId);
			return;
		}
		running = true;
		try {
			if (skill.run(mob, power, target) && cooldown > 0) {
				cooldowns.put(key, now + cooldown);
			}
		} finally {
			running = false;
		}
	}

	// ---------- 공용 도우미 ----------

	private static ServerLevel level(Mob mob) {
		return (ServerLevel) mob.level();
	}

	/** 몬스터 스킬이 맞히는 대상: 생존 모드 플레이어와 그 몹의 현재 목표. */
	private static boolean foe(Mob mob, LivingEntity entity) {
		if (entity == mob || !entity.isAlive()) {
			return false;
		}
		if (entity instanceof Player player) {
			return !player.isSpectator() && !player.isCreative();
		}
		return entity == mob.getTarget();
	}

	private static List<LivingEntity> foesAround(Mob mob, Vec3 center, double radius) {
		return mob.level().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
				e -> foe(mob, e) && e.position().distanceToSqr(center) <= radius * radius);
	}

	/** 같은 진영의 몹(자신 포함). */
	private static List<Mob> alliesAround(Mob mob, double radius) {
		return mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(radius),
				m -> m.isAlive() && MonsterFactionApply.sameGroup(mob, m) && m.distanceToSqr(mob) <= radius * radius);
	}

	private static boolean inRange(Mob mob, @Nullable LivingEntity target, double min, double max, boolean sight) {
		if (target == null || !target.isAlive()) {
			return false;
		}
		double distance = mob.distanceTo(target);
		return distance >= min && distance <= max && (!sight || mob.hasLineOfSight(target));
	}

	private static void particles(LivingEntity at, ParticleOptions particle, int count, double spread) {
		((ServerLevel) at.level()).sendParticles(particle, at.getX(), at.getY() + at.getBbHeight() * 0.6, at.getZ(), count,
				spread, spread, spread, 0.05);
	}

	/** 바닥 높이의 원: 범위가 보이게. */
	private static void ring(ServerLevel level, Vec3 center, double radius, ParticleOptions particle) {
		int points = Math.max(12, (int) (radius * 12));
		for (int i = 0; i < points; i++) {
			double angle = Math.PI * 2 * i / points;
			level.sendParticles(particle, center.x + Math.cos(angle) * radius, center.y + 0.15,
					center.z + Math.sin(angle) * radius, 1, 0, 0.02, 0, 0.01);
		}
	}

	private static void line(ServerLevel level, Vec3 from, Vec3 to, ParticleOptions particle) {
		Vec3 step = to.subtract(from);
		int points = Math.max(2, (int) (step.length() * 2));
		for (int i = 0; i <= points; i++) {
			Vec3 at = from.add(step.scale((double) i / points));
			level.sendParticles(particle, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		}
	}

	private static void sound(LivingEntity at, SoundEvent sound, float volume, float pitch) {
		at.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
	}

	/** 속도를 주고 플레이어면 클라이언트에 바로 알린다. */
	private static void launch(LivingEntity entity, Vec3 velocity) {
		entity.setDeltaMovement(velocity);
		entity.needsSync = true;
		if (entity instanceof ServerPlayer player) {
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
		}
	}

	private static boolean afflict(Mob mob, @Nullable LivingEntity target, Holder<MobEffect> effect, int ticks, int amplifier,
			ParticleOptions particle) {
		if (target == null || !target.isAlive()) {
			return false;
		}
		target.addEffect(new MobEffectInstance(effect, ticks, amplifier), mob);
		particles(target, particle, 8, 0.3);
		return true;
	}

	private static boolean self(Mob mob, Holder<MobEffect> effect, int ticks, int amplifier, ParticleOptions particle,
			SoundEvent sound, float volume, float pitch) {
		mob.addEffect(new MobEffectInstance(effect, ticks, amplifier));
		particles(mob, particle, 10, 0.4);
		sound(mob, sound, volume, pitch);
		return true;
	}

	/** 같은 종류 몹을 근처에 만든다(소환 표식, 대상 이어받음). */
	private static @Nullable Mob summonCopy(Mob mob, @Nullable LivingEntity target) {
		Mob copy = (Mob) mob.getType().create(level(mob), EntitySpawnReason.MOB_SUMMONED);
		if (copy == null) {
			return null;
		}
		double angle = mob.getRandom().nextDouble() * Math.PI * 2;
		copy.snapTo(mob.getX() + Math.cos(angle) * 1.5, mob.getY(), mob.getZ() + Math.sin(angle) * 1.5, mob.getYRot(), 0);
		if (!mob.level().noCollision(copy)) {
			copy.snapTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), 0);
		}
		copy.finalizeSpawn(level(mob), level(mob).getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.MOB_SUMMONED,
				null);
		copy.addTag(SUMMONED);
		if (target != null && target.isAlive()) {
			copy.setTarget(target);
		}
		level(mob).addFreshEntity(copy);
		level(mob).sendParticles(ParticleTypes.POOF, copy.getX(), copy.getY() + 0.5, copy.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		return copy;
	}

	// ---------- 때릴 때 ----------

	private static boolean ignite(Mob mob, float power, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive()) {
			return false;
		}
		target.igniteForSeconds(3 * power);
		particles(target, ParticleTypes.FLAME, 10, 0.3);
		return true;
	}

	/** 얼어붙음(바닐라 가루눈 동결) + 구속. */
	private static boolean frost(Mob mob, float power, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive()) {
			return false;
		}
		target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze() + Math.round(60 * power)));
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, Math.round(60 * power), 0), mob);
		particles(target, ParticleTypes.SNOWFLAKE, 14, 0.35);
		sound(target, SoundEvents.PLAYER_HURT_FREEZE, 0.8F, 0.8F);
		return true;
	}

	/** 멀리 밀쳐냄. */
	private static boolean bash(Mob mob, float power, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive()) {
			return false;
		}
		Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1);
		dir = dir.lengthSqr() < 1.0E-4 ? mob.getLookAngle().multiply(1, 0, 1).normalize() : dir.normalize();
		launch(target, target.getDeltaMovement().add(dir.scale(1.2 * power)).add(0, 0.35, 0));
		particles(target, ParticleTypes.SWEEP_ATTACK, 1, 0);
		sound(target, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9F, 0.7F);
		return true;
	}

	/** 흡혈: 몹이 체력 2 × power 회복. */
	private static boolean drain(Mob mob, float power, @Nullable LivingEntity target) {
		if (target == null || mob.getHealth() >= mob.getMaxHealth()) {
			return false;
		}
		mob.heal(2 * power);
		line(level(mob), target.position().add(0, target.getBbHeight() * 0.6, 0),
				mob.position().add(0, mob.getBbHeight() * 0.6, 0), ParticleTypes.DAMAGE_INDICATOR);
		particles(mob, ParticleTypes.HEART, 2, 0.3);
		return true;
	}

	// ---------- 맞을 때 ----------

	/** 가시: 4칸 안의 공격자에게 1.5 × power 가시 피해. */
	private static boolean spikes(Mob mob, float power, @Nullable LivingEntity attacker) {
		if (attacker == null || !foe(mob, attacker) && !(attacker instanceof Mob) || mob.distanceTo(attacker) > 4) {
			return false;
		}
		attacker.hurtServer(level(mob), mob.damageSources().thorns(mob), 1.5F * power);
		particles(attacker, ParticleTypes.CRIT, 8, 0.3);
		sound(attacker, SoundEvents.THORNS_HIT, 0.8F, 1.0F);
		return true;
	}

	private static boolean burnBack(Mob mob, float power, @Nullable LivingEntity attacker) {
		if (attacker == null || mob.distanceTo(attacker) > 4) {
			return false;
		}
		attacker.igniteForSeconds(3 * power);
		particles(attacker, ParticleTypes.FLAME, 10, 0.3);
		sound(mob, SoundEvents.FIRECHARGE_USE, 0.5F, 1.4F);
		return true;
	}

	/** 8 × power칸 안의 무작위 설 자리로 순간이동. */
	private static boolean blink(Mob mob, float power, @Nullable LivingEntity attacker) {
		double reach = 8 * power;
		for (int attempt = 0; attempt < 12; attempt++) {
			double x = mob.getX() + (mob.getRandom().nextDouble() - 0.5) * 2 * reach;
			double z = mob.getZ() + (mob.getRandom().nextDouble() - 0.5) * 2 * reach;
			for (int dy = 3; dy >= -3; dy--) {
				BlockPos pos = BlockPos.containing(x, mob.getY() + dy, z);
				if (standOn(mob, pos)) {
					Vec3 from = mob.position();
					mob.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
					level(mob).sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 24, 0.3, 0.6, 0.3, 0.3);
					particles(mob, ParticleTypes.PORTAL, 24, 0.4);
					sound(mob, SoundEvents.ENDERMAN_TELEPORT, 0.8F, 1.0F);
					return true;
				}
			}
		}
		return false;
	}

	private static boolean standOn(Mob mob, BlockPos pos) {
		Level level = mob.level();
		return level.isLoaded(pos) && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(),
				net.minecraft.core.Direction.UP) && level.getFluidState(pos).isEmpty()
				&& level.noCollision(mob, mob.getType().getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
	}

	/** 연막: 투명·신속 3 × power초. */
	private static boolean smoke(Mob mob, float power, @Nullable LivingEntity attacker) {
		int ticks = Math.round(60 * power);
		mob.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, ticks, 0));
		mob.addEffect(new MobEffectInstance(MobEffects.SPEED, ticks, 0));
		level(mob).sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY() + 1, mob.getZ(), 30, 1, 0.8, 1, 0.02);
		sound(mob, SoundEvents.FIRE_EXTINGUISH, 0.8F, 0.8F);
		return true;
	}

	/** 지원군: 같은 몹 power마리(소환된 몹은 부르지 않음, 근처 소환 몹 6마리 이하). */
	private static boolean reinforce(Mob mob, float power, @Nullable LivingEntity attacker) {
		if (mob.entityTags().contains(SUMMONED) || alliesAround(mob, 16).stream()
				.filter(m -> m.entityTags().contains(SUMMONED)).count() >= 6) {
			return false;
		}
		LivingEntity target = attacker != null ? attacker : mob.getTarget();
		int count = Math.max(1, Math.round(power));
		for (int i = 0; i < count; i++) {
			summonCopy(mob, target);
		}
		sound(mob, SoundEvents.EVOKER_PREPARE_SUMMON, 0.7F, 1.2F);
		return true;
	}

	// ---------- 체력이 낮을 때 ----------

	/** 저체력 시 광폭: 신속 II·힘 I, 붉은 분노 입자와 포효. */
	private static boolean enrage(Mob mob, float power, @Nullable LivingEntity target) {
		int ticks = Math.round(200 * power);
		mob.addEffect(new MobEffectInstance(MobEffects.SPEED, ticks, 1));
		mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, ticks, 0));
		level(mob).sendParticles(ParticleTypes.ANGRY_VILLAGER, mob.getX(), mob.getY() + mob.getBbHeight(), mob.getZ(),
				6, 0.4, 0.3, 0.4, 0);
		sound(mob, SoundEvents.RAVAGER_ROAR, 0.6F, 1.5F);
		return true;
	}

	// ---------- 죽을 때 ----------

	/** 불사: 몹마다 한 번, 죽음을 막고 체력 40%로. */
	private static boolean undying(Mob mob, float power, @Nullable LivingEntity target) {
		if (!mob.addTag(UNDYING_USED)) {
			return false;
		}
		mob.setHealth(mob.getMaxHealth() * 0.4F);
		mob.removeAllEffects();
		mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1));
		level(mob).sendParticles(ParticleTypes.TOTEM_OF_UNDYING, mob.getX(), mob.getY() + 1, mob.getZ(), 40, 0.5, 0.8, 0.5,
				0.4);
		sound(mob, SoundEvents.TOTEM_USE, 0.8F, 1.0F);
		deathPrevented = true;
		return true;
	}

	/** 죽으면 폭발(블록은 부수지 않음). */
	private static boolean deathBlast(Mob mob, float power, @Nullable LivingEntity killer) {
		level(mob).explode(mob, mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 1.5F * power,
				Level.ExplosionInteraction.NONE);
		return true;
	}

	/** 분열: 절반 크기·절반 체력의 분신 2마리(슬라임류는 원래 갈라지므로 제외). */
	private static boolean split(Mob mob, float power, @Nullable LivingEntity killer) {
		if (mob instanceof Slime || mob.entityTags().contains(SUMMONED)) {
			return false;
		}
		int count = Math.max(1, Math.round(2 * power));
		for (int i = 0; i < count; i++) {
			Mob copy = summonCopy(mob, killer);
			if (copy == null) {
				continue;
			}
			AttributeInstance scale = copy.getAttribute(Attributes.SCALE);
			if (scale != null) {
				scale.setBaseValue(0.6);
			}
			AttributeInstance health = copy.getAttribute(Attributes.MAX_HEALTH);
			if (health != null) {
				health.setBaseValue(health.getBaseValue() * 0.5);
				copy.setHealth(copy.getMaxHealth());
			}
		}
		sound(mob, SoundEvents.SLIME_SQUISH, 1.0F, 0.6F);
		return true;
	}

	/** 역병: 죽은 자리 4칸 안 대상에게 독 II·위더. */
	private static boolean deathCloud(Mob mob, float power, @Nullable LivingEntity killer) {
		double radius = 4;
		for (LivingEntity foe : foesAround(mob, mob.position(), radius)) {
			foe.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(100 * power), 1), mob);
			foe.addEffect(new MobEffectInstance(MobEffects.WITHER, Math.round(60 * power), 0), mob);
		}
		ring(level(mob), mob.position(), radius, ParticleTypes.SNEEZE);
		level(mob).sendParticles(ParticleTypes.ITEM_SLIME, mob.getX(), mob.getY() + 0.5, mob.getZ(), 40, radius / 2, 0.5,
				radius / 2, 0.05);
		sound(mob, SoundEvents.WITCH_THROW, 1.0F, 0.6F);
		return true;
	}

	// ---------- 액티브 ----------

	/** 대상이 4~12칸 거리에 있으면 대상 쪽으로 뛰어든다. */
	private static boolean pounce(Mob mob, float power, @Nullable LivingEntity target) {
		if (!mob.onGround() || !inRange(mob, target, 4, 12, false)) {
			return false;
		}
		double distance = mob.distanceTo(target);
		Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
		double speed = Math.min(1.6, 0.25 + distance * 0.1) * power;
		mob.setDeltaMovement(dir.scale(speed).add(0, 0.55, 0));
		mob.needsSync = true;
		level(mob).sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.1, mob.getZ(), 6, 0.3, 0.05, 0.3, 0.02);
		sound(mob, SoundEvents.GOAT_LONG_JUMP, 0.8F, 1.0F);
		return true;
	}

	/** 돌진: 4~16칸의 대상에게 낮고 빠르게 달려든다. */
	private static boolean charge(Mob mob, float power, @Nullable LivingEntity target) {
		if (!mob.onGround() || !inRange(mob, target, 4, 16, true)) {
			return false;
		}
		Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
		mob.setDeltaMovement(dir.scale(1.2 * power).add(0, 0.2, 0));
		mob.needsSync = true;
		level(mob).sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.2, mob.getZ(), 12, 0.4, 0.1, 0.4, 0.05);
		sound(mob, SoundEvents.RAVAGER_ROAR, 0.5F, 1.2F);
		return true;
	}

	/** 열파: 대상이 3.5칸 안이면 주변 3.5칸에 피해 4 × power + 불. */
	private static boolean heatWave(Mob mob, float power, @Nullable LivingEntity target) {
		double radius = 3.5;
		if (!inRange(mob, target, 0, radius, false)) {
			return false;
		}
		for (LivingEntity foe : foesAround(mob, mob.position(), radius)) {
			foe.hurtServer(level(mob), mob.damageSources().mobAttack(mob), 4 * power);
			foe.igniteForSeconds(3);
		}
		ring(level(mob), mob.position(), radius, ParticleTypes.FLAME);
		ring(level(mob), mob.position(), radius * 0.6, ParticleTypes.LAVA);
		sound(mob, SoundEvents.BLAZE_SHOOT.value(), 1.0F, 0.6F);
		return true;
	}

	/** 불꽃 폭발: 주변 3칸 대상에 불 3 × power초(맞을 때·액티브 공용). */
	private static boolean flameBurst(Mob mob, float power, @Nullable LivingEntity target) {
		double radius = 3;
		List<LivingEntity> foes = foesAround(mob, mob.position(), radius);
		if (foes.isEmpty()) {
			return false;
		}
		foes.forEach(foe -> foe.igniteForSeconds(3 * power));
		ring(level(mob), mob.position(), radius, ParticleTypes.FLAME);
		sound(mob, SoundEvents.FIRECHARGE_USE, 0.8F, 1.0F);
		return true;
	}

	/** 작은 화염구 power발(조금씩 퍼짐), 4~24칸·시야. */
	private static boolean fireball(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 4, 24, true)) {
			return false;
		}
		int count = Math.max(1, Math.round(power));
		Vec3 aim = target.getEyePosition().subtract(mob.getEyePosition()).normalize();
		for (int i = 0; i < count; i++) {
			Vec3 spread = aim.add(mob.getRandom().triangle(0, 0.08 * i), mob.getRandom().triangle(0, 0.04 * i),
					mob.getRandom().triangle(0, 0.08 * i)).normalize();
			SmallFireball ball = new SmallFireball(mob.level(), mob, spread);
			ball.setPos(mob.getX() + aim.x * 0.6, mob.getEyeY() - 0.2, mob.getZ() + aim.z * 0.6);
			mob.level().addFreshEntity(ball);
		}
		sound(mob, SoundEvents.BLAZE_SHOOT.value(), 1.0F, 1.0F);
		return true;
	}

	/** 뼈 화살 연사: 화살 3발(주울 수 없음), 4~20칸·시야. */
	private static boolean boneVolley(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 4, 20, true)) {
			return false;
		}
		for (int i = 0; i < 3; i++) {
			Arrow arrow = new Arrow(mob.level(), mob, new ItemStack(Items.ARROW), null);
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
			arrow.setBaseDamage(2.0 * power);
			double dx = target.getX() - mob.getX();
			double dz = target.getZ() - mob.getZ();
			double dy = target.getY(0.33) - arrow.getY();
			arrow.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.2, dz, 1.6F, 8F);
			mob.level().addFreshEntity(arrow);
		}
		sound(mob, SoundEvents.SKELETON_SHOOT, 1.0F, 0.8F);
		return true;
	}

	/** 끌어당김: 4~14칸·시야의 대상을 몹 쪽으로. */
	private static boolean pull(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 4, 14, true)) {
			return false;
		}
		Vec3 dir = mob.position().subtract(target.position()).normalize();
		launch(target, dir.scale(0.9 * power).add(0, 0.3, 0));
		line(level(mob), mob.position().add(0, mob.getBbHeight() * 0.6, 0),
				target.position().add(0, target.getBbHeight() * 0.6, 0), ParticleTypes.SOUL);
		sound(target, SoundEvents.FISHING_BOBBER_RETRIEVE, 1.0F, 0.6F);
		return true;
	}

	/** 그림자 걸음: 4~16칸·시야의 대상 등 뒤로 순간이동. */
	private static boolean shadowStep(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 4, 16, true)) {
			return false;
		}
		Vec3 back = target.getLookAngle().multiply(1, 0, 1);
		back = back.lengthSqr() < 1.0E-4 ? Vec3.ZERO : back.normalize();
		BlockPos pos = BlockPos.containing(target.position().subtract(back.scale(1.5)));
		if (!standOn(mob, pos)) {
			return false;
		}
		Vec3 from = mob.position();
		mob.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		mob.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
		level(mob).sendParticles(ParticleTypes.REVERSE_PORTAL, from.x, from.y + 1, from.z, 24, 0.3, 0.6, 0.3, 0.1);
		particles(mob, ParticleTypes.REVERSE_PORTAL, 24, 0.4);
		sound(mob, SoundEvents.ENDERMAN_TELEPORT, 0.8F, 0.7F);
		return true;
	}

	/** 함성: 10칸 안 아군 신속 I·힘 I 6 × power초. */
	private static boolean warCry(Mob mob, float power, @Nullable LivingEntity target) {
		int ticks = Math.round(120 * power);
		for (Mob ally : alliesAround(mob, 10)) {
			ally.addEffect(new MobEffectInstance(MobEffects.SPEED, ticks, 0));
			ally.addEffect(new MobEffectInstance(MobEffects.STRENGTH, ticks, 0));
			particles(ally, ParticleTypes.ANGRY_VILLAGER, 2, 0.3);
		}
		ring(level(mob), mob.position(), 10, ParticleTypes.CRIT);
		sound(mob, SoundEvents.VINDICATOR_CELEBRATE, 1.2F, 0.8F);
		return true;
	}

	/** 야전 치료: 8칸 안 다친 아군 체력 4 × power. */
	private static boolean healAllies(Mob mob, float power, @Nullable LivingEntity target) {
		List<Mob> hurt = new ArrayList<>(alliesAround(mob, 8).stream().filter(m -> m.getHealth() < m.getMaxHealth()).toList());
		if (hurt.isEmpty()) {
			return false;
		}
		for (Mob ally : hurt) {
			ally.heal(4 * power);
			particles(ally, ParticleTypes.HEART, 3, 0.3);
		}
		ring(level(mob), mob.position(), 8, ParticleTypes.HAPPY_VILLAGER);
		sound(mob, SoundEvents.EVOKER_CAST_SPELL, 1.0F, 1.2F);
		return true;
	}

	/** 방패벽: 8칸 안 아군 흡수 I(체력 4) 10초. */
	private static boolean shieldAllies(Mob mob, float power, @Nullable LivingEntity target) {
		int amplifier = Math.max(0, Math.round(power) - 1);
		for (Mob ally : alliesAround(mob, 8)) {
			ally.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, amplifier));
			particles(ally, ParticleTypes.ENCHANT, 10, 0.4);
		}
		ring(level(mob), mob.position(), 8, ParticleTypes.ENCHANT);
		sound(mob, SoundEvents.EVOKER_PREPARE_WOLOLO, 0.8F, 1.3F);
		return true;
	}

	/** 번개: 6~24칸·시야의 대상에게. */
	private static boolean lightning(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 6, 24, true)) {
			return false;
		}
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level(mob), EntitySpawnReason.TRIGGERED);
		if (bolt == null) {
			return false;
		}
		bolt.snapTo(target.getX(), target.getY(), target.getZ(), 0, 0);
		level(mob).addFreshEntity(bolt);
		particles(mob, ParticleTypes.ELECTRIC_SPARK, 20, 0.5);
		return true;
	}

	/** 송곳니: 대상 쪽으로 송곳니 8개 줄(16칸 안). */
	private static boolean fangs(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 0, 16, true)) {
			return false;
		}
		Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
		float yaw = (float) Math.toDegrees(Mth.atan2(dir.z, dir.x));
		int count = Math.max(4, Math.round(8 * power));
		for (int i = 0; i < count; i++) {
			double distance = 1.25 * (i + 1);
			double x = mob.getX() + dir.x * distance;
			double z = mob.getZ() + dir.z * distance;
			double y = Math.min(mob.getY(), target.getY());
			mob.level().addFreshEntity(new EvokerFangs(mob.level(), x, Math.floor(y), z, yaw, i * 2, mob));
		}
		sound(mob, SoundEvents.EVOKER_PREPARE_ATTACK, 1.0F, 1.0F);
		return true;
	}

	/** 벡스 소환: 근처 벡스가 3마리 미만이면 power마리(30초 수명). */
	private static boolean summonVex(Mob mob, float power, @Nullable LivingEntity target) {
		if (mob.entityTags().contains(SUMMONED)
				|| mob.level().getEntitiesOfClass(Vex.class, mob.getBoundingBox().inflate(16)).size() >= 3) {
			return false;
		}
		int count = Math.max(1, Math.round(power));
		for (int i = 0; i < count; i++) {
			Vex vex = EntityTypes.VEX.create(level(mob), EntitySpawnReason.MOB_SUMMONED);
			if (vex == null) {
				continue;
			}
			vex.snapTo(mob.getX(), mob.getY() + 1, mob.getZ(), 0, 0);
			vex.finalizeSpawn(level(mob), level(mob).getCurrentDifficultyAt(mob.blockPosition()),
					EntitySpawnReason.MOB_SUMMONED, null);
			vex.setOwner(mob);
			vex.setLimitedLife(600);
			vex.addTag(SUMMONED);
			if (target != null) {
				vex.setTarget(target);
			}
			level(mob).addFreshEntity(vex);
		}
		particles(mob, ParticleTypes.WITCH, 16, 0.5);
		sound(mob, SoundEvents.EVOKER_PREPARE_SUMMON, 1.0F, 1.0F);
		return true;
	}

	/** 어둠의 파동: 10칸 안 대상에게 어둠 5 × power초. */
	private static boolean darknessPulse(Mob mob, float power, @Nullable LivingEntity target) {
		double radius = 10;
		List<LivingEntity> foes = foesAround(mob, mob.position(), radius);
		if (foes.isEmpty()) {
			return false;
		}
		foes.forEach(foe -> foe.addEffect(new MobEffectInstance(MobEffects.DARKNESS, Math.round(100 * power), 0), mob));
		ring(level(mob), mob.position(), radius, ParticleTypes.SCULK_SOUL);
		sound(mob, SoundEvents.SCULK_SHRIEKER_SHRIEK, 1.0F, 0.8F);
		return true;
	}

	/** 공허의 비명: 10칸·시야의 대상에게 방어 무시 피해 6 × power. */
	private static boolean sonic(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 0, 10, true)) {
			return false;
		}
		target.hurtServer(level(mob), mob.damageSources().sonicBoom(mob), 6 * power);
		line(level(mob), mob.getEyePosition(), target.position().add(0, target.getBbHeight() * 0.5, 0),
				ParticleTypes.SONIC_BOOM);
		sound(mob, SoundEvents.WARDEN_SONIC_BOOM, 1.0F, 1.2F);
		return true;
	}

	/** 거미줄: 12칸·시야의 대상에게 구속 IV 2 × power초. */
	private static boolean web(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 0, 12, true)) {
			return false;
		}
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, Math.round(40 * power), 3), mob);
		line(level(mob), mob.position().add(0, mob.getBbHeight() * 0.5, 0),
				target.position().add(0, target.getBbHeight() * 0.5, 0), ParticleTypes.WHITE_ASH);
		particles(target, ParticleTypes.WHITE_ASH, 30, 0.4);
		sound(mob, SoundEvents.SPIDER_AMBIENT, 1.0F, 1.4F);
		return true;
	}

	/** 독 침: 16칸·시야의 대상 주변 3칸에 독 5 × power초. */
	private static boolean toxicCloud(Mob mob, float power, @Nullable LivingEntity target) {
		if (!inRange(mob, target, 0, 16, true)) {
			return false;
		}
		double radius = 3;
		for (LivingEntity foe : foesAround(mob, target.position(), radius)) {
			foe.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(100 * power), 0), mob);
		}
		ring(level(mob), target.position(), radius, ParticleTypes.ITEM_SLIME);
		level(mob).sendParticles(ParticleTypes.SNEEZE, target.getX(), target.getY() + 0.5, target.getZ(), 30, radius / 2,
				0.4, radius / 2, 0.02);
		sound(mob, SoundEvents.LLAMA_SPIT, 1.0F, 0.8F);
		return true;
	}
}
