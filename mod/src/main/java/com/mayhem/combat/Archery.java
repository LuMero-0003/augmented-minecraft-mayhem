package com.mayhem.combat;

import com.mayhem.Mayhem;
import com.mayhem.game.GameState;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 궁수 증강·시너지. 활(쇠뇌는 {@link #CROSSBOW} 보유 시)로 쏜 화살에만 적용한다.
 * 발사 직후({@code BowItem/CrossbowItem.shootProjectile} 끝, {@code mixin/ArrowShootMixin})에 피해·속도·중력·튕김·유도를
 * 정하고 추가 화살(끝까지 당긴 3발, 분열)을 만든다. 중력 배율은 클라이언트도 같은 궤적을 그리도록 동기화 첨부에 둔다.
 */
public final class Archery {
	public static final Holder<Attribute> DAMAGE = attribute("arrow_damage", 10, false);
	public static final Holder<Attribute> SPEED = attribute("arrow_speed", 10, false);
	/** 중력 감소 비율(0~0.95) */
	public static final Holder<Attribute> GRAVITY = attribute("arrow_gravity", 0.95, false);
	/** 당기는 시간 배율 변화(-0.5 = 절반, +0.5 = 1.5배). 클라이언트 쇠뇌 장전 계산에도 쓰여 동기화한다. */
	public static final Holder<Attribute> DRAW_TIME = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("draw_time"), new RangedAttribute("attribute.name.mayhem.draw_time", 0.0, -0.9, 5.0).setSyncable(true));
	public static final Holder<Attribute> VOLLEY = attribute("arrow_volley", 1, false);
	public static final Holder<Attribute> SPLIT = attribute("arrow_split", 1, false);
	public static final Holder<Attribute> BOUNCE = attribute("arrow_bounce", 10, false);
	public static final Holder<Attribute> HOMING = attribute("arrow_homing", 1, false);
	/** 화살에 맞은 대상 빙결(초) */
	public static final Holder<Attribute> FREEZE = attribute("arrow_freeze", 60, false);
	public static final Holder<Attribute> INFINITE = attribute("infinite_arrows", 1, false);
	public static final Holder<Attribute> CROSSBOW = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("crossbow_archery"), new RangedAttribute("attribute.name.mayhem.crossbow_archery", 0.0, 0.0, 1.0).setSyncable(true));
	/** 주몽: 길들인 동물에 탄 동안 당기는 시간 -50%, 화살 피해·속도 +15%, 탄 동물은 자기 화살에 맞지 않음 */
	public static final Holder<Attribute> MOUNTED = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("mounted_archery"), new RangedAttribute("attribute.name.mayhem.mounted_archery", 0.0, 0.0, 1.0).setSyncable(true));

	public static final double MOUNTED_DRAW = -0.5;
	public static final double MOUNTED_BONUS = 0.15;
	/** 끝까지 당긴 3발·분열 화살의 좌우 각도(도) */
	public static final float VOLLEY_ANGLE = 10F;
	public static final float SPLIT_ANGLE = 4F;
	/** 유도 대상: 조준선과 이루는 각도·거리 상한, 틱당 회전 비율 */
	public static final double HOMING_ANGLE = Math.toRadians(20);
	public static final double HOMING_RANGE = 64;
	public static final double HOMING_TURN = 0.3;
	/** 쏜 뒤 이 시간 안에 맞지 않으면 유도를 푼다(대상 둘레를 계속 도는 현상, 2026-12-17) */
	public static final int HOMING_TICKS = 60;
	/** 배틀로얄 튕김 각도 보정 범위 */
	public static final double BOUNCE_AIM_RANGE = 24;

	/** 화살 중력 배율(동기화). 기본 1 */
	public static final AttachmentType<Float> GRAVITY_SCALE = AttachmentRegistry.<Float>builder()
			.persistent(Codec.FLOAT)
			.syncWith(ByteBufCodecs.FLOAT.cast(), AttachmentSyncPredicate.all())
			.buildAndRegister(Mayhem.id("arrow_gravity"));
	/**
	 * 남은 튕김 횟수(동기화: 클라이언트도 같은 반사를 예측해야 화살이 벽에 꽂혔다가 순간이동해 빨라 보이지 않는다).
	 * 이 표식이 있는 화살(튕기는 화살)은 쏜 사람을 맞히지 않는다.
	 */
	public static final AttachmentType<Integer> BOUNCES = AttachmentRegistry.<Integer>builder()
			.persistent(Codec.INT)
			.syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all())
			.buildAndRegister(Mayhem.id("arrow_bounces"));
	/** 유도 화살 표식(서버 전용). 대상은 메모리 {@link #TARGETS} */
	public static final AttachmentType<Boolean> HOMING_ARROW = AttachmentRegistry.<Boolean>builder()
			.persistent(Codec.BOOL).buildAndRegister(Mayhem.id("arrow_homing"));

	/** 포세이돈이 있을 때 던진 삼지창(서버 전용): 화살 효과와 물 감옥을 받는다 */
	public static final AttachmentType<Boolean> POSEIDON_TRIDENT = AttachmentRegistry.<Boolean>builder()
			.persistent(Codec.BOOL).buildAndRegister(Mayhem.id("poseidon_trident"));

	private static final Map<AbstractArrow, Entity> TARGETS = new WeakHashMap<>();
	/** 유도가 풀리는 서버 tick */
	private static final Map<AbstractArrow, Integer> HOMING_UNTIL = new WeakHashMap<>();
	/** 추가 화살을 만드는 동안 다시 처리하지 않게 막는다 */
	private static boolean spawningExtras;

	private Archery() {
	}

	private static Holder<Attribute> attribute(String name, double max, boolean sync) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max).setSyncable(sync));
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> steer(server.getTickCount()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken > 0 && source.getDirectEntity() instanceof AbstractArrow arrow
					&& arrow.getOwner() instanceof ServerPlayer owner
					&& (arrow instanceof ThrownTrident ? arrowEffects(arrow) : appliesTo(owner, arrow.getWeaponItem()))) {
				if (arrow instanceof ThrownTrident) {
					WaterPrison.apply(entity, (int) Math.round(owner.getAttributeValue(com.mayhem.augment.ModAttributes.POSEIDON) * 20), 1, owner);
				}
				double seconds = owner.getAttributeValue(FREEZE);
				if (seconds > 0) {
					Frost.freeze(entity, (int) Math.round(seconds * 20), 0, owner);
				}
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
				!(source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer owner
						&& owner.getAttributeValue(MOUNTED) > 0 && owner.getVehicle() == entity));
	}

	/** 화살 전용 효과를 받는 투사체인가: 화살은 항상, 던진 삼지창은 포세이돈이 있을 때 던진 것만 */
	public static boolean arrowEffects(AbstractArrow arrow) {
		return !(arrow instanceof ThrownTrident) || Boolean.TRUE.equals(arrow.getAttached(POSEIDON_TRIDENT));
	}

	/** 활이거나, 쇠뇌수(crossbow_archery)가 있을 때의 쇠뇌 */
	public static boolean appliesTo(LivingEntity shooter, @Nullable ItemStack weapon) {
		if (weapon == null || weapon.isEmpty()) {
			return false;
		}
		if (weapon.getItem() instanceof BowItem) {
			return true;
		}
		return weapon.getItem() instanceof CrossbowItem && shooter.getAttributes().hasAttribute(CROSSBOW)
				&& shooter.getAttributeValue(CROSSBOW) > 0;
	}

	/** 길들인(자기 소유) 동물에 타고 있고 주몽이 있을 때 */
	public static boolean mounted(LivingEntity shooter) {
		return shooter.getAttributes().hasAttribute(MOUNTED) && shooter.getAttributeValue(MOUNTED) > 0
				&& shooter.getVehicle() instanceof OwnableEntity ownable && ownable.getOwnerReference() != null
				&& ownable.getOwnerReference().getUUID().equals(shooter.getUUID());
	}

	/** 당기는 시간 배율(1 = 바닐라). 실제 당긴 tick을 이 값으로 나눠 위력을 계산한다. */
	public static double drawScale(LivingEntity shooter, ItemStack weapon) {
		if (!shooter.getAttributes().hasAttribute(DRAW_TIME) || !appliesTo(shooter, weapon)) {
			return 1;
		}
		double scale = 1 + shooter.getAttributeValue(DRAW_TIME) + (mounted(shooter) ? MOUNTED_DRAW : 0);
		return Math.max(0.25, scale);
	}

	/** 무한 II: 활(쇠뇌수면 쇠뇌도)에서 화살·폭죽을 소모하지 않는다. */
	public static boolean infinite(LivingEntity shooter, ItemStack weapon) {
		return shooter instanceof ServerPlayer player && player.getAttributeValue(INFINITE) > 0 && appliesTo(player, weapon);
	}

	/** 발사 직후 호출(속도가 정해진 뒤). */
	public static void onShot(LivingEntity shooter, AbstractArrow arrow) {
		// 공중 사격 {@code mayhem:aerial_shot}: 공중에서 쏜 화살 피해 ×(1+값). 복제 화살은 원본 피해를 복사한다.
		double aerial = spawningExtras ? 0 : com.mayhem.augment.ModAttributes.value(shooter, com.mayhem.augment.ModAttributes.AERIAL_SHOT);
		if (aerial > 0 && !shooter.onGround() && !shooter.isInWater() && !shooter.onClimbable()) {
			arrow.setBaseDamage(((com.mayhem.mixin.AbstractArrowAccessor) arrow).mayhem$baseDamage() * (1 + aerial));
		}
		if (spawningExtras || !(shooter instanceof ServerPlayer player) || !appliesTo(player, arrow.getWeaponItem())) {
			return;
		}
		List<AbstractArrow> arrows = new ArrayList<>();
		arrows.add(arrow);
		configure(player, arrow);
		spawningExtras = true;
		try {
			if (player.getAttributeValue(VOLLEY) > 0 && arrow.isCritArrow()) {
				arrows.add(copy(player, arrow, VOLLEY_ANGLE));
				arrows.add(copy(player, arrow, -VOLLEY_ANGLE));
			}
			if (player.getAttributeValue(SPLIT) > 0) {
				for (AbstractArrow original : List.copyOf(arrows)) {
					arrows.add(copy(player, original, original == arrow ? SPLIT_ANGLE : -SPLIT_ANGLE));
				}
			}
		} finally {
			spawningExtras = false;
		}
		home(player, arrows);
	}

	/**
	 * 포세이돈이 있으면 던진 삼지창도 화살처럼 속도·중력·튕김·유도를 받는다(2026-12-17, 없으면 배율 1).
	 * 되돌아와야 하는 무기라 복제(3발·분열)는 하지 않는다.
	 *
	 * @return 피해 배율(화살 피해·주몽·공중 사격). 삼지창은 화살 기본 피해를 쓰지 않아 wild/Sailor가 따로 곱한다.
	 */
	public static double onTridentThrown(ServerPlayer player, ThrownTrident trident) {
		if (com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.POSEIDON) <= 0) {
			return 1;
		}
		trident.setAttached(POSEIDON_TRIDENT, true);
		configure(player, trident);
		home(player, List.of(trident));
		double scale = 1 + player.getAttributeValue(DAMAGE) + (mounted(player) ? MOUNTED_BONUS : 0);
		if (!player.onGround() && !player.isInWater() && !player.onClimbable()) {
			scale *= 1 + com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.AERIAL_SHOT);
		}
		return scale;
	}

	private static void home(ServerPlayer player, List<? extends AbstractArrow> arrows) {
		if (player.getAttributeValue(HOMING) > 0) {
			Entity target = findTarget(player, player.getEyePosition(), player.getLookAngle());
			for (AbstractArrow each : arrows) {
				each.setAttached(HOMING_ARROW, true);
				HOMING_UNTIL.put(each, player.level().getServer().getTickCount() + HOMING_TICKS);
				if (target != null) {
					TARGETS.put(each, target);
				}
			}
		}
	}

	private static void configure(ServerPlayer player, AbstractArrow arrow) {
		double bonus = mounted(player) ? MOUNTED_BONUS : 0;
		double damage = player.getAttributeValue(DAMAGE) + bonus;
		if (damage > 0) {
			arrow.setBaseDamage(((com.mayhem.mixin.AbstractArrowAccessor) arrow).mayhem$baseDamage() * (1 + damage));
		}
		double speed = player.getAttributeValue(SPEED) + bonus;
		if (speed > 0) {
			arrow.setDeltaMovement(arrow.getDeltaMovement().scale(1 + speed));
		}
		double gravity = player.getAttributeValue(GRAVITY);
		if (gravity > 0) {
			arrow.setAttached(GRAVITY_SCALE, (float) (1 - gravity));
		}
		int bounces = (int) Math.round(player.getAttributeValue(BOUNCE));
		if (bounces > 0) {
			arrow.setAttached(BOUNCES, bounces);
		}
	}

	/** 같은 화살을 수평으로 angle도 돌려 하나 더 쏜다(주울 수 없음). */
	private static AbstractArrow copy(ServerPlayer player, AbstractArrow source, float angle) {
		ServerLevel level = player.level();
		ItemStack ammo = source.getPickupItemStackOrigin().copyWithCount(1);
		ItemStack weapon = source.getWeaponItem();
		AbstractArrow arrow = ammo.getItem() instanceof ArrowItem arrowItem
				? arrowItem.createArrow(level, ammo, player, weapon)
				: ((ArrowItem) net.minecraft.world.item.Items.ARROW).createArrow(level,
						new ItemStack(net.minecraft.world.item.Items.ARROW), player, weapon);
		arrow.setPos(source.getX(), source.getY(), source.getZ());
		arrow.setDeltaMovement(source.getDeltaMovement().yRot((float) Math.toRadians(angle)));
		arrow.setCritArrow(source.isCritArrow());
		arrow.setBaseDamage(((com.mayhem.mixin.AbstractArrowAccessor) source).mayhem$baseDamage());
		arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		Float gravity = source.getAttached(GRAVITY_SCALE);
		if (gravity != null) {
			arrow.setAttached(GRAVITY_SCALE, gravity);
		}
		Integer bounces = source.getAttached(BOUNCES);
		if (bounces != null) {
			arrow.setAttached(BOUNCES, bounces);
		}
		Vec3 motion = arrow.getDeltaMovement();
		double horizontal = motion.horizontalDistance();
		arrow.setYRot((float) (Math.atan2(motion.x, motion.z) * 180 / Math.PI));
		arrow.setXRot((float) (Math.atan2(motion.y, horizontal) * 180 / Math.PI));
		arrow.yRotO = arrow.getYRot();
		arrow.xRotO = arrow.getXRot();
		level.addFreshEntity(arrow);
		return arrow;
	}

	/** 화살 중력 배율(동기화 첨부). 믹스인이 바닐라 중력에 곱한다. */
	public static double gravityScale(AbstractArrow arrow) {
		Float scale = arrow.getAttached(GRAVITY_SCALE);
		return scale == null ? 1 : scale;
	}

	/**
	 * 블록에 맞았을 때 튕길 수 있으면 반사하고 true(바닐라 처리를 막음). 속도는 유지한다.
	 * 배틀로얄에서는 튕긴 방향 앞쪽에 공격할 수 있는 플레이어가 보이면 그쪽으로 꺾는다.
	 */
	public static boolean bounce(AbstractArrow arrow, BlockHitResult hit) {
		Integer left = arrow.getAttached(BOUNCES);
		if (left == null || left <= 0) {
			return false;
		}
		Vec3 motion = arrow.getDeltaMovement();
		Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
		Vec3 mirror = motion.subtract(normal.scale(2 * motion.dot(normal)));
		Vec3 reflected = mirror;
		Vec3 at = hit.getLocation().add(normal.scale(0.1));
		if (!(arrow.level() instanceof ServerLevel level)) {
			// 클라이언트 예측: 같은 거울 반사만(횟수는 서버가 줄여 동기화한다, 배틀로얄 보정은 서버 위치로 맞춰진다)
			arrow.setPos(at.x, at.y, at.z);
			arrow.setDeltaMovement(mirror);
			return true;
		}
		arrow.setAttached(BOUNCES, left - 1);
		if (GameState.get(level.getServer()).battleRoyale() && arrow.getOwner() instanceof ServerPlayer owner) {
			ServerPlayer aim = level.getEntitiesOfClass(ServerPlayer.class, new AABB(at, at).inflate(BOUNCE_AIM_RANGE),
					p -> p != owner && p.isAlive() && !p.isSpectator() && owner.canHarmPlayer(p)
							&& p.getEyePosition().subtract(at).normalize().dot(mirror.normalize()) > 0.3
							&& p.hasLineOfSight(arrow))
					.stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(at))).orElse(null);
			if (aim != null) {
				reflected = aim.getBoundingBox().getCenter().subtract(at).normalize().scale(motion.length());
			}
		}
		arrow.setPos(at.x, at.y, at.z);
		arrow.setDeltaMovement(reflected);
		arrow.needsSync = true;
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 0.6F, 1.6F);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.1, 0.1, 0.1, 0.05);
		if (homing(arrow, level.getServer().getTickCount()) && arrow.getOwner() instanceof ServerPlayer owner
				&& (TARGETS.get(arrow) == null || !TARGETS.get(arrow).isAlive())) {
			Entity target = findTarget(owner, at, reflected.normalize());
			if (target != null) {
				TARGETS.put(arrow, target);
			}
		}
		return true;
	}

	private static boolean homing(AbstractArrow arrow, int now) {
		return arrow.getAttached(HOMING_ARROW) != null && now < HOMING_UNTIL.getOrDefault(arrow, 0);
	}

	/** 튕기는 화살은 쏜 사람(과 그가 탄 것)을 맞히지 않는다(양쪽 사이드, AbstractArrowMixin). */
	public static boolean ignoresOwner(AbstractArrow arrow, Entity entity) {
		Entity owner = arrow.getOwner();
		return owner != null && arrow.getAttached(BOUNCES) != null && (entity == owner || entity == owner.getVehicle());
	}

	/** 조준선 근처(각도 {@link #HOMING_ANGLE} 안) 대상 중 가장 가까운 각도. 배틀로얄에서는 플레이어를 먼저 고른다. */
	@Nullable
	public static Entity findTarget(ServerPlayer owner, Vec3 from, Vec3 direction) {
		ServerLevel level = owner.level();
		List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
				new AABB(from, from).inflate(HOMING_RANGE), e -> e != owner && e.isAlive() && !e.isSpectator()
						&& e != owner.getVehicle() && !isOwnedBy(e, owner) && angle(from, direction, e) < HOMING_ANGLE
						&& (!(e instanceof ServerPlayer p) || owner.canHarmPlayer(p)));
		Comparator<LivingEntity> byAngle = Comparator.comparingDouble(e -> angle(from, direction, e));
		if (GameState.get(level.getServer()).battleRoyale()) {
			LivingEntity player = candidates.stream().filter(e -> e instanceof ServerPlayer).min(byAngle).orElse(null);
			if (player != null) {
				return player;
			}
		}
		return candidates.stream().min(byAngle).orElse(null);
	}

	private static boolean isOwnedBy(Entity entity, ServerPlayer owner) {
		return entity instanceof OwnableEntity ownable && ownable.getOwnerReference() != null
				&& ownable.getOwnerReference().getUUID().equals(owner.getUUID());
	}

	private static double angle(Vec3 from, Vec3 direction, Entity target) {
		Vec3 to = target.getBoundingBox().getCenter().subtract(from);
		if (to.lengthSqr() < 1.0E-4) {
			return 0;
		}
		return Math.acos(Math.max(-1, Math.min(1, to.normalize().dot(direction.normalize()))));
	}

	/** 유도 화살을 매 tick 대상 쪽으로 꺾는다(속력 유지). */
	private static void steer(int now) {
		var iterator = TARGETS.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			AbstractArrow arrow = entry.getKey();
			Entity target = entry.getValue();
			// 이미 맞혔거나 돌아오는 삼지창은 더 꺾지 않는다
			if (arrow instanceof ThrownTrident trident
					&& (trident.isNoPhysics() || ((com.mayhem.mixin.ThrownTridentAccessor) trident).mayhem$dealtDamage())) {
				iterator.remove();
				continue;
			}
			if (!homing(arrow, now) || arrow.isRemoved() || target.isRemoved() || !target.isAlive() || arrow.getDeltaMovement().lengthSqr() < 0.01
					|| arrow.level() != target.level()) {
				iterator.remove();
				continue;
			}
			Vec3 motion = arrow.getDeltaMovement();
			Vec3 to = target.getBoundingBox().getCenter().subtract(arrow.position());
			if (to.lengthSqr() < 0.25) {
				continue;
			}
			Vec3 direction = motion.normalize().lerp(to.normalize(), HOMING_TURN).normalize();
			arrow.setDeltaMovement(direction.scale(motion.length()));
			arrow.needsSync = true;
		}
	}

	/** 빙결: 구속 I + 얼어붙는 화면(바닐라 가루눈 동결 tick) */
	public static void freeze(LivingEntity entity, int ticks) {
		Frost.freeze(entity, ticks, 0, null);
	}
	public static void init() {
	}
}
