package com.mayhem.client.ui;

import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

/**
 * 몬스터 진영 그룹의 대표 몬스터 얼굴(바닐라 엔티티 텍스처의 머리 앞면을 잘라 그린다, 새 그림 없음).
 * 뽑기 연출·H 메뉴 몬스터 탭에서 쓴다. 모르는 그룹은 공용(위더 스켈레톤) 얼굴.
 */
public final class MonsterFaces {
	/** 텍스처의 머리 앞면 영역(u, v, 너비, 높이)과 텍스처 크기. */
	private record Face(Identifier texture, int u, int v, int width, int height, int textureWidth, int textureHeight) {
	}

	private static final Face ALL = face("skeleton/wither_skeleton", 8, 8, 8, 8, 64, 32);
	private static final Map<String, Face> FACES = Map.of(
			"all", ALL,
			"undead", face("zombie/zombie", 8, 8, 8, 8, 64, 64),
			"creature", face("creeper/creeper", 8, 8, 8, 8, 64, 32),
			"nether", face("piglin/piglin", 8, 8, 10, 8, 64, 64),
			"illager", face("illager/pillager", 8, 8, 8, 10, 64, 64));

	private MonsterFaces() {
	}

	private static Face face(String path, int u, int v, int width, int height, int textureWidth, int textureHeight) {
		return new Face(Identifier.withDefaultNamespace("textures/entity/" + path + ".png"), u, v, width, height,
				textureWidth, textureHeight);
	}

	/** 그룹 얼굴을 size 높이로(가로는 비율대로, 가운데 맞춤) 그린다. 테두리 포함. */
	public static void draw(GuiGraphicsExtractor g, Identifier group, int x, int y, int size, int argb) {
		Face face = FACES.getOrDefault(group.getPath(), ALL);
		int w = Math.round(size * face.width() / (float) face.height());
		int h = size;
		if (w > size) {
			h = Math.round(size * face.height() / (float) face.width());
			w = size;
		}
		int fx = x + (size - w) / 2;
		int fy = y + (size - h) / 2;
		g.fill(fx - 1, fy - 1, fx + w + 1, fy + h + 1, MayhemUi.withAlpha(0xFF101010, (argb >>> 24) & 0xFF));
		g.blit(GuiPipeline.TEXTURED, face.texture(), fx, fy, face.u(), face.v(), w, h, face.width(), face.height(),
				face.textureWidth(), face.textureHeight(), argb);
	}
}
