package com.mayhem.client.screen;

import com.mayhem.augment.AugmentTier;
import com.mayhem.client.AugmentText;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemCheckbox;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.AdminStatePayload.AugmentEntry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * 관리자 메뉴(플레이어 탭) 증강 선택기. 위 검색 칸(이름·내용·배틀로얄 추가 효과·id), 그 아래 등급 체크박스(여러 개 가능, 전체 = 거르지 않음), 왼쪽 시너지 카테고리(전체·시너지 없음·시너지별, 개수 표시),
 * 오른쪽 증강 목록(등급순 → 이름순, 등급 색). 증강을 클릭하면 고르고 관리자 메뉴로 돌아간다.
 */
public class AugmentPickerScreen extends Screen {
	private static final int PANEL_WIDTH = 420;
	private static final int ROW = 12;
	private static final int CATEGORY_WIDTH = 130;
	/** 카테고리: 전체 / 시너지 없음 / 시너지 태그 */
	private static final String ALL = "";
	private static final String NONE = "\u0000none";

	private final Screen parent;
	private final List<AugmentEntry> augments;
	private final Consumer<Identifier> onPick;
	private final @Nullable Identifier current;
	private final Map<String, Integer> categories = new LinkedHashMap<>();
	private String category = ALL;
	private String query = "";
	/** 보는 등급. 비어 있으면 전체 */
	private final Set<AugmentTier> tiers = EnumSet.noneOf(AugmentTier.class);
	private final Map<AugmentTier, MayhemCheckbox> tierBoxes = new EnumMap<>(AugmentTier.class);
	private MayhemCheckbox allTiers;
	private List<AugmentEntry> visible = List.of();
	private int categoryScroll;
	private int listScroll;
	private EditBox search;

	public AugmentPickerScreen(Screen parent, List<AugmentEntry> augments, @Nullable Identifier current,
			Consumer<Identifier> onPick) {
		super(Component.translatable("mayhem.admin.picker.search"));
		this.parent = parent;
		this.augments = augments;
		this.current = current;
		this.onPick = onPick;
		Set<String> tags = new java.util.TreeSet<>(Comparator.comparing(AugmentPickerScreen::synergyName));
		augments.forEach(entry -> tags.addAll(entry.tags()));
		categories.put(ALL, 0);
		categories.put(NONE, 0);
		tags.forEach(tag -> categories.put(tag, 0));
	}

	private static boolean inCategory(AugmentEntry entry, String category) {
		return category.equals(ALL) || (category.equals(NONE) ? entry.tags().isEmpty() : entry.tags().contains(category));
	}

	private boolean inTiers(AugmentEntry entry) {
		return tiers.isEmpty() || tiers.contains(entry.tier());
	}

	/** 등급 체크를 켜고 끈다. 모두 켜거나 모두 끄면 전체로 돌아간다. */
	private void toggleTier(AugmentTier tier) {
		if (!tiers.remove(tier)) {
			tiers.add(tier);
		}
		if (tiers.size() == AugmentTier.values().length) {
			tiers.clear();
		}
		listScroll = 0;
		refresh();
	}

	private static Component tierLabel(AugmentTier tier) {
		Component name = Component.translatable("mayhem.tier." + tier.getSerializedName());
		return tier == AugmentTier.EMERALD ? Component.translatable("mayhem.admin.picker.hidden", name) : name;
	}

	private static String synergyName(String tag) {
		return Component.translatable("synergy.mayhem." + tag).getString();
	}

	private static Component categoryName(String category) {
		if (category.equals(ALL)) {
			return Component.translatable("mayhem.admin.picker.all");
		}
		if (category.equals(NONE)) {
			return Component.translatable("mayhem.admin.picker.no_synergy");
		}
		return Component.translatable("synergy.mayhem." + category);
	}

	private static String augmentName(Identifier id) {
		return Component.translatable("augment." + id.getNamespace() + "." + id.getPath()).getString();
	}

	/**
	 * 검색 대상 문구(소문자): 이름·내용·배틀로얄 추가 효과(모드와 무관, 기획 편집기 검색과 같음)·id.
	 * 칸 사이는 줄바꿈으로 나눠 이어서 맞지 않게 하고, 내용 안의 줄바꿈은 공백으로 본다.
	 */
	private static String searchText(Identifier id) {
		StringBuilder text = new StringBuilder(augmentName(id));
		for (Component line : List.of(Component.translatable(AugmentText.key(id) + ".desc"),
				Component.translatableWithFallback(AugmentText.key(id) + ".desc.br", ""))) {
			text.append('\n').append(line.getString().replace('\n', ' '));
		}
		return text.append('\n').append(id).toString().toLowerCase(Locale.ROOT);
	}

	private int left() {
		return (width - PANEL_WIDTH) / 2;
	}

	private int top() {
		return 16;
	}

	private int panelHeight() {
		return height - 32;
	}

	private int listTop() {
		return top() + 60;
	}

	private int listBottom() {
		return top() + panelHeight() - 32;
	}

	private int visibleRows() {
		return Math.max(1, (listBottom() - listTop()) / ROW);
	}

	private int listX() {
		return left() + 10 + CATEGORY_WIDTH + 8;
	}

	@Override
	protected void init() {
		search = new EditBox(font, left() + 10, top() + 20, PANEL_WIDTH - 20, 16, title);
		search.setHint(Component.translatable("mayhem.admin.picker.search").withColor(MayhemUi.TEXT_MUTED));
		search.setValue(query);
		search.setResponder(value -> {
			query = value;
			listScroll = 0;
			refresh();
		});
		addRenderableWidget(search);
		setInitialFocus(search);
		int x = left() + 10;
		allTiers = addRenderableWidget(new MayhemCheckbox(x, top() + 40, 14, Component.translatable("mayhem.admin.picker.all"),
				MayhemUi.TEXT, b -> {
					tiers.clear();
					listScroll = 0;
					refresh();
				}));
		x += allTiers.getWidth() + 10;
		tierBoxes.clear();
		for (AugmentTier tier : AugmentTier.values()) {
			MayhemCheckbox box = addRenderableWidget(new MayhemCheckbox(x, top() + 40, 14, tierLabel(tier),
					MayhemUi.tierColor(tier), b -> toggleTier(tier)));
			tierBoxes.put(tier, box);
			x += box.getWidth() + 10;
		}
		addRenderableWidget(MayhemButton.builder(Component.translatable("gui.cancel"), b -> onClose())
				.bounds(width / 2 - 40, listBottom() + 8, 80, 18).build());
		refresh();
	}

	private void refresh() {
		allTiers.checked(tiers.isEmpty());
		tierBoxes.forEach((tier, box) -> box.checked(tiers.contains(tier)));
		// 카테고리 옆 개수는 고른 등급 안에서 센다
		categories.replaceAll((key, count) -> (int) augments.stream().filter(e -> inTiers(e) && inCategory(e, key)).count());
		String q = query.trim().toLowerCase(Locale.ROOT);
		List<AugmentEntry> list = new ArrayList<>();
		for (AugmentEntry entry : augments) {
			if (!inTiers(entry) || !inCategory(entry, category)) {
				continue;
			}
			if (!q.isEmpty() && !searchText(entry.id()).contains(q)) {
				continue;
			}
			list.add(entry);
		}
		list.sort(Comparator.comparing(AugmentEntry::tier).thenComparing(e -> augmentName(e.id())));
		visible = list;
		listScroll = Math.max(0, Math.min(listScroll, visible.size() - visibleRows()));
	}

	/** 테스트용: 지금 목록에 보이는 증강. */
	public List<AugmentEntry> visible() {
		return visible;
	}

	/** 테스트용: 카테고리 목록에서의 줄 번호(스크롤 전). */
	public int categoryIndex(String tag) {
		return new ArrayList<>(categories.keySet()).indexOf(tag);
	}

	/** 테스트용: 그 카테고리가 보이게 카테고리 목록을 스크롤하고 화면상 줄 번호를 돌려준다(시너지가 많아 목록이 넘침). */
	public int revealCategory(String tag) {
		int index = categoryIndex(tag);
		if (index < categoryScroll || index >= categoryScroll + visibleRows()) {
			categoryScroll = Math.max(0, Math.min(index, categories.size() - visibleRows()));
		}
		return index - categoryScroll;
	}

	/** 테스트용: 카테고리 선택. */
	public void selectCategory(String tag) {
		category = tag;
		listScroll = 0;
		refresh();
	}

	private @Nullable String categoryAt(double mx, double my) {
		int x = left() + 10;
		if (mx < x || mx >= x + CATEGORY_WIDTH || my < listTop() || my >= listBottom()) {
			return null;
		}
		int index = (int) ((my - listTop()) / ROW) + categoryScroll;
		List<String> keys = new ArrayList<>(categories.keySet());
		return index < keys.size() ? keys.get(index) : null;
	}

	private @Nullable AugmentEntry augmentAt(double mx, double my) {
		int x = listX();
		if (mx < x || mx >= left() + PANEL_WIDTH - 10 || my < listTop() || my >= listBottom()) {
			return null;
		}
		int index = (int) ((my - listTop()) / ROW) + listScroll;
		return index < visible.size() ? visible.get(index) : null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.isLeftMouse()) {
			String clickedCategory = categoryAt(event.x(), event.y());
			if (clickedCategory != null) {
				selectCategory(clickedCategory);
				return true;
			}
			AugmentEntry entry = augmentAt(event.x(), event.y());
			if (entry != null) {
				onPick.accept(entry.id());
				onClose();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		int step = scrollY > 0 ? -3 : 3;
		if (mx < listX()) {
			categoryScroll = Math.max(0, Math.min(categoryScroll + step, categories.size() - visibleRows()));
		} else {
			listScroll = Math.max(0, Math.min(listScroll + step, visible.size() - visibleRows()));
		}
		return true;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int x = left();
		int top = top();
		MayhemUi.panel(g, x, top, PANEL_WIDTH, panelHeight());
		g.fill(x, top, x + PANEL_WIDTH, top + 2, MayhemUi.ACCENT);
		g.text(font, Component.translatable("mayhem.admin.picker.count", visible.size()), x + PANEL_WIDTH - 10
				- font.width(Component.translatable("mayhem.admin.picker.count", visible.size())), top + 8, MayhemUi.TEXT_DIM);

		int rows = visibleRows();
		// 카테고리
		g.fill(x + 6, listTop() - 2, x + 10 + CATEGORY_WIDTH, listBottom(), MayhemUi.PANEL_INSET);
		String hoverCategory = categoryAt(g.mouseX(), g.mouseY());
		List<String> keys = new ArrayList<>(categories.keySet());
		for (int i = 0; i < rows && i + categoryScroll < keys.size(); i++) {
			String key = keys.get(i + categoryScroll);
			int y = listTop() + i * ROW;
			if (key.equals(category)) {
				g.fill(x + 6, y - 1, x + 10 + CATEGORY_WIDTH, y + ROW - 1, MayhemUi.withAlpha(MayhemUi.ACCENT, 0x50));
			} else if (key.equals(hoverCategory)) {
				g.fill(x + 6, y - 1, x + 10 + CATEGORY_WIDTH, y + ROW - 1, 0x20FFFFFF);
			}
			boolean penalty = AugmentText.PENALTY_SYNERGIES.contains(key);
			g.text(font, categoryName(key), x + 10, y + 1, penalty ? AugmentText.PENALTY
					: AugmentText.EXCLUSIVE_SYNERGIES.contains(key) ? AugmentText.EXCLUSIVE : MayhemUi.TEXT);
			String count = String.valueOf(categories.get(key));
			g.text(font, count, x + 6 + CATEGORY_WIDTH - font.width(count), y + 1, MayhemUi.TEXT_MUTED);
		}

		// 증강 목록
		int lx = listX();
		int right = x + PANEL_WIDTH - 10;
		g.fill(lx - 4, listTop() - 2, right + 4, listBottom(), MayhemUi.PANEL_INSET);
		if (visible.isEmpty()) {
			g.centeredText(font, Component.translatable("mayhem.admin.picker.empty"), (lx + right) / 2, listTop() + 6,
					MayhemUi.TEXT_MUTED);
		}
		AugmentEntry hover = augmentAt(g.mouseX(), g.mouseY());
		for (int i = 0; i < rows && i + listScroll < visible.size(); i++) {
			AugmentEntry entry = visible.get(i + listScroll);
			int y = listTop() + i * ROW;
			if (entry.id().equals(current)) {
				g.fill(lx - 4, y - 1, right + 4, y + ROW - 1, MayhemUi.withAlpha(MayhemUi.ACCENT, 0x40));
			} else if (entry == hover) {
				g.fill(lx - 4, y - 1, right + 4, y + ROW - 1, 0x20FFFFFF);
			}
			g.text(font, augmentName(entry.id()), lx, y + 1, MayhemUi.tierColor(entry.tier()));
			String id = entry.id().getPath();
			g.text(font, id, right - font.width(id), y + 1, MayhemUi.TEXT_MUTED);
		}

		super.extractRenderState(g);

		if (hover != null) {
			List<FormattedCharSequence> tooltip = new ArrayList<>();
			tooltip.add(Component.literal(hover.id().toString()).withColor(MayhemUi.TEXT_MUTED).getVisualOrderText());
			// 배틀로얄 추가 효과도 검색되므로 모드와 관계없이 보인다
			for (Component line : AugmentText.descriptionLines(hover.id(), true)) {
				tooltip.addAll(font.split(line, 220));
			}
			g.setTooltipForNextFrame(tooltip, g.mouseX(), g.mouseY());
		}
	}
}
