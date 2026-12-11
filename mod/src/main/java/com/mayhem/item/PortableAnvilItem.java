package com.mayhem.item;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * 휴대용 모루(강화 선물상자): 사용하면 어디서나 모루 화면을 연다. 블록이 없으므로({@code ContainerLevelAccess.NULL})
 * 사용해도 부서지지 않고 거리 제한도 없다. 비용·할인은 일반 모루와 같다.
 */
public class PortableAnvilItem extends Item {
	public PortableAnvilItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide()) {
			player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new AnvilMenu(id, inventory),
					Component.translatable("container.repair")));
		}
		return InteractionResult.SUCCESS;
	}
}
