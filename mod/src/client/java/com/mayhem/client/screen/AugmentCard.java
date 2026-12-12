package com.mayhem.client.screen;

import com.mayhem.augment.AugmentTier;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.AugmentStatePayload;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 증강 카드 1장. 카드 전체가 버튼이라 클릭(또는 포커스 후 Enter)하면 선택 요청을 보낸다.
 * 등장: 아래에서 떠오르며 순서대로 펼쳐짐. 리롤: 좌우로 뒤집히며 새 카드가 나타남. 마우스를 올리면 살짝 떠오른다.
 */
public class AugmentCard extends Button {
	private static final long ENTER_MS = 420;
	private static final long STAGGER_MS = 110;
	private static final long FLIP_MS = 360;

	private final int slot;
	private final AugmentTier tier;
	private final AugmentStatePayload.SlotView view;
	private final long enterAt;
	private final long flipAt;
	private float hover;

	public AugmentCard(int x, int y, int width, int height, int slot, AugmentTier tier, AugmentStatePayload.SlotView view,
			long openedAt, long flipAt, IntConsumer onPick) {
		super(x, y, width, height, name(view.augment()), b -> onPick.accept(slot), DEFAULT_NARRATION);
		this.slot = slot;
		this.tier = tier;
		this.view = view;
		this.enterAt = openedAt + slot * STAGGER_MS;
		this.flipAt = flipAt;
	}

	public static Component name(Identifier id) {
		return Component.translatable("augment." + id.getNamespace() + "." + id.getPath());
	}

	private static ItemStack tierIcon(AugmentTier tier) {
		return new ItemStack(switch (tier) {
			case IRON -> Items.IRON_INGOT;
			case GOLD -> Items.GOLD_INGOT;
			case DIAMOND -> Items.DIAMOND;
			case NETHERITE -> Items.NETHERITE_INGOT;
			case EMERALD -> Items.EMERALD;
		});
	}

	@Override
	protected void extractContents(GuiGraphicsExtractor g) {
		long now = MayhemUi.now();
		float enter = MayhemUi.easeOutBack((now - enterAt) / (float) ENTER_MS);
		if (now < enterAt) {
			return;
		}
		boolean hot = active && (isHovered() || isFocused());
		hover += ((hot ? 1F : 0F) - hover) * 0.25F;

		int x = getX();
		int y = getY();
		int w = getWidth();
		int h = getHeight();
		float lift = (1 - enter) * 40 + hover * 4;
		// 리롤 뒤집기: 0→0.5 앞면이 좁아지고 0.5→1 새 카드가 넓어진다(새 내용은 이미 들어와 있음)
		float flip = flipAt > 0 ? Math.clamp((now - flipAt) / (float) FLIP_MS, 0F, 1F) : 1F;
		float scaleX = flip < 1F ? Math.max(0.04F, Math.abs((float) Math.cos(flip * Math.PI))) : 1F;
		boolean showBack = flip < 0.5F;

		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x + w / 2F, y + h / 2F - lift);
		pose.scale(scaleX, 1F);
		pose.translate(-(x + w / 2F), -(y + h / 2F));

		int color = MayhemUi.tierColor(tier);
		// 바깥 발광(마우스 오버 시 맥동)
		if (hover > 0.05F) {
			int glow = MayhemUi.withAlpha(color, (int) (hover * (70 + 60 * MayhemUi.pulse(900))));
			g.fill(x - 3, y - 3, x + w + 3, y + h + 3, glow);
		}
		g.fillGradient(x, y, x + w, y + h, MayhemUi.tierShade(tier), 0xF0080A0E);
		MayhemUi.bevel(g, x, y, w, h, MayhemUi.withAlpha(color, 0xC0), MayhemUi.withAlpha(color, 0x60));
		MayhemUi.bevel(g, x + 1, y + 1, w - 2, h - 2, 0x30FFFFFF, 0x60000000);
		if (showBack) {
			drawBack(g, x, y, w, h, color);
		} else {
			drawFront(g, x, y, w, h, color);
		}
		pose.popMatrix();
	}

	private void drawBack(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		MayhemUi.icon(g, MayhemUi.ICON_REROLL, x + w / 2 - 16, y + h / 2 - 16, 32);
	}

	private void drawFront(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		Font font = Minecraft.getInstance().font;
		int cx = x + w / 2;
		// 등급 리본
		Component tierName = Component.translatable(tier.translationKey());
		int ribbon = font.width(tierName) + 12;
		g.fill(cx - ribbon / 2, y + 6, cx + ribbon / 2, y + 17, MayhemUi.withAlpha(color, 0x40));
		g.centeredText(font, tierName, cx, y + 8, color);

		// 아이콘 원판 + 증강 아이콘(2배, 카드가 낮으면 설명 칸을 위해 1배)
		boolean compact = h < COMPACT_HEIGHT;
		int box = compact ? 20 : 34;
		int iconY = y + 24;
		g.fill(cx - box / 2, iconY, cx + box / 2, iconY + box, 0x60000000);
		MayhemUi.bevel(g, cx - box / 2, iconY, box, box, MayhemUi.withAlpha(color, 0x80), 0x80000000);
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(cx - (compact ? 8 : 16), iconY + (compact ? 2 : 1));
		pose.scale(compact ? 1F : 2F, compact ? 1F : 2F);
		ItemStack icon = view.icon().map(com.mayhem.augment.AugmentIcons::stack).orElseGet(() -> tierIcon(tier));
		g.fakeItem(icon, 0, 0);
		pose.popMatrix();

		// 이름
		int textY = iconY + box + 8;
		for (FormattedCharSequence line : font.split(getMessage(), w - 12)) {
			g.centeredText(font, line, cx, textY, MayhemUi.TEXT);
			textY += font.lineHeight + 1;
		}
		g.fill(x + 14, textY + 2, x + w - 14, textY + 3, MayhemUi.withAlpha(color, 0x50));
		textY += 8;
		// 설명(아래 태그 영역은 비워 둔다)
		List<List<Component>> tagRows = tagRows(font, view.tags(), w - 8);
		int descBottom = y + h - 6 - tagRows.size() * 13;
		Identifier id = view.augment();
		boolean battleRoyale = com.mayhem.client.ClientAugmentState.battleRoyale();
		// 효과 한 줄(\n)마다 띄워서 구분하고, 칸 폭보다 긴 줄은 접는다
		outer:
		for (Component effect : com.mayhem.client.AugmentText.descriptionLines(id, battleRoyale)) {
			for (FormattedCharSequence line : font.split(effect, w - 14)) {
				if (textY + font.lineHeight > descBottom) {
					// 잘린 설명은 마우스를 올리면 툴팁으로 전체 표시
					if (isHovered()) {
						g.setTooltipForNextFrame(font, font.split(com.mayhem.client.AugmentText.description(id, battleRoyale), 180),
								g.mouseX(), g.mouseY());
					}
					break outer;
				}
				g.centeredText(font, line, cx, textY, MayhemUi.TEXT_DIM);
				textY += font.lineHeight + 1;
			}
			textY += 3;
		}
		// 시너지 태그(아래, 폭이 되면 한 줄에 나란히)
		int tagY = y + h - 14;
		for (int r = tagRows.size() - 1; r >= 0; r--) {
			List<Component> row = tagRows.get(r);
			int total = row.stream().mapToInt(t -> font.width(t) + 8).sum() + (row.size() - 1) * TAG_GAP;
			int tx = cx - total / 2;
			for (Component tag : row) {
				int tw = font.width(tag) + 8;
				boolean penalty = com.mayhem.client.AugmentText.isPenaltySynergy(tag);
				boolean exclusive = com.mayhem.client.AugmentText.isExclusiveSynergy(tag);
				g.fill(tx, tagY - 2, tx + tw, tagY + 9, penalty ? 0x70A03030 : exclusive ? 0x706A3FA0 : 0x6030A050);
				g.centeredText(font, tag, tx + tw / 2, tagY, penalty ? com.mayhem.client.AugmentText.PENALTY
						: exclusive ? com.mayhem.client.AugmentText.EXCLUSIVE : 0xFFA8F0A8);
				tx += tw + TAG_GAP;
			}
			tagY -= 13;
		}
	}

	private static final int COMPACT_HEIGHT = 170;
	private static final int TAG_GAP = 3;

	/** 태그를 maxWidth 안에 들어가는 만큼 한 줄씩 묶는다. */
	private static List<List<Component>> tagRows(Font font, List<String> tags, int maxWidth) {
		List<List<Component>> rows = new java.util.ArrayList<>();
		List<Component> row = new java.util.ArrayList<>();
		int width = 0;
		for (String tag : tags) {
			Component name = Component.translatableWithFallback("synergy.mayhem." + tag, tag);
			if (com.mayhem.client.AugmentText.PENALTY_SYNERGIES.contains(tag)) {
				name = name.copy().withStyle(style -> style.withInsertion(com.mayhem.client.AugmentText.PENALTY_MARK));
			} else if (com.mayhem.client.AugmentText.EXCLUSIVE_SYNERGIES.contains(tag)) {
				name = name.copy().withStyle(style -> style.withInsertion(com.mayhem.client.AugmentText.EXCLUSIVE_MARK));
			}
			int tw = font.width(name) + 8;
			if (!row.isEmpty() && width + TAG_GAP + tw > maxWidth) {
				rows.add(row);
				row = new java.util.ArrayList<>();
				width = 0;
			}
			width += (row.isEmpty() ? 0 : TAG_GAP) + tw;
			row.add(name);
		}
		if (!row.isEmpty()) {
			rows.add(row);
		}
		return rows;
	}

	@Override
	protected MutableComponent createNarrationMessage() {
		return Component.translatable("mayhem.screen.augment.card_narration",
				Component.translatable(tier.translationKey()), getMessage());
	}
}
