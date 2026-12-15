package com.mayhem.test;

import com.mayhem.augment.AugmentService;
import com.mayhem.augment.CombatTracker;
import com.mayhem.client.AugmentKeys;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.client.screen.AugmentScreen;
import com.mayhem.game.StartEffects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * 게임을 끄지 않고 월드를 나갔다가 다른 월드를 열어도, 앞 월드의 서버 메모리 상태(전투 시각 등)가 남지 않는다.
 * 새 서버는 tick이 0부터라 남아 있으면 앞 월드에서 보낸 시간만큼 "전투 중"이 된다.
 */
public class WorldReopenClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(200);
			boolean inCombat = world.getServer().computeOnServer(s -> {
				var player = s.getPlayerList().getPlayers().getFirst();
				CombatTracker.mark(player);
				return CombatTracker.inCombat(player);
			});
			require(inCombat, "marked in the first world");
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			require(!world.getServer().computeOnServer(s -> CombatTracker.inCombat(s.getPlayerList().getPlayers().getFirst())),
					"combat does not carry over to a new world");
			world.getServer().runOnServer(s -> StartEffects.setMode(s, StartEffects.Mode.OFF));
			world.getServer().runCommand("mayhem start");
			context.waitFor(mc -> ClientAugmentState.tokens() == 1);
			context.getInput().pressKey(AugmentKeys.OPEN);
			context.waitForScreen(AugmentScreen.class);
			require(world.getServer().computeOnServer(s -> AugmentService.data(s.getPlayerList().getPlayers().getFirst()).offer().isPresent()),
					"offer opens right after the start");
			context.setScreen(() -> null);
			world.getServer().runCommand("mayhem reset");
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}