package com.mayhem.mixin;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.stats.Stat;
import net.minecraft.stats.StatsCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 새 게임 초기화(game/PlayerReset)에서 통계 목록을 읽는다. */
@Mixin(StatsCounter.class)
public interface StatsCounterAccessor {
	@Accessor("stats")
	Object2IntMap<Stat<?>> mayhem$stats();
}
