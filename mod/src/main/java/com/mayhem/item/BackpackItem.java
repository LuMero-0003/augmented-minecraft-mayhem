package com.mayhem.item;

import com.mayhem.Mayhem;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 짐꾼의 배낭: 사용하면 27칸 창고 화면. 내용은 아이템이 아니라 플레이어 첨부 {@code mayhem:backpack}에 저장되어
 * 사망해도 유지된다(배낭 자체는 귀속). 새 게임 시작 시 비운다(PlayerReset). 배낭은 귀속이라 배낭 안에 넣을 수 없다.
 */
public class BackpackItem extends Item {
	public static final int SIZE = 27;
	public static final AttachmentType<List<ItemStack>> ATTACHMENT = AttachmentRegistry.<List<ItemStack>>builder()
			.persistent(ItemStack.OPTIONAL_CODEC.listOf()).copyOnDeath()
			.buildAndRegister(Mayhem.id("backpack"));

	public BackpackItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer serverPlayer) {
			open(serverPlayer);
		}
		return InteractionResult.SUCCESS;
	}

	public static void open(ServerPlayer player) {
		SimpleContainer container = new SimpleContainer(SIZE) {
			@Override
			public void setChanged() {
				super.setChanged();
				player.setAttached(ATTACHMENT, List.copyOf(getItems().stream().map(ItemStack::copy).toList()));
			}
		};
		List<ItemStack> stored = player.getAttached(ATTACHMENT);
		if (stored != null) {
			for (int i = 0; i < Math.min(SIZE, stored.size()); i++) {
				container.setItem(i, stored.get(i).copy());
			}
		}
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory, container),
				Component.translatable("item.mayhem.backpack")));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER,
				SoundSource.PLAYERS, 0.6F, 1.1F);
	}

	public static void clear(ServerPlayer player) {
		player.removeAttached(ATTACHMENT);
	}

}
