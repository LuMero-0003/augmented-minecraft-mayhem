package com.mayhem.item;

import com.mayhem.Mayhem;
import com.mayhem.augment.ItemGrants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.ShelfBlock;

/**
 * 귀속 아이템(컴포넌트 {@code mayhem:bound}, 증강·시너지로 받은 바닐라에서 구할 수 없는 물건):
 * 버리기(Q·창 밖으로 끌기·던지기 칸), 플레이어 인벤토리가 아닌 칸(상자·엔더 상자·제작 칸·작업대 등)에 넣기,
 * 번들·액자·갑옷 거치대·알레이·장식 단지·선반에 넣기를 막는다. 사망 시 떨어뜨리지 않고 부활할 때 돌려준다.
 */
public final class BoundItems {
	/** 사망부터 부활까지 맡아 두는 귀속 아이템 */
	public static final AttachmentType<List<ItemStack>> STASH = AttachmentRegistry.<List<ItemStack>>builder()
			.persistent(ItemStack.CODEC.listOf()).copyOnDeath().initializer(List::of)
			.buildAndRegister(Mayhem.id("bound_stash"));

	private BoundItems() {
	}

	public static boolean isBound(ItemStack stack) {
		return !stack.isEmpty() && stack.has(ModItems.BOUND);
	}

	public static void register() {
		ServerPlayerEvents.AFTER_RESPAWN.register(com.mayhem.Mayhem.AFTER_COPY, (oldPlayer, newPlayer, alive) -> restore(newPlayer));
		ServerPlayerEvents.JOIN.register(BoundItems::restore);
		// 저장보다 먼저: 커서에 든 채 나가면 바닐라가 바닥에 떨어뜨린다
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stashCarried(handler.player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> server.getPlayerList().getPlayers().forEach(BoundItems::stashCarried));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
				isBound(player.getItemInHand(hand))
						&& (entity instanceof ItemFrame || entity instanceof ArmorStand || entity instanceof Allay)
						? deny(player) : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			var block = level.getBlockState(hit.getBlockPos()).getBlock();
			return isBound(player.getItemInHand(hand)) && (block instanceof DecoratedPotBlock || block instanceof ShelfBlock)
					? deny(player) : InteractionResult.PASS;
		});
	}

	private static InteractionResult deny(Player player) {
		notify(player);
		return InteractionResult.FAIL;
	}

	public static void notify(Player player) {
		if (player instanceof ServerPlayer serverPlayer) {
			serverPlayer.sendSystemMessage(Component.translatable("mayhem.item.bound_blocked"), true);
		}
	}

	/**
	 * 컨테이너 클릭(양쪽 사이드 같은 판정이라 어긋나지 않는다)이 귀속 아이템을 플레이어 인벤토리 밖으로 보내면 true.
	 */
	public static boolean blocksClick(AbstractContainerMenu menu, int slotId, int button, ContainerInput input, Player player) {
		Slot slot = slotId >= 0 && slotId < menu.slots.size() ? menu.slots.get(slotId) : null;
		boolean outside = slot != null && !(slot.container instanceof Inventory);
		boolean blocked = switch (input) {
			case PICKUP, QUICK_CRAFT -> isBound(menu.getCarried()) && (slotId == AbstractContainerMenu.SLOT_CLICKED_OUTSIDE || outside);
			case QUICK_MOVE -> slot != null && !outside && isBound(slot.getItem()) && !(menu instanceof InventoryMenu);
			case SWAP -> outside && (button == 40 ? isBound(player.getOffhandItem())
					: button >= 0 && button < 9 && isBound(player.getInventory().getItem(button)));
			case THROW -> slot != null && isBound(slot.getItem());
			default -> false;
		};
		if (blocked) {
			notify(player);
		}
		return blocked;
	}

	/** 사망 직전(장비 떨어뜨리기 전): 귀속 아이템을 인벤토리에서 빼서 보관함에 둔다. */
	public static void stashOnDeath(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(STASH, List.of()));
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (isBound(stack)) {
				kept.add(stack.copy());
				inventory.setItem(i, ItemStack.EMPTY);
			}
		}
		ItemStack carried = player.containerMenu.getCarried();
		if (isBound(carried)) {
			kept.add(carried.copy());
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
		if (!kept.isEmpty()) {
			player.setAttached(STASH, List.copyOf(kept));
		}
	}

	private static void stashCarried(ServerPlayer player) {
		ItemStack carried = player.containerMenu.getCarried();
		if (isBound(carried)) {
			List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(STASH, List.of()));
			kept.add(carried.copy());
			player.setAttached(STASH, List.copyOf(kept));
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	/** 살아 있으면 보관함의 귀속 아이템을 돌려준다(가득 차면 지급 대기열). */
	public static void restore(ServerPlayer player) {
		List<ItemStack> kept = player.getAttachedOrElse(STASH, List.of());
		if (kept.isEmpty() || !player.isAlive()) {
			return;
		}
		player.removeAttached(STASH);
		kept.forEach(stack -> ItemGrants.give(player, stack.copy()));
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(STASH);
	}
}
