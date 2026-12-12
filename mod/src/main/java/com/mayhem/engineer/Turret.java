package com.mayhem.engineer;

import com.mayhem.Mayhem;
import com.mayhem.augment.ModAttributes;
import com.mayhem.combat.Frost;
import com.mayhem.skill.ModSounds;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 휴대용 포탑(기술자, 2026-12-13): 설치한 자리에서 {@link #LIFETIME} tick 동안 {@link #PERIOD}마다 16칸 안 가장 가까운 적에게 화살을 쏜다.
 * 화살 주인은 설치자(처치·피해 귀속), 주울 수 없음. 피해 = {@link #ARROW_DAMAGE} × (1 + 기술자 3 device_damage).
 * 저장하지 않는다. 모습은 클라이언트 TurretRenderer(발사기 블록이 대상 쪽으로 돈다).
 */
public class Turret extends Entity {
	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, Mayhem.id("turret"));
	public static final EntityType<Turret> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
			EntityType.Builder.<Turret>of(Turret::new, MobCategory.MISC).sized(0.9F, 0.9F).noSave().noSummon()
					.fireImmune().clientTrackingRange(8).updateInterval(2).build(KEY));
	public static final int LIFETIME = 1200;
	public static final int PERIOD = 20;
	public static final double RANGE = 16;
	public static final double ARROW_DAMAGE = 3;

	private UUID owner;
	private int lifetime = LIFETIME;

	public Turret(EntityType<? extends Turret> type, Level level) {
		super(type, level);
	}

	public static Turret place(ServerPlayer owner, Vec3 at, int lifetime) {
		Turret turret = new Turret(TYPE, owner.level());
		turret.owner = owner.getUUID();
		turret.lifetime = lifetime;
		turret.snapTo(at.x, at.y, at.z, owner.getYRot(), 0);
		owner.level().addFreshEntity(turret);
		return turret;
	}

	public UUID owner() {
		return owner;
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
	}

	@Override
	public void tick() {
		super.tick();
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
		if (player == null || player.level() != level || tickCount >= lifetime) {
			level.sendParticles(ParticleTypes.POOF, getX(), getY() + 0.5, getZ(), 10, 0.3, 0.3, 0.3, 0.02);
			discard();
			return;
		}
		if (!onGround()) {
			setDeltaMovement(getDeltaMovement().add(0, -0.08, 0));
			move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
			setDeltaMovement(getDeltaMovement().multiply(0.5, 0.98, 0.5));
		}
		if (tickCount % PERIOD != 0) {
			return;
		}
		Vec3 muzzle = position().add(0, 0.5, 0);
		LivingEntity target = level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(RANGE),
				e -> Frost.enemy(player, e) && e.distanceToSqr(this) <= RANGE * RANGE && hasLineOfSight(e, muzzle))
				.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(this))).orElse(null);
		if (target == null) {
			return;
		}
		Vec3 aim = target.getEyePosition().subtract(0, target.getBbHeight() * 0.3, 0).subtract(muzzle);
		setYRot((float) (Mth.atan2(aim.z, aim.x) * Mth.RAD_TO_DEG) - 90F);
		Arrow arrow = new Arrow(level, muzzle.x, muzzle.y, muzzle.z, new ItemStack(Items.ARROW), null);
		arrow.setOwner(player);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		arrow.setBaseDamage(ARROW_DAMAGE * (1 + ModAttributes.value(player, ModAttributes.DEVICE_DAMAGE)));
		Vec3 start = muzzle.add(aim.normalize().scale(0.7));
		arrow.setPos(start.x, start.y, start.z);
		arrow.shoot(aim.x, aim.y + aim.horizontalDistance() * 0.05, aim.z, 2.2F, 1F);
		level.addFreshEntity(arrow);
		level.playSound(null, getX(), getY(), getZ(), ModSounds.SKILL_TURRET, SoundSource.PLAYERS, 0.8F, 1.1F);
		level.sendParticles(ParticleTypes.SMOKE, start.x, start.y, start.z, 3, 0.05, 0.05, 0.05, 0.01);
	}

	private boolean hasLineOfSight(LivingEntity target, Vec3 from) {
		return level().clip(new net.minecraft.world.level.ClipContext(from, target.getEyePosition(),
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this))
				.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distanceSqr) {
		double range = 64 * getViewScale();
		return distanceSqr < range * range;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	public static void init() {
	}
}