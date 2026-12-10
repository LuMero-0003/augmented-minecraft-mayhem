package com.mayhem.test;

import com.mayhem.network.VersionCheck;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** 접속 시 버전 확인: 데디케이티드 서버에 같은 버전은 접속, MAJOR.MINOR가 다르면 월드에 들어오기 전에 거부. */
public class VersionCheckClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestDedicatedServerContext server = context.worldBuilder().createServer()) {
			// 같은 버전(PATCH만 다른 것도 허용)
			VersionCheck.testClientVersion = bumpPatch(VersionCheck.current());
			try (TestDedicatedServerConnection connection = server.connect()) {
				require(context.computeOnClient(mc -> mc.player != null), "joined with patch difference");
			}

			// MINOR가 다르면 거부
			VersionCheck.testClientVersion = "0.99.0";
			int port = server.computeOnServer(s -> s.getPort());
			context.runOnClient(mc -> ConnectScreen.startConnecting(mc.gui.screen(), mc,
					ServerAddress.parseString("localhost:" + port),
					new ServerData("localhost", "localhost:" + port, ServerData.Type.OTHER), false, null));
			context.waitForScreen(DisconnectedScreen.class);
			String message = context.computeOnClient(mc -> mc.gui.screen().getNarrationMessage().getString());
			require(message.contains("0.99.0") && message.contains(VersionCheck.current()),
					"disconnect message names both versions: " + message);
			require(context.computeOnClient(mc -> mc.player == null), "never entered the world");
			context.takeScreenshot(TestScreenshotOptions.of("version_mismatch"));
			context.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
		} finally {
			VersionCheck.testClientVersion = null;
		}
		require(VersionCheck.compatible("1.2.0", "1.2.9") && !VersionCheck.compatible("1.2.0", "1.3.0")
				&& !VersionCheck.compatible("1.2.0", "2.2.0") && !VersionCheck.compatible("1.2.0", "garbage"),
				"MAJOR.MINOR rule");
	}

	private static String bumpPatch(String version) {
		String[] parts = version.split("\\.");
		return parts[0] + "." + parts[1] + "." + (Integer.parseInt(parts[2].replaceAll("\\D.*", "")) + 1);
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
