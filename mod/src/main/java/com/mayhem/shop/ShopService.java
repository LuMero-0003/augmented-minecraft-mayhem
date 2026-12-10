package com.mayhem.shop;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.game.GamePhase;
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
		if (GameState.get(server).phase() != GamePhase.RUNNING) {
			return AugmentService.Result.NOT_RUNNING;
		}
		Optional<ShopEntry> entry = get(server, id);
		if (entry.isEmpty()) {
			return AugmentService.Result.UNKNOWN_ITEM;
		}
		ShopEntry.Reward reward = entry.get().reward();
		Optional<Item> item = reward.type() == ShopEntry.Type.ITEM ? itemOf(reward) : Optional.empty();
		if (reward.type() == ShopEntry.Type.ITEM && item.isEmpty()) {
			Mayhem.LOGGER.warn("Shop entry {} has an unknown item {}", id, reward.item());
			return AugmentService.Result.UNKNOWN_ITEM;
		}
		if (reward.type() == ShopEntry.Type.TOKEN
				&& AugmentService.data(player).tokens() + reward.amount() > AugmentService.MAX_TOKENS) {
			return AugmentService.Result.TOKEN_CAP;
		}
		int price = price(player, entry.get().cost());
		if (!AugmentService.spendFragments(player, price)) {
			return AugmentService.Result.NOT_ENOUGH_FRAGMENTS;
		}
		switch (reward.type()) {
			case TOKEN -> AugmentService.grantTokens(player, reward.amount());
			case XP -> AugmentService.addXp(player, reward.amount());
			case REROLL -> AugmentService.addRerolls(player, reward.amount());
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

	/** 속성 mayhem:shop_discount(0~0.9)를 적용한 가격. 반올림, 최소 1. */
	public static int price(ServerPlayer player, int cost) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance discount = player.getAttribute(DISCOUNT);
		double d = discount == null ? 0 : discount.getValue();
		return Math.max(1, (int) Math.round(cost * (1 - d)));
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
			case ITEM -> Component.translatable("mayhem.shop.reward.item", itemOf(reward)
					.map(item -> (Component) Component.translatable(item.getDescriptionId()))
					.orElse(Component.literal(String.valueOf(reward.item().orElse(null)))), reward.amount());
		};
	}

	public static ShopStatePayload view(ServerPlayer player, boolean open) {
		MinecraftServer server = player.level().getServer();
		List<ShopStatePayload.Entry> list = entries(server).stream().map(holder -> {
			Identifier id = holder.key().identifier();
			return new ShopStatePayload.Entry(id, price(player, holder.value().cost()),
					Component.translatable("shop." + id.getNamespace() + "." + id.getPath()),
					describe(holder.value().reward()), holder.value().reward().type(),
					holder.value().reward().type() != ShopEntry.Type.ITEM ? ItemStack.EMPTY
							: itemOf(holder.value().reward()).map(ItemStack::new).orElse(ItemStack.EMPTY));
		}).toList();
		return new ShopStatePayload(open, GameState.get(server).phase() == GamePhase.RUNNING,
				AugmentService.data(player).fragments(), list);
	}
}
