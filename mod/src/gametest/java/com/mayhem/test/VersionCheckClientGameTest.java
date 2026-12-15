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
				// 배틀로얄 모드에서는 바닐라 스폰 보호를 끈다(관리자가 1명 이상 있어야 바닐라가 보호함)
				String protection = server.computeOnServer(s -> {
					var op = new net.minecraft.server.players.NameAndId(new java.util.UUID(1, 2), "someone");
					var player = s.getPlayerList().getPlayers().getFirst();
					var state = com.mayhem.game.GameState.get(s);
					boolean wasBattleRoyale = state.battleRoyale();
					((net.minecraft.server.dedicated.DedicatedServer) s).setSpawnProtectionRadius(16);
					// 테스트 도구가 접속한 플레이어를 관리자로 만든다: 관리자는 보호를 받지 않으므로 잠시 뗀다
					s.getPlayerList().op(op);
					s.getPlayerList().deop(player.nameAndId());
					var spawn = s.overworld().getRespawnData().pos();
					state.setBattleRoyale(false);
					boolean survival = s.isUnderSpawnProtection(s.overworld(), spawn, player);
					state.setBattleRoyale(true);
					boolean battleRoyale = s.isUnderSpawnProtection(s.overworld(), spawn, player);
					state.setBattleRoyale(wasBattleRoyale);
					s.getPlayerList().op(player.nameAndId());
					s.getPlayerList().deop(op);
					return survival + "/" + battleRoyale;
				});
				require(protection.equals("true/false"), "spawn protection survival/battle royale: " + protection);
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
