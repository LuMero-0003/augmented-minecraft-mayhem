package com.mayhem.client.screen;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

/** 모드 메뉴는 연 단축키를 한 번 더 누르면 닫힌다(입력 칸에 글을 쓰는 중이면 그대로 입력). */
final class ScreenToggle {
	private ScreenToggle() {
	}

	static boolean closeOnKey(Screen screen, KeyEvent event, KeyMapping key) {
		if (key.isUnbound() || !key.matches(event)) {
			return false;
		}
		if (screen.getFocused() instanceof EditBox box && box.isFocused()) {
			return false;
		}
		screen.onClose();
		return true;
	}
}
