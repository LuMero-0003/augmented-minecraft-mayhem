package com.mayhem.client;

import com.mayhem.Mayhem;
import com.mayhem.client.screen.AugmentScreen;
import com.mayhem.client.screen.AugmentStatusScreen;
import com.mayhem.network.AugmentActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class AugmentKeys {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Mayhem.id("main"));
	public static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mayhem.augment", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, CATEGORY));

	public static final KeyMapping STATUS = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mayhem.status", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, CATEGORY));

	/** 관리자 메뉴. 권한이 없으면 서버가 응답하지 않는다. */
	public static final KeyMapping ADMIN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mayhem.admin", InputConstants.Type.KEYBOARD, InputConstants.KEY_M, CATEGORY));

	/** 증강 조각 상점. */
	public static final KeyMapping SHOP = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mayhem.shop", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, CATEGORY));

	/** 액티브 보관함(슬롯 교체). */
	public static final KeyMapping LOADOUT = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mayhem.loadout", InputConstants.Type.KEYBOARD, InputConstants.KEY_K, CATEGORY));

	/** 액티브 증강 슬롯 1~3. 바닐라 기본 키(크리에이티브 단축바 저장 C·불러오기 X 등)와 겹치지 않게 R·V·Z. */
	public static final KeyMapping[] ACTIVE = {
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayhem.active_1", InputConstants.Type.KEYBOARD,
					InputConstants.KEY_R, CATEGORY)),
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayhem.active_2", InputConstants.Type.KEYBOARD,
					InputConstants.KEY_V, CATEGORY)),
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayhem.active_3", InputConstants.Type.KEYBOARD,
					InputConstants.KEY_Z, CATEGORY)),
			// 4번째 칸: 무한의 건틀릿이 있을 때만 서버가 칸을 보낸다(2026-12-14)
			KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mayhem.active_4", InputConstants.Type.KEYBOARD,
					InputConstants.KEY_Y, CATEGORY))};

	private AugmentKeys() {
	}

	public static void init() {
	}

	/** 후보가 있으면 바로 화면을 열고, 없으면 서버에 새 후보를 요청한 뒤 응답이 오면 연다. */
	public static void tick(Minecraft minecraft) {
		for (int i = 0; i < ACTIVE.length; i++) {
			while (ACTIVE[i].consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null) {
					ClientSkillState.use(i);
				}
			}
		}
		while (ADMIN.consumeClick()) {
			if (minecraft.player != null && minecraft.gui.screen() == null) {
				ClientAdminState.requestOpen();
			}
		}
		while (SHOP.consumeClick()) {
			if (minecraft.player != null && minecraft.gui.screen() == null) {
				ClientShopState.requestOpen();
			}
		}
		while (LOADOUT.consumeClick()) {
			if (minecraft.player != null && minecraft.gui.screen() == null) {
				minecraft.gui.setScreen(new com.mayhem.client.screen.ActiveLoadoutScreen());
			}
		}
		while (STATUS.consumeClick()) {
			if (minecraft.player != null && minecraft.gui.screen() == null) {
				minecraft.gui.setScreen(new AugmentStatusScreen());
			}
		}
		while (OPEN.consumeClick()) {
			if (minecraft.player == null || minecraft.gui.screen() != null) {
				continue;
			}
			if (ClientAugmentState.offer().isPresent()) {
				minecraft.gui.setScreen(new AugmentScreen());
			} else if (com.mayhem.client.screen.ClientGraveyard.picks() > 0) {
				minecraft.gui.setScreen(new com.mayhem.client.screen.GraveyardScreen());
			} else if (ClientAugmentState.totalTokens() > 0) {
				ClientAugmentState.requestOpen();
				ClientPlayNetworking.send(new AugmentActionPayload(AugmentActionPayload.Action.OPEN, 0));
			} else {
				minecraft.player.sendOverlayMessage(Component.translatable("mayhem.augment.result.no_tokens"));
			}
		}
	}
}
