package com.mayhem.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 노숙(wild/Vagabond): 잠든 시간을 0부터 센다. */
@Mixin(Player.class)
public interface PlayerSleepAccessor {
	@Accessor("sleepCounter")
	void mayhem$setSleepCounter(int ticks);
}
