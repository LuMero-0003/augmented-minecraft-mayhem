package com.mayhem.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mayhem.augment.ModAttributes;
import com.mayhem.item.ModItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 강태공: 낚을 때 mayhem:special_fish 확률로 특별한 물고기 1마리를 더 낚는다. */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {
	@ModifyExpressionValue(method = "retrieve", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
	private ObjectArrayList<ItemStack> mayhem$specialFish(ObjectArrayList<ItemStack> loot) {
		Player owner = ((FishingHook) (Object) this).getPlayerOwner();
		if (owner != null) {
			double chance = ModAttributes.value(owner, ModAttributes.SPECIAL_FISH);
			if (chance > 0 && owner.getRandom().nextDouble() < chance) {
				loot.add(new ItemStack(ModItems.LEGENDARY_FISH));
			}
		}
		return loot;
	}
}
