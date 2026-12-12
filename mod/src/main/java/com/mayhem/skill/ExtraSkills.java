package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.combat.Targets;
import com.mayhem.combat.TimedModifiers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** 시너지 없는 증강 50종의 스킬(2026-12-13). 연출은 바닐라 입자·소리 임시. */
public final class ExtraSkills {
	public static final double GRAVITY_RADIUS = 8;
	public static final int GRAVITY_SLOW_TICKS = 40;
	public static final int THRILL_TICKS = 60;
	public static final int THRILL_MAX = 3;
	public static final double THRILL_PER_STACK = 0.15;
	private static final Identifier THRILL_ID = Mayhem.id("thrill_of_hunt");

	private record Thrill(int stacks, int endTick) {
	}

	private static final Map<UUID, Thrill> THRILL = new HashMap<>();

	private ExtraSkills() {
	}

	/** 사냥 본능: 처치한 몹의 경험치만큼 구슬을 한 번 더 떨군다(최소 1). */
	public static boolean bonusXp(Skill.Context c) {
		LivingEntity target = c.target();
		if (target == null || !(target.level() instanceof ServerLevel level)) {
			return false;
		}
		int xp = Math.max(1, Math.round(target.getExperienceReward(level, c.player()) * c.power()));
		ExperienceOrb.award(level, target.position(), xp);
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getY() + 0.5, target.getZ(), 6, 0.3, 0.3, 0.3, 0);
		return true;
	}

	/** 영혼 흡수: 흡수 체력 +2 × power(상한은 최대 흡수 속성). */
	public static boolean soulAbsorb(Skill.Context c) {
		ServerPlayer player = c.player();
		float before = player.getAbsorptionAmount();
		player.setAbsorptionAmount(before + 2F * c.power());
		if (player.getAbsorptionAmount() <= before) {
			return false;
		}
		player.level().sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1, player.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_SOUL_ABSORB, SoundSource.PLAYERS,
				0.7F, 1F);
		return true;
	}

	/** 사냥의 희열: 3초 동안 공격 속도 +15% × 중첩(최대 3, 처치마다 시간 갱신). */
	public static boolean thrill(Skill.Context c) {
		ServerPlayer player = c.player();
		int now = player.level().getServer().getTickCount();
		Thrill last = THRILL.get(player.getUUID());
		int stacks = Math.min(THRILL_MAX, (last != null && last.endTick() > now ? last.stacks() : 0) + 1);
		THRILL.put(player.getUUID(), new Thrill(stacks, now + THRILL_TICKS));
		TimedModifiers.apply(player, Attributes.ATTACK_SPEED, THRILL_ID, THRILL_PER_STACK * stacks * c.power(),
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE, THRILL_TICKS);
		player.level().sendParticles(ParticleTypes.ANGRY_VILLAGER, player.getX(), player.getY() + 1.9, player.getZ(), stacks, 0.3, 0.1,
				0.3, 0);
		return true;
	}

	/** 피의 계약: 처치 시 체력 3 × power 회복 */
	public static boolean killHeal(Skill.Context c) {
		ServerPlayer player = c.player();
		if (player.getHealth() >= player.getMaxHealth()) {
			return false;
		}
		player.heal(3F * c.power());
		player.level().sendParticles(ParticleTypes.DAMAGE_INDICATOR, player.getX(), player.getY() + 1.2, player.getZ(), 4, 0.3, 0.3, 0.3,
				0.05);
		return true;
	}

	/** 중력장(액티브): 8칸 안 적을 끌어당기고 2초 동안 구속 III. */
	public static boolean gravityWell(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		double radius = GRAVITY_RADIUS * c.power();
		List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
				e -> Targets.canHit(player, e) && e.distanceToSqr(player) <= radius * radius);
		Vec3 center = player.position().add(0, 0.5, 0);
		for (LivingEntity e : targets) {
			Vec3 pull = center.subtract(e.position());
			double distance = pull.length();
			if (distance > 0.5) {
				e.setDeltaMovement(pull.normalize().scale(Math.min(distance * 0.3, 2.0)).add(0, 0.25, 0));
				e.needsSync = true;
				if (e instanceof ServerPlayer other) {
					other.connection.send(new ClientboundSetEntityMotionPacket(other));
				}
			}
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GRAVITY_SLOW_TICKS, 2), player);
			level.sendParticles(ParticleTypes.PORTAL, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 10, 0.3, 0.4, 0.3, 0.5);
		}
		for (int i = 0; i < 64; i++) {
			double angle = Math.PI * 2 * i / 64;
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX() + Math.cos(angle) * radius, player.getY() + 0.2,
					player.getZ() + Math.sin(angle) * radius, 1, 0, 0.1, 0, 0.01);
		}
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 40, 0.4, 0.6, 0.4, 0.4);
		Skills.sound(player, ModSounds.SKILL_GRAVITY_WELL, 1F);
		if (!targets.isEmpty()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_GRAVITY_HIT, SoundSource.PLAYERS, 0.8F, 1F);
		}
		Skills.cue(player, "teleport", 10);
		return true;
	}

	public static void clear(ServerPlayer player) {
		THRILL.remove(player.getUUID());
	}
}
