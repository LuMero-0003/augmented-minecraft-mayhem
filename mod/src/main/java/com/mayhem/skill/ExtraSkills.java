package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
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
	public static final double GRAVITY_RANGE = 24;
	/** 블랙홀 높이(지정 지점 위), 반경 */
	public static final double GRAVITY_HEIGHT = 1.6;
	public static final double GRAVITY_HOLE = 0.8;
	public static final float GRAVITY_DAMAGE = 8F;
	/** 전체 3초: 0.5초 동안 우주 이펙트가 범위를 감싸고 나머지 2.5초 동안 끌어당긴다 */
	public static final int GRAVITY_TICKS = 60;
	public static final int GRAVITY_FORM_TICKS = 10;
	public static final int GRAVITY_SLOW_TICKS = 40;
	/** 블랙홀 안에 머무는 대상: 0.2초마다 1 피해 */
	public static final int GRAVITY_TICK_PERIOD = 4;
	public static final float GRAVITY_TICK_DAMAGE = 1F;
	/** 중력장 소리 음량: 1보다 크면 바닐라처럼 들리는 거리가 16칸 × 음량으로 늘어난다(3 = 48칸). */
	public static final float GRAVITY_VOLUME = 3F;
	public static final int THRILL_TICKS = 60;
	public static final int THRILL_MAX = 3;
	public static final double THRILL_PER_STACK = 0.15;
	private static final Identifier THRILL_ID = Mayhem.id("thrill_of_hunt");

	private record Thrill(int stacks, int endTick) {
	}

	private static final Map<UUID, Thrill> THRILL = ServerMemory.map();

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

	/**
	 * 중력장(조준형, 2026-12-13 개편): 지정한 곳 1.6칸 위에 블랙홀이 생기고 {@link #GRAVITY_FORM_TICKS} 동안 우주 이펙트가 범위를
	 * 감싼 뒤, 남은 시간 동안 반경 안 모든 대상을 블랙홀로 끌어당긴다. 블랙홀(반경 {@link #GRAVITY_HOLE}칸)에 닿은 대상은 한 번
	 * {@link #GRAVITY_DAMAGE} × power 피해 + 구속 III 2초.
	 */
	public static boolean gravityWell(Skill.Context c) {
		if (c.pos() == null) {
			return false;
		}
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Vec3 center = Vec3.atBottomCenterOf(c.pos()).add(0, GRAVITY_HEIGHT, 0);
		WELLS.add(new Well(player.getUUID(), level, center, level.getServer().getTickCount(), GRAVITY_DAMAGE * c.power(),
				new java.util.HashSet<>()));
		com.mayhem.fx.SkillFx.spawn(level, center, "gravity_well", (float) GRAVITY_RADIUS, GRAVITY_TICKS, null);
		level.playSound(null, center.x, center.y, center.z, ModSounds.SKILL_GRAVITY_WELL, SoundSource.PLAYERS, GRAVITY_VOLUME, 1F);
		Skills.cue(player, "teleport", 10);
		return true;
	}

	private record Well(UUID owner, ServerLevel level, Vec3 center, int start, float damage, java.util.Set<UUID> hit) {
	}

	private static final List<Well> WELLS = ServerMemory.list();

	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(ExtraSkills::tickWells);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> WELLS.clear());
	}

	private static void tickWells(net.minecraft.server.MinecraftServer server) {
		if (WELLS.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		WELLS.removeIf(well -> {
			int age = now - well.start();
			ServerPlayer owner = server.getPlayerList().getPlayer(well.owner());
			if (age >= GRAVITY_TICKS || owner == null || owner.level() != well.level()) {
				return true;
			}
			ServerLevel level = well.level();
			Vec3 center = well.center();
			if (age < GRAVITY_FORM_TICKS) {
				return false;
			}
			if (age == GRAVITY_FORM_TICKS) {
				level.playSound(null, center.x, center.y, center.z, ModSounds.SKILL_GRAVITY_PULL, SoundSource.PLAYERS, GRAVITY_VOLUME, 1F);
			}
			net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(center, center).inflate(GRAVITY_RADIUS);
			boolean hitAny = false;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
					e -> Targets.canHit(owner, e) && e.getBoundingBox().getCenter().distanceToSqr(center) <= GRAVITY_RADIUS * GRAVITY_RADIUS)) {
				Vec3 body = e.getBoundingBox().getCenter();
				Vec3 pull = center.subtract(body);
				double distance = pull.length();
				double reach = GRAVITY_HOLE + Math.max(e.getBbWidth(), e.getBbHeight()) * 0.5;
				if (distance <= reach) {
					// 블랙홀 안: 붙잡아 두고 처음 닿은 한 번만 피해
					e.setDeltaMovement(pull.scale(0.5));
					if (well.hit().add(e.getUUID())) {
						SkillService.runGuarded(() -> com.mayhem.combat.AugmentDamage.deal(owner, e,
								owner.damageSources().indirectMagic(owner, owner), well.damage(), false));
						e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GRAVITY_SLOW_TICKS, 2), owner);
						level.sendParticles(ParticleTypes.REVERSE_PORTAL, body.x, body.y, body.z, 24, 0.3, 0.3, 0.3, 0.3);
						hitAny = true;
					} else if ((age - GRAVITY_FORM_TICKS) % GRAVITY_TICK_PERIOD == 0) {
						// 블랙홀 안에 머무는 동안 0.2초마다 지속 피해(2026-12-13 편집기)
						SkillService.runGuarded(() -> com.mayhem.combat.AugmentDamage.dealOverTime(owner, e,
								owner.damageSources().indirectMagic(owner, owner), GRAVITY_TICK_DAMAGE));
					}
				} else {
					// 가까울수록 빨라진다(0.3 → 0.9칸/tick), 중력은 상쇄
					double speed = Math.min(distance, 0.3 + 0.6 * (1 - distance / GRAVITY_RADIUS));
					e.setDeltaMovement(pull.normalize().scale(speed));
				}
				e.fallDistance = 0;
				e.needsSync = true;
				if (e instanceof ServerPlayer target) {
					target.connection.send(new ClientboundSetEntityMotionPacket(target));
				}
			}
			if (hitAny) {
				level.playSound(null, center.x, center.y, center.z, ModSounds.SKILL_GRAVITY_HIT, SoundSource.PLAYERS, GRAVITY_VOLUME * 0.7F, 1F);
			}
			if (age % 2 == 0) {
				// 범위 가장자리에서 블랙홀로 빨려 드는 입자
				for (int i = 0; i < 6; i++) {
					double a = level.getRandom().nextDouble() * Math.PI * 2;
					double y = (level.getRandom().nextDouble() - 0.5) * 2;
					double r = Math.sqrt(1 - y * y) * GRAVITY_RADIUS;
					level.sendParticles(ParticleTypes.PORTAL, center.x + Math.cos(a) * r, center.y + y * GRAVITY_RADIUS * 0.6,
							center.z + Math.sin(a) * r, 0, -Math.cos(a) * r, -y * GRAVITY_RADIUS * 0.6, -Math.sin(a) * r, 0.12);
				}
			}
			return false;
		});
	}
	public static void clear(ServerPlayer player) {
		THRILL.remove(player.getUUID());
	}
}
