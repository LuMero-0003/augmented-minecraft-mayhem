package com.mayhem.client.screen;

import com.mayhem.network.AugmentStatePayload.SlotView;
import com.mayhem.network.GraveyardPayloads;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** 서버가 보낸 묘지 선택 상태(표시용). */
public final class ClientGraveyard {
	private static int picks;
	private static List<SlotView> entries = List.of();

	private ClientGraveyard() {
	}

	public static int picks() {
		return picks;
	}

	public static List<SlotView> entries() {
		return entries;
	}

	public static void accept(GraveyardPayloads.State state) {
		picks = state.picks();
		entries = state.entries();
		Minecraft minecraft = Minecraft.getInstance();
		Screen current = minecraft.gui.screen();
		if (current instanceof GraveyardScreen screen) {
			if (picks <= 0) {
				minecraft.gui.setScreen(null);
			} else {
				screen.refresh();
			}
		} else if (state.open() && picks > 0 && current == null) {
			minecraft.gui.setScreen(new GraveyardScreen());
		}
	}

	public static void reset() {
		picks = 0;
		entries = List.of();
	}
}
