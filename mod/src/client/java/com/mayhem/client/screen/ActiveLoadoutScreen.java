package com.mayhem.client.screen;

import com.mayhem.client.AugmentKeys;
import com.mayhem.client.AugmentText;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.client.ClientSkillState;
import com.mayhem.client.fx.MayhemSounds;
import com.mayhem.client.ui.MayhemButton;
import com.mayhem.client.ui.MayhemUi;
import com.mayhem.network.ActiveLoadoutPayload;
import com.mayhem.network.ActiveStatePayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * 액티브 보관함(키 K). 위 3칸 = 사용 슬롯(R/V/Z), 아래 = 보관함(쓰지 않는 액티브).
 * <ul>
 * <li>보관함 스킬 클릭 → 슬롯 클릭: 장착(원래 있던 것은 보관함으로). 슬롯 스킬 클릭: 보관함으로.</li>
 * <li>드래그 앤 드롭: 슬롯 ↔ 슬롯(교환), 보관함 → 슬롯(장착), 슬롯 → 보관함(해제).</li>
 * <li>전투 중이거나 옮길 스킬(밀려나는 것 포함)이 쿨다운 중이면 막는다. 판정은 서버(skill/ActiveLoadout), 여기서는 미리 막고 알려 준다.</li>
 * </ul>
 */
public class ActiveLoadoutScreen extends Screen {
	private static final int PANEL_WIDTH = 276;
	private static final int SLOT = 30;
	private static final int SLOT_PITCH = 46;
	private static final int CELL = 26;
	private static final int COLUMNS = 9;
	private static final int DRAG_START = 4;
	private static final int REFRESH_TICKS = 20;

	private enum Kind { SLOT, STORAGE, STORAGE_AREA }

	private record Hit(Kind kind, int index) {
	}

	private @Nullable Identifier selected;
	private @Nullable Hit pressed;
	private double pressX;
	private double pressY;
	private boolean dragging;
	private int ticks;

	public ActiveLoadoutScreen() {
		super(Component.translatable("mayhem.active.loadout.title"));
	}

	@Override
	protected void init() {
		ClientPlayNetworking.send(new ActiveLoadoutPayload(com.mayhem.Mayhem.id("empty"), ActiveLoadoutPayload.REFRESH));
		addRenderableWidget(MayhemButton.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(width / 2 - 40, top() + panelHeight() - 26, 80, 20).build());
	}

	@Override
	public void tick() {
		// 전투 상태·쿨다운 표시를 서버 값으로 맞춘다
		if (++ticks % REFRESH_TICKS == 0) {
			ClientPlayNetworking.send(new ActiveLoadoutPayload(com.mayhem.Mayhem.id("empty"), ActiveLoadoutPayload.REFRESH));
		}
		if (selected != null && ClientSkillState.storage().stream().noneMatch(s -> s.augment().equals(selected))) {
			selected = null;
		}
	}

	// ---------- 배치 ----------

	private int rows() {
		return Math.max(1, (ClientSkillState.storage().size() + COLUMNS - 1) / COLUMNS);
	}

	private int panelHeight() {
		return 50 + SLOT + 14 + 22 + rows() * CELL + 44;
	}

	private int left() {
		return width / 2 - PANEL_WIDTH / 2;
	}

	private int top() {
		return Math.max(6, (height - panelHeight()) / 2);
	}

	private int slotX(int i) {
		// 칸 수(3, 무한의 건틀릿이면 4)에 맞춰 가운데 정렬
		return width / 2 - SLOT / 2 + Math.round((i - (ClientSkillState.slots().size() - 1) / 2F) * SLOT_PITCH);
	}

	private int slotY() {
		return top() + 50;
	}

	private int gridLeft() {
		return width / 2 - COLUMNS * CELL / 2;
	}

	private int gridTop() {
		return slotY() + SLOT + 14 + 22;
	}

	private int cellX(int index) {
		return gridLeft() + (index % COLUMNS) * CELL;
	}

	private int cellY(int index) {
		return gridTop() + (index / COLUMNS) * CELL;
	}

	/** 테스트용: 슬롯 i 가운데(GUI 좌표) */
	public int[] slotCenter(int i) {
		return new int[] {slotX(i) + SLOT / 2, slotY() + SLOT / 2};
	}

	/** 테스트용: 보관함 i번째 칸 가운데(GUI 좌표) */
	public int[] storageCenter(int i) {
		return new int[] {cellX(i) + CELL / 2 - 1, cellY(i) + CELL / 2 - 1};
	}

	/** 테스트용: 보관함 영역의 마지막 칸(비어 있으면 빈 자리) */
	public int[] storageEnd() {
		return storageCenter(rows() * COLUMNS - 1);
	}

	private @Nullable Hit hitAt(double mx, double my) {
		for (int i = 0; i < ClientSkillState.slots().size(); i++) {
			if (inside(mx, my, slotX(i), slotY(), SLOT, SLOT)) {
				return new Hit(Kind.SLOT, i);
			}
		}
		List<ActiveStatePayload.Slot> storage = ClientSkillState.storage();
		for (int i = 0; i < storage.size(); i++) {
			if (inside(mx, my, cellX(i), cellY(i), CELL - 2, CELL - 2)) {
				return new Hit(Kind.STORAGE, i);
			}
		}
		if (inside(mx, my, gridLeft() - 4, gridTop() - 4, COLUMNS * CELL + 6, rows() * CELL + 6)) {
			return new Hit(Kind.STORAGE_AREA, -1);
		}
		return null;
	}

	private static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	private static ActiveStatePayload.@Nullable Slot entry(@Nullable Hit hit) {
		if (hit == null) {
			return null;
		}
		List<ActiveStatePayload.Slot> list = switch (hit.kind()) {
			case SLOT -> ClientSkillState.slots();
			case STORAGE -> ClientSkillState.storage();
			case STORAGE_AREA -> List.of();
		};
		if (hit.index() < 0 || hit.index() >= list.size() || list.get(hit.index()).isEmpty()) {
			return null;
		}
		return list.get(hit.index());
	}

	private static int remaining(Hit hit) {
		return hit.kind() == Kind.SLOT ? ClientSkillState.remaining(hit.index()) : ClientSkillState.storageRemaining(hit.index());
	}

	private static int remainingOf(Identifier augment) {
		List<ActiveStatePayload.Slot> slots = ClientSkillState.slots();
		for (int i = 0; i < slots.size(); i++) {
			if (slots.get(i).augment().equals(augment)) {
				return ClientSkillState.remaining(i);
			}
		}
		List<ActiveStatePayload.Slot> storage = ClientSkillState.storage();
		for (int i = 0; i < storage.size(); i++) {
			if (storage.get(i).augment().equals(augment)) {
				return ClientSkillState.storageRemaining(i);
			}
		}
		return 0;
	}

	// ---------- 입력 ----------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		// 26.4는 SDL3 버튼 번호(왼쪽 = 1)를 쓴다. 번호를 직접 비교하지 않는다
		if (event.isLeftMouse()) {
			Hit hit = hitAt(event.x(), event.y());
			if (hit != null) {
				pressed = hit;
				pressX = event.x();
				pressY = event.y();
				dragging = false;
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (pressed != null && entry(pressed) != null && !dragging
				&& Math.abs(event.x() - pressX) + Math.abs(event.y() - pressY) > DRAG_START) {
			dragging = true;
			selected = null;
		}
		return pressed != null || super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		Hit press = pressed;
		pressed = null;
		if (press == null) {
			return super.mouseReleased(event);
		}
		Hit target = hitAt(event.x(), event.y());
		ActiveStatePayload.Slot source = entry(press);
		if (dragging) {
			dragging = false;
			if (source != null && target != null) {
				if (target.kind() == Kind.SLOT) {
					request(source.augment(), target.index());
				} else if (press.kind() == Kind.SLOT) {
					request(source.augment(), -1);
				}
			}
			return true;
		}
		click(press);
		return true;
	}

	private void click(Hit hit) {
		ActiveStatePayload.Slot entry = entry(hit);
		switch (hit.kind()) {
			case STORAGE -> {
				if (entry != null) {
					selected = entry.augment().equals(selected) ? null : entry.augment();
					MayhemSounds.select();
				}
			}
			case SLOT -> {
				if (selected != null) {
					request(selected, hit.index());
					selected = null;
				} else if (entry != null) {
					request(entry.augment(), -1);
				}
			}
			case STORAGE_AREA -> selected = null;
		}
	}

	/** 미리 막을 수 있는 경우는 막고, 아니면 서버에 요청한다. */
	private void request(Identifier augment, int slot) {
		if (ClientSkillState.inCombat()) {
			deny("mayhem.active.loadout.in_combat");
			return;
		}
		boolean cooling = remainingOf(augment) > 0;
		if (slot >= 0 && slot < ClientSkillState.slots().size()) {
			ActiveStatePayload.Slot displaced = ClientSkillState.slots().get(slot);
			if (displaced.augment().equals(augment)) {
				return;
			}
			cooling |= !displaced.isEmpty() && ClientSkillState.remaining(slot) > 0;
		}
		if (cooling) {
			deny("mayhem.active.loadout.cooldown");
			return;
		}
		ClientPlayNetworking.send(new ActiveLoadoutPayload(augment, slot));
		MayhemSounds.equip();
	}

	private void deny(String key) {
		MayhemSounds.denied();
		if (minecraft != null && minecraft.player != null) {
			minecraft.player.sendOverlayMessage(Component.translatable(key));
		}
	}

	// ---------- 그리기 ----------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		int x = left();
		int top = top();
		MayhemUi.panel(g, x, top, PANEL_WIDTH, panelHeight());
		g.fill(x, top, x + PANEL_WIDTH, top + 2, MayhemUi.ACCENT);
		g.text(font, title, x + 10, top + 10, MayhemUi.TEXT);
		g.text(font, Component.translatable("mayhem.active.loadout.hint"), x + 10, top + 24, MayhemUi.TEXT_MUTED);
		if (ClientSkillState.inCombat()) {
			Component combat = Component.translatable("mayhem.active.loadout.in_combat");
			g.text(font, combat, x + PANEL_WIDTH - 10 - font.width(combat), top + 10, MayhemUi.DANGER);
		}
		g.fill(x + 6, top + 38, x + PANEL_WIDTH - 6, top + 39, 0x30FFFFFF);

		Hit hover = hitAt(g.mouseX(), g.mouseY());
		List<ActiveStatePayload.Slot> slots = ClientSkillState.slots();
		for (int i = 0; i < slots.size(); i++) {
			Hit hit = new Hit(Kind.SLOT, i);
			boolean target = selected != null || dragging;
			drawCell(g, slots.get(i), hit, slotX(i), slotY(), SLOT, hit.equals(hover), target && hit.equals(hover));
			String key = AugmentKeys.ACTIVE[i].getTranslatedKeyMessage().getString();
			g.centeredText(font, key, slotX(i) + SLOT / 2, slotY() + SLOT + 3, MayhemUi.GOLD);
		}

		g.text(font, Component.translatable("mayhem.active.loadout.storage", ClientSkillState.storage().size()),
				gridLeft(), gridTop() - 12, MayhemUi.TEXT_DIM);
		g.fill(gridLeft() - 4, gridTop() - 4, gridLeft() + COLUMNS * CELL + 2, gridTop() + rows() * CELL + 2,
				dragging && hover != null && hover.kind() != Kind.SLOT && pressed != null && pressed.kind() == Kind.SLOT
						? 0x305FD7FF : MayhemUi.PANEL_INSET);
		List<ActiveStatePayload.Slot> storage = ClientSkillState.storage();
		if (storage.isEmpty()) {
			g.centeredText(font, Component.translatable("mayhem.active.loadout.empty"), width / 2, gridTop() + 8,
					MayhemUi.TEXT_MUTED);
		}
		for (int i = 0; i < storage.size(); i++) {
			Hit hit = new Hit(Kind.STORAGE, i);
			drawCell(g, storage.get(i), hit, cellX(i), cellY(i), CELL - 2, hit.equals(hover), false);
		}

		super.extractRenderState(g);

		// 끌고 있는 아이콘
		ActiveStatePayload.Slot dragged = dragging ? entry(pressed) : null;
		if (dragged != null) {
			drawIcon(g, dragged, g.mouseX() - 8, g.mouseY() - 8);
		} else if (hover != null) {
			ActiveStatePayload.Slot entry = entry(hover);
			if (entry != null) {
				tooltip(g, entry.augment());
			}
		}
	}

	private void drawCell(GuiGraphicsExtractor g, ActiveStatePayload.Slot slot, Hit hit, int x, int y, int size,
			boolean hovered, boolean dropTarget) {
		boolean isSelected = !slot.isEmpty() && slot.augment().equals(selected);
		boolean isDragged = dragging && hit.equals(pressed);
		int edge = isSelected ? MayhemUi.GOLD : dropTarget ? MayhemUi.ACCENT : hovered ? 0xFFFFFFFF : 0x60FFFFFF;
		g.fill(x, y, x + size, y + size, slot.isEmpty() ? 0x70101418 : 0xD0101418);
		MayhemUi.bevel(g, x, y, size, size, MayhemUi.withAlpha(edge, isSelected || dropTarget ? 0xFF : 0xA0), 0xA0000000);
		if (slot.isEmpty() || isDragged) {
			return;
		}
		drawIcon(g, slot, x + size / 2 - 8, y + size / 2 - 8);
		int remaining = remaining(hit);
		if (remaining > 0 && slot.cooldown() > 0) {
			float part = Math.clamp((float) remaining / slot.cooldown(), 0F, 1F);
			int cover = Math.round((size - 2) * part);
			g.fill(x + 1, y + size - 1 - cover, x + size - 1, y + size - 1, 0xB0000000);
			String seconds = String.valueOf((remaining + 19) / 20);
			g.centeredText(font, seconds, x + size / 2 + 1, y + size / 2 - 4, MayhemUi.TEXT);
		}
	}

	private static void drawIcon(GuiGraphicsExtractor g, ActiveStatePayload.Slot slot, int x, int y) {
		if (!slot.icon().isEmpty()) {
			g.fakeItem(slot.icon(), x, y);
		} else {
			MayhemUi.icon(g, MayhemUi.ICON_TOKEN, x, y);
		}
	}

	private void tooltip(GuiGraphicsExtractor g, Identifier augment) {
		List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(Component.translatable(AugmentText.key(augment)).withColor(MayhemUi.TEXT).getVisualOrderText());
		for (Component line : AugmentText.descriptionLines(augment, ClientAugmentState.battleRoyale())) {
			lines.addAll(font.split(line, 220));
		}
		g.setTooltipForNextFrame(lines, g.mouseX(), g.mouseY());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 연 단축키를 한 번 더 누르면 닫는다. */
	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		return ScreenToggle.closeOnKey(this, event, com.mayhem.client.AugmentKeys.LOADOUT) || super.keyPressed(event);
	}
}
