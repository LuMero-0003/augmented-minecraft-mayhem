package com.mayhem.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 분신: 마네킹에 플레이어 모습을 입힌다. */
@Mixin(Mannequin.class)
public interface MannequinAccessor {
	@Invoker("setProfile")
	void mayhem$setProfile(ResolvableProfile profile);

	@Invoker("setHideDescription")
	void mayhem$setHideDescription(boolean hide);
}
