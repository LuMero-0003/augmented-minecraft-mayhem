package com.mayhem.mining;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 채굴 보너스 속성(서버 전용). 바닐라 {@code Block.getDrops}를 감싸서(mixin/BlockDropsMixin) 적용한다.
 * <ul>
 * <li>{@code mayhem:mining_fortune}: 블록을 캘 때 도구의 행운 레벨에 더한다(행운이 없는 도구도 적용).</li>
 * <li>{@code mayhem:auto_smelt}: 0보다 크면 광석({@code c:ores})의 드롭을 화로 결과물로 바꾸고 화로 경험치를 준다.
 * 섬세한 손길 도구는 제외(광석 블록을 원해서 쓴 것).</li>
 * </ul>
 */
public final class MiningBonus {
	public static final double MAX_FORTUNE = 10.0;
	public static final Holder<Attribute> FORTUNE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("mining_fortune"), new RangedAttribute("attribute.name.mayhem.mining_fortune", 0.0, 0.0, MAX_FORTUNE));
	public static final Holder<Attribute> AUTO_SMELT = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("auto_smelt"), new RangedAttribute("attribute.name.mayhem.auto_smelt", 0.0, 0.0, 1.0));
	public static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "ores"));
	/** 미다스의 손이 금 원석으로 바꾸는 블록(돌·심층암) */
	public static final TagKey<Block> MIDAS_BLOCKS = TagKey.create(Registries.BLOCK, Mayhem.id("midas_blocks"));

	private MiningBonus() {
	}

	/** 클래스 로딩으로 속성 등록을 확정한다. */
	public static void register() {
	}

	public static int fortuneOf(ServerPlayer player) {
		AttributeInstance instance = player.getAttribute(FORTUNE);
		if (instance == null) {
			return 0;
		}
		// 소수 부분(행운 부적 +0.5 등)은 그 확률로 1레벨 더한다
		double value = instance.getValue();
		int whole = (int) Math.floor(value);
		return whole + (player.getRandom().nextDouble() < value - whole ? 1 : 0);
	}

	public static boolean autoSmelt(ServerPlayer player) {
		AttributeInstance instance = player.getAttribute(AUTO_SMELT);
		return instance != null && instance.getValue() > 0;
	}

	/** 행운 보너스를 더한 도구 사본. 보너스가 없으면 원본. */
	public static ItemStack withFortune(ItemStack tool, int bonus, ServerLevel level) {
		if (bonus <= 0) {
			return tool;
		}
		var fortune = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE);
		ItemStack copy = tool.copy();
		int current = EnchantmentHelper.getItemEnchantmentLevel(fortune, copy);
		EnchantmentHelper.updateEnchantments(copy, mutable -> mutable.set(fortune, current + bonus));
		return copy;
	}

	public static boolean hasSilkTouch(ItemStack tool, ServerLevel level) {
		var silk = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);
		return EnchantmentHelper.getItemEnchantmentLevel(silk, tool) > 0;
	}

	/** 드롭을 화로 결과물로 바꾸고 화로 경험치를 pos에 떨군다. 레시피가 없는 드롭은 그대로. */
	public static List<ItemStack> smelt(List<ItemStack> drops, ServerLevel level, BlockPos pos) {
		List<ItemStack> result = new ArrayList<>(drops.size());
		float xp = 0;
		for (ItemStack drop : drops) {
			Optional<RecipeHolder<net.minecraft.world.item.crafting.SmeltingRecipe>> recipe = level.recipeAccess()
					.getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(drop), level);
			if (recipe.isEmpty()) {
				result.add(drop);
				continue;
			}
			AbstractCookingRecipe cooking = recipe.get().value();
			ItemStack smelted = cooking.assemble(new SingleRecipeInput(drop));
			smelted.setCount(smelted.getCount() * drop.getCount());
			result.add(smelted);
			xp += cooking.experience() * drop.getCount();
		}
		// 화로와 같은 방식: 정수부 + 소수부 확률
		int orbs = Mth.floor(xp);
		if (level.getRandom().nextFloat() < Mth.frac(xp)) {
			orbs++;
		}
		if (orbs > 0) {
			ExperienceOrb.award(level, Vec3.atCenterOf(pos), orbs);
		}
		return result;
	}

	/** BlockDropsMixin에서 호출: 플레이어가 캔 블록의 드롭에 행운 보너스·자동 제련을 적용한다. */
	public static List<ItemStack> drops(BlockState state, ServerLevel level, BlockPos pos, ServerPlayer player,
			ItemStack tool, java.util.function.Function<ItemStack, List<ItemStack>> original) {
		List<ItemStack> drops = original.apply(withFortune(tool, fortuneOf(player), level));
		double midas = com.mayhem.augment.ModAttributes.value(player, com.mayhem.augment.ModAttributes.MIDAS);
		if (midas > 0 && state.is(MIDAS_BLOCKS) && !drops.isEmpty() && !hasSilkTouch(tool, level)
				&& level.getRandom().nextDouble() < midas) {
			// 미다스의 손: 돌·심층암 대신 금 원석(자동 제련이면 금 주괴)
			List<ItemStack> gold = List.of(new ItemStack(net.minecraft.world.item.Items.RAW_GOLD));
			return autoSmelt(player) ? smelt(gold, level, pos) : gold;
		}
		if (autoSmelt(player) && state.is(ORES) && !hasSilkTouch(tool, level)) {
			return smelt(drops, level, pos);
		}
		return drops;
	}
}
