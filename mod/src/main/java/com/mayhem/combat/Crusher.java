package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.augment.ModAttributes;
import com.mayhem.fx.SkillFx;
import com.mayhem.game.GameState;
import com.mayhem.skill.FallGuard;
import com.mayhem.skill.ModSounds;
import com.mayhem.skill.Skills;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 분쇄자 시너지·착지 증강(2026-12-14). 착지는 서버 tick마다 공중에 있던 동안의 최대 낙하 거리를 기억했다가 땅에 닿은 tick에 판정한다.
 * <ul>
 * <li>{@code landing_shock}(분쇄자 4): {@link #SHOCK_FALL}칸 이상에서 떨어지면 작은 충격파.</li>
 * <li>{@code heavy_landing}(묵직한 착지): {@link #HEAVY_FALL}칸 넘게 떨어지는 동안 중력 2배(낙하 피해 감소는 JSON 속성).</li>
 * <li>{@code superhero_landing}: 땅에서 {@link #HERO_HEIGHT}칸 이상 높이에서 웅크리면 급강하, 착지 시 낙하 피해 없음·주변 밀쳐냄·
 * 1.5초 이동 불가 + 완전 무적({@link Survivor#invulnerable}).</li>
 * <li>{@code mace_radius}(분쇄자 3): 철퇴 강타 넉백 범위 ×(1 + 값).</li>
 * <li>거신화(titan) 중 착지: 폭발. {@link #TITAN_BREAK_FALL}칸 이상 떨어졌을 때만 블록도 부순다. {@link #startTitan}</li>
 * </ul>
 */
public final class Crusher {
	public static final double SHOCK_FALL = 4;
	public static final double SHOCK_RADIUS = 3;
	public static final double HEAVY_FALL = 5;
	public static final double HERO_HEIGHT = 8;
	public static final double HERO_RADIUS = 4;
	public static final int HERO_LOCK_TICKS = 30;
	public static final double TITAN_RADIUS = 4;
	/** 이만큼 떨어져 착지해야 블록을 부순다: 폭발로 파인 구덩이에 떨어져 다시 터지며 끝없이 파고들지 않게 */
	public static final double TITAN_BREAK_FALL = 6;
	public static final float TITAN_BREAK_POWER = 4F;
	/** 피해·밀쳐냄은 slam이 주므로 폭발은 블록만 부순다 */
	private static final net.minecraft.world.level.ExplosionDamageCalculator BLOCKS_ONLY =
			new net.minecraft.world.level.ExplosionDamageCalculator() {
				@Override
				public boolean shouldDamageEntity(net.minecraft.world.level.Explosion explosion, net.minecraft.world.entity.Entity entity) {
					return false;
				}

				@Override
				public float getKnockbackMultiplier(net.minecraft.world.entity.Entity entity) {
					return 0;
				}
			};
	private static final Identifier HEAVY_ID = Mayhem.id("heavy_landing");

	private static final Map<UUID, Double> PEAK_FALL = ServerMemory.map();
	private static final Map<UUID, Boolean> DIVING = ServerMemory.map();
	private record Titan(int end, float power) {
	}
	private static final Map<UUID, Titan> TITAN = ServerMemory.map();
	/** 슈퍼 히어로 랜딩 착지 뒤 다시 쓸 수 있는 tick(블록 모서리에 걸쳐 착지·발동이 반복되던 버그, 2026-12-14) */
	private static final Map<UUID, Integer> HERO_READY = ServerMemory.map();
	public static final int HERO_COOLDOWN_TICKS = 20;

	private Crusher() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(p -> tick(server, p)));
		DamageCredit.DEALT.register(Crusher::maceSmash);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			PEAK_FALL.remove(id);
			DIVING.remove(id);
			TITAN.remove(id);
			HERO_READY.remove(id);
		});
	}

	public static void resetCooldowns(ServerPlayer player) {
		HERO_READY.remove(player.getUUID());
	}

	public static void startTitan(ServerPlayer player, int ticks, float power) {
		TITAN.put(player.getUUID(), new Titan(player.level().getServer().getTickCount() + ticks, power));
	}

	private static void tick(MinecraftServer server, ServerPlayer player) {
		UUID id = player.getUUID();
		// 새로 누를 때만이 아니라 누르고 있는 동안에도 발동(2026-12-14: 관전에서 웅크린 채 서바이벌로 바꾸면 발동하지 않던 문제)
		boolean shift = player.getLastClientInput().shift();
		if (!player.isAlive() || player.isSpectator()) {
			PEAK_FALL.remove(id);
			DIVING.remove(id);
			return;
		}
		boolean grounded = player.onGround() || player.isInWater() || player.onClimbable() || player.isFallFlying();
		AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
		if (!grounded) {
			PEAK_FALL.merge(id, player.fallDistance, Math::max);
			boolean heavy = player.fallDistance > HEAVY_FALL && ModAttributes.value(player, ModAttributes.HEAVY_LANDING) > 0;
			if (heavy && gravity.getModifier(HEAVY_ID) == null) {
				gravity.addTransientModifier(new AttributeModifier(HEAVY_ID, 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
			if (shift && !DIVING.containsKey(id) && ModAttributes.value(player, ModAttributes.SUPERHERO_LANDING) > 0
					&& server.getTickCount() >= HERO_READY.getOrDefault(id, 0) && heroClear(player) && GameState.get(server).allowsSkills()) {
				DIVING.put(id, true);
				FallGuard.protect(player);
				player.setDeltaMovement(player.getDeltaMovement().multiply(0.2, 0, 0.2).add(0, -3, 0));
				player.connection.send(new ClientboundSetEntityMotionPacket(player));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST,
						SoundSource.PLAYERS, 1F, 0.6F);
			}
			if (DIVING.containsKey(id)) {
				player.level().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 1, player.getZ(), 3, 0.2, 0.4, 0.2, 0);
			}
			return;
		}
		if (gravity.getModifier(HEAVY_ID) != null) {
			gravity.removeModifier(HEAVY_ID);
		}
		Double peak = PEAK_FALL.remove(id);
		boolean dove = DIVING.remove(id) != null;
		if (peak == null || !player.onGround()) {
			return;
		}
		if (dove) {
			HERO_READY.put(id, server.getTickCount() + HERO_COOLDOWN_TICKS);
			heroLanding(player);
			return;
		}
		Titan titan = TITAN.get(id);
		if (titan != null && server.getTickCount() > titan.end()) {
			TITAN.remove(id);
			titan = null;
		}
		if (titan != null && peak >= 1.5) {
			titanLanding(player, titan.power(), peak >= TITAN_BREAK_FALL);
			return;
		}
		if (peak >= SHOCK_FALL && ModAttributes.value(player, ModAttributes.LANDING_SHOCK) > 0) {
			float damage = (float) Math.min(10, 2 + peak * 0.5);
			slam(player, SHOCK_RADIUS, damage, 0.8);
		}
	}

	/** 몸 전체 아래로 {@link #HERO_HEIGHT}칸이 비어 있는지(가운데 한 줄만 보면 모서리에 서 있을 때도 높다고 봤다). */
	static boolean heroClear(ServerPlayer player) {
		if (heightAboveGround(player) < HERO_HEIGHT) {
			return false;
		}
		net.minecraft.world.phys.AABB box = player.getBoundingBox();
		return player.level().noCollision(player, box.expandTowards(0, -HERO_HEIGHT, 0));
	}

	private static double heightAboveGround(ServerPlayer player) {
		Vec3 from = player.position();
		HitResult hit = player.level().clip(new ClipContext(from, from.subtract(0, 64, 0), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.ANY, player));
		return hit.getType() == HitResult.Type.MISS ? 64 : from.y - hit.getLocation().y;
	}

	private static void slam(ServerPlayer player, double radius, float damage, double push) {
		ServerLevel level = player.level();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius, 1.5, radius),
				e -> Targets.canHit(player, e) && e.distanceToSqr(player) <= radius * radius)) {
			AugmentDamage.deal(player, e, level.damageSources().playerAttack(player), damage, false);
			Vec3 away = e.position().subtract(player.position()).multiply(1, 0, 1);
			Vec3 dir = away.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 0) : away.normalize();
			e.push(dir.x * push, 0.4 + push * 0.2, dir.z * push);
			e.needsSync = true;
		}
		SkillFx.spawn(level, player.position(), "shockwave", (float) radius, 24, null);
		level.sendParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY() + 0.2, player.getZ(), 2, radius * 0.3, 0.1, radius * 0.3,
				0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_LANDING, SoundSource.PLAYERS, 1F,
				(float) (1.3 - radius * 0.08));
	}

	private static void heroLanding(ServerPlayer player) {
		player.resetFallDistance();
		slam(player, HERO_RADIUS, 4F, 1.6);
		Survivor.invulnerable(player, HERO_LOCK_TICKS);
		com.mayhem.skill.DefenseSkills.lock(player, HERO_LOCK_TICKS);
		TimedModifiers.apply(player, Attributes.MOVEMENT_SPEED, Mayhem.id("hero_landing"), -1,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, HERO_LOCK_TICKS);
		TimedModifiers.apply(player, Attributes.JUMP_STRENGTH, Mayhem.id("hero_landing"), -1,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, HERO_LOCK_TICKS);
		player.setDeltaMovement(Vec3.ZERO);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
		Skills.cue(player, "shockwave", 12);
	}

	public static void titanLanding(ServerPlayer player, float power, boolean breakBlocks) {
		ServerLevel level = player.level();
		slam(player, TITAN_RADIUS, 8 * power, 1.4);
		if (breakBlocks) {
			level.explode(player, null, BLOCKS_ONLY, player.getX(), player.getY(), player.getZ(), TITAN_BREAK_POWER, false,
					net.minecraft.world.level.Level.ExplosionInteraction.MOB);
		}
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 0.5, player.getZ(), 1, 0, 0, 0, 0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.5F, 0.8F);
		Skills.cue(player, "shockwave", 12);
	}

	/** 분쇄자 3: 철퇴 강타 범위 확대(바닐라 넉백 반경 밖~확대 반경 사이 대상을 밀쳐냄) */
	private static void maceSmash(DamageCredit.Hit hit) {
		ServerPlayer player = hit.attacker();
		double bonus = ModAttributes.value(player, ModAttributes.MACE_RADIUS);
		if (bonus <= 0 || hit.kind() != DamageCredit.Kind.NORMAL || !player.getMainHandItem().is(Items.MACE)
				|| !MaceItem.canSmashAttack(player)) {
			return;
		}
		double inner = MaceItem.SMASH_ATTACK_KNOCKBACK_RADIUS;
		double outer = inner * (1 + bonus);
		LivingEntity target = hit.target();
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(outer),
				e -> e != target && Targets.canHit(player, e) && e.distanceToSqr(target) > inner * inner
						&& e.distanceToSqr(target) <= outer * outer)) {
			Vec3 away = e.position().subtract(target.position()).multiply(1, 0, 1).normalize();
			e.push(away.x * 0.7, 0.5, away.z * 0.7);
			e.needsSync = true;
		}
		player.level().sendParticles(ParticleTypes.DUST_PLUME, target.getX(), target.getY(), target.getZ(), 30, outer * 0.4, 0.1,
				outer * 0.4, 0);
	}
}
