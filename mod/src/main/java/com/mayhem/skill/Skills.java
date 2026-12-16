package com.mayhem.skill;

import com.mayhem.network.VisualCuePayload;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 임시 스킬 모음(기능 검증용). 정식 스킬은 콘텐츠 단계에서 추가한다.
 * 체감 3요소를 항상 같이 낸다: 게임 효과 + 주변 모두에게 보이는 파티클·위치 효과음 + 사용자 화면 연출(VisualCue).
 */
public final class Skills {
	private static final Map<String, Skill> SKILLS = Map.ofEntries(
			Map.entry("dash", Skills::dash),
			Map.entry("shockwave", Skills::shockwave),
			Map.entry("berserk", Skills::berserk),
			Map.entry("lifesteal", Skills::lifesteal),
			Map.entry("second_wind", Skills::secondWind),
			Map.entry("frenzy", Skills::frenzy),
			Map.entry("teleport", Skills::teleport),
			Map.entry("thorns", Skills::thorns),
			Map.entry("ignite", Skills::ignite),
			Map.entry("fever", Skills::fever),
			Map.entry("drop_item", Skills::dropItem),
			Map.entry("fragment", Skills::fragment),
			Map.entry("rampage", Skills::rampage),
			Map.entry("vanish", com.mayhem.stealth.Assassin::vanish),
			Map.entry("shadow_step", com.mayhem.stealth.Assassin::shadowStep),
			Map.entry("spin_slash", com.mayhem.combat.Swordsman::spinSlash),
			Map.entry("lightning", com.mayhem.combat.Swordsman::lightning),
			Map.entry("melee_ignite", com.mayhem.combat.Pyromancer::meleeIgnite),
			Map.entry("fire_zone", com.mayhem.combat.Pyromancer::fireZone),
			Map.entry("dragon_breath", com.mayhem.combat.Pyromancer::dragonBreath),
			Map.entry("ink", com.mayhem.combat.Pyromancer::ink),
			Map.entry("body_slam", com.mayhem.combat.Pyromancer::bodySlam),
			Map.entry("freeze", com.mayhem.combat.Frost::freezeSkill),
			Map.entry("deep_freeze", com.mayhem.combat.Frost::deepFreeze),
			Map.entry("melee_freeze", com.mayhem.combat.Frost::meleeFreeze),
			Map.entry("melee_bleed", com.mayhem.combat.Bleed::meleeBleed),
			Map.entry("frost_zone", com.mayhem.combat.Frost::frostZone),
			Map.entry("blizzard", com.mayhem.combat.Frost::blizzard),
			Map.entry("healing_bell", com.mayhem.combat.Cleric::healingBell),
			Map.entry("turret", com.mayhem.engineer.Engineer::turret),
			Map.entry("tnt_toss", com.mayhem.engineer.Engineer::tntToss),
			Map.entry("flame_dash", MoreSkills::flameDash),
			Map.entry("meteor", MoreSkills::meteor),
			Map.entry("war_drum", MoreSkills::warDrum),
			Map.entry("titan", MoreSkills::titan),
			Map.entry("sonic_blast", MoreSkills::sonicBlast),
			Map.entry("smoke_bomb", MoreSkills::smokeBomb),
			Map.entry("summon_storm", MoreSkills::summonStorm),
			Map.entry("call_trader", MoreSkills::callTrader),
			Map.entry("time_rewind", MoreSkills::timeRewind),
			Map.entry("bee_lord", MoreSkills::beeLord),
			Map.entry("bonus_xp", ExtraSkills::bonusXp),
			Map.entry("soul_absorb", ExtraSkills::soulAbsorb),
			Map.entry("thrill", ExtraSkills::thrill),
			Map.entry("kill_heal", ExtraSkills::killHeal),
			Map.entry("gravity_well", ExtraSkills::gravityWell),
			Map.entry("vine_snare", VineSnare::cast),
			// 2026-12-16 배틀로얄 전용 방어 증강
			Map.entry("nimble_retreat", com.mayhem.combat.Guards::nimbleRetreat),
			Map.entry("portable_cover", com.mayhem.build.Builder::portableCover),
			Map.entry("emergency_barrier", DefenseSkills::emergencyBarrier),
			Map.entry("iron_will", DefenseSkills::ironWill),
			Map.entry("blade_ward", DefenseSkills::bladeWard),
			Map.entry("decoy", DefenseSkills::decoy),
			Map.entry("bramble_wall", DefenseSkills::brambleWall),
			Map.entry("ice_shell", DefenseSkills::iceShell),
			Map.entry("phase_shift", DefenseSkills::phaseShift),
			Map.entry("guardian_dome", DefenseSkills::guardianDome),
			Map.entry("karma", DefenseSkills::karma),
			Map.entry("wound_rewind", DefenseSkills::woundRewind),
			Map.entry("time_slow", com.mayhem.combat.TimeWarp::timeSlow),
			Map.entry("sandevistan", com.mayhem.combat.TimeWarp::sandevistan),
			// 2026-12-14 편집기 반영
			Map.entry("frozen_moment", com.mayhem.combat.TimeWarp::frozenMoment),
			Map.entry("blood_magic", com.mayhem.combat.BloodArts::bloodMagic),
			Map.entry("blessing", com.mayhem.combat.Survivor::blessing),
			Map.entry("thunder_god", com.mayhem.combat.Storm::thunderGod),
			Map.entry("bait", NatureSkills::bait),
			Map.entry("instant_fort", com.mayhem.build.Builder::instantFort),
			Map.entry("earthquake", NatureSkills::earthquake),
			Map.entry("tidal_wave", NatureSkills::tidalWave));
	/** 순간이동 최대 거리(power 1 기준) */
	public static final double TELEPORT_RANGE = 20;

	private Skills() {
	}

	public static Skill get(String id) {
		return SKILLS.get(id);
	}

	public static boolean exists(String id) {
		return SKILLS.containsKey(id);
	}

	/** 바라보는 방향(수평)으로 빠르게 돌진. 착지 피해 없음. */
	private static boolean dash(Skill.Context c) {
		ServerPlayer player = c.player();
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return false;
		}
		Vec3 push = flat.normalize().scale(1.9 * c.power()).add(0, 0.25, 0);
		player.setDeltaMovement(push);
		FallGuard.protect(player);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
		player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 12, 0, false, false, false));
		ServerLevel level = player.level();
		for (int i = 0; i < 6; i++) {
			Vec3 at = player.position().subtract(push.scale(i * 0.35));
			particles(level, ParticleTypes.GUST, at.x, at.y + 0.9, at.z, 1, 0.1);
			particles(level, ParticleTypes.CLOUD, at.x, at.y + 0.4, at.z, 4, 0.25);
		}
		sound(player, ModSounds.SKILL_DASH, 1F);
		cue(player, "dash", 10);
		return true;
	}

	/** 충격파: 앞쪽 공중으로 도약한 뒤 내리꽂아, 착지한 자리에서 {@link #shockwaveSlam}(2026-12-12, {@link GroundSlam}). */
	private static boolean shockwave(Skill.Context c) {
		ServerPlayer player = c.player();
		if (!GroundSlam.leap(player, c.power())) {
			return false;
		}
		player.level().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 12, 0.4, 0.05, 0.4, 0.05);
		sound(player, ModSounds.SKILL_DASH, 0.8F);
		return true;
	}

	/** 착지 순간: 주변을 내려쳐 피해와 넉백. 반경 5 × power. PVP 금지 상황에서는 플레이어에게 피해가 막힌다(넉백도 없음). */
	public static void shockwaveSlam(ServerPlayer player, float power) {
		ServerLevel level = player.level();
		double radius = 5 * power;
		List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
				new AABB(player.blockPosition()).inflate(radius), e -> com.mayhem.combat.Targets.canHit(player, e)
						&& e.distanceToSqr(player) <= radius * radius);
		for (LivingEntity target : targets) {
			boolean hurt = com.mayhem.combat.AugmentDamage.deal(player, target, player.damageSources().playerAttack(player), 6F * power, false);
			if (hurt) {
				// 바깥쪽 + 위로 띄운다(플레이어는 속도 패킷으로 즉시 반영)
				Vec3 away = target.position().subtract(player.position()).multiply(1, 0, 1);
				Vec3 push = (away.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 0) : away.normalize().scale(1.3)).add(0, 0.55, 0);
				target.setDeltaMovement(target.getDeltaMovement().add(push));
				if (target instanceof ServerPlayer hitPlayer) {
					hitPlayer.connection.send(new ClientboundSetEntityMotionPacket(hitPlayer));
				}
			}
		}
		// 판정 반경과 같은 바깥 고리 + 안쪽 고리(퍼져 나가는 느낌)
		int ring = (int) Math.ceil(radius * 6);
		for (int i = 0; i < ring; i++) {
			double angle = Math.PI * 2 * i / ring;
			double x = player.getX() + Math.cos(angle) * radius;
			double z = player.getZ() + Math.sin(angle) * radius;
			level.sendParticles(ParticleTypes.DUST_PLUME, x, player.getY() + 0.1, z, 2, 0.1, 0.05, 0.1, 0.01);
			if (i % 3 == 0) {
				particles(level, ParticleTypes.EXPLOSION, x, player.getY() + 0.3, z, 1, 0.05);
			}
			double half = radius * 0.5;
			level.sendParticles(ParticleTypes.CLOUD, player.getX() + Math.cos(angle) * half, player.getY() + 0.15,
					player.getZ() + Math.sin(angle) * half, 1, 0, 0, 0, 0.05);
		}
		particles(level, ParticleTypes.SONIC_BOOM, player.getX(), player.getY() + 0.5, player.getZ(), 1, 0);
		// 월드 이펙트(퍼지는 링·바닥 균열·먼지 벽, 클라이언트 SkillFxRenderer): 시전 자리에 남는다
		com.mayhem.fx.SkillFx.spawn(level, player.position(), "shockwave", (float) radius, 34, null);
		// 발밑 블록 조각이 링을 따라 튄다
		var ground = level.getBlockState(player.blockPosition().below());
		if (!ground.isAir()) {
			var debris = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ground);
			int pieces = (int) Math.ceil(radius * 6);
			for (int i = 0; i < pieces; i++) {
				double angle = Math.PI * 2 * i / pieces;
				double r = radius * (0.35 + 0.6 * player.getRandom().nextDouble());
				level.sendParticles(debris, player.getX() + Math.cos(angle) * r, player.getY() + 0.2,
						player.getZ() + Math.sin(angle) * r, 4, 0.2, 0.1, 0.2, 0.15);
			}
		}
		sound(player, ModSounds.SKILL_SHOCKWAVE, 1.2F);
		cue(player, "shockwave", 14);
	}

	/** 광폭화: 8초 × power 동안 힘 II + 신속 I. 화면 가장자리가 붉게 맥동한다. */
	private static boolean berserk(Skill.Context c) {
		ServerPlayer player = c.player();
		int duration = Math.round(160 * c.power());
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, duration, 1));
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, duration, 0));
		particles(player.level(), ParticleTypes.ANGRY_VILLAGER, player.getX(), player.getY() + 1.2, player.getZ(), 6, 0.5);
		particles(player.level(), ParticleTypes.FLAME, player.getX(), player.getY() + 0.8, player.getZ(), 30, 0.6);
		sound(player, ModSounds.SKILL_BERSERK, 1F);
		cue(player, "rage", duration);
		return true;
	}

	/** 흡혈: 준 피해의 25% × power 회복. */
	private static boolean lifesteal(Skill.Context c) {
		ServerPlayer player = c.player();
		float heal = c.amount() * 0.25F * c.power();
		// 혈귀 2(2026-12-14): 출혈 중인 대상에게서 흡혈 ×(1 + bleed_lifesteal)
		if (c.target() != null && c.target().hasEffect(com.mayhem.combat.Bleed.BLEEDING)) {
			heal *= 1 + (float) com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.BLEED_LIFESTEAL);
		}
		if (heal <= 0 || player.getHealth() >= player.getMaxHealth()) {
			return false;
		}
		player.heal(heal);
		LivingEntity target = c.target();
		if (target != null) {
			particles(player.level(), ParticleTypes.DAMAGE_INDICATOR, target.getX(), target.getY() + 1, target.getZ(), 6, 0.3);
		}
		particles(player.level(), ParticleTypes.HEART, player.getX(), player.getY() + 1.8, player.getZ(), 2, 0.3);
		sound(player, ModSounds.SKILL_LIFESTEAL, 0.8F);
		cue(player, "lifesteal", 8);
		return true;
	}

	/** 기사회생: 흡수 II 10초 + 재생 II 5초. */
	private static boolean secondWind(Skill.Context c) {
		ServerPlayer player = c.player();
		player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, Math.round(200 * c.power()), 1));
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Math.round(100 * c.power()), 1));
		particles(player.level(), ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY() + 1, player.getZ(), 40, 0.6);
		sound(player, ModSounds.SKILL_SECOND_WIND, 1F);
		cue(player, "second_wind", 30);
		return true;
	}

	/**
	 * 질주(전사 배틀로얄 5단계): 재생 II 6초 × power, 이동 속도 증가는 같은 시간 동안
	 * scaled_attribute(source rampage)가 맡는다.
	 */
	private static boolean rampage(Skill.Context c) {
		ServerPlayer player = c.player();
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Math.round(120 * c.power()), 1));
		com.mayhem.augment.BuffTimers.mark(player, "rampage");
		particles(player.level(), ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1, player.getZ(), 20, 0.5);
		sound(player, ModSounds.SKILL_FRENZY, 0.9F);
		cue(player, "frenzy", 16);
		return true;
	}

	/** 연쇄 처치: 신속 II + 성급함 II 6초. */
	private static boolean frenzy(Skill.Context c) {
		ServerPlayer player = c.player();
		int duration = Math.round(120 * c.power());
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, duration, 1));
		player.addEffect(new MobEffectInstance(MobEffects.HASTE, duration, 1));
		particles(player.level(), ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1, player.getZ(), 20, 0.5);
		sound(player, ModSounds.SKILL_FRENZY, 0.9F);
		cue(player, "frenzy", 16);
		return true;
	}

	/** 순간이동: 바라보는 위치(블록이면 그 앞)로 최대 20 × power칸. 설 자리가 없으면 발동하지 않는다. */
	private static boolean teleport(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		double range = TELEPORT_RANGE * c.power();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, player));
		// 맞은 지점에서 몸 반 칸만큼 물러난 곳을 발 위치 후보로, 서지 못하면 시선 방향으로 조금씩 당긴다
		Vec3 end = hit.getLocation().subtract(look.scale(0.5));
		Vec3 from = player.position();
		for (double back = 0; back <= range; back += 0.5) {
			Vec3 feet = end.subtract(look.scale(back)).subtract(0, player.getEyeHeight(), 0);
			for (double up = 0; up <= 1.0; up += 0.5) {
				Vec3 at = feet.add(0, up, 0);
				if (at.distanceToSqr(from) < 4) {
					return false;
				}
				if (level.noCollision(player, player.getBoundingBox().move(at.subtract(from)))) {
					particles(level, ParticleTypes.PORTAL, from.x, from.y + 1, from.z, 40, 0.5);
					player.teleportTo(at.x, at.y, at.z);
					player.resetFallDistance();
					Voidwalker.onTeleport(player);
					particles(level, ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1, at.z, 40, 0.5);
					sound(player, ModSounds.SKILL_TELEPORT, 1F);
					cue(player, "teleport", 8);
					return true;
				}
			}
		}
		return false;
	}

	/** 고슴도치: 근접 공격을 받으면 반경 3칸 적에게 4 × power 피해(가시). 투사체·폭발에는 반응하지 않는다. */
	private static boolean thorns(Skill.Context c) {
		DamageSource source = c.source();
		if (source == null || !(source.getEntity() instanceof LivingEntity) || source.getDirectEntity() != source.getEntity()
				|| source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		double radius = 3;
		List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
				new AABB(player.blockPosition()).inflate(radius), e -> com.mayhem.combat.Targets.canHit(player, e)
						&& e.distanceToSqr(player) <= radius * radius);
		for (LivingEntity target : targets) {
			com.mayhem.combat.AugmentDamage.deal(player, target, player.damageSources().thorns(player), 4F * c.power(), false);
		}
		// 판정 반경(3칸)을 그리는 가시 고리
		for (int i = 0; i < 20; i++) {
			double angle = Math.PI * 2 * i / 20;
			double x = player.getX() + Math.cos(angle) * radius;
			double z = player.getZ() + Math.sin(angle) * radius;
			level.sendParticles(ParticleTypes.CRIT, x, player.getY() + 0.8, z, 2, 0.05, 0.4, 0.05, 0.0);
			level.sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX() + Math.cos(angle) * radius * 0.5,
					player.getY() + 1, player.getZ() + Math.sin(angle) * radius * 0.5, 1, 0, 0, 0, 0.3);
		}
		sound(player, ModSounds.SKILL_THORNS, 1F);
		cue(player, "thorns", 8);
		return true;
	}

	/** 대상을 3 × power초 동안 불태운다. */
	private static boolean ignite(Skill.Context c) {
		LivingEntity target = c.target();
		if (target == null || !target.isAlive() || target.fireImmune()) {
			return false;
		}
		com.mayhem.combat.DamageHooks.ignite(c.player(), target, 3F * c.power());
		particles(c.player().level(), ParticleTypes.FLAME, target.getX(), target.getY() + 1, target.getZ(), 10, 0.3);
		return true;
	}

	/** 피버 타임: 성급함 IV 5 × power초. */
	private static boolean fever(Skill.Context c) {
		ServerPlayer player = c.player();
		player.addEffect(new MobEffectInstance(MobEffects.HASTE, Math.round(100 * c.power()), 3));
		particles(player.level(), ParticleTypes.WAX_ON, player.getX(), player.getY() + 1, player.getZ(), 20, 0.5);
		sound(player, ModSounds.SKILL_FEVER, 1F);
		return true;
	}

	/** 캔 블록 자리에 item을 1 ~ power개 떨군다(MINE 전용). */
	private static boolean dropItem(Skill.Context c) {
		if (c.pos() == null || c.item() == null) {
			return false;
		}
		var item = BuiltInRegistries.ITEM.getOptional(c.item());
		if (item.isEmpty()) {
			return false;
		}
		int max = Math.max(1, Math.round(c.power()));
		int count = 1 + c.player().getRandom().nextInt(max);
		Block.popResource(c.player().level(), c.pos(), new ItemStack(item.get(), count));
		particles(c.player().level(), ParticleTypes.HAPPY_VILLAGER, c.pos().getX() + 0.5, c.pos().getY() + 0.5,
				c.pos().getZ() + 0.5, 6, 0.3);
		sound(c.player(), ModSounds.SKILL_BONUS_DROP, 0.8F);
		return true;
	}

	/** 증강 조각 round(power)개(최소 1). */
	private static boolean fragment(Skill.Context c) {
		int amount = Math.max(1, Math.round(c.power()));
		com.mayhem.augment.AugmentService.addFragments(c.player(), amount);
		c.player().sendSystemMessage(net.minecraft.network.chat.Component.translatable("mayhem.skill.fragment", amount), true);
		sound(c.player(), ModSounds.SKILL_BONUS_DROP, 0.8F);
		return true;
	}

	private static void particles(ServerLevel level, ParticleOptions type, double x, double y, double z, int count,
			double spread) {
		level.sendParticles(type, x, y, z, count, spread, spread, spread, 0.02);
	}

	/** 플레이어 위치에서 재생(주변 플레이어 모두 들음). */
	public static void sound(ServerPlayer player, Holder<SoundEvent> sound, float volume) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume,
				0.95F + player.getRandom().nextFloat() * 0.1F);
	}

	/** 사용자 본인 화면 연출(후처리). 다른 플레이어에게는 보내지 않는다. */
	public static void cue(ServerPlayer player, String cue, int ticks) {
		if (!ServerPlayNetworking.canSend(player, VisualCuePayload.TYPE)) {
			return;
		}
		ServerPlayNetworking.send(player, new VisualCuePayload(cue, ticks));
	}
}
