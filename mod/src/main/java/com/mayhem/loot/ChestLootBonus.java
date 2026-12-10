package com.mayhem.loot;

import com.mayhem.Mayhem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * 상자 전리품 행운(mayhem:chest_loot_luck). 바닐라는 플레이어가 상자(피라미드·난파선 등 전리품 테이블 상자, 수레 상자 포함)를
 * 처음 열 때 그 플레이어를 THIS_ENTITY로 넣어 LootTable.fill을 부른다. 그 fill을 감싸(mixin/LootTableFillMixin)
 * 플레이어의 행운 L(속성 상한 {@link #MAX_LUCK})을 적용한다. 호퍼 등 플레이어 없이 열리면 바닐라 그대로.
 *
 * <p>밸런스 기준(2026-12-10): 기획 메모상 최대치는 트레저 헌터 +0.5 + 탐험가 7시너지 +1 = 1.5.
 * <b>품질 보정은 모두 바닐라 범위 안에서만</b> 위쪽으로 치우치게 하고, 진행을 건너뛰게 하는 아이템
 * (태그 {@code mayhem:chest_luck_excluded})은 보정하지 않는다. 수치는 모두 임시.
 * <ul>
 * <li>개수: 같은 테이블을 기대값 {@link #QUANTITY_PER_LUCK}×L회 더 굴린다(L 1.5 → +75%, 3 → +150%). 제외 아이템은 추가분에서 뺀다.</li>
 * <li>등장 확률: 생성 중 항목 가중치를 w^(1/(1+{@link #WEIGHT_PER_LUCK}×L))로 평탄화(희귀 항목 ↑). 제외 아이템은 원래 가중치.</li>
 * <li>인챈트·내구도: 확률 {@link #UPGRADE_PER_LUCK}×L(L 1.5 → 60%, 2.5 이상 100%)로 바닐라 값을 한 번 더 굴려 높은 쪽을 쓴다.
 *     enchant_with_levels의 레벨, enchant_randomly의 인챈트 레벨, set_damage의 내구도에 적용.
 *     바닐라 최대치를 넘지 않는다.</li>
 * </ul>
 * 바닐라 행운(minecraft:luck)은 바닐라대로 적용되지만 바닐라 상자 테이블은 bonus_rolls·quality를 쓰지 않아 사실상 무효다.
 */
public final class ChestLootBonus {
	/** 적용 상한(속성 최대값). 밸런스 기준은 1.5, 상한 3까지는 같은 공식으로 계속 오른다(2026-12-10 요청). */
	public static final double MAX_LUCK = 3.0;
	public static final double QUANTITY_PER_LUCK = 0.5;
	public static final double WEIGHT_PER_LUCK = 0.5;
	public static final double UPGRADE_PER_LUCK = 0.4;
	public static final TagKey<Item> EXCLUDED = TagKey.create(Registries.ITEM, Mayhem.id("chest_luck_excluded"));

	/** 속성 등록은 Player.createAttributes(mixin)가 먼저 불릴 수도 있어 클래스 초기화 시점에 한다. */
	public static final Holder<Attribute> ATTRIBUTE = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE,
			Mayhem.id("chest_loot_luck"),
			new RangedAttribute("attribute.name.mayhem.chest_loot_luck", 0.0, 0.0, MAX_LUCK));

	/** 가중치 수정 배율: 정수 가중치를 평탄화할 때 반올림 손실을 줄인다(풀 안 모든 항목에 같이 적용). */
	private static final int WEIGHT_SCALE = 100;
	/** 현재 스레드에서 생성 중인 상자 전리품의 행운(0이면 바닐라 그대로). */
	private static final ThreadLocal<Double> LUCK = ThreadLocal.withInitial(() -> 0.0);

	private ChestLootBonus() {
	}

	/** 모드 초기화 때 클래스를 로드해 속성을 등록한다. */
	public static void register() {
		Mayhem.LOGGER.debug("Registered attribute {}", ATTRIBUTE.getRegisteredName());
	}

	/** 상자를 연 플레이어의 상자 전리품 행운. 플레이어가 없으면 0. */
	public static double luckOf(LootParams params) {
		return params.contextMap().get(LootContextParams.THIS_ENTITY) instanceof ServerPlayer player
				&& player.getAttributes().hasAttribute(ATTRIBUTE) ? player.getAttributeValue(ATTRIBUTE) : 0.0;
	}

	/** luck만큼 보정을 켠 채 action을 실행한다. 예외가 나도 끝나면 원래대로 돌린다. */
	public static void withLuck(double luck, Runnable action) {
		double previous = LUCK.get();
		LUCK.set(Math.clamp(luck, 0.0, MAX_LUCK));
		try {
			action.run();
		} finally {
			LUCK.set(previous);
		}
	}

	public static double activeLuck() {
		return LUCK.get();
	}

	/** 추가로 굴릴 횟수: 기대값 QUANTITY_PER_LUCK × luck. */
	public static int extraRolls(double luck, RandomSource random) {
		double expected = QUANTITY_PER_LUCK * Math.max(0.0, luck);
		int rolls = Mth.floor(expected);
		return rolls + (random.nextDouble() < expected - rolls ? 1 : 0);
	}

	/** 현재 풀에서 제외 아이템 가중치에 곱할 배율(NaN이면 풀 보정 없음). LootPoolMixin이 풀마다 정한다. */
	private static final ThreadLocal<Double> EXCLUDED_FACTOR = ThreadLocal.withInitial(() -> Double.NaN);

	/** 평탄화한 가중치(WEIGHT_SCALE배 단위). */
	public static int flatten(int weight, double luck) {
		return Math.max(1, (int) Math.round(WEIGHT_SCALE * Math.pow(weight, 1.0 / (1.0 + WEIGHT_PER_LUCK * luck))));
	}

	/**
	 * 항목 가중치 보정. 보정이 꺼져 있으면 그대로. 제외 아이템은 평탄화하지 않고, 풀 안 다른 항목 합계가 줄어든
	 * 비율(EXCLUDED_FACTOR)만 곱해 바닐라 등장 비율을 유지한다.
	 */
	public static int adjustWeight(int weight, Holder<Item> item) {
		double luck = LUCK.get();
		if (luck <= 0 || weight <= 0) {
			return weight;
		}
		if (item != null && item.is(EXCLUDED)) {
			double factor = EXCLUDED_FACTOR.get();
			return Math.max(1, (int) Math.round(weight * (Double.isNaN(factor) ? WEIGHT_SCALE : factor)));
		}
		return flatten(weight, luck);
	}

	/**
	 * 풀 하나를 굴리는 동안 제외 아이템 배율을 정한다. rawOthers·flatOthers는 제외가 아닌 항목의 원래·평탄화 가중치 합.
	 * 배율 k = flatOthers / rawOthers 이면 제외 아이템 비율 X/(X+O)가 그대로 유지된다.
	 */
	public static void withPoolFactor(int rawOthers, int flatOthers, Runnable action) {
		double previous = EXCLUDED_FACTOR.get();
		EXCLUDED_FACTOR.set(rawOthers > 0 ? flatOthers / (double) rawOthers : WEIGHT_SCALE);
		try {
			action.run();
		} finally {
			EXCLUDED_FACTOR.set(previous);
		}
	}

	public static boolean isExcluded(Holder<Item> item) {
		return item != null && item.is(EXCLUDED);
	}

	/** 품질 재굴림 확률. */
	public static double upgradeChance(double luck) {
		return Math.min(1.0, UPGRADE_PER_LUCK * Math.max(0.0, luck));
	}

	/** 보정 중이면 확률적으로 한 번 더 굴려 높은 값을 쓴다(바닐라 범위 유지). */
	public static int bestOf(int first, IntSupplier reroll, RandomSource random) {
		double luck = LUCK.get();
		if (luck <= 0 || random.nextDouble() >= upgradeChance(luck)) {
			return first;
		}
		return Math.max(first, reroll.getAsInt());
	}

	public static float bestOf(float first, DoubleSupplier reroll, RandomSource random) {
		double luck = LUCK.get();
		if (luck <= 0 || random.nextDouble() >= upgradeChance(luck)) {
			return first;
		}
		return Math.max(first, (float) reroll.getAsDouble());
	}

	/** fill 직후(보정이 켜진 상태에서) 추가로 굴려 빈 칸에 넣는다. 제외 아이템은 추가분에 넣지 않는다. */
	public static void addExtraRolls(LootTable table, Container container, LootParams params, double luck) {
		RandomSource random = params.getLevel().getRandom();
		int rolls = extraRolls(luck, random);
		if (rolls <= 0) {
			return;
		}
		List<Integer> empty = new ArrayList<>();
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (container.getItem(slot).isEmpty()) {
				empty.add(slot);
			}
		}
		net.minecraft.util.Util.shuffle(empty, random);
		int added = 0;
		int lost = 0;
		for (int i = 0; i < rolls; i++) {
			for (ItemStack stack : table.getRandomItems(params, random)) {
				if (stack.is(EXCLUDED)) {
					continue;
				}
				if (empty.isEmpty()) {
					lost++;
				} else {
					container.setItem(empty.removeLast(), stack);
					added++;
				}
			}
		}
		container.setChanged();
		Mayhem.LOGGER.debug("Chest loot luck {}: {} extra rolls, {} stacks added, {} skipped (no space)",
				luck, rolls, added, lost);
	}
}
