package com.mayhem.client;

import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.ActiveStatePayload;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 액티브 증강 전용 단축바. 바닐라 단축바 오른쪽(공격 표시기 자리 바깥)에 놓인다. 액티브 증강이 없어도 빈 칸을 보여 주고,
 * 첫 칸 왼쪽에 작은 액티브 보관함 아이콘과 그 단축키를 둔다(2026-12-15). 왼쪽은 왼손 칸 때문에 작은 화면에서 잘린다.
 * 빈 칸(액티브 보관함에서 뺀 칸)은 흐리게 그린다. 슬롯 아래에 단축키. 이름은 마우스 없이 보는 HUD라 표시하지 않는다(현황 화면에서 확인). 쿨다운 중이면 위에서부터 어둡게 덮고 남은 초를 표시한다.
 */
public final class ActiveBarHud implements HudElement {
	private static final int SLOT = 22;
	private static final int PITCH = 26;
	/** 보관함 아이콘 칸(작게)과 첫 슬롯까지의 간격 */
	private static final int STORAGE = 14;
	private static final int STORAGE_PITCH = STORAGE + 5;
	/** 처음 그릴 때 만든다: 클라이언트 초기화 시점에는 아이템 컴포넌트가 아직 없어 ItemStack을 만들 수 없다 */
	private static ItemStack storageIcon;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		List<ActiveStatePayload.Slot> slots = ClientSkillState.slots();
		// 빈 목록 = 서버가 아직 상태를 보내지 않음
		if (slots.isEmpty() || minecraft.player == null || AugmentHud.hiddenByScreen(minecraft)
				|| minecraft.player.isSpectator()) {
			return;
		}
		Font font = minecraft.font;
		int left = left(minecraft, graphics.guiWidth());
		// 아래에 단축키 줄(10px)을 두고 칸을 올린다
		int y = graphics.guiHeight() - SLOT - 11;
		drawStorage(graphics, font, left - STORAGE_PITCH, y);
		for (int i = 0; i < slots.size(); i++) {
			int x = left + i * PITCH;
			drawSlot(graphics, font, slots.get(i), i, x, y);
		}
	}

	/** 첫 슬롯의 x. 단축바 오른쪽에 공격 표시기(6~24px)나 왼손 칸(7~29px, 주 손이 왼쪽일 때)이 있으면 비켜 선다. */
	private static int left(Minecraft minecraft, int guiWidth) {
		boolean occupied = minecraft.options.mainHand().get() == HumanoidArm.LEFT
				|| minecraft.options.attackIndicator().get() == AttackIndicatorStatus.HOTBAR;
		return guiWidth / 2 + 91 + (occupied ? 31 : 9) + STORAGE_PITCH;
	}

	/** 슬롯이 가장 많을 때(4칸)의 오른쪽 끝(미니맵이 비켜 설지 판단). */
	public static int maxRight(int guiWidth) {
		return left(Minecraft.getInstance(), guiWidth) + AugmentKeys.ACTIVE.length * PITCH;
	}

	/** 액티브 보관함 아이콘(작게, 슬롯과 아래를 맞춤) + 단축키 */
	private static void drawStorage(GuiGraphicsExtractor g, Font font, int x, int slotY) {
		int y = slotY + SLOT - STORAGE;
		g.fill(x, y, x + STORAGE, y + STORAGE, 0xB0101418);
		MayhemUi.bevel(g, x, y, STORAGE, STORAGE, MayhemUi.withAlpha(MayhemUi.GOLD, 0x80), 0x90000000);
		g.pose().pushMatrix();
		g.pose().translate(x + 1, y + 1);
		g.pose().scale(0.75F, 0.75F);
		if (storageIcon == null) {
			storageIcon = new ItemStack(Items.CHEST);
		}
		g.fakeItem(storageIcon, 0, 0);
		g.pose().popMatrix();
		drawKey(g, font, AugmentKeys.LOADOUT, x + STORAGE / 2, slotY + SLOT + 1, MayhemUi.GOLD);
	}

	private static void drawSlot(GuiGraphicsExtractor g, Font font, ActiveStatePayload.Slot slot, int index, int x, int y) {
		if (slot.isEmpty()) {
			g.fill(x, y, x + SLOT, y + SLOT, 0x70101418);
			MayhemUi.bevel(g, x, y, SLOT, SLOT, 0x40FFFFFF, 0x60000000);
			drawKey(g, font, AugmentKeys.ACTIVE[index], x + SLOT / 2, y + SLOT + 1, MayhemUi.TEXT_MUTED);
			return;
		}
		int remaining = ClientSkillState.remaining(index);
		boolean ready = remaining <= 0;
		int accent = ready ? MayhemUi.ACCENT : MayhemUi.TEXT_MUTED;

		// 칸
		g.fill(x, y, x + SLOT, y + SLOT, 0xD0101418);
		MayhemUi.bevel(g, x, y, SLOT, SLOT, MayhemUi.withAlpha(accent, 0xC0), 0xA0000000);
		if (!slot.icon().isEmpty()) {
			g.fakeItem(slot.icon(), x + 3, y + 3);
		} else {
			MayhemUi.icon(g, MayhemUi.ICON_TOKEN, x + 3, y + 3);
		}
		// 쿨다운 덮개 + 남은 초
		if (!ready && slot.cooldown() > 0) {
			float part = Math.clamp((float) remaining / slot.cooldown(), 0F, 1F);
			int cover = Math.round((SLOT - 2) * part);
			g.fill(x + 1, y + SLOT - 1 - cover, x + SLOT - 1, y + SLOT - 1, 0xB0000000);
			String seconds = remaining >= 200 ? String.valueOf((remaining + 19) / 20)
					: String.format("%.1f", remaining / 20F);
			g.centeredText(font, seconds, x + SLOT / 2 + 1, y + 7, MayhemUi.TEXT);
		}
		// 준비 완료 강조(짧게 밝은 테두리)
		int flash = ClientSkillState.readyFlash(index);
		if (flash > 0) {
			int alpha = flash * 0xFF / 12;
			g.outline(x - 1, y - 1, SLOT + 2, SLOT + 2, MayhemUi.withAlpha(0xFFFFFF, alpha));
		}

		drawKey(g, font, AugmentKeys.ACTIVE[index], x + SLOT / 2, y + SLOT + 1, MayhemUi.GOLD);
	}

	private static void drawKey(GuiGraphicsExtractor g, Font font, KeyMapping mapping, int centerX, int ky, int color) {
		// 단축키(아이콘 밑)
		String key = mapping.getTranslatedKeyMessage().getString();
		key = font.plainSubstrByWidth(key, PITCH - 6);
		int kw = font.width(key) + 4;
		int kx = centerX - kw / 2;
		g.fill(kx, ky, kx + kw, ky + 9, 0xE0000000);
		MayhemUi.bevel(g, kx, ky, kw, 9, MayhemUi.withAlpha(color, 0x90), 0x90000000);
		g.text(font, key, kx + 2, ky + 1, color);
	}
}
