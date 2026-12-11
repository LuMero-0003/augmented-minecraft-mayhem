package com.mayhem.forge;

import com.mayhem.item.ModItems;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** 간이 대장간: 웅크리고 사용 → 기능 변경, 사용 → 그 기능 화면(PortableForge). */
public class PortableForgeItem extends Item {
	public PortableForgeItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		PortableForge.Mode mode = PortableForge.Mode.of(stack.getOrDefault(ModItems.FORGE_MODE, 0));
		if (player.isShiftKeyDown()) {
			PortableForge.Mode next = mode.next();
			stack.set(ModItems.FORGE_MODE, next.ordinal());
			if (player instanceof ServerPlayer serverPlayer) {
				serverPlayer.sendSystemMessage(Component.translatable("mayhem.forge.mode", next.title()), true);
			}
			if (level.isClientSide()) {
				// 서버에서 부르면 본인을 뺀 주변 모두에게 들린다: 누른 사람에게만
				player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.4F, 1.2F);
			}
			return InteractionResult.SUCCESS;
		}
		if (player instanceof ServerPlayer serverPlayer) {
			PortableForge.open(serverPlayer, mode);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
			Consumer<Component> tooltip, TooltipFlag flag) {
		PortableForge.Mode mode = PortableForge.Mode.of(stack.getOrDefault(ModItems.FORGE_MODE, 0));
		tooltip.accept(Component.translatable("mayhem.forge.mode", mode.title()).withStyle(ChatFormatting.GRAY));
		tooltip.accept(Component.translatable("mayhem.forge.hint").withStyle(ChatFormatting.DARK_GRAY));
	}

}
