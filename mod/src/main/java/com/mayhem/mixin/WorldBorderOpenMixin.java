package com.mayhem.mixin;

import com.mayhem.game.OpenBorder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 열린 월드보더(배틀로얄 자기장): 경계 밖도 안쪽으로 판정하고 벽 충돌을 없앤다. {@link OpenBorder} */
@Mixin(WorldBorder.class)
public abstract class WorldBorderOpenMixin implements OpenBorder {
	@Unique
	private boolean mayhem$open;

	@Override
	public boolean mayhem$isOpen() {
		return mayhem$open;
	}

	@Override
	public void mayhem$setOpen(boolean open) {
		mayhem$open = open;
	}

	@Inject(method = "isWithinBounds(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$pos(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isWithinBounds(Lnet/minecraft/world/phys/Vec3;)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$vec(Vec3 pos, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isWithinBounds(Lnet/minecraft/world/level/ChunkPos;)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$chunk(ChunkPos pos, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isWithinBounds(Lnet/minecraft/world/phys/AABB;)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$box(AABB box, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isWithinBounds(DD)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$xz(double x, double z, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isWithinBounds(DDD)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$xzMargin(double x, double z, double margin, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "isInsideCloseToBorder(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z",
			at = @At("HEAD"), cancellable = true)
	private void mayhem$close(Entity entity, AABB box, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "isInsideCloseToBorder(DDLnet/minecraft/world/phys/AABB;)Z", at = @At("HEAD"), cancellable = true)
	private void mayhem$closeXz(double x, double z, AABB box, CallbackInfoReturnable<Boolean> cir) {
		if (mayhem$open) {
			cir.setReturnValue(false);
		}
	}
}