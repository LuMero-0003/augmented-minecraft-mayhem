package com.mayhem.network;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.shop.ShopService;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** 상점 패킷 등록과 서버 처리. 실패는 액션바 메시지로 알리고 로그를 남긴다. */
public final class ShopNetworking {
	private ShopNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(ShopStatePayload.TYPE, ShopStatePayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ShopActionPayload.TYPE, ShopActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ShopActionPayload.TYPE,
				(payload, context) -> handle(context.player(), payload));
	}

	static void handle(ServerPlayer player, ShopActionPayload payload) {
		if (payload.action() == ShopActionPayload.Action.BUY) {
			AugmentService.Result result = ShopService.buy(player, payload.entry());
			if (result != AugmentService.Result.OK) {
				Mayhem.LOGGER.info("{} failed to buy {}: {}", player.getName().getString(), payload.entry(), result);
				player.sendSystemMessage(Component.translatable(result.translationKey()), true);
			}
		}
		if (ServerPlayNetworking.canSend(player, ShopStatePayload.TYPE)) {
			ServerPlayNetworking.send(player, ShopService.view(player, payload.action() == ShopActionPayload.Action.OPEN));
		}
	}
}
