package com.mayhem.monster;

import com.mayhem.Mayhem;
import com.mayhem.augment.effect.ActiveEffect;
import com.mayhem.augment.effect.AugmentEffect;
import com.mayhem.augment.effect.TriggerEffect;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.HashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 몬스터 강화 스킬(서버 전용). 몬스터 강화 JSON의 {@code trigger}·{@code active} 효과를 몬스터 쪽에서 실행한다.
 * 성능(M6): 플레이어 주변 {@link #RANGE}칸 안의 강화 몹만 10 tick마다 살핀다. 쿨다운은 저장하지 않는다.
 */
public final class MonsterSkills {
	public static final double RANGE = 32;
	private static final int INTERVAL = 10;

	/** 몬스터 스킬: 실행했으면 true(쿨다운 시작). */
	@FunctionalInterface
	public interface Skill {
		boolean run(Mob mob, float power, @Nullable LivingEntity target);
	}

	private static final Map<String, Skill> SKILLS = Map.of(
			"venom", MonsterSkills::venom,
			"enrage", MonsterSkills::enrage,
			"pounce", MonsterSkills::pounce);

	/** mob → (키 → 사용 가능 tick). 몹이 사라지면 함께 사라진다. */
	private static final Map<Mob, Map<String, Integer>> READY_AT = new WeakHashMap<>();
	private static boolean running;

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
			if (source.getEntity() instanceof Mob attacker && attacker != entity && attacker.hasAttached(MonsterAugments.APPLIED)) {
				fire(attacker, TriggerEffect.Event.HIT, entity);
			}
			if (entity instanceof Mob victim && victim.isAlive() && victim.hasAttached(MonsterAugments.APPLIED)) {
				LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
				fire(victim, TriggerEffect.Event.HURT, attacker);
				fire(victim, TriggerEffect.Event.LOW_HEALTH, attacker);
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
						m -> m.isAlive() && m.hasAttached(MonsterAugments.APPLIED))) {
					if (seen.add(mob)) {
						aura(level, mob);
						useActives(mob);
					}
				}
			}
		}
	}

	/** 정예 표시(M3): 강화 수에 맞춘 색(이름 ★ 색과 같음)의 먼지 입자를 몸 주변에 뿌린다. */
	private static void aura(ServerLevel level, Mob mob) {
		int count = MonsterAugments.applied(mob).size();
		int color = count >= 3 ? 0xFF4040 : count == 2 ? 0xFFAA00 : 0xFFFF55;
		level.sendParticles(new DustParticleOptions(color, 1.0F + 0.25F * Math.min(count, 4)), mob.getX(),
				mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(), 2 + count * 2, mob.getBbWidth() * 0.4,
				mob.getBbHeight() * 0.35, mob.getBbWidth() * 0.4, 0);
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
		forEachEffect(mob, (key, effect) -> {
			if (!(effect instanceof TriggerEffect trigger) || trigger.event() != event) {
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
		if (server == null) {
			return;
		}
		for (Identifier id : MonsterAugments.applied(mob)) {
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

	// ---------- 스킬 ----------

	/** 맞힌 대상에게 독. */
	private static boolean venom(Mob mob, float power, @Nullable LivingEntity target) {
		if (target == null) {
			return false;
		}
		target.addEffect(new MobEffectInstance(MobEffects.POISON, Math.round(100 * power), 0), mob);
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.ITEM_SLIME, target.getX(), target.getY() + target.getBbHeight() * 0.6,
					target.getZ(), 8, 0.3, 0.3, 0.3, 0.05);
		}
		return true;
	}

	/** 저체력 시 광폭: 신속 II·힘 I, 붉은 분노 입자와 포효. */
	private static boolean enrage(Mob mob, float power, @Nullable LivingEntity target) {
		int ticks = Math.round(200 * power);
		mob.addEffect(new MobEffectInstance(MobEffects.SPEED, ticks, 1));
		mob.addEffect(new MobEffectInstance(MobEffects.STRENGTH, ticks, 0));
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.ANGRY_VILLAGER, mob.getX(), mob.getY() + mob.getBbHeight(), mob.getZ(),
					6, 0.4, 0.3, 0.4, 0);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE,
					0.6F, 1.5F);
		}
		return true;
	}

	/** 대상이 4~12칸 거리에 있으면 대상 쪽으로 뛰어든다. */
	private static boolean pounce(Mob mob, float power, @Nullable LivingEntity target) {
		if (target == null || !mob.onGround()) {
			return false;
		}
		double distance = mob.distanceTo(target);
		if (distance < 4 || distance > 12) {
			return false;
		}
		Vec3 dir = target.position().subtract(mob.position()).multiply(1, 0, 1).normalize();
		double speed = Math.min(1.6, 0.25 + distance * 0.1) * power;
		mob.setDeltaMovement(dir.scale(speed).add(0, 0.55, 0));
		mob.needsSync = true;
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.1, mob.getZ(), 6, 0.3, 0.05, 0.3, 0.02);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.GOAT_LONG_JUMP, SoundSource.HOSTILE,
					0.8F, 1.0F);
		}
		return true;
	}
}
