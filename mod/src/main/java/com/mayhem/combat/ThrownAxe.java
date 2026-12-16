package com.mayhem.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * 던진 도끼({@link AxeThrow}). 판정 크기 1×1(2026-12-13, 잘 빗나가서 키움). 맞으면 피해와 타격음을 내고,
 * 어디에 닿든 그 자리에 도끼 아이템으로 떨어진다. 렌더러는 클라이언트 ThrownAxeRenderer(회전).
 */
public class ThrownAxe extends ThrowableItemProjectile {
	private float damage;
	/** 부메랑 도끼(2026-12-13): 맞은 뒤 주인에게 돌아오는 중. 돌아오는 길에 맞힌 대상은 한 번씩 */
	private boolean returning;
	private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> RETURNING =
			net.minecraft.network.syncher.SynchedEntityData.defineId(ThrownAxe.class,
					net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
	private int returnTicks;
	private final java.util.Set<Entity> returnHits = new java.util.HashSet<>();

	public ThrownAxe(EntityType<? extends ThrownAxe> type, Level level) {
		super(type, level);
	}

	public ThrownAxe(Level level, LivingEntity owner, ItemStack axe, float damage) {
		super(AxeThrow.TYPE, owner, level, axe);
		this.damage = damage;
	}

	@Override
	protected Item getDefaultItem() {
		return Items.IRON_AXE;
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(RETURNING, false);
	}

	@Override
	public void tick() {
		if (level().isClientSide() && entityData.get(RETURNING)) {
			// 클라이언트: 돌아오는 도끼는 중력·충돌 없이 서버가 보낸 속도로만 움직인다
			baseTick();
			setPos(position().add(getDeltaMovement()));
			return;
		}
		if (!returning) {
			super.tick();
			return;
		}
		baseTick();
		if (!(level() instanceof ServerLevel level) || !(getOwner() instanceof net.minecraft.server.level.ServerPlayer owner)
				|| owner.level() != level || !owner.isAlive()) {
			dropHere();
			return;
		}
		net.minecraft.world.phys.Vec3 to = owner.getEyePosition().subtract(0, 0.4, 0).subtract(position());
		if (to.length() < 1.5 || ++returnTicks > 100) {
			com.mayhem.augment.ItemGrants.give(owner, getItem().copy());
			discard();
			return;
		}
		net.minecraft.world.phys.Vec3 motion = to.normalize().scale(Math.min(1.6, to.length()));
		setDeltaMovement(motion);
		needsSync = true;
		for (Entity target : level.getEntities(this, getBoundingBox().expandTowards(motion).inflate(0.4),
				e -> e instanceof LivingEntity living && living.isAlive() && e != owner && !returnHits.contains(e)
						&& !owner.getUUID().equals(com.mayhem.pet.TamerBonus.owner(living)))) {
			returnHits.add(target);
			// 나갈 때 맞은 대상도 돌아올 때 다시 맞게: 첫 적중의 무적 시간을 지운다
			((LivingEntity) target).damageCooldownTime = 0;
			target.setInvulnerableTime(0);
			hitTarget(level, target);
		}
		setPos(position().add(motion));
	}

	public boolean isReturning() {
		return returning;
	}

	/** 결계 등에 막혔을 때: 부메랑 도끼면 돌아가고 아니면 그 자리에 떨어진다 */
	public void stop() {
		if (!startReturn()) {
			dropHere();
		}
	}

	private void dropHere() {
		if (level() instanceof ServerLevel level && !isRemoved()) {
			ItemEntity drop = new ItemEntity(level, getX(), getY(), getZ(), getItem().copy());
			drop.setDeltaMovement(0, 0.1, 0);
			AxeThrow.claim(drop, getOwner());
			level.addFreshEntity(drop);
			discard();
		}
	}

	private void hitTarget(ServerLevel level, Entity target) {
		if (target.hurtServer(level, damageSources().thrown(this, getOwner()), damage)) {
			level.playSound(null, target.getX(), target.getY(), target.getZ(), com.mayhem.skill.ModSounds.SKILL_AXE_HIT,
					net.minecraft.sounds.SoundSource.PLAYERS, 1F, 0.9F + random.nextFloat() * 0.2F);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, target.getX(), target.getY(0.6),
					target.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
		}
	}

	/** 부메랑 도끼 속성이 있는 주인이면 돌아오기 시작한다 */
	private boolean startReturn() {
		if (returning || !(getOwner() instanceof net.minecraft.server.level.ServerPlayer owner)
				|| com.mayhem.augment.ModAttributes.value(owner, com.mayhem.augment.ModAttributes.BOOMERANG_AXE) <= 0) {
			return false;
		}
		returning = true;
		entityData.set(RETURNING, true);
		noPhysics = true;
		setNoGravity(true);
		return true;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (level() instanceof ServerLevel level && hit.getEntity() != getOwner()) {
			hitTarget(level, hit.getEntity());
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity != getOwner() && super.canHitEntity(entity);
	}

	@Override
	protected void onHit(HitResult hit) {
		if (returning) {
			return;
		}
		super.onHit(hit);
		if (level() instanceof ServerLevel && !isRemoved() && !startReturn()) {
			dropHere();
		}
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat("damage", damage);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		damage = input.getFloatOr("damage", 1F);
	}
}
