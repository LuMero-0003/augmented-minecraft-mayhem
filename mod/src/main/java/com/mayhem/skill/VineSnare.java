package com.mayhem.skill;

import com.mayhem.combat.Targets;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 덩굴 올가미(2026-12-14, 배틀로얄 전용 농부 증강, 조준형): 지정 위치 반경 {@link #RADIUS}칸 안의 대상을
 * {@link #SECONDS} × power초 동안 구속 IV로 묶는다. 판정 원과 같은 크기의 덩굴 입자 고리, 시전음·적중음 1번.
 */
public final class VineSnare {
	public static final double RADIUS = 4;
	public static final double RANGE = 24;
	public static final float SECONDS = 3;

	private VineSnare() {
	}

	public static boolean cast(Skill.Context c) {
		if (c.pos() == null) {
			return false;
		}
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Vec3 center = Vec3.atBottomCenterOf(c.pos()).add(0, 1, 0);
		int ticks = Math.round(SECONDS * c.power() * 20);
		int hit = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(RADIUS, 2, RADIUS),
				e -> e.isAlive() && e.position().distanceToSqr(center.x, e.getY(), center.z) <= RADIUS * RADIUS
						&& Targets.canHit(player, e))) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 3), player);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.VINE.defaultBlockState()), target.getX(),
					target.getY() + 0.3, target.getZ(), 20, 0.3, 0.4, 0.3, 0.05);
			hit++;
		}
		// 판정 범위와 같은 크기의 고리 + 안쪽 채움
		for (int i = 0; i < 48; i++) {
			double angle = Math.PI * 2 * i / 48;
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, center.x + Math.cos(angle) * RADIUS, center.y - 0.8,
					center.z + Math.sin(angle) * RADIUS, 1, 0, 0.1, 0, 0);
		}
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.VINE.defaultBlockState()), center.x, center.y - 0.7,
				center.z, 60, RADIUS * 0.5, 0.1, RADIUS * 0.5, 0.05);
		level.playSound(null, center.x, center.y, center.z, ModSounds.SKILL_BAIT, SoundSource.PLAYERS, 1F, 0.7F);
		if (hit > 0) {
			level.playSound(null, center.x, center.y, center.z, ModSounds.SKILL_EARTHQUAKE, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		Skills.cue(player, "shockwave", 8);
		return true;
	}
}