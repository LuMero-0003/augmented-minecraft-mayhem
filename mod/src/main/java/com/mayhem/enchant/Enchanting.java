package com.mayhem.enchant;

import com.mayhem.Mayhem;
import com.mayhem.network.EnchantRevealPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

/**
 * 마법부여사 시너지·마법 해킹 증강(서버 전용 속성).
 * <ul>
 * <li>{@code mayhem:enchant_discount}: 마법 부여대 소모 레벨·청금석 -N(요구 레벨은 그대로), mixin/EnchantmentMenuMixin</li>
 * <li>{@code mayhem:anvil_discount}: 모루 비용 할인율 0~0.9(바닐라 "너무 비쌈" 판정 뒤에 적용), mixin/AnvilMenuMixin</li>
 * <li>{@code mayhem:enchant_optimal}: &gt;0이면 같은 칸·레벨에서 {@link #OPTIMAL_TRIES}번 굴려 가장 좋은 묶음,
 * 태그 {@code mayhem:situational}(상황 한정 인챈트)는 후보에서 뺀다</li>
 * <li>{@code mayhem:enchant_reveal}: &gt;0이면 칸마다 부여될 인챈트 전체를 S2C로 보내 툴팁에 표시</li>
 * </ul>
 */
public final class Enchanting {
	public static final int OPTIMAL_TRIES = 24;
	public static final TagKey<Enchantment> SITUATIONAL = TagKey.create(Registries.ENCHANTMENT, Mayhem.id("situational"));
	public static final Holder<Attribute> DISCOUNT = attribute("enchant_discount", 3);
	public static final Holder<Attribute> ANVIL_DISCOUNT = attribute("anvil_discount", 0.9);
	public static final Holder<Attribute> OPTIMAL = attribute("enchant_optimal", 1);
	public static final Holder<Attribute> REVEAL = attribute("enchant_reveal", 1);
	/** 경험치 페이백: 마법 부여·모루로 쓴 경험치의 이 비율만큼 경험치 구슬을 떨어뜨린다. */
	public static final Holder<Attribute> XP_PAYBACK = attribute("xp_payback", 1);

	private Enchanting() {
	}

	private static Holder<Attribute> attribute(String name, double max) {
		return Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, max));
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(EnchantRevealPayload.TYPE, EnchantRevealPayload.CODEC);
	}

	/**
	 * 레벨 before → after로 줄었으면 쓴 경험치(점수) × xp_payback만큼 경험치 구슬을 플레이어 자리에 떨군다.
	 * 레벨별 필요 경험치는 바닐라 {@code Player.getXpNeededForNextLevel}과 같은 식.
	 */
	public static void payback(Player player, int before, int after) {
		if (!(player instanceof ServerPlayer server) || after >= before) {
			return;
		}
		double ratio = value(player, XP_PAYBACK);
		if (ratio <= 0) {
			return;
		}
		int points = 0;
		for (int level = Math.max(0, after); level < before; level++) {
			points += xpForLevel(level);
		}
		int refund = (int) Math.floor(points * ratio);
		if (refund > 0) {
			net.minecraft.world.entity.ExperienceOrb.award(server.level(), server.position(), refund);
		}
	}

	/** 레벨 level에서 level+1로 가는 데 필요한 경험치. */
	public static int xpForLevel(int level) {
		return level >= 30 ? 112 + (level - 30) * 9 : level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
	}

	public static double value(Player player, Holder<Attribute> attribute) {
		if (!(player instanceof ServerPlayer)) {
			return 0;
		}
		AttributeInstance instance = player.getAttribute(attribute);
		return instance == null ? 0 : instance.getValue();
	}

	/** 소모 레벨·청금석(바닐라 = 칸 번호+1)에 할인을 적용한다. */
	public static int discountedCost(Player player, int cost) {
		return Math.max(0, cost - (int) Math.floor(value(player, DISCOUNT)));
	}

	public static int anvilCost(Player player, int cost) {
		double d = value(player, ANVIL_DISCOUNT);
		return d <= 0 || cost <= 0 ? cost : Math.max(1, (int) Math.round(cost * (1 - d)));
	}

	/**
	 * 최적 부여: 상황 한정 인챈트를 뺀 후보로 여러 번 굴려 점수(인챈트마다 1 + 레벨/최대 레벨)가 가장 높은 묶음.
	 * 같은 시드 난수를 차례로 쓰므로 미리보기(단서)와 실제 부여가 같다. 걸러서 후보가 없으면 바닐라 그대로.
	 */
	public static List<EnchantmentInstance> optimal(Supplier<List<EnchantmentInstance>> vanilla,
			java.util.function.Function<List<Holder<Enchantment>>, List<EnchantmentInstance>> roll,
			List<Holder<Enchantment>> pool) {
		List<Holder<Enchantment>> filtered = pool.stream().filter(h -> !h.is(SITUATIONAL)).toList();
		if (filtered.isEmpty()) {
			return vanilla.get();
		}
		List<EnchantmentInstance> best = List.of();
		double bestScore = -1;
		for (int i = 0; i < OPTIMAL_TRIES; i++) {
			List<EnchantmentInstance> rolled = roll.apply(filtered);
			double score = score(rolled);
			if (score > bestScore) {
				best = rolled;
				bestScore = score;
			}
		}
		return best;
	}

	public static double score(List<EnchantmentInstance> list) {
		return list.stream().mapToDouble(e -> 1 + (double) e.level() / Math.max(1, e.enchantment().value().getMaxLevel()))
				.sum();
	}

	/** 마법 해킹: 칸별 부여될 인챈트 전체(빈 칸은 빈 문구). */
	public static void reveal(ServerPlayer player, List<List<EnchantmentInstance>> slots) {
		if (value(player, REVEAL) <= 0 || !ServerPlayNetworking.canSend(player, EnchantRevealPayload.TYPE)) {
			return;
		}
		List<Component> lines = new ArrayList<>();
		for (List<EnchantmentInstance> slot : slots) {
			MutableComponent text = Component.empty();
			for (int i = 0; i < slot.size(); i++) {
				if (i > 0) {
					text.append("\n");
				}
				text.append(Enchantment.getFullname(slot.get(i).enchantment(), slot.get(i).level()).copy()
						.withStyle(ChatFormatting.LIGHT_PURPLE));
			}
			lines.add(text);
		}
		ServerPlayNetworking.send(player, new EnchantRevealPayload(lines));
	}
}
