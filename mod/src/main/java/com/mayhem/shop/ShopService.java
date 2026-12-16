package com.mayhem.shop;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.game.GameState;
import com.mayhem.network.ShopStatePayload;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.registry.DynamicRegistries;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 상점 품목 레지스트리와 구매 처리(서버 전용). 가격·재고 판정은 모두 서버에서 한다. */
public final class ShopService {
	/** 상점 할인율(상인 시너지). 0~0.9, 서버 전용. */
	public static final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> DISCOUNT =
			net.minecraft.core.Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id("shop_discount"),
					new net.minecraft.world.entity.ai.attributes.RangedAttribute("attribute.name.mayhem.shop_discount", 0.0, 0.0, 0.9));

	/** 판매 품목 조건 속성(대농장주: 건초 더미, 포션 상인: 물약) */
	public static final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> SELL_HAY = sellAttribute("sell_hay");
	public static final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> SELL_POTIONS = sellAttribute("sell_potions");

	private static net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> sellAttribute(String name) {
		return net.minecraft.core.Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Mayhem.id(name),
				new net.minecraft.world.entity.ai.attributes.RangedAttribute("attribute.name.mayhem." + name, 0.0, 0.0, 1.0));
	}

	public static final ResourceKey<Registry<ShopEntry>> KEY = ResourceKey.createRegistryKey(Mayhem.id("shop"));

	private ShopService() {
	}

	public static void register() {
		DynamicRegistries.registerReloadable(KEY, ShopEntry.CODEC);
	}

	public static HolderLookup.RegistryLookup<ShopEntry> lookup(MinecraftServer server) {
		return server.reloadableRegistries().lookup().lookupOrThrow(KEY);
	}

	public static Optional<ShopEntry> get(MinecraftServer server, Identifier id) {
		return lookup(server).get(ResourceKey.create(KEY, id)).map(Holder::value);
	}

	/** 정렬된 품목 목록. */
	public static List<Holder.Reference<ShopEntry>> entries(MinecraftServer server) {
		return lookup(server).listElements()
				.sorted(Comparator.<Holder.Reference<ShopEntry>>comparingInt(h -> h.value().sort())
						.thenComparing(h -> h.key().identifier().toString()))
				.toList();
	}

	/** 게임 진행 중에만 구매 가능. 조각이 모자라거나 품목이 없으면 아무것도 바꾸지 않는다. */
	public static AugmentService.Result buy(ServerPlayer player, Identifier id) {
		MinecraftServer server = player.level().getServer();
		if (!GameState.get(server).isPlaying()) {
			return AugmentService.Result.NOT_RUNNING;
		}
		Optional<ShopEntry> entry = get(server, id);
		if (entry.isEmpty()) {
			return AugmentService.Result.UNKNOWN_ITEM;
		}
		if (entry.get().sell().isPresent()) {
			return sell(player, id, entry.get());
		}
		ShopEntry.Reward reward = entry.get().reward();
		Optional<Item> item = reward.type() == ShopEntry.Type.ITEM ? itemOf(reward) : Optional.empty();
		if (reward.type() == ShopEntry.Type.ITEM && item.isEmpty()) {
			Mayhem.LOGGER.warn("Shop entry {} has an unknown item {}", id, reward.item());
			return AugmentService.Result.UNKNOWN_ITEM;
		}
		if (soldOut(player, id, entry.get())) {
			return AugmentService.Result.SOLD_OUT;
		}
		if (reward.type() == ShopEntry.Type.GRAVEYARD && AugmentService.graveyardPool(player).isEmpty()) {
			return AugmentService.Result.EMPTY_GRAVEYARD;
		}
		int price = price(player, id, entry.get());
		double exact = exactPrice(player, listPrice(player, id, entry.get()));
		if (!AugmentService.spendFragments(player, price)) {
			return AugmentService.Result.NOT_ENOUGH_FRAGMENTS;
		}
		if (discounted(player)) {
			com.mayhem.augment.AugmentMarks.add(player, CREDIT, (int) Math.round((price - exact) * 1000));
		}
		if (entry.get().priceStep() > 0 || entry.get().limit() > 0) {
			com.mayhem.augment.AugmentMarks.add(player, "shop:" + id, 1);
		}
		switch (reward.type()) {
			case TOKEN -> AugmentService.grantTokens(player, reward.amount());
			case XP -> AugmentService.addXp(player, reward.amount());
			case REROLL -> AugmentService.addRerolls(player, reward.amount());
			case FRAGMENT -> AugmentService.addFragments(player, reward.amount());
			case GRAVEYARD -> com.mayhem.augment.Graveyard.grant(player);
			case ITEM -> {
				ItemStack stack = new ItemStack(item.get(), reward.amount());
				if (!player.getInventory().add(stack) && !stack.isEmpty()) {
					player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
			}
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS,
				0.5F, 1.2F);
		Mayhem.LOGGER.info("{} bought {} for {} fragments", player.getName().getString(), id, price);
		return AugmentService.Result.OK;
	}

	/** 판매: 조건 속성·수량을 확인하고 아이템을 내고 보상을 받는다. */
	private static AugmentService.Result sell(ServerPlayer player, Identifier id, ShopEntry entry) {
		ShopEntry.Sell sell = entry.sell().get();
		if (!canSee(player, entry)) {
			return AugmentService.Result.UNKNOWN_ITEM;
		}
		var inventory = player.getInventory();
		int have = 0;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (matches(sell, inventory.getItem(i))) {
				have += inventory.getItem(i).getCount();
			}
		}
		if (have < sell.count()) {
			return AugmentService.Result.NOT_ENOUGH_ITEMS;
		}
		int left = sell.count();
		for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
			ItemStack stack = inventory.getItem(i);
			if (matches(sell, stack)) {
				int take = Math.min(left, stack.getCount());
				stack.shrink(take);
				left -= take;
			}
		}
		ShopEntry.Reward reward = entry.reward();
		switch (reward.type()) {
			case FRAGMENT -> AugmentService.addFragments(player, reward.amount());
			case XP -> AugmentService.addXp(player, reward.amount());
			case TOKEN -> AugmentService.grantTokens(player, reward.amount());
			case REROLL -> AugmentService.addRerolls(player, reward.amount());
			case GRAVEYARD -> com.mayhem.augment.Graveyard.grant(player);
			case ITEM -> itemOf(reward).ifPresent(item -> {
				ItemStack stack = new ItemStack(item, reward.amount());
				if (!player.getInventory().add(stack) && !stack.isEmpty()) {
					player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
			});
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.5F, 1.2F);
		Mayhem.LOGGER.info("{} sold {} x{}", player.getName().getString(), id, sell.count());
		return AugmentService.Result.OK;
	}

	private static boolean matches(ShopEntry.Sell sell, ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (sell.potionGrade() > 0) {
			return stack.getItem() instanceof net.minecraft.world.item.PotionItem
					&& com.mayhem.alchemy.Alchemy.grade(stack) == sell.potionGrade();
		}
		return sell.item().flatMap(BuiltInRegistries.ITEM::getOptional).map(stack::is).orElse(false);
	}

	/** 판매 품목은 조건 속성이 있는 플레이어에게만 보인다. */
	public static boolean canSee(ServerPlayer player, ShopEntry entry) {
		if (entry.requires().isPresent() && !has(player, entry.requires().get())) {
			return false;
		}
		return entry.sell().isEmpty() || has(player, entry.sell().get().requires());
	}

	private static boolean has(ServerPlayer player, net.minecraft.resources.Identifier attributeId) {
		return BuiltInRegistries.ATTRIBUTE.get(attributeId)
				.map(attribute -> player.getAttributes().hasAttribute(attribute) && player.getAttributeValue(attribute) > 0)
				.orElse(false);
	}

	/** 속성 mayhem:shop_discount(0~0.9)를 적용한 가격. 반올림, 최소 1. */
	/** 오름 가격(price_step × 이번 게임 구매 수)을 더한 뒤 할인 */
	public static int price(ServerPlayer player, Identifier id, ShopEntry entry) {
		return price(player, listPrice(player, id, entry));
	}

	private static int listPrice(ServerPlayer player, Identifier id, ShopEntry entry) {
		return entry.cost() + entry.priceStep() * com.mayhem.augment.AugmentMarks.get(player, "shop:" + id, 0);
	}

	/** 할인된 값의 반올림으로 더 낸(+)·덜 낸(−) 조각(1000분의 1, 이번 게임). 다음 가격에서 정산해 싼 품목도 할인이 쌓인다 */
	private static final String CREDIT = "shop_credit";

	private static boolean discounted(ServerPlayer player) {
		return exactPrice(player, 1) < 1;
	}

	public static int price(ServerPlayer player, int cost) {
		double credit = discounted(player) ? com.mayhem.augment.AugmentMarks.get(player, CREDIT, 0) / 1000.0 : 0;
		return Math.max(1, (int) Math.round(exactPrice(player, cost) - credit));
	}

	private static double exactPrice(ServerPlayer player, int cost) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance discount = player.getAttribute(DISCOUNT);
		double d = discount == null ? 0 : discount.getValue();
		return cost * (1 - d) * com.mayhem.game.StartEffects.shopScale(player.level().getServer());
	}

	/** 게임당 구매 제한(limit)을 다 채웠는지 */
	public static boolean soldOut(ServerPlayer player, Identifier id, ShopEntry entry) {
		return entry.limit() > 0 && com.mayhem.augment.AugmentMarks.get(player, "shop:" + id, 0) >= entry.limit();
	}

	private static Optional<Item> itemOf(ShopEntry.Reward reward) {
		return reward.item().flatMap(BuiltInRegistries.ITEM::getOptional).filter(item -> item != Items.AIR);
	}

	/** 상점 표시용 보상 설명(서버에서 만든다). */
	public static Component describe(ShopEntry.Reward reward) {
		return switch (reward.type()) {
			case TOKEN -> Component.translatable("mayhem.shop.reward.token", reward.amount());
			case XP -> Component.translatable("mayhem.shop.reward.xp", reward.amount());
			case REROLL -> Component.translatable("mayhem.shop.reward.reroll", reward.amount());
			case FRAGMENT -> Component.translatable("mayhem.shop.reward.fragment", reward.amount());
			case GRAVEYARD -> Component.translatable("mayhem.shop.reward.graveyard");
			case ITEM -> Component.translatable("mayhem.shop.reward.item", itemOf(reward)
					.map(item -> (Component) Component.translatable(item.getDescriptionId()))
					.orElse(Component.literal(String.valueOf(reward.item().orElse(null)))), reward.amount());
		};
	}

	public static ShopStatePayload view(ServerPlayer player, boolean open) {
		MinecraftServer server = player.level().getServer();
		List<ShopStatePayload.Entry> list = entries(server).stream().filter(holder -> canSee(player, holder.value())
						&& !soldOut(player, holder.key().identifier(), holder.value()))
				.map(holder -> {
			Identifier id = holder.key().identifier();
			Optional<ShopEntry.Sell> sell = holder.value().sell();
			if (sell.isPresent()) {
				ItemStack icon = sell.get().potionGrade() > 0 ? new ItemStack(Items.POTION)
						: sell.get().item().flatMap(BuiltInRegistries.ITEM::getOptional).map(ItemStack::new).orElse(ItemStack.EMPTY);
				return new ShopStatePayload.Entry(id, 0,
						Component.translatable("shop." + id.getNamespace() + "." + id.getPath()),
						Component.translatable("mayhem.shop.sell_desc", sell.get().count(), describe(holder.value().reward())),
						ShopEntry.Type.FRAGMENT, icon);
			}
			return new ShopStatePayload.Entry(id, price(player, id, holder.value()),
					Component.translatable("shop." + id.getNamespace() + "." + id.getPath()),
					describe(holder.value().reward()), holder.value().reward().type(),
					holder.value().reward().type() != ShopEntry.Type.ITEM ? ItemStack.EMPTY
							: itemOf(holder.value().reward()).map(ItemStack::new).orElse(ItemStack.EMPTY));
		}).toList();
		return new ShopStatePayload(open, GameState.get(server).isPlaying(),
				AugmentService.data(player).fragments(), list);
	}
}
