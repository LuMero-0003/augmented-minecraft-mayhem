package com.mayhem.client.ui;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentTier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/**
 * Mayhem 공용 UI 스타일. 어두운 반투명 패널 + 바닐라처럼 밝은 위/왼쪽, 어두운 아래/오른쪽 테두리(베벨)로
 * 마인크래프트와 어울리면서 정돈된 느낌을 준다. 색·간격은 여기서만 정의한다.
 */
public final class MayhemUi {
	// 기본 팔레트
	public static final int PANEL = 0xE0141820;
	public static final int PANEL_SOFT = 0xB0141820;
	public static final int PANEL_INSET = 0xC00A0C10;
	public static final int EDGE_LIGHT = 0x40FFFFFF;
	public static final int EDGE_DARK = 0x80000000;
	public static final int TEXT = 0xFFF2F2F2;
	public static final int TEXT_DIM = 0xFFAEB4BF;
	public static final int TEXT_MUTED = 0xFF6E7480;
	public static final int ACCENT = 0xFF5FD7FF;
	public static final int XP = 0xFF9CE85A;
	public static final int FRAGMENT = 0xFFB98CFF;
	public static final int GOLD = 0xFFFFCC33;
	public static final int DANGER = 0xFFFF6464;
	public static final int SUCCESS = 0xFF7FE08A;

	// 아이콘(16x16, assets/mayhem/textures/gui/sprites/icon/)
	public static final Identifier ICON_REROLL = Mayhem.id("icon/reroll");
	public static final Identifier ICON_FRAGMENT = Mayhem.id("icon/fragment");
	public static final Identifier ICON_TOKEN = Mayhem.id("icon/token");
	public static final Identifier ICON_TICKET = Mayhem.id("icon/reroll_ticket");
	public static final Identifier ICON_XP = Mayhem.id("icon/xp");
	public static final Identifier ICON_GOAL = Mayhem.id("icon/goal");
	public static final Identifier ICON_LIVES = Mayhem.id("icon/lives");
	public static final Identifier ICON_ZONE = Mayhem.id("icon/zone");

	private MayhemUi() {
	}

	public static int tierColor(AugmentTier tier) {
		return switch (tier) {
			case IRON -> 0xFFD6DCE4;
			case GOLD -> 0xFFFFC83D;
			case DIAMOND -> 0xFF4DEBE6;
			case NETHERITE -> 0xFFC77DFF;
			case EMERALD -> 0xFF3DDC84;
		};
	}

	/** 등급 색의 어두운 버전(카드 배경 그라데이션용). */
	public static int tierShade(AugmentTier tier) {
		return withAlpha(mix(tierColor(tier), 0xFF000000, 0.78F), 0xF0);
	}

	/** 반투명 패널 + 베벨 테두리. */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		panel(g, x, y, w, h, PANEL);
	}

	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int background) {
		g.fill(x, y, x + w, y + h, background);
		bevel(g, x, y, w, h, EDGE_LIGHT, EDGE_DARK);
	}

	/** 왼쪽에 강조색 띠가 있는 패널(HUD 블록용). */
	public static void accentPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) {
		panel(g, x, y, w, h, PANEL_SOFT);
		g.fill(x, y, x + 2, y + h, accent);
	}

	public static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int light, int dark) {
		g.fill(x, y, x + w, y + 1, light);
		g.fill(x, y + 1, x + 1, y + h, light);
		g.fill(x, y + h - 1, x + w, y + h, dark);
		g.fill(x + w - 1, y, x + w, y + h - 1, dark);
	}

	/** 진행 막대. progress 0~1, 채운 부분 위쪽 1px는 밝게. */
	public static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, float progress, int color) {
		g.fill(x, y, x + w, y + h, PANEL_INSET);
		int filled = Math.round(w * Math.clamp(progress, 0F, 1F));
		if (filled > 0) {
			g.fill(x, y, x + filled, y + h, color);
			g.fill(x, y, x + filled, y + 1, mix(color, 0xFFFFFFFF, 0.45F));
			g.fill(x, y + h - 1, x + filled, y + h, mix(color, 0xFF000000, 0.35F));
		}
		bevel(g, x, y, w, h, EDGE_DARK, EDGE_LIGHT);
	}

	public static void icon(GuiGraphicsExtractor g, Identifier sprite, int x, int y) {
		g.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, 16, 16);
	}

	public static void icon(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int size) {
		g.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, size, size);
	}

	/** 화면 애니메이션용 시계(ms). */
	public static long now() {
		return Util.getMillis();
	}

	/** 0~1 구간 ease-out(cubic). */
	public static float easeOut(float t) {
		float c = 1 - Math.clamp(t, 0F, 1F);
		return 1 - c * c * c;
	}

	/** 0~1 구간 살짝 튀어나왔다 돌아오는 ease-out-back. */
	public static float easeOutBack(float t) {
		float x = Math.clamp(t, 0F, 1F) - 1;
		return 1 + 2.2F * x * x * x + 1.2F * x * x;
	}

	/** 주기적 0~1 맥동(발광 테두리 등). */
	public static float pulse(long periodMs) {
		return (float) (0.5 + 0.5 * Math.sin(now() * Math.PI * 2 / periodMs));
	}

	public static int withAlpha(int argb, int alpha) {
		return (Math.clamp(alpha, 0, 255) << 24) | (argb & 0xFFFFFF);
	}

	public static int fade(int argb, float factor) {
		return withAlpha(argb, Math.round(((argb >>> 24) & 0xFF) * Math.clamp(factor, 0F, 1F)));
	}

	public static int mix(int a, int b, float t) {
		float u = Math.clamp(t, 0F, 1F);
		int ca = (int) (((a >>> 24) & 0xFF) * (1 - u) + ((b >>> 24) & 0xFF) * u);
		int cr = (int) (((a >> 16) & 0xFF) * (1 - u) + ((b >> 16) & 0xFF) * u);
		int cg = (int) (((a >> 8) & 0xFF) * (1 - u) + ((b >> 8) & 0xFF) * u);
		int cb = (int) ((a & 0xFF) * (1 - u) + (b & 0xFF) * u);
		return ca << 24 | cr << 16 | cg << 8 | cb;
	}

	/** 플레이어 스킨 머리(모자 층 포함). 접속 중이 아니면(퇴장·대기) 기본 스킨. */
	public static void face(GuiGraphicsExtractor g, String playerName, int x, int y, int size) {
		var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
		var info = connection == null ? null : connection.getPlayerInfo(playerName);
		net.minecraft.world.entity.player.PlayerSkin skin = info != null ? info.getSkin()
				: net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin();
		net.minecraft.client.gui.components.PlayerFaceExtractor.extractRenderState(g, skin, x, y, size);
	}
}
