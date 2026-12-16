package com.mayhem.skill;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.combat.AugmentDamage;
import com.mayhem.combat.Cleric;
import com.mayhem.combat.Frost;
import com.mayhem.combat.Guards;
import com.mayhem.combat.Survivor;
import com.mayhem.combat.Targets;
import com.mayhem.combat.ThrownAxe;
import com.mayhem.combat.TimedModifiers;
import com.mayhem.fx.SkillFx;
import com.mayhem.item.ModItems;
import com.mayhem.mixin.MannequinAccessor;
import com.mayhem.stealth.Assassin;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 배틀로얄 전용 방어 액티브(2026-12-16): 비상 방벽·강철 의지·칼날 방어·분신·가시덤불 방벽·얼음 껍질·위상 이동·수호 결계·인과응보·
 * 상처 되감기(휴대용 엄폐물은 build/Builder). 서버 스레드 전용, 상태는 메모리.
 */
public final class DefenseSkills {
	public static final int BARRIER_TICKS = 100;
	public static final float BARRIER_AMOUNT = 8;
	public static final int IRON_WILL_TICKS = 60;
	public static final int WARD_TICKS = 40;
	private static final double WARD_RANGE = 4;
	public static final int DECOY_TICKS = 120;
	public static final int DECOY_VANISH_TICKS = 40;
	public static final float DECOY_HEALTH = 10;
	private static final String DECOY_TAG = "mayhem_decoy";
	public static final int BRAMBLE_TICKS = 100;
	public static final double BRAMBLE_RADIUS = 3;
	public static final float BRAMBLE_DAMAGE = 2;
	public static final int ICE_TICKS = 50;
	public static final double ICE_RADIUS = 4;
	public static final int PHASE_TICKS = 30;
	public static final int DOME_TICKS = 100;
	public static final double DOME_RADIUS = 4;
	public static final float DOME_SCALE = 0.75F;
	public static final int KARMA_TICKS = 80;
	public static final float KARMA_REDUCTION = 0.4F;
	public static final double KARMA_RADIUS = 5;
	public static final float KARMA_MAX = 16;
	public static final float REWIND_RATIO = 0.6F;

	private record Dome(UUID owner, ServerLevel level, Vec3 center, int end) {
		boolean contains(Vec3 pos) {
			return pos.distanceToSqr(center) <= DOME_RADIUS * DOME_RADIUS;
		}
	}

	private record Bramble(int start, float power) {
	}

	private record Karma(int end, float stored, float power) {
	}

	private record Decoy(Mannequin body, Vec3 direction, int end) {
	}

	private static final Map<UUID, Integer> IRON_WILL = ServerMemory.map();
	private static final Map<UUID, Integer> WARD = ServerMemory.map();
	/** 공격·아이템 사용을 막는 시간(얼음 껍질·위상 이동) */
	private static final Map<UUID, Integer> LOCKED = ServerMemory.map();
	private static final Map<UUID, Integer> ICE = ServerMemory.map();
	private static final Map<UUID, Bramble> BRAMBLE = ServerMemory.map();
	private static final Map<UUID, Karma> KARMA = ServerMemory.map();
	private static final List<Dome> DOMES = ServerMemory.list();
	private static final Map<UUID, Decoy> DECOYS = ServerMemory.map();
	/** 칼날 방어로 튕긴 투사체: 바닐라가 원래 주인을 다시 넣은 뒤(같은 tick 끝) 튕긴 사람으로 바꾼다 */
	private static final Map<Projectile, ServerPlayer> REOWN = ServerMemory.map();

	private DefenseSkills() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DefenseSkills::tick);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			InteractionResult result = gate(player, level);
			if (result == InteractionResult.PASS && player instanceof ServerPlayer attacker) {
				Assassin.revealDecoyOwner(attacker);
			}
			return result;
		});
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> gate(player, level));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> gate(player, level));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> gate(player, level));
		UseItemCallback.EVENT.register((player, level, hand) -> gate(player, level));
		// 분신은 전리품·사망 처리 없이 연기로 사라진다
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!entity.entityTags().contains(DECOY_TAG)) {
				return true;
			}
			vanishDecoy(entity);
			return false;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// 서버가 멈춰 저장된 분신
			if (entity.entityTags().contains(DECOY_TAG) && DECOYS.values().stream().noneMatch(d -> d.body() == entity)) {
				level.getServer().execute(entity::discard);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> clear(handler.player.getUUID()));
	}

	private static void clear(UUID id) {
		IRON_WILL.remove(id);
		WARD.remove(id);
		LOCKED.remove(id);
		ICE.remove(id);
		BRAMBLE.remove(id);
		KARMA.remove(id);
		DOMES.removeIf(dome -> dome.owner().equals(id));
	}

	/** 새 게임·디버그 초기화 */
	public static void reset(ServerPlayer player) {
		clear(player.getUUID());
	}

	private static int now(LivingEntity entity) {
		return entity.level().getServer().getTickCount();
	}

	private static boolean active(Map<UUID, Integer> map, ServerPlayer player) {
		return map.getOrDefault(player.getUUID(), 0) > now(player);
	}

	private static InteractionResult gate(Player player, Level level) {
		return !level.isClientSide() && player instanceof ServerPlayer server && locked(server) ? InteractionResult.FAIL
				: InteractionResult.PASS;
	}

	/** 공격·아이템·스킬을 ticks 동안 막는다(슈퍼 히어로 랜딩) */
	public static void lock(ServerPlayer player, int ticks) {
		LOCKED.merge(player.getUUID(), now(player) + ticks, Math::max);
	}

	/** 얼음 껍질·위상 이동·슈퍼 히어로 랜딩 중이라 공격·아이템·스킬을 쓸 수 없는가 */
	public static boolean locked(ServerPlayer player) {
		return active(LOCKED, player);
	}

	private static void ring(ServerLevel level, ParticleOptions particle, Vec3 center, double radius, int points) {
		for (int i = 0; i < points; i++) {
			double angle = Math.PI * 2 * i / points;
			level.sendParticles(particle, center.x + Math.cos(angle) * radius, center.y + 0.15, center.z + Math.sin(angle) * radius, 1, 0.05,
					0.1, 0.05, 0);
		}
	}

	private static List<LivingEntity> enemies(ServerPlayer player, Vec3 center, double radius) {
		return player.level().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius, 3, radius),
				e -> e.position().distanceToSqr(center) <= radius * radius && Targets.canHit(player, e));
	}

	/** 비상 방벽: 5초 동안 흡수 체력 8 × power */
	public static boolean emergencyBarrier(Skill.Context c) {
		Guards.addAbsorption(c.player(), "emergency_barrier", BARRIER_AMOUNT * c.power(), BARRIER_TICKS);
		SkillFx.spawn(c.player().level(), c.player().position(), "divine", 1.2F, 24, c.player());
		Skills.sound(c.player(), ModSounds.SKILL_BARRIER, 1F);
		Skills.cue(c.player(), "second_wind", 12);
		return true;
	}

	/** 강철 의지: 해로운 효과 제거 + 3초 × power 해로운 효과·밀치기 면역 */
	public static boolean ironWill(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(IRON_WILL_TICKS * c.power());
		player.getActiveEffects().stream().filter(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
				.map(MobEffectInstance::getEffect).toList().forEach(player::removeEffect);
		IRON_WILL.put(player.getUUID(), now(player) + ticks);
		TimedModifiers.apply(player, Attributes.KNOCKBACK_RESISTANCE, Mayhem.id("iron_will"), 1, AttributeModifier.Operation.ADD_VALUE, ticks);
		player.level().sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1, player.getZ(), 30, 0.4, 0.7, 0.4, 0.3);
		Skills.sound(player, ModSounds.SKILL_IRON_WILL, 1F);
		Skills.cue(player, "rage", 12);
		return true;
	}

	public static boolean effectImmune(ServerPlayer player, MobEffectInstance effect) {
		return active(IRON_WILL, player) && effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL;
	}

	/** 칼날 방어: 검·단검을 들고 2초 × power 동안 앞쪽 투사체를 되돌린다 */
	public static boolean bladeWard(Skill.Context c) {
		ServerPlayer player = c.player();
		if (!ModItems.isBlade(player.getMainHandItem())) {
			player.sendSystemMessage(Component.translatable("mayhem.guard.need_blade"), true);
			return false;
		}
		WARD.put(player.getUUID(), now(player) + Math.round(WARD_TICKS * c.power()));
		Skills.sound(player, ModSounds.SKILL_BLADE_WARD, 1F);
		Skills.cue(player, "dash", 8);
		return true;
	}

	private static boolean inFront(ServerPlayer player, Vec3 pos) {
		Vec3 to = pos.subtract(player.getEyePosition());
		return to.lengthSqr() < 1.0E-4 || player.getLookAngle().dot(to.normalize()) > 0.2;
	}

	/** mixin/EntityDeflectionMixin: 이 투사체를 쳐낼 수 있는가 */
	/** 주인이 바뀌면 안 되는 투사체: 아이템으로 돌아가는 삼지창·도끼 */
	private static boolean keepsOwner(Projectile projectile) {
		return projectile instanceof ThrownTrident || projectile instanceof ThrownAxe;
	}

	private static boolean returningAxe(Projectile projectile) {
		return projectile instanceof ThrownAxe axe && axe.isReturning();
	}

	/** 엔더 진주(주인이 순간이동)·낚시찌(주인에게 묶임)·돌아가는 도끼는 쳐내지 않는다 */
	public static boolean wards(ServerPlayer player, Projectile projectile) {
		return !(projectile instanceof ThrownEnderpearl) && !(projectile instanceof FishingHook) && !returningAxe(projectile)
				&& active(WARD, player) && projectile.getOwner() != player && ModItems.isBlade(player.getMainHandItem())
				&& inFront(player, projectile.position().subtract(projectile.getDeltaMovement()));
	}

	public static ProjectileDeflection returnToSender(ServerPlayer player) {
		return (projectile, entity, random, velocity) -> {
			projectile.setDeltaMovement(projectile.getDeltaMovement().scale(-1));
			projectile.needsSync = true;
			if (!keepsOwner(projectile)) {
				REOWN.put(projectile, player);
			}
			bladeEffect(player, projectile);
		};
	}

	private static void bladeEffect(ServerPlayer player, Projectile projectile) {
		player.level().sendParticles(ParticleTypes.SWEEP_ATTACK, projectile.getX(), projectile.getY(), projectile.getZ(), 1, 0, 0, 0, 0);
		Skills.sound(player, ModSounds.SKILL_DEFLECT, 1F);
	}

	private static void tickWard(ServerPlayer player) {
		for (Projectile projectile : player.level().getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(WARD_RANGE))) {
			Vec3 motion = projectile.getDeltaMovement();
			if (motion.lengthSqr() > 0.01 && wards(player, projectile)
					&& motion.dot(player.getEyePosition().subtract(projectile.position())) > 0) {
				projectile.setDeltaMovement(motion.scale(-1));
				if (!keepsOwner(projectile)) {
					projectile.setOwner(player);
				}
				projectile.needsSync = true;
				bladeEffect(player, projectile);
			}
		}
		if (now(player) % 4 == 0) {
			Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(1.3));
			player.level().sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y - 0.3, at.z, 1, 0.3, 0.2, 0.3, 0);
		}
	}

	/** 분신: 내 모습의 마네킹이 앞으로 달려가고 자신은 2초 동안 완전 투명 */
	public static boolean decoy(Skill.Context c) {
		ServerPlayer player = c.player();
		ServerLevel level = player.level();
		Mannequin body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (body == null) {
			return false;
		}
		MannequinAccessor access = (MannequinAccessor) body;
		access.mayhem$setProfile(ResolvableProfile.createResolved(player.getGameProfile()));
		access.mayhem$setHideDescription(true);
		body.setCustomName(player.getDisplayName());
		body.setCustomNameVisible(true);
		body.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
		body.setYHeadRot(player.getYHeadRot());
		body.setYBodyRot(player.getYRot());
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot != EquipmentSlot.BODY && slot != EquipmentSlot.SADDLE) {
				body.setItemSlot(slot, player.getItemBySlot(slot).copy());
			}
		}
		body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(DECOY_HEALTH * c.power());
		body.getAttribute(Attributes.SCALE).setBaseValue(player.getAttributeValue(Attributes.SCALE));
		body.setHealth(body.getMaxHealth());
		body.setSprinting(true);
		body.addTag(DECOY_TAG);
		DECOYS.put(body.getUUID(), new Decoy(body, Vec3.directionFromRotation(0, player.getYRot()), now(player) + DECOY_TICKS));
		level.addFreshEntity(body);
		Assassin.hideForDecoy(player, DECOY_VANISH_TICKS);
		Skills.sound(player, ModSounds.SKILL_DECOY, 0.7F);
		Skills.cue(player, "shadow_step", 10);
		return true;
	}

	private static void vanishDecoy(LivingEntity body) {
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			body.setItemSlot(slot, ItemStack.EMPTY);
		}
		if (body.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.POOF, body.getX(), body.getY() + 1, body.getZ(), 20, 0.3, 0.6, 0.3, 0.03);
		}
		DECOYS.remove(body.getUUID());
		body.discard();
	}

	/** 가시덤불 방벽: 5초 동안 주변 3칸, 1초마다 2 × power 피해 + 구속 II */
	public static boolean brambleWall(Skill.Context c) {
		BRAMBLE.put(c.player().getUUID(), new Bramble(now(c.player()), c.power()));
		Skills.sound(c.player(), ModSounds.SKILL_BRAMBLE, 1F);
		Skills.cue(c.player(), "thorns", 10);
		return true;
	}

	private static void tickBramble(ServerPlayer player, Bramble bramble, int age) {
		ServerLevel level = player.level();
		if (age % 5 == 0) {
			ParticleOptions leaves = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SWEET_BERRY_BUSH.defaultBlockState());
			ring(level, leaves, player.position(), BRAMBLE_RADIUS, 36);
			level.sendParticles(leaves, player.getX(), player.getY() + 0.2, player.getZ(), 14, BRAMBLE_RADIUS * 0.45, 0.1,
					BRAMBLE_RADIUS * 0.45, 0);
		}
		if (age % 20 != 0) {
			return;
		}
		boolean hit = false;
		for (LivingEntity target : enemies(player, player.position(), BRAMBLE_RADIUS)) {
			SkillService.runGuarded(() -> AugmentDamage.dealOverTime(player, target, player.damageSources().thorns(player),
					BRAMBLE_DAMAGE * bramble.power()));
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 1), player);
			hit = true;
		}
		if (hit) {
			Skills.sound(player, ModSounds.SKILL_BRAMBLE, 0.6F);
		}
	}

	/** 얼음 껍질: 2.5초 무적·이동/공격 불가, 깨지면서 4칸 적에게 빙결 II 3초 */
	public static boolean iceShell(Skill.Context c) {
		ServerPlayer player = c.player();
		Survivor.invulnerable(player, ICE_TICKS);
		LOCKED.put(player.getUUID(), now(player) + ICE_TICKS);
		ICE.put(player.getUUID(), now(player) + ICE_TICKS);
		player.stopUsingItem();
		player.setDeltaMovement(0, Math.min(0, player.getDeltaMovement().y), 0);
		TimedModifiers.apply(player, Attributes.MOVEMENT_SPEED, Mayhem.id("ice_shell"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
				ICE_TICKS);
		TimedModifiers.apply(player, Attributes.JUMP_STRENGTH, Mayhem.id("ice_shell"), -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
				ICE_TICKS);
		TimedModifiers.apply(player, Attributes.KNOCKBACK_RESISTANCE, Mayhem.id("ice_shell"), 1, AttributeModifier.Operation.ADD_VALUE, ICE_TICKS);
		Skills.sound(player, ModSounds.SKILL_ICE_SHELL, 1F);
		Skills.cue(player, "second_wind", ICE_TICKS);
		return true;
	}

	private static void breakIce(ServerPlayer player) {
		ServerLevel level = player.level();
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLUE_ICE.defaultBlockState()), player.getX(),
				player.getY() + 1, player.getZ(), 60, 0.5, 0.8, 0.5, 0.2);
		ring(level, ParticleTypes.SNOWFLAKE, player.position(), ICE_RADIUS, 48);
		SkillFx.spawn(level, player.position(), "frost_zone", (float) ICE_RADIUS, 16, null);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.SKILL_ICE_BREAK, SoundSource.PLAYERS, 1.2F, 1F);
		for (LivingEntity target : enemies(player, player.position(), ICE_RADIUS)) {
			Frost.freeze(target, 60, 1, player);
		}
	}

	/** 위상 이동: 1.5초 × power 동안 사라져 피해 없음, 공격·아이템 사용 불가 */
	public static boolean phaseShift(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(PHASE_TICKS * c.power());
		Survivor.invulnerable(player, ticks);
		LOCKED.put(player.getUUID(), now(player) + ticks);
		player.stopUsingItem();
		Assassin.hide(player, ticks);
		player.level().sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1, player.getZ(), 50, 0.3, 0.7, 0.3, 0.1);
		Skills.sound(player, ModSounds.SKILL_PHASE, 1F);
		Skills.cue(player, "teleport", ticks);
		return true;
	}

	/** 수호 결계: 제자리에 5초 × power, 반경 4칸 */
	public static boolean guardianDome(Skill.Context c) {
		ServerPlayer player = c.player();
		int ticks = Math.round(DOME_TICKS * c.power());
		DOMES.add(new Dome(player.getUUID(), player.level(), player.position(), now(player) + ticks));
		SkillFx.spawn(player.level(), player.position(), "divine", (float) DOME_RADIUS, ticks, null);
		Skills.sound(player, ModSounds.SKILL_DOME, 1.2F);
		Skills.cue(player, "second_wind", 16);
		return true;
	}

	private static boolean protects(Dome dome, ServerPlayer player) {
		if (dome.level() != player.level() || now(player) >= dome.end() || !dome.contains(player.position())) {
			return false;
		}
		ServerPlayer owner = player.level().getServer().getPlayerList().getPlayer(dome.owner());
		return owner != null && Cleric.ally(owner, player);
	}

	/** 결계 안에서 받는 피해 배율(겹쳐도 한 번) */
	public static float domeScale(ServerPlayer player) {
		return DOMES.stream().anyMatch(dome -> protects(dome, player)) ? DOME_SCALE : 1;
	}

	/** 결계 안의 아군에게 밖에서 쏜 투사체가 맞았는가 */
	public static boolean domeBlocks(ServerPlayer player, Projectile projectile) {
		return DOMES.stream().anyMatch(dome -> protects(dome, player) && fromOutside(dome, projectile));
	}

	private static boolean fromOutside(Dome dome, Projectile projectile) {
		return projectile.getOwner() == null || !dome.contains(projectile.getOwner().position());
	}

	/** 다음 tick에 결계 안으로 들어올 바깥 투사체를 떨어뜨린다 */
	private static void tickDome(Dome dome, int now) {
		AABB area = new AABB(dome.center(), dome.center()).inflate(DOME_RADIUS + 5);
		for (Projectile projectile : dome.level().getEntitiesOfClass(Projectile.class, area)) {
			Vec3 from = projectile.position();
			Vec3 motion = projectile.getDeltaMovement();
			if (motion.lengthSqr() < 0.04 || dome.contains(from) || projectile instanceof ThrownEnderpearl || returningAxe(projectile)
					|| !fromOutside(dome, projectile)) {
				continue;
			}
			double along = Math.clamp(dome.center().subtract(from).dot(motion) / motion.lengthSqr(), 0.0, 1.0);
			if (!dome.contains(from.add(motion.scale(along)))) {
				continue;
			}
			dome.level().sendParticles(ParticleTypes.ENCHANTED_HIT, from.x, from.y, from.z, 10, 0.1, 0.1, 0.1, 0.2);
			dome.level().playSound(null, from.x, from.y, from.z, ModSounds.SKILL_ORB_BLOCK, SoundSource.PLAYERS, 0.8F, 1F);
			if (projectile instanceof AbstractArrow) {
				projectile.setDeltaMovement(motion.normalize().scale(-0.1));
				projectile.needsSync = true;
			} else if (projectile instanceof ThrownAxe axe) {
				axe.stop();
			} else {
				projectile.discard();
			}
		}
		if (now % 5 == 0) {
			ring(dome.level(), ParticleTypes.END_ROD, dome.center(), DOME_RADIUS, 32);
		}
	}

	/** 인과응보: 4초 동안 받는 피해 −40%, 끝나면 줄인 피해의 2배를 5칸 적에게 */
	public static boolean karma(Skill.Context c) {
		KARMA.put(c.player().getUUID(), new Karma(now(c.player()) + KARMA_TICKS, 0, c.power()));
		SkillFx.spawn(c.player().level(), c.player().position(), "divine", 1.15F, KARMA_TICKS, c.player());
		Skills.sound(c.player(), ModSounds.SKILL_KARMA, 1F);
		Skills.cue(c.player(), "rage", 16);
		return true;
	}

	/** Guards.finalDamage: 인과응보 중이면 줄이고 그만큼 모은다 */
	public static float karmaReduce(ServerPlayer player, float amount) {
		Karma karma = KARMA.get(player.getUUID());
		if (karma == null) {
			return amount;
		}
		float reduced = amount * KARMA_REDUCTION;
		KARMA.put(player.getUUID(), new Karma(karma.end(), karma.stored() + reduced, karma.power()));
		return amount - reduced;
	}

	private static void releaseKarma(ServerPlayer player, Karma karma) {
		float damage = Math.min(KARMA_MAX, karma.stored() * 2) * karma.power();
		if (damage <= 0) {
			return;
		}
		SkillFx.spawn(player.level(), player.position(), "shockwave", (float) KARMA_RADIUS, 34, null);
		ring(player.level(), ParticleTypes.CRIT, player.position(), KARMA_RADIUS, 48);
		Skills.sound(player, ModSounds.SKILL_KARMA_RELEASE, 1.2F);
		for (LivingEntity target : enemies(player, player.position(), KARMA_RADIUS)) {
			SkillService.runGuarded(() -> AugmentDamage.deal(player, target, player.damageSources().indirectMagic(player, player), damage, false));
		}
	}

	/** 상처 되감기: 최근 3초 동안 받은 피해의 60% × power 회복 */
	public static boolean woundRewind(Skill.Context c) {
		ServerPlayer player = c.player();
		if (player.getHealth() >= player.getMaxHealth()) {
			return false;
		}
		float damage = Guards.takeRecentDamage(player);
		if (damage <= 0) {
			player.sendSystemMessage(Component.translatable("mayhem.guard.no_wound"), true);
			return false;
		}
		player.heal(damage * REWIND_RATIO * c.power());
		SkillFx.spawn(player.level(), player.position(), "rewind", 1.5F, 24, player);
		Skills.sound(player, ModSounds.SKILL_REWIND, 0.8F);
		Skills.cue(player, "second_wind", 12);
		return true;
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		REOWN.forEach((projectile, player) -> {
			if (!projectile.isRemoved()) {
				projectile.setOwner(player);
			}
		});
		REOWN.clear();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (active(WARD, player) && player.isAlive()) {
				tickWard(player);
			}
			Bramble bramble = BRAMBLE.get(id);
			if (bramble != null) {
				int age = now - bramble.start();
				if (age >= BRAMBLE_TICKS || !player.isAlive() || player.isSpectator()) {
					BRAMBLE.remove(id);
				} else {
					tickBramble(player, bramble, age);
				}
			}
			Integer ice = ICE.get(id);
			if (ice != null) {
				if (now >= ice || !player.isAlive()) {
					ICE.remove(id);
					if (player.isAlive()) {
						breakIce(player);
					}
				} else {
					player.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ICE.defaultBlockState()), player.getX(),
							player.getY() + 1, player.getZ(), 10, 0.45, 0.7, 0.45, 0);
				}
			}
			Karma karma = KARMA.get(id);
			if (karma != null && (now >= karma.end() || !player.isAlive())) {
				KARMA.remove(id);
				if (player.isAlive()) {
					releaseKarma(player, karma);
				}
			}
		}
		DOMES.removeIf(dome -> now >= dome.end());
		for (Dome dome : DOMES) {
			tickDome(dome, now);
		}
		for (Decoy decoy : List.copyOf(DECOYS.values())) {
			Mannequin body = decoy.body();
			if (body.isRemoved()) {
				DECOYS.remove(body.getUUID());
			} else if (now >= decoy.end()) {
				vanishDecoy(body);
			} else {
				double up = body.horizontalCollision && body.onGround() ? 0.42 : body.getDeltaMovement().y;
				body.setDeltaMovement(decoy.direction().x * 0.28, up, decoy.direction().z * 0.28);
				body.needsSync = true;
			}
		}
	}
}
