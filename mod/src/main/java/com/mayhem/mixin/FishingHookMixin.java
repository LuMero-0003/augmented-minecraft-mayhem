package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.ServerMemory;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.ModAttributes;
import com.mayhem.game.GameState;
import com.mayhem.item.ModItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 낚아 올릴 때(전리품이 정해지는 순간):
 * <ul>
 * <li>강태공: mayhem:special_fish 확률로 특별한 물고기 1마리를 더 낚는다. 못 낚을 때마다 다음 확률이 기본 확률만큼 오르고
 * (5% → 10% → 15%…), 낚으면 기본 확률로 돌아간다(2026-12-12, 플레이어별 메모리).</li>
 * <li>낚시꾼 시너지: mayhem:fishing_xp가 있으면 증강 경험치.</li>
 * </ul>
 */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {
	@Unique
	private static final Map<UUID, Integer> MAYHEM_MISSES = ServerMemory.map();

	@ModifyExpressionValue(method = "retrieve", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
	private ObjectArrayList<ItemStack> mayhem$specialFish(ObjectArrayList<ItemStack> loot) {
		Player owner = ((FishingHook) (Object) this).getPlayerOwner();
		if (!(owner instanceof ServerPlayer player)) {
			return loot;
		}
		double base = ModAttributes.value(player, ModAttributes.SPECIAL_FISH);
		if (base > 0) {
			int misses = MAYHEM_MISSES.getOrDefault(player.getUUID(), 0);
			if (player.getRandom().nextDouble() < base * (1 + misses)) {
				loot.add(new ItemStack(ModItems.LEGENDARY_FISH));
				MAYHEM_MISSES.remove(player.getUUID());
			} else {
				MAYHEM_MISSES.put(player.getUUID(), misses + 1);
			}
		}
		double xp = ModAttributes.value(player, ModAttributes.FISHING_XP);
		if (xp > 0) {
			int amount = (int) Math.round(GameState.get(player.level().getServer()).xpRules().oreMined() * xp);
			if (amount > 0) {
				AugmentService.earnXp(player, amount);
			}
		}
		return loot;
	}
}
