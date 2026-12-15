package com.mayhem.combat;

import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skill;
import com.mayhem.skill.Skills;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 빙결(2026-12-13): 26.4 바닐라 상태 효과 {@code minecraft:freezing}(아이콘·눈송이 입자·동결 tick 누적, 동결 면역 몹에게는 걸리지
 * 않음)를 쓴다. 바닐라 효과는 단계를 보지 않으므로 빙결 II 이상은 단계마다 구속을 하나씩 더한다(II = 빙결 + 구속 I).
 * 걸자마자 얼어붙은 모습이 보이도록 동결 tick을 바로 채운다.
 * <ul>
 * <li>냉기술사 2 {@code mayhem:freeze_resist}: 동결 피해 × (1 − 값)</li>
 * <li>냉기술사 2 {@code mayhem:freeze_kill}: 내가 건 빙결의 동결 피해를 내 피해로(처치·피해량 표시)</li>
 * <li>냉기술사 4 {@code mayhem:frozen_armor_pierce}: 빙결된 적에게 피해를 주면 방어력 무시(LivingEntityStealthMixin)</li>
 * <li>얼음과 불의 춤 {@code mayhem:freeze_boost}: 내가 거는 빙결 +단계, {@code mayhem:own_fire_damage}: 내가 붙인 불 피해 ×(1+값)</li>
 * <li>빙판길 {@code mayhem:ice_path}(반경): 물 위를 걸으면 발밑 물을 살얼음으로(바닐라 차가운 걸음과 같은 블록)</li>
 * </ul>
 * 스킬: freeze(대상 power초), melee_freeze(근접일 때만), frost_zone(빙결 지대), blizzard(눈보라, 지점 지정형).
 */
public final class Frost {
	/** 빙결 지대: 반경·지속·주기 */
	public static final double ZONE_RADIUS = 16;
	public static final int ZONE_TICKS = 200;
	public static final float ZONE_DAMAGE = 2F;
	/** 눈보라: 반경·지속(3초, 0.2초마다 1.5 피해)·최대 시전 거리 */
	public static final double BLIZZARD_RADIUS = 4;
	public static final int BLIZZARD_TICKS = 60;
	public static final int BLIZZARD_PERIOD = 4;
	public static final float BLIZZARD_DAMAGE = 1.5F;
	public static final double BLIZZARD_RANGE = 24;

	private record Zone(UUID owner, ServerLevel level, Vec3 center, double radius, int endTick, int period, float damage,
			int amplifier, boolean follow) {
	}

	private static final List<Zone> ZONES = ServerMemory.list();

	private Frost() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Frost::tick);
	}

	/** 빙결 amplifier단계를 ticks 동안. source가 얼음과 불의 춤을 가졌으면 한 단계 위. @return 걸렸는지 */
	public static boolean freeze(LivingEntity target, int ticks, int amplifier, @Nullable LivingEntity source) {
		int level = amplifier + (source == null ? 0 : (int) Math.round(ModAttributes.value(source, ModAttributes.FREEZE_BOOST)));
		if (!target.addEffect(new MobEffectInstance(MobEffects.FREEZING, ticks, level), source)) {
			return false;
		}
		if (level >= 1) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, level - 1), source);
		}
		if (target.canFreeze()) {
			target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze()));
		}
		if (source instanceof ServerPlayer player && player != target && ModAttributes.value(player, ModAttributes.FREEZE_KILL) > 0) {
			// 냉기술사 2: 이 빙결로 생기는 동결 피해·처치를 시전자 몫으로
			FREEZE_OWNER.put(target, player);
			target.setLastHurtByPlayer(player, ticks + 20);
		}
		if (target.level() instanceof ServerLevel serverLevel) {
			serverLevel.sendParticles(ParticleTypes.SNOWFLAKE, target.getX(), target.getY() + target.getBbHeight() / 2,
					target.getZ(), 12, 0.3, 0.4, 0.3, 0.02);
		}
		return true;
	}

	private static final java.util.Map<LivingEntity, ServerPlayer> FREEZE_OWNER = new java.util.WeakHashMap<>();

	/** 냉기술사 2: 지금 얼어 있는 대상에게 빙결을 건 플레이어(접속 중이고 같은 차원일 때만) */
	public static @Nullable ServerPlayer freezeOwner(LivingEntity target) {
		ServerPlayer owner = FREEZE_OWNER.get(target);
		if (owner == null) {
			return null;
		}
		if (!frozen(target) || owner.isRemoved() || owner.level() != target.level()) {
			FREEZE_OWNER.remove(target);
			return null;
		}
		return owner;
	}

	public static boolean frozen(LivingEntity entity) {
		return entity.hasEffect(MobEffects.FREEZING) || entity.isFullyFrozen();
	}

	/** DamageHooks.modify: 동결 피해 저항, 내가 붙인 불 피해 증가 */
	public static float modify(LivingEntity target, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_FREEZING)) {
			double resist = ModAttributes.value(target, ModAttributes.FREEZE_RESIST);
			if (resist > 0) {
				amount *= (float) Math.max(0, 1 - resist);
			}
		}
		if (source.is(DamageTypeTags.IS_FIRE) && source.getEntity() == null
				&& target.getLastHurtByPlayer() instanceof ServerPlayer igniter && igniter != target) {
			double bonus = ModAttributes.value(igniter, ModAttributes.OWN_FIRE_DAMAGE);
			if (bonus > 0) {
				amount *= 1 + (float) bonus;
			}
		}
		return amount;
	}

	/** 냉기술사 4: 빙결된 대상에게 피해를 줄 때 무시할 방어력 */
	public static double armorPierce(DamageSource source, LivingEntity target) {
		// 2026-12-13: 근접뿐 아니라 내가 주는 모든 피해(투사체·증강 피해 포함)
		ServerPlayer attacker = source.getEntity() instanceof ServerPlayer p ? p
				: AugmentDamage.current() != null ? AugmentDamage.current().attacker() : null;
		if (attacker != null && attacker != target && frozen(target)) {
			return ModAttributes.value(attacker, ModAttributes.FROZEN_ARMOR_PIERCE);
		}
		return 0;
	}

	/** 증강 대상(Targets.canHit): 모든 생명체, 자신·아군·자기/아군 동물 제외. */
	public static boolean enemy(ServerPlayer player, LivingEntity e) {
		return Targets.canHit(player, e);
	}

	// ---- 스킬 ----

	/** 대상에게 빙결 I을 power초 */
	public static boolean freezeSkill(Skill.Context c) {
		return freezeSkill(c, 0);
	}

	/** 대상에게 빙결 II를 power초(서리 갑옷) */
	public static boolean deepFreeze(Skill.Context c) {
		return freezeSkill(c, 1);
	}

	private static boolean freezeSkill(Skill.Context c, int amplifier) {
		LivingEntity target = c.target();
		if (target == null || !target.isAlive()) {
			return false;
		}
		boolean frozen = freeze(target, Math.round(20 * c.power()), amplifier, c.player());
		if (frozen && target.level() instanceof ServerLevel level) {
			// 얼음 조각이 튀는 발동 연출(서리 갑옷·냉기 적중 공통)
			Vec3 at = target.getBoundingBox().getCenter();
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
					net.minecraft.world.level.block.Blocks.PACKED_ICE.defaultBlockState()), at.x, at.y, at.z, 18, 0.3, 0.4, 0.3, 0.15);
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 10, 0.3, 0.4, 0.3, 0.08);
		}
		return frozen;
	}

	/** 근접 공격일 때만 대상에게 빙결 I을 power초(냉기술사 3) */
	public static boolean meleeFreeze(Skill.Context c) {
		if (c.source() == null || !c.source().is(DamageTypes.PLAYER_ATTACK)) {
			return false;
		}
		return freezeSkill(c);
	}

	/** 빙결 지대: 주변 16칸을 10초 동안, 매초 2 피해(마법) + 빙결 II. 시전자를 따라간다. */
	public static boolean frostZone(Skill.Context c) {
		ServerPlayer player = c.player();
		ZONES.add(new Zone(player.getUUID(), player.level(), player.position(), ZONE_RADIUS,
				player.level().getServer().getTickCount() + Math.round(ZONE_TICKS * c.power()), 20, ZONE_DAMAGE * c.power(), 1,
				true));
		Skills.sound(player, ModSounds.SKILL_FROST, 1.2F);
		Skills.cue(player, "frenzy", 12);
		ring(player.level(), player.position(), ZONE_RADIUS, 1.5);
		com.mayhem.fx.SkillFx.spawn(player.level(), player.position(), "frost_zone", (float) ZONE_RADIUS,
				Math.round(ZONE_TICKS * c.power()), player);
		return true;
	}

	/** 눈보라(지점 지정, skill/Targeting): 지정한 곳 반경 4칸에 3초 동안 0.2초마다 1.5 피해 + 빙결 I. */
	public static boolean blizzard(Skill.Context c) {
		if (c.pos() == null) {
			return false;
		}
		ServerPlayer player = c.player();
		Vec3 center = Vec3.atBottomCenterOf(c.pos());
		ZONES.add(new Zone(player.getUUID(), player.level(), center, BLIZZARD_RADIUS,
				player.level().getServer().getTickCount() + BLIZZARD_TICKS, BLIZZARD_PERIOD, BLIZZARD_DAMAGE * c.power(), 0,
				false));
		// 메인 시전음 + 3초 동안 깔리는 바람(눈보라 지속 시간과 같은 길이)
		player.level().playSound(null, center.x, center.y, center.z, ModSounds.SKILL_BLIZZARD, net.minecraft.sounds.SoundSource.PLAYERS,
				1F, 1F);
		player.level().playSound(null, center.x, center.y, center.z, ModSounds.SKILL_BLIZZARD_BED,
				net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1F);
		Skills.cue(player, "frenzy", 10);
		com.mayhem.fx.SkillFx.spawn(player.level(), center, "blizzard", (float) BLIZZARD_RADIUS, BLIZZARD_TICKS, null);
		return true;
	}

	private static void ring(ServerLevel level, Vec3 center, double radius, double y) {
		int points = (int) Math.ceil(radius * 5);
		for (int i = 0; i < points; i++) {
			double angle = Math.PI * 2 * i / points;
			level.sendParticles(ParticleTypes.SNOWFLAKE, center.x + Math.cos(angle) * radius, center.y + y,
					center.z + Math.sin(angle) * radius, 1, 0.05, 0.3, 0.05, 0.0);
		}
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 2 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				icePath(player);
			}
		}
		if (ZONES.isEmpty()) {
			return;
		}
		boolean playing = GameState.get(server).allowsSkills();
		ZONES.removeIf(zone -> {
			ServerPlayer owner = server.getPlayerList().getPlayer(zone.owner());
			if (!playing || owner == null || !owner.isAlive() || now >= zone.endTick()
					|| zone.follow() && owner.level() != zone.level()) {
				return true;
			}
			Vec3 center = zone.follow() ? owner.position() : zone.center();
			ServerLevel level = zone.level();
			// 눈보라: 범위 안을 휘도는 눈. 지대: 둘레 고리
			if (zone.follow()) {
				if (now % 10 == 0) {
					ring(level, center, zone.radius(), 0.2);
				}
			} else {
				level.sendParticles(ParticleTypes.SNOWFLAKE, center.x, center.y + 3, center.z, 40, zone.radius() * 0.6, 2.2,
						zone.radius() * 0.6, 0.15);
				level.sendParticles(ParticleTypes.CLOUD, center.x, center.y + 6, center.z, 5, zone.radius() * 0.5, 0.3,
						zone.radius() * 0.5, 0.01);
				if (now % 10 == 0) {
					ring(level, center, zone.radius(), 0.2);
				}
			}
			if ((zone.endTick() - now) % zone.period() != 0) {
				return false;
			}
			double r2 = zone.radius() * zone.radius();
			boolean hit = false;
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(zone.radius(), 4,
					zone.radius()), e -> e.distanceToSqr(center.x, e.getY(), center.z) <= r2 && enemy(owner, e))) {
				hit |= AugmentDamage.dealOverTime(owner, target, owner.damageSources().indirectMagic(owner, owner), zone.damage());
				freeze(target, zone.period() + 20, zone.amplifier(), owner);
			}
			if (hit && !zone.follow() && (zone.endTick() - now) % 20 == 0) {
				level.playSound(null, center.x, center.y, center.z, net.minecraft.sounds.SoundEvents.PLAYER_HURT_FREEZE,
						net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1F);
			}
			return false;
		});
	}

	private static void icePath(ServerPlayer player) {
		double radius = ModAttributes.value(player, ModAttributes.ICE_PATH);
		if (radius <= 0 || !player.onGround() || player.isSpectator()) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos feet = player.blockPosition();
		int r = (int) Math.ceil(radius);
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, -1, -r), feet.offset(r, -1, r))) {
			if (pos.distToCenterSqr(player.getX(), pos.getY() + 0.5, player.getZ()) > radius * radius) {
				continue;
			}
			var state = level.getBlockState(pos);
			if (state.getBlock() instanceof LiquidBlock && state.getFluidState().is(Fluids.WATER)
					&& state.getFluidState().isSource() && level.getBlockState(pos.above()).isAir()) {
				level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
				level.scheduleTick(pos, Blocks.FROSTED_ICE, 60 + player.getRandom().nextInt(60));
			}
		}
	}

	public static void init() {
	}
}
