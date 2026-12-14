package com.mayhem.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mayhem.Mayhem;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;

/** 클라이언트 전용 설정(config/mayhem-client.json). 눈의 피로를 줄이기 위한 후처리 강도 조절을 포함한다. */
public final class ClientSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("mayhem-client.json");
	private static ClientSettings instance = new ClientSettings();

	/** 후처리 연출 강도. 셰이더 유니폼이 JSON 고정값이라 단계별 변형 파일로 구현한다. */
	public enum PostEffectLevel {
		OFF,
		LOW,
		MEDIUM,
		HIGH;

		public PostEffectLevel next() {
			return values()[(ordinal() + 1) % values().length];
		}

		public String suffix() {
			return name().toLowerCase(Locale.ROOT);
		}

		public String translationKey() {
			return "mayhem.settings.post_effect." + suffix();
		}
	}

	public PostEffectLevel postEffectLevel = PostEffectLevel.MEDIUM;
	/** 미니맵을 오른쪽 위에 둔다(기본 오른쪽 아래, 2026-12-14) */
	public boolean minimapTopRight = false;

	public static ClientSettings get() {
		return instance;
	}

	public static void load() {
		if (!Files.exists(FILE)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(FILE)) {
			ClientSettings loaded = GSON.fromJson(reader, ClientSettings.class);
			if (loaded != null) {
				if (loaded.postEffectLevel == null) {
					loaded.postEffectLevel = PostEffectLevel.MEDIUM;
				}
				instance = loaded;
			}
		} catch (IOException | RuntimeException e) {
			Mayhem.LOGGER.warn("Failed to read {}, using defaults", FILE, e);
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(instance, writer);
			}
		} catch (IOException e) {
			Mayhem.LOGGER.warn("Failed to save {}", FILE, e);
		}
	}
}
