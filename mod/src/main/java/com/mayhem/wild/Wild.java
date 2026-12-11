package com.mayhem.wild;

import com.mayhem.augment.ModAttributes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;

/**
 * 야생 시너지·증강(서버 전용, 믹스인에서 호출).
 * <ul>
 * <li>{@code mayhem:food_safe}: 음식을 먹을 때 붙는 해로운 효과(썩은 고기 허기, 거미 눈 독 등)를 받지 않는다
 * ({@code mixin/ConsumeEffectMixin}이 음식 효과 적용 중임을 표시).</li>
 * <li>{@code mayhem:food_saturation}(배율): 음식 포화도 × (1 + 배율), 허기 수치까지({@code mixin/FoodPropertiesMixin}).</li>
 * <li>{@code mayhem:nature_immune}: 독 효과 면역(선인장·열매 덤불 피해는 DamageHooks).</li>
 * <li>{@code mayhem:blind_immune}: 실명·어둠 효과 면역.</li>
 * </ul>
 */
public final class Wild {
	private static boolean eatingFood;

	private Wild() {
	}

	public static void beginFoodEffects(boolean food) {
		eatingFood = food;
	}

	public static void endFoodEffects() {
		eatingFood = false;
	}

	/** LivingEntityEffectMixin: false면 효과를 붙이지 않는다 */
	public static boolean allow(LivingEntity entity, MobEffectInstance effect) {
		if (eatingFood && effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
				&& ModAttributes.value(entity, ModAttributes.FOOD_SAFE) > 0) {
			return false;
		}
		if (effect.is(MobEffects.POISON) && ModAttributes.value(entity, ModAttributes.NATURE_IMMUNE) > 0) {
			return false;
		}
		return !((effect.is(MobEffects.BLINDNESS) || effect.is(MobEffects.DARKNESS))
				&& ModAttributes.value(entity, ModAttributes.BLIND_IMMUNE) > 0);
	}

	/** FoodPropertiesMixin: 먹은 뒤 포화도 추가 */
	public static void afterEat(LivingEntity entity, FoodProperties food) {
		if (!(entity instanceof ServerPlayer player)) {
			return;
		}
		double bonus = ModAttributes.value(player, ModAttributes.FOOD_SATURATION);
		if (bonus <= 0) {
			return;
		}
		FoodData data = player.getFoodData();
		data.setSaturation(Math.min(data.getFoodLevel(), data.getSaturationLevel() + food.saturation() * (float) bonus));
	}
}
