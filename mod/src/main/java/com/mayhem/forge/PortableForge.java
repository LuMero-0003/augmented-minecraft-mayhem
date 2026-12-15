package com.mayhem.forge;

import com.mayhem.Mayhem;
import com.mayhem.ServerMemory;
import com.mayhem.gear.Blacksmith;
import com.mayhem.item.ModItems;
import com.mayhem.mixin.FurnaceInvoker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;

/**
 * 간이 대장간(증강 "간이 대장간"이 지급): 모루·대장장이 작업대·용광로 2개·상자를 아이템 하나로.
 * 상자·용광로 내용은 플레이어 첨부 {@code mayhem:portable_forge}(영구, 사망 시 유지)에 두고, 용광로는 접속 중인
 * 동안 서버 tick마다 바닐라 용광로 규칙(레시피·연료 연소 시간)으로 직접 굽는다. 블록이 없으므로 모루는 바닐라처럼
 * 부서지지 않는 대신 사용할 때 {@link #ANVIL_BREAK_CHANCE} 확률로 {@link #ANVIL_REPAIR_TICKS} 동안 못 쓰게 된다
 * (대장장이 3단계 anvil_protect면 손상 없음).
 */
public final class PortableForge {
	public static final float ANVIL_BREAK_CHANCE = 0.12F;
	public static final int ANVIL_REPAIR_TICKS = 6000;

	public enum Mode {
		ANVIL, SMITHING, FURNACE_1, FURNACE_2, CHEST;

		public static Mode of(int index) {
			return values()[Math.floorMod(index, values().length)];
		}

		public Mode next() {
			return of(ordinal() + 1);
		}

		public Mode previous() {
			return of(ordinal() - 1);
		}

		public Component title() {
			return Component.translatable("mayhem.forge.mode." + name().toLowerCase(java.util.Locale.ROOT));
		}
	}

	/** 용광로 1칸분 상태 */
	public static final class Furnace implements ContainerData {
		final SimpleContainer items = new SimpleContainer(3);
		int lit;
		int litTotal;
		int cook;
		int cookTotal;
		/** 지금 타는 연료의 굽기 속도 배율(26.4 연료 컴포넌트, 바닐라 화로와 같다) */
		float speed = 1F;

		static final Codec<Furnace> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(f -> f.items.getItems()),
				Codec.INT.optionalFieldOf("lit", 0).forGetter(f -> f.lit),
				Codec.INT.optionalFieldOf("lit_total", 0).forGetter(f -> f.litTotal),
				Codec.INT.optionalFieldOf("cook", 0).forGetter(f -> f.cook),
				Codec.INT.optionalFieldOf("cook_total", 0).forGetter(f -> f.cookTotal),
				Codec.FLOAT.optionalFieldOf("speed", 1F).forGetter(f -> f.speed)
		).apply(instance, (items, lit, litTotal, cook, cookTotal, speed) -> {
			Furnace furnace = new Furnace();
			fill(furnace.items, items);
			furnace.lit = lit;
			furnace.litTotal = litTotal;
			furnace.cook = cook;
			furnace.cookTotal = cookTotal;
			furnace.speed = speed;
			return furnace;
		}));

		@Override
		public int get(int index) {
			return switch (index) {
				case 0 -> lit;
				case 1 -> litTotal;
				case 2 -> cook;
				case 3 -> cookTotal;
				default -> 0;
			};
		}

		@Override
		public void set(int index, int value) {
			switch (index) {
				case 0 -> lit = value;
				case 1 -> litTotal = value;
				case 2 -> cook = value;
				case 3 -> cookTotal = value;
				default -> {
				}
			}
		}

		@Override
		public int getCount() {
			return 4;
		}

		public SimpleContainer items() {
			return items;
		}
	}

	/** 플레이어별 간이 대장간 저장 내용(가변 객체, 저장 시 인코딩) */
	public static final class Data {
		final SimpleContainer chest = new SimpleContainer(27);
		final Furnace[] furnaces = {new Furnace(), new Furnace()};
		long anvilBrokenUntil;

		static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("chest", List.of()).forGetter(d -> d.chest.getItems()),
				Furnace.CODEC.listOf().optionalFieldOf("furnaces", List.of()).forGetter(d -> List.of(d.furnaces)),
				Codec.LONG.optionalFieldOf("anvil_broken_until", 0L).forGetter(d -> d.anvilBrokenUntil)
		).apply(instance, (chest, furnaces, broken) -> {
			Data data = new Data();
			fill(data.chest, chest);
			for (int i = 0; i < Math.min(2, furnaces.size()); i++) {
				data.furnaces[i] = furnaces.get(i);
			}
			data.anvilBrokenUntil = broken;
			return data;
		}));

		public Furnace furnace(int index) {
			return furnaces[index];
		}

		public SimpleContainer chest() {
			return chest;
		}
	}

	public static final AttachmentType<Data> ATTACHMENT = AttachmentRegistry.<Data>builder()
			.persistent(Data.CODEC).copyOnDeath().initializer(Data::new)
			.buildAndRegister(Mayhem.id("portable_forge"));

	/** 지금 열린 간이 대장간 모루 화면(손상 판정용) */
	private static final Map<AbstractContainerMenu, Boolean> FORGE_ANVILS = Collections.synchronizedMap(new WeakHashMap<>());
	/** 지금 열린 간이 대장간 화면 전부(휠 전환 검증용) */
	private static final Map<AbstractContainerMenu, Boolean> FORGE_MENUS = Collections.synchronizedMap(new WeakHashMap<>());
	/** 휠 전환 최소 간격(tick) */
	private static final int SWITCH_COOLDOWN = 4;
	private static final Map<java.util.UUID, Long> LAST_SWITCH = ServerMemory.map();
	private static BlastFurnaceBlockEntity fuelProbe;

	private PortableForge() {
	}

	private static void fill(SimpleContainer container, List<ItemStack> items) {
		for (int i = 0; i < Math.min(container.getContainerSize(), items.size()); i++) {
			container.setItem(i, items.get(i).copy());
		}
	}

	public static void register() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay()
				.register(com.mayhem.network.ForgeSwitchPayload.TYPE, com.mayhem.network.ForgeSwitchPayload.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(
				com.mayhem.network.ForgeSwitchPayload.TYPE, (payload, context) -> {
					if (!switchMode(context.player(), payload.next())) {
						Mayhem.LOGGER.debug("Rejected forge switch from {}", context.player().getPlainTextName());
					}
				});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> LAST_SWITCH.remove(handler.player.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Data data = player.getAttached(ATTACHMENT);
				if (data != null) {
					for (Furnace furnace : data.furnaces) {
						tick(player, furnace);
					}
				}
			}
		});
	}

	public static Data data(ServerPlayer player) {
		return player.getAttachedOrCreate(ATTACHMENT);
	}

	/** 휠 전환: 간이 대장간 화면이 열려 있을 때만, 그 아이템의 기능을 앞뒤로 바꿔 연다. @return 처리했으면 true */
	public static boolean switchMode(ServerPlayer player, boolean next) {
		if (!FORGE_MENUS.containsKey(player.containerMenu)) {
			return false;
		}
		long now = player.level().getGameTime();
		Long last = LAST_SWITCH.get(player.getUUID());
		if (last != null && now - last < SWITCH_COOLDOWN && now >= last) {
			return false;
		}
		ItemStack stack = forgeStack(player);
		if (stack.isEmpty()) {
			return false;
		}
		LAST_SWITCH.put(player.getUUID(), now);
		Mode current = Mode.of(stack.getOrDefault(ModItems.FORGE_MODE, 0));
		Mode mode = next ? current.next() : current.previous();
		stack.set(ModItems.FORGE_MODE, mode.ordinal());
		open(player, mode);
		return true;
	}

	/** 손(주·보조)에 든 간이 대장간, 없으면 인벤토리의 첫 번째 것 */
	private static ItemStack forgeStack(ServerPlayer player) {
		for (ItemStack stack : List.of(player.getMainHandItem(), player.getOffhandItem())) {
			if (stack.is(ModItems.PORTABLE_FORGE)) {
				return stack;
			}
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(ModItems.PORTABLE_FORGE)) {
				return inventory.getItem(i);
			}
		}
		return ItemStack.EMPTY;
	}

	private static AbstractContainerMenu track(AbstractContainerMenu menu) {
		FORGE_MENUS.put(menu, Boolean.TRUE);
		return menu;
	}

	public static void open(ServerPlayer player, Mode mode) {
		Data data = data(player);
		switch (mode) {
			case ANVIL -> {
				long now = player.level().getGameTime();
				if (data.anvilBrokenUntil > now) {
					player.sendSystemMessage(Component.translatable("mayhem.forge.anvil_broken",
							(data.anvilBrokenUntil - now + 19) / 20), true);
					return;
				}
				player.openMenu(new SimpleMenuProvider((id, inventory, p) -> {
					AnvilMenu menu = new AnvilMenu(id, inventory);
					FORGE_ANVILS.put(menu, Boolean.TRUE);
					return track(menu);
				}, mode.title()));
			}
			case SMITHING -> player.openMenu(new SimpleMenuProvider((id, inventory, p) -> track(new SmithingMenu(id, inventory)),
					mode.title()));
			case FURNACE_1, FURNACE_2 -> {
				Furnace furnace = data.furnaces[mode == Mode.FURNACE_1 ? 0 : 1];
				player.openMenu(new SimpleMenuProvider(
						(id, inventory, p) -> track(new BlastFurnaceMenu(id, inventory, furnace.items, furnace)), mode.title()));
			}
			case CHEST -> player.openMenu(new SimpleMenuProvider(
					(id, inventory, p) -> track(ChestMenu.threeRows(id, inventory, data.chest)), mode.title()));
		}
	}

	/** 모루 결과를 가져간 뒤(AnvilMenuMixin): 간이 대장간 모루면 확률로 손상. 손상됐으면 true */
	public static boolean afterAnvilUse(AbstractContainerMenu menu, ServerPlayer player) {
		if (!FORGE_ANVILS.containsKey(menu) || Blacksmith.protectsAnvil(player) || player.hasInfiniteMaterials()
				|| player.getRandom().nextFloat() >= ANVIL_BREAK_CHANCE) {
			return false;
		}
		data(player).anvilBrokenUntil = player.level().getGameTime() + ANVIL_REPAIR_TICKS;
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_DESTROY,
				SoundSource.PLAYERS, 0.8F, 1F);
		player.sendSystemMessage(Component.translatable("mayhem.forge.anvil_damaged", ANVIL_REPAIR_TICKS / 20), false);
		player.closeContainer();
		return true;
	}

	private static int burnDuration(ServerLevel level, ItemStack fuel) {
		return ((FurnaceInvoker) fuelProbe()).mayhem$burnDuration(level, fuel);
	}

	private static float speedMultiplier(ServerLevel level, ItemStack fuel) {
		return ((FurnaceInvoker) fuelProbe()).mayhem$speedMultiplier(level, fuel);
	}

	/** 연료 규칙 계산용 용광로(월드에 두지 않음) */
	private static BlastFurnaceBlockEntity fuelProbe() {
		if (fuelProbe == null) {
			fuelProbe = new BlastFurnaceBlockEntity(BlockPos.ZERO, Blocks.BLAST_FURNACE.defaultBlockState());
		}
		return fuelProbe;
	}

	/** 바닐라 용광로와 같은 규칙으로 1 tick 진행 */
	static void tick(ServerPlayer player, Furnace furnace) {
		ServerLevel level = player.level();
		boolean wasLit = furnace.lit > 0;
		if (wasLit) {
			furnace.lit--;
		}
		ItemStack input = furnace.items.getItem(0);
		ItemStack fuel = furnace.items.getItem(1);
		Optional<ItemStack> result = Optional.empty();
		int cookTime = 200;
		float xp = 0;
		if (!input.isEmpty() && !(Blacksmith.isSteelInput(input) && !Blacksmith.canSmeltSteel(player, fuel))) {
			SingleRecipeInput recipeInput = new SingleRecipeInput(input);
			var holder = level.recipeAccess().getRecipeFor(RecipeType.BLASTING, recipeInput, level);
			if (holder.isPresent()) {
				result = Optional.of(holder.get().value().assemble(recipeInput));
				cookTime = holder.get().value().cookingTime();
				if (furnace.speed > 0) {
					cookTime = (int) Math.ceil(cookTime / furnace.speed);
				}
				xp = holder.get().value().experience();
			}
		}
		ItemStack output = furnace.items.getItem(2);
		boolean canBurn = result.isPresent() && !result.get().isEmpty() && (output.isEmpty()
				|| ItemStack.isSameItemSameComponents(output, result.get())
				&& output.getCount() + result.get().getCount() <= output.getMaxStackSize());
		if (furnace.lit <= 0 && canBurn && !fuel.isEmpty()) {
			int duration = burnDuration(level, fuel);
			if (duration > 0) {
				furnace.lit = furnace.litTotal = duration;
				furnace.speed = speedMultiplier(level, fuel);
				ItemStack remainder = fuel.getItem().getCraftingRemainder() == null ? ItemStack.EMPTY
						: fuel.getItem().getCraftingRemainder().create();
				fuel.shrink(1);
				if (fuel.isEmpty() && !remainder.isEmpty()) {
					furnace.items.setItem(1, remainder);
				}
			}
		}
		if (furnace.lit > 0 && canBurn) {
			furnace.cookTotal = cookTime;
			if (++furnace.cook >= cookTime) {
				furnace.cook = 0;
				if (output.isEmpty()) {
					furnace.items.setItem(2, result.get().copy());
				} else {
					output.grow(result.get().getCount());
				}
				input.shrink(1);
				int orbs = (int) Math.floor(xp) + (player.getRandom().nextFloat() < xp - Math.floor(xp) ? 1 : 0);
				if (orbs > 0) {
					ExperienceOrb.award(level, player.position(), orbs);
				}
			}
		} else if (furnace.lit <= 0 && furnace.cook > 0) {
			furnace.cook = Math.max(0, furnace.cook - 2);
		} else if (!canBurn) {
			furnace.cook = 0;
		}
	}

	public static void init() {
		ModItems.register();
	}
}
