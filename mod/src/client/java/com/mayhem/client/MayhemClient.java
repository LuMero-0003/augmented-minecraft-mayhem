package com.mayhem.client;

import com.mayhem.Mayhem;
import com.mayhem.client.fx.VisualCueManager;
import com.mayhem.network.AdminStatePayload;
import com.mayhem.network.BattleRoyaleStatePayload;
import com.mayhem.network.ClearProgressPayload;
import com.mayhem.network.ShopStatePayload;
import com.mayhem.network.AugmentRosterPayload;
import com.mayhem.network.AugmentStatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

/** 클라이언트 전용 엔트리포인트. GUI·렌더링·PostEffect·키 입력은 이 소스셋에만 둔다. */
public class MayhemClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Mayhem.LOGGER.info("[{}] client init", Mayhem.MOD_ID);
		ClientSettings.load();
		AugmentKeys.init();
		ClientPlayNetworking.registerGlobalReceiver(AugmentStatePayload.TYPE,
				(payload, context) -> ClientAugmentState.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(AugmentRosterPayload.TYPE,
				(payload, context) -> ClientAugmentState.applyRoster(payload));
		ClientPlayNetworking.registerGlobalReceiver(AdminStatePayload.TYPE,
				(payload, context) -> ClientAdminState.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(ClearProgressPayload.TYPE,
				(payload, context) -> ClearHud.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(ShopStatePayload.TYPE,
				(payload, context) -> ClientShopState.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.mayhem.network.ActiveStatePayload.TYPE,
				(payload, context) -> ClientSkillState.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.mayhem.network.VisualCuePayload.TYPE,
				(payload, context) -> VisualCueManager.play(payload.cue(), payload.ticks()));
		ClientPlayNetworking.registerGlobalReceiver(com.mayhem.network.GameResultPayload.TYPE,
				(payload, context) -> ClientGameResult.receive(context.client(), payload));
		ClientPlayNetworking.registerGlobalReceiver(BattleRoyaleStatePayload.TYPE,
				(payload, context) -> BattleRoyaleHud.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(com.mayhem.network.LootSensePayload.TYPE,
				(payload, context) -> LootSenseClient.apply(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientAugmentState.reset();
			ClearHud.reset();
			BattleRoyaleHud.reset();
			ClientSkillState.reset();
			VisualCueManager.stop();
			ClientGameResult.reset();
			LootSenseClient.reset();
		});
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			AugmentKeys.tick(client);
			VisualCueManager.tick();
			ClientSkillState.tick();
			ClientGameResult.tick(client);
			com.mayhem.client.mobility.AirJumpClient.tick(client);
			LootSenseClient.tick(client);
		});
		HudElementRegistry.addLast(Mayhem.id("augment_hint"), new AugmentHud());
		HudElementRegistry.addLast(Mayhem.id("clear_objectives"), new ClearHud());
		HudElementRegistry.addLast(Mayhem.id("battle_royale"), new BattleRoyaleHud());
		HudElementRegistry.addLast(Mayhem.id("active_bar"), new ActiveBarHud());
	}
}
