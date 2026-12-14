package com.mayhem.game;

import net.minecraft.world.level.border.WorldBorder;

/**
 * 배틀로얄 자기장을 "열린" 월드보더로 쓴다(2026-12-14): 열려 있으면 바닐라 경계 판정(블록 설치·파괴·상호작용·벽 충돌·
 * 경계 피해)이 모두 안쪽으로 취급되고, 표시(경계 벽 그림·경고)만 바닐라대로 남는다. 피해는 {@link BrBorder}가 준다.
 * 저장하지 않는 값이라 서버는 매 tick, 클라이언트는 배틀로얄 상태에 맞춰 다시 켠다.
 */
public interface OpenBorder {
	boolean mayhem$isOpen();

	void mayhem$setOpen(boolean open);

	static boolean isOpen(WorldBorder border) {
		return ((OpenBorder) border).mayhem$isOpen();
	}

	static void setOpen(WorldBorder border, boolean open) {
		((OpenBorder) border).mayhem$setOpen(open);
	}
}