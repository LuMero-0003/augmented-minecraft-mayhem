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
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (level() instanceof ServerLevel level && hit.getEntity() != getOwner()) {
			Entity target = hit.getEntity();
			if (target.hurtServer(level, damageSources().thrown(this, getOwner()), damage)) {
				level.playSound(null, target.getX(), target.getY(), target.getZ(), com.mayhem.skill.ModSounds.SKILL_AXE_HIT,
						net.minecraft.sounds.SoundSource.PLAYERS, 1F, 0.9F + random.nextFloat() * 0.2F);
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, target.getX(), target.getY(0.6),
						target.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
			}
		}
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return entity != getOwner() && super.canHitEntity(entity);
	}

	@Override
	protected void onHit(HitResult hit) {
		super.onHit(hit);
		if (level() instanceof ServerLevel level && !isRemoved()) {
			ItemEntity drop = new ItemEntity(level, getX(), getY(), getZ(), getItem().copy());
			drop.setDeltaMovement(0, 0.1, 0);
			AxeThrow.claim(drop, getOwner());
			level.addFreshEntity(drop);
			discard();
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
