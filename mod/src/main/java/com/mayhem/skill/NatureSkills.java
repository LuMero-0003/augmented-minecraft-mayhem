package com.mayhem.skill;

import com.mayhem.ServerMemory;
import com.mayhem.combat.AugmentDamage;
import com.mayhem.combat.Targets;
import com.mayhem.fx.SkillFx;
import com.mayhem.pet.Companion;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 2026-12-14 액티브: 미끼(bait), 지진(earthquake), 해일(tidal_wave). 판정 범위와 같은 크기의 입자·월드 이펙트를 낸다.
 */
public final class NatureSkills {
	public static final double BAIT_RANGE = 12;
	public static final double BAIT_RADIUS = 16;
	public static final int BAIT_TICKS = 200;
	public static final double QUAKE_LENGTH = 12;
	public static final double QUAKE_HALF_WIDTH = 1.5;
	public static final double WAVE_LENGTH = 10;
	public static final double WAVE_HALF_WIDTH = 2;

	private record Bait(UUID owner, ServerLevel level, Vec3 pos, int end) {
	}

	private static final List<Bait> BAITS = ServerMemory.list();

	/** 해일 물소리(2026-12-14 사용자 선택 C3): 시전음 뒤 3 tick마다 6번, 크기 100% → 30%, 파도 앞머리 위치에서 */
	private record WaveSound(ServerLevel level, Vec3 origin, Vec3 dir, int start) {
	}

	private static final List<WaveSound> WAVE_SOUNDS = ServerMemory.list();
	public static final int WAVE_SOUND_INTERVAL = 3;
	public static final int WAVE_SOUND_COUNT = 6;
	private static final float WAVE_VOLUME = 1.2F;
	/** 파도 이펙트 수명(tick), SkillFxBatch.tidalWave의 진행과 같게 위치를 맞춘다 */
	private static final int WAVE_FX_TICKS = 20;

	private NatureSkills() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NatureSkills::tick);
	}

	private static Vec3 flatLook(ServerPlayer player) {
		Vec3 look = player.getLookAngle().multiply(1, 0, 1);
		return look.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, player.getYRot()) : look.normalize();
	}

	/** 앞쪽 띠(길이 length, 반폭 half) 안 대상 */
	private static List<LivingEntity> lane(ServerPlayer player, double length, double half) {
		Vec3 dir = flatLook(player);
		Vec3 origin = player.position();
		AABB box = new AABB(origin, origin.add(dir.scale(length))).inflate(half + 1, 2.5, half + 1);
		return player.level().getEntitiesOfClass(LivingEntity.class, box, e -> {
			if (!Targets.canHit(player, e)) {
				return false;
			}
			Vec3 to = e.position().subtract(origin);
			double along = to.dot(dir);
			double side = to.subtract(dir.scale(along)).multiply(1, 0, 1).length();
			return along >= -0.5 && along <= length && side <= half + e.getBbWidth() * 0.5 && Math.abs(to.y) <= 3;
		});
	}

	// ---- 미끼 ----

	public static boolean bait(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 end = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(BAIT_RANGE)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, player)).getLocation();
		BAITS.add(new Bait(player.getUUID(), level, end, level.getServer().getTickCount() + Math.round(BAIT_TICKS * c.power())));
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.COOKED_BEEF), end.x, end.y + 0.3, end.z, 16,
				0.2, 0.2, 0.2, 0.1);
		Skills.sound(player, ModSounds.SKILL_BAIT, 1F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		WAVE_SOUNDS.removeIf(wave -> {
			int elapsed = now - wave.start();
			if (elapsed <= 0 || elapsed % WAVE_SOUND_INTERVAL != 0) {
				return elapsed > WAVE_SOUND_INTERVAL * WAVE_SOUND_COUNT;
			}
			int index = elapsed / WAVE_SOUND_INTERVAL - 1;
			float t = Math.min(1F, elapsed / (WAVE_FX_TICKS - 4F));
			float ease = 1F - (1F - t) * (1F - t) * (1F - t);
			Vec3 at = wave.origin().add(wave.dir().scale(0.8 + (WAVE_LENGTH - 0.8) * ease));
			float volume = WAVE_VOLUME * (1F - index * 0.7F / (WAVE_SOUND_COUNT - 1));
			wave.level().playSound(null, at.x, at.y, at.z, ModSounds.SKILL_TIDAL_WAVE_LOOP, net.minecraft.sounds.SoundSource.PLAYERS,
					volume, 1F);
			return index >= WAVE_SOUND_COUNT - 1;
		});
		BAITS.removeIf(bait -> {
			ServerPlayer owner = server.getPlayerList().getPlayer(bait.owner());
			if (now >= bait.end() || owner == null) {
				return true;
			}
			if (now % 10 == 0) {
				for (Mob mob : bait.level().getEntitiesOfClass(Mob.class, new AABB(bait.pos(), bait.pos()).inflate(BAIT_RADIUS),
						m -> m.isAlive() && Companion.of(m) == null && !(m instanceof OwnableEntity o && o.getOwnerReference() != null)
								&& !m.is(com.mayhem.augment.NetheriteRewards.BOSSES))) {
					if (mob.distanceToSqr(bait.pos()) > 2.5) {
						mob.setTarget(null);
						mob.getNavigation().moveTo(bait.pos().x, bait.pos().y, bait.pos().z, 1.2);
					}
				}
				bait.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, bait.pos().x, bait.pos().y + 0.4, bait.pos().z, 4, 0.3, 0.2, 0.3, 0);
			}
			return false;
		});
	}

	// ---- 지진 ----

	public static boolean earthquake(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Vec3 dir = flatLook(player);
		for (LivingEntity e : lane(player, QUAKE_LENGTH, QUAKE_HALF_WIDTH)) {
			AugmentDamage.deal(player, e, level.damageSources().playerAttack(player), 6 * c.power(), false);
			e.setDeltaMovement(e.getDeltaMovement().multiply(0.3, 0, 0.3).add(0, 0.9, 0));
			e.needsSync = true;
		}
		for (double d = 0.5; d <= QUAKE_LENGTH; d += 0.75) {
			Vec3 at = player.position().add(dir.scale(d));
			BlockPos below = BlockPos.containing(at).below();
			BlockState ground = level.getBlockState(below);
			if (!ground.isAir()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, 8, QUAKE_HALF_WIDTH * 0.5,
						0.2, QUAKE_HALF_WIDTH * 0.5, 0.15);
			}
		}
		SkillFx.spawn(level, player.position(), "earthquake", (float) QUAKE_LENGTH, 24, null, player.getYRot(), 0);
		Skills.sound(player, ModSounds.SKILL_EARTHQUAKE, 1.2F);
		Skills.cue(player, "shockwave", 12);
		return true;
	}

	// ---- 해일 ----

	public static boolean tidalWave(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Vec3 dir = flatLook(player);
		for (LivingEntity e : lane(player, WAVE_LENGTH, WAVE_HALF_WIDTH)) {
			AugmentDamage.deal(player, e, level.damageSources().drown(), 2 * c.power(), false);
			e.setDeltaMovement(e.getDeltaMovement().scale(0.2).add(dir.scale(1.8)).add(0, 0.45, 0));
			e.needsSync = true;
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), player);
			e.clearFire();
		}
		for (double d = 0.5; d <= WAVE_LENGTH; d += 0.75) {
			Vec3 at = player.position().add(dir.scale(d));
			level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.6, at.z, 10, WAVE_HALF_WIDTH * 0.5, 0.4, WAVE_HALF_WIDTH * 0.5, 0.2);
			level.sendParticles(ParticleTypes.BUBBLE_POP, at.x, at.y + 1.2, at.z, 4, WAVE_HALF_WIDTH * 0.5, 0.4, WAVE_HALF_WIDTH * 0.5, 0.05);
		}
		SkillFx.spawn(level, player.position(), "tidal_wave", (float) WAVE_LENGTH, 20, null, player.getYRot(), 0);
		Skills.sound(player, ModSounds.SKILL_TIDAL_WAVE, WAVE_VOLUME);
		WAVE_SOUNDS.add(new WaveSound(level, player.position(), dir, level.getServer().getTickCount()));
		return true;
	}
}
