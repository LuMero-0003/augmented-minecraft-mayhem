package com.mayhem.client.ui;

import com.mayhem.Mayhem;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * 메인화면(2026-12-13 시안 A, TitleScreenMixin): 황혼 배경 그림, 위쪽 호를 그리며 떠 있는 증강 카드 5장(등급색),
 * 그 아래 로고와 한글 부제, 버튼은 어두운 패널 + 금색 테두리(AbstractButtonTitleMixin).
 * 그림은 {@code textures/gui/title/}(Codex 생성), 크기는 처음 쓸 때 파일에서 읽는다.
 */
public final class TitleArt {
	private static final Identifier BACKGROUND = Mayhem.id("textures/gui/title/background.png");
	private static final Identifier LOGO = Mayhem.id("textures/gui/title/logo.png");
	private static final Identifier[] CARDS = {
			Mayhem.id("textures/gui/title/card_iron.png"),
			Mayhem.id("textures/gui/title/card_gold.png"),
			Mayhem.id("textures/gui/title/card_diamond.png"),
			Mayhem.id("textures/gui/title/card_netherite.png"),
			Mayhem.id("textures/gui/title/card_emerald.png")};
	private static final Map<Identifier, int[]> SIZES = new HashMap<>();

	private TitleArt() {
	}

	private static int[] size(Identifier id) {
		return SIZES.computeIfAbsent(id, key -> {
			try (InputStream in = Minecraft.getInstance().getResourceManager().open(key);
					NativeImage image = NativeImage.read(in)) {
				return new int[] {image.getWidth(), image.getHeight()};
			} catch (IOException e) {
				Mayhem.LOGGER.warn("Missing title art {}", key, e);
				return new int[] {0, 0};
			}
		});
	}

	/** 리소스를 다시 불러오면 크기도 다시 읽는다. */
	public static void clearCache() {
		SIZES.clear();
	}

	/** 그림을 (x, y)에 w×h로 늘려 그린다. */
	private static void draw(GuiGraphicsExtractor g, Identifier id, float x, float y, float w, float h, float alpha) {
		int[] s = size(id);
		if (s[0] <= 0 || alpha <= 0.01F) {
			return;
		}
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(w / s[0], h / s[1]);
		g.blit(GuiPipeline.TEXTURED, id, 0, 0, 0, 0, s[0], s[1], s[0], s[1], s[0], s[1],
				MayhemUi.withAlpha(0xFFFFFFFF, Math.round(255 * Math.clamp(alpha, 0F, 1F))));
		pose.popMatrix();
	}

	/** 바닐라 파노라마 대신: 화면을 덮는 배경 그림, 천천히 좌우로 흐른다. */
	public static void background(GuiGraphicsExtractor g) {
		int[] s = size(BACKGROUND);
		int w = g.guiWidth();
		int h = g.guiHeight();
		if (s[0] <= 0) {
			g.fill(0, 0, w, h, 0xFF1A1030);
			return;
		}
		float scale = Math.max(w / (float) s[0], h / (float) s[1]) * 1.06F;
		float dw = s[0] * scale;
		float dh = s[1] * scale;
		double t = MayhemUi.now() / 1000.0;
		float driftX = (float) Math.sin(t * 2 * Math.PI / 60.0) * (dw - w) / 2F;
		float driftY = (float) Math.sin(t * 2 * Math.PI / 45.0) * (dh - h) / 4F;
		draw(g, BACKGROUND, (w - dw) / 2F + driftX, (h - dh) / 2F + driftY, dw, dh, 1F);
	}

	/**
	 * 바닐라 로고 대신: 카드 5장(호 모양, 위아래로 흔들림) + 로고 + 한글 부제를 첫 버튼(buttonTop) 위 공간에 맞춘다.
	 */
	public static void logo(GuiGraphicsExtractor g, int screenWidth, int buttonTop, float alpha) {
		Font font = Minecraft.getInstance().font;
		int area = Math.max(60, buttonTop - 6);
		float cx = screenWidth / 2F;
		double t = MayhemUi.now() / 1000.0;

		// 영역 나누기: 카드 46%, 로고 40%, 부제 14%
		float cardH = area * 0.46F;
		int[] cs = size(CARDS[0]);
		float cardW = cs[1] > 0 ? cardH * cs[0] / cs[1] : cardH * 0.7F;
		float spacing = Math.min(cardW * 1.12F, screenWidth * 0.14F);
		for (int i = 0; i < CARDS.length; i++) {
			int k = i - 2;
			float bob = (float) Math.sin(t * 1.6 + i * 1.3) * cardH * 0.035F;
			float x = cx + k * spacing;
			float y = 4 + Math.abs(k) * cardH * 0.10F + bob + cardH / 2F;
			var pose = g.pose();
			pose.pushMatrix();
			pose.translate(x, y);
			pose.rotate((float) Math.toRadians(k * 7 + Math.sin(t * 1.1 + i) * 1.5));
			draw(g, CARDS[i], -cardW / 2F, -cardH / 2F, cardW, cardH, alpha);
			pose.popMatrix();
		}

		int[] ls = size(LOGO);
		float logoTop = 4 + cardH * 1.02F;
		float logoMaxH = area * 0.40F;
		float logoW = Math.min(screenWidth * 0.78F, ls[1] > 0 ? logoMaxH * ls[0] / ls[1] : 0);
		float logoH = ls[0] > 0 ? logoW * ls[1] / ls[0] : 0;
		draw(g, LOGO, cx - logoW / 2F, logoTop, logoW, logoH, alpha);

		int subtitleY = Math.round(logoTop + logoH + 2);
		int color = MayhemUi.withAlpha(MayhemUi.GOLD, Math.max(8, Math.round(255 * alpha)));
		Component subtitle = Component.translatable("mayhem.title.subtitle");
		int tw = font.width(subtitle);
		int lineAlpha = Math.round(200 * alpha);
		g.fill(Math.round(cx - tw / 2F - 40), subtitleY + 4, Math.round(cx - tw / 2F - 6), subtitleY + 5,
				MayhemUi.withAlpha(MayhemUi.GOLD, lineAlpha));
		g.fill(Math.round(cx + tw / 2F + 6), subtitleY + 4, Math.round(cx + tw / 2F + 40), subtitleY + 5,
				MayhemUi.withAlpha(MayhemUi.GOLD, lineAlpha));
		g.centeredText(font, subtitle, Math.round(cx), subtitleY, color);
	}

	/** 메인화면 버튼 배경: 반투명 어두운 패널 + 금색 테두리(마우스를 올리면 밝게). */
	public static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean active, boolean hot, float alpha) {
		int base = !active ? 0xA0101014 : hot ? 0xD0302A22 : 0xC0141418;
		g.fill(x, y, x + w, y + h, MayhemUi.fade(base, alpha));
		int edge = !active ? 0x60807050 : hot ? 0xFFFFE08A : 0xFFC9A24A;
		edge = MayhemUi.fade(edge, alpha);
		g.fill(x, y, x + w, y + 1, edge);
		g.fill(x, y + h - 1, x + w, y + h, edge);
		g.fill(x, y + 1, x + 1, y + h - 1, edge);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, edge);
		// 모서리 장식
		int corner = MayhemUi.fade(hot ? 0xFFFFF2C0 : 0xFFE8C66A, alpha);
		g.fill(x + 1, y + 1, x + 3, y + 2, corner);
		g.fill(x + w - 3, y + h - 2, x + w - 1, y + h - 1, corner);
	}
}
