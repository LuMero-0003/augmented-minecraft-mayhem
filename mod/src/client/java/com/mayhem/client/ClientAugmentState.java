package com.mayhem.client;

import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.fx.VisualCueManager;
import com.mayhem.client.screen.AugmentScreen;
import com.mayhem.network.AugmentRosterPayload;
import com.mayhem.network.AugmentStatePayload;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** 서버가 보낸 증강 상태의 클라이언트 사본(표시 전용). */
public final class ClientAugmentState {
	private static final AugmentStatePayload.XpView NO_XP = new AugmentStatePayload.XpView(0, 0, 0, 0);

	private static int tokens;
	private static int fragments;
	private static int rerolls;
	private static boolean synced;
	private static AugmentStatePayload.XpView xp = NO_XP;
	private static AugmentRosterPayload roster = new AugmentRosterPayload(java.util.List.of());
	private static Optional<AugmentStatePayload.OfferView> offer = Optional.empty();
	private static boolean openRequested;

	private ClientAugmentState() {
	}

	public static int tokens() {
		return tokens;
	}

	public static int rerolls() {
		return rerolls;
	}

	public static int fragments() {
		return fragments;
	}

	public static AugmentStatePayload.XpView xp() {
		return xp;
	}

	private static boolean battleRoyale;

	/** 서버가 마지막으로 알려 준 모드(증강 상태·현황 패킷) */
	public static boolean battleRoyale() {
		return battleRoyale;
	}

	public static AugmentRosterPayload roster() {
		return roster;
	}

	public static void applyRoster(AugmentRosterPayload payload) {
		roster = payload;
		battleRoyale = payload.battleRoyale();
	}

	public static Optional<AugmentStatePayload.OfferView> offer() {
		return offer;
	}

	public static void requestOpen() {
		openRequested = true;
	}

	public static void apply(AugmentStatePayload payload) {
		battleRoyale = payload.battleRoyale();
		boolean newOffer = payload.offer().isPresent() && offer.isEmpty();
		// 접속 직후 첫 상태는 소리 없이 받는다
		if (synced) {
			if (payload.tokens() > tokens) {
				MayhemSounds.tokenGained();
			} else if (payload.fragments() > fragments) {
				MayhemSounds.fragmentGained();
			}
		}
		synced = true;
		tokens = payload.tokens();
		fragments = payload.fragments();
		rerolls = payload.rerolls();
		xp = payload.xp();
		offer = payload.offer();

		Minecraft minecraft = Minecraft.getInstance();
		Screen current = minecraft.gui.screen();
		if (newOffer) {
			VisualCueManager.playAugmentReveal(offer.get().tier());
			MayhemSounds.reveal(offer.get().tier());
		}
		if (offer.isPresent()) {
			if (current instanceof AugmentScreen screen) {
				screen.refresh();
			} else if (openRequested && current == null) {
				minecraft.gui.setScreen(new AugmentScreen());
			}
			// 후보가 도착했을 때만 요청을 끝낸다. 그 전에 다른 상태 패킷(선택권·경험치 변화)이 와도 요청은 유지된다.
			openRequested = false;
		} else if (current instanceof AugmentScreen) {
			minecraft.gui.setScreen(null);
		}
	}

	public static void reset() {
		tokens = 0;
		fragments = 0;
		rerolls = 0;
		synced = false;
		xp = NO_XP;
		roster = new AugmentRosterPayload(java.util.List.of());
		offer = Optional.empty();
		openRequested = false;
		VisualCueManager.stop();
	}
}
