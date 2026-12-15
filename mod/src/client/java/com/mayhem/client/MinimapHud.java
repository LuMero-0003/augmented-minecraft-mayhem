package com.mayhem.client;

import com.mayhem.client.ui.MayhemUi;
import com.mayhem.game.OpenBorder;
import com.mayhem.network.MinimapPayload;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * 미니맵 HUD(2026-12-14, 서버 S2C {@code mayhem:minimap}). 북쪽이 위, 지형은 로드된 청크의 지도 색을 칸 단위로 그린다.
 * <ul>
 * <li>야생: 내 위치가 가운데, 한 변 200블록. 서버가 보낸 반경 안 다른 플레이어 점.</li>
 * <li>배틀로얄: 가운데 = 자기장 중심, 한 변 = 현재 자기장 크기(줄면 확대된다). 현재 자기장(빨강)·다음 자기장(흰색) 테두리,
 * 팀원 점, 공용 보급(노랑). 내가 지도 밖이면 가장자리에 내 쪽 방향 화살표.</li>
 * </ul>
 * 오른쪽 아래(액티브 칸과 겹치면 위로), 설정 {@code minimapTopRight}면 오른쪽 위. 경계 밖이면 화면 가장자리를 붉게.
 */
public final class MinimapHud implements HudElement {
	public static final int SIZE = 84;
	public static final int CELLS = 42;
	public static final int WILD_SPAN = 200;
	private static MinimapPayload state = MinimapPayload.OFF;
	private static final int[] COLORS = new int[CELLS * CELLS];
	private static double cachedCx = Double.NaN;
	private static double cachedCz;
	private static double cachedSpan;
	private static long cachedAt;

	public static void apply(MinimapPayload payload) {
		state = payload;
	}

	public static void reset() {
		state = MinimapPayload.OFF;
		cachedCx = Double.NaN;
	}

	/** 매 tick: 배틀로얄 중이면 클라이언트 월드보더도 연다(벽 충돌·블록 설치 예측이 서버와 같게). */
	public static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level != null) {
			OpenBorder.setOpen(level.getWorldBorder(), BattleRoyaleHud.state().active() && level.dimension() == Level.OVERWORLD);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		if (player == null || level == null) {
			return;
		}
		drawBorderWarning(graphics, level, player);
		if (!state.enabled() || AugmentHud.hiddenByScreen(minecraft)) {
			return;
		}
		WorldBorder border = level.getWorldBorder();
		boolean br = state.battleRoyale() && level.dimension() == Level.OVERWORLD;
		double cx = br ? border.getCenterX() : player.getX();
		double cz = br ? border.getCenterZ() : player.getZ();
		double span = br ? Math.max(16, border.getSize()) : WILD_SPAN;
		int x0 = graphics.guiWidth() - SIZE - 6;
		int y0 = top(graphics);
		MayhemUi.panel(graphics, x0 - 2, y0 - 2, SIZE + 4, SIZE + 4, MayhemUi.PANEL);
		refreshTerrain(level, cx, cz, span);
		int cell = SIZE / CELLS;
		for (int i = 0; i < CELLS; i++) {
			for (int j = 0; j < CELLS; j++) {
				int color = COLORS[j * CELLS + i];
				if (color != 0) {
					graphics.fill(x0 + i * cell, y0 + j * cell, x0 + (i + 1) * cell, y0 + (j + 1) * cell, color);
				}
			}
		}
		double scale = SIZE / span;
		if (br) {
			outline(graphics, x0, y0, cx, cz, scale, border.getSize(), 0xFFFF4040);
			if (state.nextSize() > 0 && state.nextSize() < border.getSize() - 0.5) {
				outline(graphics, x0, y0, cx, cz, scale, state.nextSize(), 0xFFFFFFFF);
			}
			for (MinimapPayload.Point p : state.supplies()) {
				int px = mapX(x0, p.x() + 0.5, cx, scale);
				int py = mapY(y0, p.z() + 0.5, cz, scale);
				if (inside(x0, y0, px, py)) {
					graphics.fill(px - 2, py - 2, px + 2, py + 2, 0xFF000000);
					graphics.fill(px - 1, py - 1, px + 1, py + 1, 0xFFFFD84A);
				}
			}
		}
		for (MinimapPayload.Marker m : state.players()) {
			int px = mapX(x0, m.x() + 0.5, cx, scale);
			int py = mapY(y0, m.z() + 0.5, cz, scale);
			if (inside(x0, y0, px, py)) {
				graphics.fill(px - 2, py - 2, px + 2, py + 2, 0xFF000000);
				graphics.fill(px - 1, py - 1, px + 1, py + 1, m.color());
			}
		}
		drawSelf(graphics, player, x0, y0, cx, cz, scale);
		if (br) {
			graphics.centeredText(minecraft.font, (int) border.getSize() + "m", x0 + SIZE / 2, y0 + SIZE + 3, 0xFFBFC3CC);
		}
	}

	private static int top(GuiGraphicsExtractor graphics) {
		if (ClientSettings.get().minimapTopRight) {
			return 6;
		}
		int bottom = graphics.guiHeight() - 6;
		// 액티브 칸(단축바 오른쪽, 최대 4칸)과 겹치면 그 위로 올린다
		int activeRight = ActiveBarHud.maxRight(graphics.guiWidth());
		if (activeRight > graphics.guiWidth() - SIZE - 10) {
			bottom = graphics.guiHeight() - 22 - 15;
		}
		return bottom - SIZE - 10;
	}

	private static int mapX(int x0, double worldX, double cx, double scale) {
		return x0 + SIZE / 2 + (int) Math.floor((worldX - cx) * scale);
	}

	private static int mapY(int y0, double worldZ, double cz, double scale) {
		return y0 + SIZE / 2 + (int) Math.floor((worldZ - cz) * scale);
	}

	private static boolean inside(int x0, int y0, int px, int py) {
		return px >= x0 + 1 && px < x0 + SIZE - 1 && py >= y0 + 1 && py < y0 + SIZE - 1;
	}

	private static void outline(GuiGraphicsExtractor graphics, int x0, int y0, double cx, double cz, double scale,
			double size, int color) {
		int half = (int) Math.round(size / 2 * scale);
		int left = Math.max(x0, x0 + SIZE / 2 - half);
		int right = Math.min(x0 + SIZE, x0 + SIZE / 2 + half);
		int top = Math.max(y0, y0 + SIZE / 2 - half);
		int bottom = Math.min(y0 + SIZE, y0 + SIZE / 2 + half);
		if (right - left < 2 || bottom - top < 2) {
			return;
		}
		graphics.fill(left, top, right, top + 1, color);
		graphics.fill(left, bottom - 1, right, bottom, color);
		graphics.fill(left, top, left + 1, bottom, color);
		graphics.fill(right - 1, top, right, bottom, color);
	}

	/** 내 위치: 지도 안이면 바라보는 쪽 표시가 붙은 흰 점, 밖이면 가장자리에 내 쪽 방향 화살표. */
	private static void drawSelf(GuiGraphicsExtractor graphics, LocalPlayer player, int x0, int y0, double cx, double cz,
			double scale) {
		int px = mapX(x0, player.getX(), cx, scale);
		int py = mapY(y0, player.getZ(), cz, scale);
		if (inside(x0, y0, px, py)) {
			double yaw = Math.toRadians(player.getYRot());
			int fx = px + (int) Math.round(-Math.sin(yaw) * 4);
			int fy = py + (int) Math.round(Math.cos(yaw) * 4);
			graphics.fill(fx - 1, fy - 1, fx + 1, fy + 1, 0xFFFFFFFF);
			graphics.fill(px - 2, py - 2, px + 3, py + 3, 0xFF000000);
			graphics.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFFFFFF);
			return;
		}
		double dx = px - (x0 + SIZE / 2.0);
		double dy = py - (y0 + SIZE / 2.0);
		double len = Math.max(Math.abs(dx), Math.abs(dy));
		double edge = SIZE / 2.0 - 5;
		int ax = (int) Math.round(x0 + SIZE / 2.0 + dx / len * edge);
		int ay = (int) Math.round(y0 + SIZE / 2.0 + dy / len * edge);
		double nx = dx / Math.hypot(dx, dy);
		double ny = dy / Math.hypot(dx, dy);
		// 방향으로 뾰족한 화살표(점 몇 개로)
		for (int k = 0; k < 5; k++) {
			int sx = (int) Math.round(ax - nx * k);
			int sy = (int) Math.round(ay - ny * k);
			int w = k / 2;
			graphics.fill(sx - w - 1, sy - w - 1, sx + w + 2, sy + w + 2, 0xFF000000);
		}
		for (int k = 0; k < 5; k++) {
			int sx = (int) Math.round(ax - nx * k);
			int sy = (int) Math.round(ay - ny * k);
			int w = k / 2;
			graphics.fill(sx - w, sy - w, sx + w + 1, sy + w + 1, 0xFFFFFFFF);
		}
	}

	/** 지형 색은 0.5초마다(또는 범위가 크게 바뀌면) 다시 읽는다. 로드되지 않은 청크는 비운다. */
	private static void refreshTerrain(ClientLevel level, double cx, double cz, double span) {
		long now = level.getGameTime();
		double cellBlocks = span / CELLS;
		boolean moved = Double.isNaN(cachedCx) || Math.abs(cx - cachedCx) > cellBlocks || Math.abs(cz - cachedCz) > cellBlocks
				|| Math.abs(span - cachedSpan) > cellBlocks;
		if (!moved && now - cachedAt < 10) {
			return;
		}
		cachedCx = cx;
		cachedCz = cz;
		cachedSpan = span;
		cachedAt = now;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int i = 0; i < CELLS; i++) {
			for (int j = 0; j < CELLS; j++) {
				int x = (int) Math.floor(cx - span / 2 + (i + 0.5) * cellBlocks);
				int z = (int) Math.floor(cz - span / 2 + (j + 0.5) * cellBlocks);
				COLORS[j * CELLS + i] = colorAt(level, pos, x, z);
			}
		}
	}

	private static int colorAt(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int z) {
		if (!level.hasChunk(x >> 4, z >> 4)) {
			return 0;
		}
		int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
		if (y <= level.getMinY()) {
			return 0;
		}
		pos.set(x, y, z);
		BlockState block = level.getBlockState(pos);
		MapColor color = block.getMapColor(level, pos);
		if (color == MapColor.NONE) {
			return 0;
		}
		return 0xFF000000 | color.calculateARGBColor(MapColor.Brightness.NORMAL);
	}

	/** 자기장 밖이면 화면 가장자리를 붉게(멀수록 진하게). */
	private static void drawBorderWarning(GuiGraphicsExtractor graphics, ClientLevel level, LocalPlayer player) {
		if (!OpenBorder.isOpen(level.getWorldBorder()) || player.isSpectator()) {
			return;
		}
		double outside = -level.getWorldBorder().getDistanceToBorder(player);
		if (outside <= 0) {
			return;
		}
		float pulse = 0.75F + 0.25F * (float) Math.sin(MayhemUi.now() / 250.0);
		int alpha = (int) (Math.min(1, 0.35 + outside / 60.0) * 150 * pulse);
		int edge = Math.max(24, graphics.guiHeight() / 6);
		int red = MayhemUi.withAlpha(0xFFB01010, alpha);
		int clear = 0x00B01010;
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();
		graphics.fillGradient(0, 0, w, edge, red, clear);
		graphics.fillGradient(0, h - edge, w, h, clear, red);
		// 좌우는 세로 그라데이션만 있어 띠를 여러 겹으로 옅게
		for (int k = 0; k < 6; k++) {
			int a = MayhemUi.withAlpha(0xFFB01010, alpha * (6 - k) / 10);
			graphics.fill(k * edge / 6, 0, (k + 1) * edge / 6, h, a);
			graphics.fill(w - (k + 1) * edge / 6, 0, w - k * edge / 6, h, a);
		}
	}
}