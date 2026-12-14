package com.mayhem.client;

import com.mayhem.augment.AugmentTier;
import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.MonsterDraftPayload;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 몬스터 진영 뽑기 연출(S2C monster_draft). 왼쪽 가운데 패널에 카드가 놓이고 강조가 카드 사이를 오가다 멈추면,
 * 고른 카드가 화면 가운데로 커지며 "획득!"을 보이고 사라진다. 그룹마다 대기열 순서대로 재생한다. 입력은 막지 않는다.
 * 시간(tick): 등장 6 → 고르는 중 40 → 가운데로 10 → 머묾 20 → 사라짐 6 (시안 mod/build/mockups/monster_draft.html).
 */
public final class MonsterDraftOverlay implements HudElement {
	static final int APPEAR = 6;
	static final int PICK = 40;
	static final int MOVE = 10;
	static final int HOLD = 20;
	static final int FADE = 6;
	static final int TOTAL = APPEAR + PICK + MOVE + HOLD + FADE;
	/** 패널 크기(화면 비율, 2026-12-14 사용자 피드백으로 시안보다 작게). */
	static final float PANEL_HEIGHT = 0.33F;
	static final float PANEL_WIDTH = 0.23F;
	private static final long TICK_MS = 50;

	/** 그룹 머리 아이콘(표시용). 없으면 썩은 살점. */
	private static final Map<String, Item> GROUP_ICONS = Map.of(
			"all", Items.ROTTEN_FLESH, "zombie", Items.ZOMBIE_HEAD, "skeleton", Items.SKELETON_SKULL,
			"spider", Items.SPIDER_EYE, "creeper", Items.CREEPER_HEAD, "enderman", Items.ENDER_PEARL,
			"nether", Items.WITHER_SKELETON_SKULL, "illager", Items.CROSSBOW);

	private static final Deque<MonsterDraftPayload> QUEUE = new ArrayDeque<>();
	private static MonsterDraftPayload current;
	private static long startedAt;
	private static int[] stepEnds = new int[0];
	private static int startIndex;
	private static int lastHighlight = -1;
	private static boolean picked;

	public static void enqueue(MonsterDraftPayload payload) {
		QUEUE.add(payload);
	}

	public static boolean active() {
		return current != null || !QUEUE.isEmpty();
	}

	public static void reset() {
		QUEUE.clear();
		current = null;
	}

	private static void begin(MonsterDraftPayload payload) {
		current = payload;
		startedAt = MayhemUi.now();
		lastHighlight = -1;
		picked = false;
		// 강조 이동 간격: 3 tick에서 점점 느려져 최대 8 tick, 고르는 중 시간 안에서 끝난다
		List<Integer> ends = new ArrayList<>();
		float t = 0;
		float gap = 3;
		while (t + gap <= PICK - 6) {
			t += gap;
			ends.add(Math.round(t));
			gap = Math.min(8, gap + 0.6F);
		}
		stepEnds = ends.stream().mapToInt(Integer::intValue).toArray();
		int n = Math.max(1, payload.cards().size());
		startIndex = Math.floorMod(payload.chosen() - (stepEnds.length - 1), n);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		if (current == null) {
			if (QUEUE.isEmpty()) {
				return;
			}
			begin(QUEUE.poll());
		}
		float t = (MayhemUi.now() - startedAt) / (float) TICK_MS;
		if (t >= TOTAL) {
			current = null;
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Font font = minecraft.font;
		MonsterDraftPayload draft = current;
		int cards = Math.max(1, draft.cards().size());

		float alpha = t < APPEAR ? MayhemUi.easeOut(t / APPEAR)
				: t > TOTAL - FADE ? Math.max(0F, (TOTAL - t) / FADE) : 1F;
		int pw = Math.round(graphics.guiWidth() * PANEL_WIDTH);
		int ph = Math.round(graphics.guiHeight() * PANEL_HEIGHT);
		int px = Math.round(graphics.guiWidth() * 0.016F) - (t < APPEAR ? Math.round((1 - alpha) * 30) : 0);
		int py = (graphics.guiHeight() - ph) / 2;

		// 패널 + 머리
		graphics.fill(px, py, px + pw, py + ph, MayhemUi.withAlpha(MayhemUi.PANEL, (int) (0xE0 * alpha)));
		MayhemUi.bevel(graphics, px, py, pw, ph, MayhemUi.withAlpha(MayhemUi.EDGE_LIGHT, (int) (0x40 * alpha)),
				MayhemUi.withAlpha(MayhemUi.EDGE_DARK, (int) (0x80 * alpha)));
		int pad = Math.max(4, pw / 40);
		int headH = Math.max(18, ph * 18 / 100);
		if (alpha > 0.4F) {
			graphics.fakeItem(new ItemStack(GROUP_ICONS.getOrDefault(draft.group().getPath(), Items.ROTTEN_FLESH)),
					px + pad, py + pad + (headH - 16) / 2);
		}
		int textX = px + pad + 20;
		graphics.text(font, Component.translatable("mayhem.monster.draft.title", groupName(draft.group())),
				textX, py + pad + 1, color(MayhemUi.DANGER, alpha));
		boolean choosing = t < APPEAR + stepEnds[stepEnds.length - 1];
		boolean got = t >= APPEAR + PICK + MOVE;
		Component sub = got ? Component.translatable("mayhem.monster.draft.got")
				: draft.forge() ? Component.translatable("mayhem.monster.draft.empty")
				: choosing ? Component.translatable("mayhem.monster.draft.choosing")
				: Component.translatable("mayhem.monster.draft.chosen");
		graphics.text(font, sub, textX, py + pad + 11, color(got ? MayhemUi.DANGER : MayhemUi.TEXT_DIM, alpha));

		// 카드 3장
		int areaY = py + pad + headH + 2;
		int areaH = ph - (areaY - py) - pad - 4;
		int gap = Math.max(3, pw * 4 / 100);
		int cw = Math.min(Math.round(pw * 0.29F), (pw - pad * 2 - gap * (cards - 1)) / cards);
		int ch = areaH;
		int rowX = px + (pw - (cw * cards + gap * (cards - 1))) / 2;
		int highlight = highlight(t);
		if (highlight != lastHighlight && t < APPEAR + PICK) {
			lastHighlight = highlight;
			MayhemSounds.startEffectTick(Math.min(1F, (t - APPEAR) / PICK));
		}
		boolean moving = t >= APPEAR + PICK;
		if (moving && !picked) {
			picked = true;
			MayhemSounds.monsterDraft();
		}
		for (int i = 0; i < cards; i++) {
			if (moving) {
				continue; // 고른 카드만 패널 가운데로 옮겨 그린다
			}
			boolean lit = i == highlight;
			boolean dim = !choosing && i != draft.chosen();
			int cy = areaY + (lit ? -3 : 0);
			drawCard(graphics, font, draft, i, rowX + i * (cw + gap), cy, cw, ch, alpha * (dim ? 0.3F : 1F), lit);
		}
		// 진행 막대
		float progress = Math.min(1F, Math.max(0F, (t - APPEAR) / PICK));
		MayhemUi.bar(graphics, px + pad, py + ph - pad - 1, pw - pad * 2, 2, progress, color(MayhemUi.DANGER, alpha));

		// 고른 카드: 패널 가운데로 조금 커지며 이동 → 머묾(화면을 가리지 않게 패널 안에서만, 2026-12-14 사용자 요청)
		if (moving) {
			float m = MayhemUi.easeOut(Math.min(1F, (t - APPEAR - PICK) / MOVE));
			int sx = rowX + draft.chosen() * (cw + gap);
			float scale = 1F + 0.05F * m;
			float cx = sx + cw / 2F + (px + pw / 2F - (sx + cw / 2F)) * m;
			float cyc = areaY + ch / 2F;
			var pose = graphics.pose();
			pose.pushMatrix();
			pose.translate(cx, cyc);
			pose.scale(scale, scale);
			drawCard(graphics, font, draft, draft.chosen(), -cw / 2, -ch / 2, cw, ch, alpha, true);
			pose.popMatrix();
		}
	}

	/** 지금 강조된 카드: 이동 단계 동안 바뀌고, 끝나면 고른 카드. */
	private static int highlight(float t) {
		int n = Math.max(1, current.cards().size());
		float inPick = t - APPEAR;
		if (inPick < 0) {
			return -1;
		}
		for (int i = 0; i < stepEnds.length; i++) {
			if (inPick < stepEnds[i]) {
				return (startIndex + i) % n;
			}
		}
		return current.chosen();
	}

	private static void drawCard(GuiGraphicsExtractor g, Font font, MonsterDraftPayload draft, int index, int x, int y,
			int w, int h, float alpha, boolean lit) {
		AugmentTier tier = index < draft.tiers().size() ? draft.tiers().get(index) : AugmentTier.IRON;
		int tierColor = MayhemUi.tierColor(tier);
		g.fill(x, y, x + w, y + h, MayhemUi.withAlpha(MayhemUi.PANEL_INSET, (int) (0xC0 * alpha)));
		if (lit) {
			int glow = MayhemUi.withAlpha(tierColor, (int) (0x50 * alpha));
			g.fill(x - 2, y - 2, x + w + 2, y + h + 2, glow);
			g.fill(x, y, x + w, y + h, MayhemUi.withAlpha(MayhemUi.PANEL_INSET, (int) (0xE0 * alpha)));
		}
		int edge = color(tierColor, alpha);
		g.fill(x, y, x + w, y + 1, edge);
		g.fill(x, y + h - 1, x + w, y + h, edge);
		g.fill(x, y, x + 1, y + h, edge);
		g.fill(x + w - 1, y, x + w, y + h, edge);
		// 보석(등급색)
		int gem = Math.max(6, w * 42 / 100);
		int gx = x + (w - gem) / 2;
		int gy = y + Math.max(4, h / 8);
		g.fill(gx, gy, gx + gem, gy + gem, MayhemUi.withAlpha(tierColor, (int) (0xD8 * alpha)));
		g.fill(gx + 2, gy + 2, gx + gem - 2, gy + gem - 2, MayhemUi.withAlpha(MayhemUi.tierShade(tier), (int) (0x90 * alpha)));
		// 이름(작게, 줄바꿈) + 등급
		Component name = draft.forge() ? Component.translatable("mayhem.monster.forge", draft.forgeLevel())
				: index < draft.cards().size() ? augmentName(draft.cards().get(index)) : Component.empty();
		// 한 줄에 들어가게 글씨를 줄이고(최소 0.5배), 그래도 길면 줄바꿈
		float s = Math.max(0.5F, Math.min(0.75F, (w - 4) / (float) Math.max(1, font.width(name))));
		List<FormattedCharSequence> lines = font.split(name, Math.max(8, (int) ((w - 4) / s)));
		var pose = g.pose();
		int tierLineY = y + h - 9;
		float nameY = tierLineY - 2 - lines.size() * 9 * s;
		for (FormattedCharSequence line : lines) {
			pose.pushMatrix();
			pose.translate(x + w / 2F, nameY);
			pose.scale(s, s);
			g.centeredText(font, line, 0, 0, color(MayhemUi.TEXT, alpha));
			pose.popMatrix();
			nameY += 9 * s;
		}
		pose.pushMatrix();
		pose.translate(x + w / 2F, tierLineY);
		pose.scale(s, s);
		g.centeredText(font, Component.translatable("mayhem.tier." + tier.getSerializedName()), 0, 0, edge);
		pose.popMatrix();
	}

	private static Component groupName(Identifier group) {
		return Component.translatable("monster_group." + group.getNamespace() + "." + group.getPath());
	}

	private static Component augmentName(Identifier augment) {
		return Component.translatable("monster_augment." + augment.getNamespace() + "." + augment.getPath());
	}

	private static int color(int argb, float alpha) {
		return MayhemUi.withAlpha(argb, Math.max(8, (int) (255 * alpha)));
	}
}
