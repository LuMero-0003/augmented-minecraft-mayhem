package com.mayhem.alchemy;

import com.mayhem.Mayhem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 연금술사 증강·시너지(서버 전용).
 * <ul>
 * <li>물약 효과는 "누가 쓴 물약인가"를 {@link #SOURCE}에 두고 {@code LivingEntity.addEffect}에서 고친다
 * (마시기 {@code PotionContents.onConsume}, 투척 {@code AbstractThrownPotion.onHit}, 잔류 구름 {@code AreaEffectCloud.serverTick}).</li>
 * <li>{@code potion_duration}: 지속 시간 +배율(자신·적 모두), {@code potion_self_immune}: 자기 물약의 해로운 효과를 받지 않음,
 * {@code potion_amplify}: 적에게 건 해로운 효과 +1단계, {@code potion_radius}: 투척·잔류 범위 +배율,
 * {@code potion_save}: 그 확률로 물약을 소모하지 않음.</li>
 * <li>{@code alchemy_cauldron}: 물이 든 가마솥에 양조 재료를 넣으면(바닐라 양조 레시피) 가마솥 안 물약이 바뀌고,
 * 빈 병으로 뜨면 그 물약을 받으며 물이 한 칸 준다. 가마솥 내용은 차원별 SavedData {@code mayhem:alchemy_cauldrons}.</li>
 * </ul>
 */
public final class Alchemy {
	public static final Holder<Attribute> DURATION = attribute("potion_duration", 5);
	public static final Holder<Attribute> RADIUS = attribute("potion_radius", 5);
	public static final Holder<Attribute> SELF_IMMUNE = attribute("potion_self_immune", 1);
	public static final Holder<Attribute> AMPLIFY = attribute("potion_amplify", 1);
	public static final Holder<Attribute> SAVE = attribute("potion_save", 1);
	public static final Holder<Attribute> CAULDRON = attribute("alchemy_cauldron", 1);

	/** 지금 효과를 주는 물약을 쓴 플레이어(서버 스레드 전용) */
	private static final ThreadLocal<ServerPlayer> SOURCE = new ThreadLocal<>();

	private Alchemy() {
	}

	private static Holder<Attribute> attribute(String name, double max) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max));
	}

	public static void register() {
		net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (state.is(Blocks.WATER_CAULDRON) && level instanceof ServerLevel serverLevel) {
				Cauldrons.get(serverLevel).remove(pos);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
				return useCauldron(serverLevel, serverPlayer, hand, hit.getBlockPos());
			}
			return InteractionResult.PASS;
		});
	}

	@Nullable
	public static ServerPlayer push(@Nullable LivingEntity user) {
		ServerPlayer previous = SOURCE.get();
		SOURCE.set(user instanceof ServerPlayer player ? player : null);
		return previous;
	}

	public static void pop(@Nullable ServerPlayer previous) {
		SOURCE.set(previous);
	}

	/** 지금 효과를 주는 것이 던진 물약(투척·잔류 구름)이면 그 물약이 이미 회복시킨 대상, 아니면 null(성수) */
	private static final ThreadLocal<java.util.Set<java.util.UUID>> THROWN = new ThreadLocal<>();

	public static void thrown(java.util.@Nullable Set<java.util.UUID> healed) {
		THROWN.set(healed);
	}

	/** 성수: 던진 물약이 아군에게 닿으면 회복시킨다. @return 성수가 적용되는 대상이면 true */
	private static boolean holyWater(LivingEntity target) {
		ServerPlayer user = SOURCE.get();
		java.util.Set<java.util.UUID> healed = THROWN.get();
		return user != null && healed != null && com.mayhem.combat.Cleric.holyWater(user, target, healed);
	}

	/** 물약의 즉시 효과(즉시 피해·치유)를 줄지: 성수의 아군이나 자기 물약에 면역인 본인에게 해가 되면 false. 언데드는 피해·치유가 뒤바뀐다. */
	public static boolean allowInstant(LivingEntity target, net.minecraft.world.effect.MobEffect effect) {
		ServerPlayer user = SOURCE.get();
		boolean selfImmune = user != null && target == user && user.getAttributeValue(SELF_IMMUNE) > 0;
		if (!holyWater(target) && !selfImmune) {
			return true;
		}
		boolean harmful = effect.getCategory() == MobEffectCategory.HARMFUL;
		return harmful == target.isInvertedHealAndHarm();
	}

	/** 효과를 받기 전: 자기 물약의 해로운 효과면 false(막음). */
	public static boolean allow(LivingEntity target, MobEffectInstance effect) {
		if (holyWater(target) && effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
			return false;
		}
		ServerPlayer user = SOURCE.get();
		return user == null || target != user || effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL
				|| user.getAttributeValue(SELF_IMMUNE) <= 0;
	}

	/** 지속 시간·단계 보정. 바꿀 것이 없으면 그대로 돌려준다. */
	public static MobEffectInstance modify(LivingEntity target, MobEffectInstance effect) {
		ServerPlayer user = SOURCE.get();
		if (user == null || effect.getEffect().value().isInstantaneous()) {
			return effect;
		}
		double duration = user.getAttributeValue(DURATION);
		boolean amplify = target != user && effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL
				&& user.getAttributeValue(AMPLIFY) > 0;
		if (duration <= 0 && !amplify) {
			return effect;
		}
		int ticks = effect.isInfiniteDuration() ? effect.getDuration()
				: (int) Math.round(effect.getDuration() * (1 + Math.max(0, duration)));
		return new MobEffectInstance(effect.getEffect(), ticks, effect.getAmplifier() + (amplify ? 1 : 0),
				effect.isAmbient(), effect.isVisible(), effect.showIcon());
	}

	/** 투척·잔류 물약 범위 배율(던진 플레이어 기준) */
	public static double radiusScale(@Nullable net.minecraft.world.entity.Entity owner) {
		return owner instanceof ServerPlayer player ? 1 + player.getAttributeValue(RADIUS) : 1;
	}

	/** 물약 절약 확률 판정 */
	public static boolean save(@Nullable LivingEntity user) {
		return user instanceof ServerPlayer player && player.getAttributeValue(SAVE) > 0
				&& player.getRandom().nextDouble() < player.getAttributeValue(SAVE);
	}

	/** 마신 물약을 절약했을 때: 같은 물약을 돌려주고 받은 빈 병 1개를 회수한다(소모가 끝난 뒤 실행). */
	public static void refundDrink(ServerPlayer player, ItemStack potion) {
		ItemStack copy = potion.copyWithCount(1);
		player.level().getServer().execute(() -> {
			if (!player.isAlive()) {
				return;
			}
			var inventory = player.getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (stack.is(Items.GLASS_BOTTLE)) {
					stack.shrink(1);
					break;
				}
			}
			if (!inventory.add(copy)) {
				player.drop(copy, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		});
	}

	// ---- 연금술사의 가마솥 ----

	private static InteractionResult useCauldron(ServerLevel level, ServerPlayer player, InteractionHand hand, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		Cauldrons cauldrons = Cauldrons.get(level);
		if (!state.is(Blocks.WATER_CAULDRON)) {
			cauldrons.remove(pos);
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		int waterLevel = state.getValue(LayeredCauldronBlock.LEVEL);
		ItemStack brewed = cauldrons.get(pos, waterLevel);
		if (held.is(Items.BUCKET) && waterLevel >= LayeredCauldronBlock.MAX_FILL_LEVEL) {
			// 가득 찬 가마솥을 양동이로 퍼 가면 비워진다(바닐라 처리 전에 기록을 지움)
			cauldrons.remove(pos);
			return InteractionResult.PASS;
		}
		if (held.is(Items.GLASS_BOTTLE) && brewed != null) {
			ItemStack potion = brewed.copyWithCount(1);
			held.consume(1, player);
			if (!player.getInventory().add(potion)) {
				player.drop(potion, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			LayeredCauldronBlock.lowerFillLevel(state, level, pos);
			BlockState after = level.getBlockState(pos);
			if (after.is(Blocks.WATER_CAULDRON)) {
				cauldrons.put(pos, brewed, after.getValue(LayeredCauldronBlock.LEVEL));
			} else {
				cauldrons.remove(pos);
			}
			level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1F, 1F);
			return InteractionResult.SUCCESS;
		}
		if (held.isEmpty() || player.getAttributeValue(CAULDRON) <= 0) {
			return InteractionResult.PASS;
		}
		ItemStack current = brewed != null ? brewed : PotionContents.createItemStack(Items.POTION, Potions.WATER);
		Optional<ItemStack> result = brewInCauldron(level, current, held);
		if (result.isEmpty()) {
			return InteractionResult.PASS;
		}
		held.consume(1, player);
		cauldrons.put(pos, result.get(), waterLevel);
		level.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1F, 1F);
		level.sendParticles(ParticleTypes.WITCH, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 12, 0.25, 0.2, 0.25, 0);
		player.sendSystemMessage(result.get().getHoverName(), true);
		return InteractionResult.SUCCESS;
	}

	/**
	 * 가마솥 양조: 물(투척·잔류 물 포함)이면 어색한 물약 단계를 건너뛴다 — 어색한 물약에 넣었을 때의 결과가 있으면 그것
	 * (예: 물 + 설탕 = 신속의 물약), 없으면 바닐라대로 물에 넣은 결과(예: 발효된 거미 눈 = 나약함, 네더 사마귀 = 어색한 물약).
	 */
	public static Optional<ItemStack> brewInCauldron(ServerLevel level, ItemStack potion, ItemStack reagent) {
		PotionContents contents = potion.get(DataComponents.POTION_CONTENTS);
		if (contents != null && contents.is(Potions.WATER) && !reagent.is(Items.NETHER_WART)) {
			Optional<ItemStack> skipped = brew(level, PotionContents.createItemStack(potion.getItem(), Potions.AWKWARD), reagent);
			if (skipped.isPresent()) {
				return skipped;
			}
		}
		return brew(level, potion, reagent);
	}

	/** 바닐라 양조 레시피 결과 */
	public static Optional<ItemStack> brew(ServerLevel level, ItemStack potion, ItemStack reagent) {
		BrewingInput input = new BrewingInput(potion.copyWithCount(1), reagent.copyWithCount(1));
		return level.recipeAccess().getRecipeFor(RecipeType.BREWING, input, level)
				.map(holder -> holder.value().assemble(input)).filter(stack -> !stack.isEmpty());
	}

	/** 가마솥 안 물약(차원별 저장) */
	public static final class Cauldrons extends SavedData {
		/** level: 마지막으로 이 기능이 확인한 물 칸 수. -1은 이전 버전 데이터(처음 확인할 때 지금 칸 수를 믿는다) */
		private record Entry(long pos, ItemStack potion, int level) {
			static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
					Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
					ItemStack.CODEC.fieldOf("potion").forGetter(Entry::potion),
					Codec.INT.optionalFieldOf("level", -1).forGetter(Entry::level)
			).apply(instance, Entry::new));
		}

		public static final Codec<Cauldrons> CODEC = Entry.CODEC.listOf().xmap(Cauldrons::new,
				c -> c.map.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue().potion(), e.getValue().level())).toList());
		public static final SavedDataType<Cauldrons> TYPE = new SavedDataType<>(Mayhem.id("alchemy_cauldrons"),
				Cauldrons::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

		private record Brew(ItemStack potion, int level) {
		}

		private final Map<Long, Brew> map = new HashMap<>();

		private Cauldrons() {
		}

		private Cauldrons(List<Entry> entries) {
			entries.forEach(e -> map.put(e.pos(), new Brew(e.potion(), e.level())));
		}

		public static Cauldrons get(ServerLevel level) {
			return level.getDataStorage().computeIfAbsent(TYPE);
		}

		/**
		 * 이 가마솥의 물약. 물 칸 수가 기록과 다르면(비·점적석·양동이·물병·디스펜서 등 이 기능 밖에서 물이 바뀜)
		 * 기록을 지우고 null — 다시 채운 물에서 예전 물약이 떠지지 않게 한다.
		 */
		@Nullable
		public ItemStack get(BlockPos pos, int currentLevel) {
			Brew brew = map.get(pos.asLong());
			if (brew == null) {
				return null;
			}
			if (brew.level() >= 0 && brew.level() != currentLevel) {
				remove(pos);
				return null;
			}
			return brew.potion();
		}

		public void put(BlockPos pos, ItemStack potion, int level) {
			map.put(pos.asLong(), new Brew(potion.copyWithCount(1), level));
			setDirty();
		}

		public void remove(BlockPos pos) {
			if (map.remove(pos.asLong()) != null) {
				setDirty();
			}
		}
	}

	/** 물약 등급(판매용): 효과 없음 0, 기본 1, 강화·연장 2 */
	public static int grade(ItemStack stack) {
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		if (contents == null || !contents.hasEffects()) {
			return 0;
		}
		String path = contents.potion().flatMap(Holder::unwrapKey).map(key -> key.identifier().getPath()).orElse("");
		return path.startsWith("strong_") || path.startsWith("long_") ? 2 : 1;
	}

	public static void init() {
	}
}
