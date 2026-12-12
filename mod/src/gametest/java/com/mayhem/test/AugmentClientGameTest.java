package com.mayhem.test;

import com.mayhem.Mayhem;
import com.mayhem.augment.AugmentService;
import com.mayhem.augment.PlayerAugmentData;
import com.mayhem.client.AugmentKeys;
import com.mayhem.client.ClientAugmentState;
import com.mayhem.client.ClientSettings;
import com.mayhem.client.screen.AdminScreen;
import com.mayhem.client.screen.AugmentScreen;
import com.mayhem.client.screen.AugmentStatusScreen;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import com.mayhem.game.GameState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

/** 실제 클라이언트로 키 입력 → 선택 화면 → 리롤·선택·내려놓기 → 등장 연출을 검증한다. */
public class AugmentClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> ClientSettings.get().postEffectLevel = ClientSettings.PostEffectLevel.MEDIUM);
		// 실제 플레이에 가까운 화면: 창 1920×1080(build.gradle runClientGameTest 인자), GUI 배율 3(GUI 공간 640×360)
		context.runOnClient(mc -> {
			mc.options.guiScale().set(3);
			mc.resizeGui();
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender(true, TestServerConnection.DEFAULT_CHUNK_LOAD_TIMEOUT);
			world.getServer().runCommand("mayhem start");
			// 임시 증강은 다이아가 3개뿐이라 리롤 후보가 없을 수 있다 → 철(5개)만 나오게 고정
			world.getServer().runOnServer(s -> GameState.get(s).setTierWeights(new com.mayhem.augment.TierWeights(1, 0, 0)));
			world.getServer().runCommand("mayhem augment grant @a 3");
			// 시작 선택권 1개 + 지급 3개
			context.waitFor(mc -> ClientAugmentState.tokens() == 4);

			// 1) 키로 열기 → 서버가 후보 제시 → 화면 + 등장 연출
			context.getInput().pressKey(AugmentKeys.OPEN);
			context.waitForScreen(AugmentScreen.class);
			context.waitFor(mc -> appliedMayhemEffects(mc).stream().anyMatch(id -> id.getPath().contains("_medium_f")));
			context.takeScreenshot(TestScreenshotOptions.of("augment_screen"));

			// 2) 리롤: 첫 칸이 리롤 처리되고 버튼이 비활성화된다
			context.clickScreenButton("Reroll");
			context.waitFor(mc -> ClientAugmentState.offer().map(o -> o.slots().get(0).rerolled()).orElse(false));
			require(world.getServer().computeOnServer(s -> data(s).offer().orElseThrow().slots().get(0).rerolled()),
					"server marked slot 0 rerolled");

			context.waitTicks(15);
			context.takeScreenshot(TestScreenshotOptions.of("augment_rerolled"));

			// 3) 선택: 카드를 클릭하면 화면 닫힘, 서버에 1개 보유
			net.minecraft.resources.Identifier pickId = context.computeOnClient(mc ->
					ClientAugmentState.offer().orElseThrow().slots().get(1).augment());
			String pickName = context.computeOnClient(mc -> com.mayhem.client.screen.AugmentCard.name(pickId).getString());
			context.clickScreenButton(pickName);
			context.waitFor(mc -> mc.gui.screen() == null);
			// 주사위류는 고르면 증강을 더 주므로 개수가 아니라 고른 증강 보유로 확인
			require(world.getServer().computeOnServer(s -> data(s).owned().containsKey(pickId)), "picked augment owned");

			// 4) 연출 OFF + 다시 열기 → 내려놓기: 후보는 서버에 남는다
			context.waitFor(mc -> appliedMayhemEffects(mc).isEmpty());
			context.runOnClient(mc -> ClientSettings.get().postEffectLevel = ClientSettings.PostEffectLevel.OFF);
			context.getInput().pressKey(AugmentKeys.OPEN);
			context.waitForScreen(AugmentScreen.class);
			context.waitTicks(5);
			require(context.computeOnClient(mc -> appliedMayhemEffects(mc).isEmpty()), "no effect when setting is off");
			context.clickScreenButton("Put down");
			context.waitFor(mc -> mc.gui.screen() == null);
			require(world.getServer().computeOnServer(s -> data(s).offer().isPresent()), "offer kept after put down");

			// 5) 다시 열면 같은 후보가 바로 뜬다(선택권 추가 소모 없음)
			int tokensBefore = world.getServer().computeOnServer(s -> data(s).tokens());
			context.getInput().pressKey(AugmentKeys.OPEN);
			context.waitForScreen(AugmentScreen.class);
			context.waitTicks(5);
			require(world.getServer().computeOnServer(s -> data(s).tokens()) == tokensBefore, "reopen does not consume token");
			context.setScreen(() -> null);

			// 6) 경험치 → 레벨업 → HUD 막대, 현황 화면(H)에 보유 증강·시너지 표시
			world.getServer().runCommand("mayhem augment xp @a 60");
			context.waitFor(mc -> ClientAugmentState.xp().level() == 1);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("xp_hud"));
			context.getInput().pressKey(AugmentKeys.STATUS);
			context.waitForScreen(AugmentStatusScreen.class);
			context.waitFor(mc -> ClientAugmentState.roster().players().size() == 1
					&& !ClientAugmentState.roster().players().getFirst().owned().isEmpty());
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("status_screen"));
			// 툴팁: 증강(이름 + 설명 줄, 등급 문구 없음, 야생에서는 배틀로얄 추가 효과 숨김), 시너지(단계별 줄·활성 색)
			world.getServer().runCommand("mayhem augment give @a mayhem:burning_pick");
			world.getServer().runCommand("mayhem augment give @a mayhem:sharp_edge");
			world.getServer().runCommand("mayhem augment give @a mayhem:vampiric_strike");
			context.waitFor(mc -> ClientAugmentState.roster().players().getFirst().owned().size() == 4);
			require(context.computeOnClient(mc -> com.mayhem.client.AugmentText.descriptionLines(Mayhem.id("burning_pick"), true).size()
					== com.mayhem.client.AugmentText.descriptionLines(Mayhem.id("burning_pick"), false).size() + 1),
					"battle royale bonus line only in battle royale");
			double gui = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			context.getInput().setCursorPos(150 * gui, 92 * gui);
			context.waitTicks(3);
			context.takeScreenshot(TestScreenshotOptions.of("status_tooltip_augment"));
			// 시너지 열 x = 왼쪽 여백(목록 폭 + 20) + 증강 열 폭((화면 폭 - 왼쪽 - 10) / 2), AugmentStatusScreen 배치와 같음
			int guiWidth = context.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
			int statusLeft = AugmentStatusScreen.LIST_WIDTH + 20;
			int synergyX = statusLeft + (guiWidth - statusLeft - 10) / 2 + 20;
			for (int row = 0; row < 3; row++) {
				context.getInput().setCursorPos(synergyX * gui, (80 + 12 * row) * gui);
				context.waitTicks(3);
				context.takeScreenshot(TestScreenshotOptions.of("status_tooltip_synergy_" + row));
			}
			// 연 단축키(H)를 한 번 더 누르면 닫힌다
			context.getInput().pressKey(AugmentKeys.STATUS);
			context.waitFor(mc -> mc.gui.screen() == null);
			for (String id : List.of("burning_pick", "sharp_edge", "vampiric_strike")) {
				world.getServer().runCommand("mayhem augment remove @a mayhem:" + id);
			}

			// 7) 위협도 3에서 소환한 몹은 강화 + ★ 이름 표시(조준 시 보임). 확률 판정(기본 50%)이 실패하지 않게 100%로 고정
			world.getServer().runOnServer(s -> GameState.get(s).setMonsterRules(
					new com.mayhem.monster.MonsterRules(true, 6000, 3, 1F, 5)));
			world.getServer().runCommand("mayhem monster threat 3");
			world.getServer().runCommand("execute as @p at @s rotated ~ 0 run summon minecraft:husk ^ ^ ^3");
			context.waitTicks(3);
			require(world.getServer().computeOnServer(s -> s.overworld().getEntities(
					net.minecraft.world.entity.EntityTypes.HUSK, e -> true).stream()
					.anyMatch(h -> !com.mayhem.monster.MonsterAugments.applied(h).isEmpty())), "summoned husk is elite");
			world.getServer().runOnServer(s -> GameState.get(s).setMonsterRules(com.mayhem.monster.MonsterRules.DEFAULT));
			context.takeScreenshot(TestScreenshotOptions.of("elite_mob"));

			// 7b) 효과 엔진 2차: 미개봉 전리품 상자 강조(벽 너머 테두리) + 탐험가의 나침반 1회 지급
			world.getServer().runCommand("kill @e[type=minecraft:husk]");
			world.getServer().runOnServer(s -> {
				var p = s.getPlayerList().getPlayers().getFirst();
				var level = s.overworld();
				var facing = p.getDirection();
				net.minecraft.core.BlockPos chest = p.blockPosition().relative(facing, 5);
				level.setBlockAndUpdate(chest, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
				((net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chest))
						.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON, 1L);
				net.minecraft.core.BlockPos wall = p.blockPosition().relative(facing, 3);
				for (int side = -2; side <= 2; side++) {
					for (int y = 0; y <= 2; y++) {
						level.setBlockAndUpdate(wall.relative(facing.getClockWise(), side).above(y),
								net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
					}
				}
			});
			world.getServer().runCommand("mayhem augment give @a mayhem_test:t_explorer");
			context.waitFor(mc -> !com.mayhem.client.LootSenseClient.positions().isEmpty());
			require(context.computeOnClient(mc -> mc.player.getInventory().contains(
					new ItemStack(com.mayhem.item.ModItems.EXPLORER_COMPASS))), "explorer compass granted");
			context.waitTicks(3);
			context.takeScreenshot(TestScreenshotOptions.of("loot_sense"));
			world.getServer().runCommand("mayhem augment remove @a mayhem_test:t_explorer");
			context.waitFor(mc -> com.mayhem.client.LootSenseClient.positions().isEmpty());
			world.getServer().runCommand("clear @a mayhem:explorer_compass");

			// 7b) 새 스킬 후처리 연출(셰이더 로드 확인은 runClientGameTest 로그) + 치명타 피해량 표시
			context.runOnClient(mc -> ClientSettings.get().postEffectLevel = ClientSettings.PostEffectLevel.HIGH);
			for (String cue : java.util.List.of("crit", "thorns", "lightning", "spin_slash", "breath")) {
				context.runOnClient(mc -> {
					com.mayhem.client.fx.VisualCueManager.stop();
					com.mayhem.client.fx.VisualCueManager.play(cue, 12);
				});
				context.waitTicks(3);
				require(context.computeOnClient(mc -> mc.gameRenderer.getAppliedPostEffects().stream()
						.anyMatch(id -> id.getPath().startsWith("skill/" + cue + "_high_f"))), "cue applied: " + cue);
				context.takeScreenshot(TestScreenshotOptions.of("cue_" + cue));
			}
			context.runOnClient(mc -> com.mayhem.client.fx.VisualCueManager.stop());
			context.runOnClient(mc -> ClientSettings.get().postEffectLevel = ClientSettings.PostEffectLevel.OFF);
			world.getServer().runCommand("execute as @p at @s run summon minecraft:cow ^ ^ ^2 {NoAI:1b}");
			world.getServer().runOnServer(s -> {
				var p = s.getPlayerList().getPlayers().getFirst();
				var cow = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class,
						p.getBoundingBox().inflate(4)).getFirst();
				p.getAttribute(com.mayhem.augment.ModAttributes.CRIT_CHANCE).setBaseValue(1);
				cow.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(p), 4);
				p.getAttribute(com.mayhem.augment.ModAttributes.CRIT_CHANCE).setBaseValue(0.2);
			});
			context.waitTicks(5);
			context.takeScreenshot(TestScreenshotOptions.of("damage_number_crit"));
			world.getServer().runCommand("kill @e[type=minecraft:cow]");

			// 8) 관리자 메뉴: M 키 → 게임 탭 → 증강 탭에서 철 가중치 수정·적용 → 플레이어 탭에서 선택권 지급
			world.getServer().runCommand("kill @e[type=minecraft:husk]");
			// 통합 서버에는 op 명령이 없으므로 PlayerList로 직접 권한을 준다.
			world.getServer().runOnServer(s -> {
				var list = s.getPlayerList();
				var player = list.getPlayers().getFirst();
				list.op(player.nameAndId());
				list.sendPlayerPermissionLevel(player);
			});
			context.waitTicks(5);
			context.getInput().pressKey(AugmentKeys.ADMIN);
			context.waitForScreen(AdminScreen.class);
			context.takeScreenshot(TestScreenshotOptions.of("admin_game"));
			context.clickScreenButton("Augments");
			context.runOnClient(mc -> mc.gui.screen().children().stream()
					.filter(w -> w instanceof EditBox).map(w -> (EditBox) w).findFirst().orElseThrow().setValue("70"));
			context.waitTick();
			context.clickScreenButton("Apply");
			require(waitServer(context, world, s -> GameState.get(s).tierWeights().iron() == 70 && GameState.get(s).tierWeights().gold() == 0), "iron weight applied");
			context.takeScreenshot(TestScreenshotOptions.of("admin_augment"));
			int tokensBeforeGive = world.getServer().computeOnServer(s -> data(s).tokens());
			context.clickScreenButton("Players");
			context.clickScreenButton("+Tok");
			require(waitServer(context, world, s -> data(s).tokens() == tokensBeforeGive + 1), "admin gave a token");
			// G4 디버그: 선택한 증강 지급(+A) → 제거(-A), 다이아 후보 강제 제시
			// 앞서 무작위로 고른 증강이 목록 첫 증강(최대 중첩)이면 +A가 늘지 않으므로 보유 증강을 비운다
			world.getServer().runOnServer(s -> {
				var p = s.getPlayerList().getPlayers().getFirst();
				for (var id : java.util.List.copyOf(data(s).owned().keySet())) {
					AugmentService.removeAugment(p, id, 99);
				}
			});
			int ownedBefore = world.getServer().computeOnServer(s -> data(s).owned().size());
			// 증강 선택기: 선택 버튼(플레이어 탭 y=78, 폭 176) → 시너지 카테고리 → 검색 → 클릭으로 선택
			double pickerGui = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			// 실제 왼쪽 클릭(26.4 SDL3: 왼쪽 = 1)으로 연다
			int[] pickerButton = context.computeOnClient(mc -> mc.gui.screen().children().stream()
					.filter(w -> w instanceof net.minecraft.client.gui.components.Button b && b.getY() == 78 && b.getWidth() == 176)
					.map(w -> (net.minecraft.client.gui.components.Button) w)
					.map(b -> new int[] {b.getX() + b.getWidth() / 2, b.getY() + 9}).findFirst().orElseThrow());
			context.getInput().setCursorPos(pickerButton[0] * pickerGui, pickerButton[1] * pickerGui);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitForScreen(com.mayhem.client.screen.AugmentPickerScreen.class);
			// 카테고리 목록에서 광부 줄을 실제로 클릭(카테고리 x = 왼쪽 + 10, 줄 = 위 16 + 44 + 12 × 순서)
			int[] minerRow = context.computeOnClient(mc -> {
				var picker = (com.mayhem.client.screen.AugmentPickerScreen) mc.gui.screen();
				return new int[] {(picker.width - 420) / 2 + 40, 16 + 44 + 12 * picker.categoryIndex("miner") + 5};
			});
			context.getInput().setCursorPos(minerRow[0] * pickerGui, minerRow[1] * pickerGui);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("admin_picker_miner"));
			require(context.computeOnClient(mc -> {
				var visible = ((com.mayhem.client.screen.AugmentPickerScreen) mc.gui.screen()).visible();
				return !visible.isEmpty() && visible.stream().allMatch(e -> e.tags().contains("miner"));
			}), "miner category lists only miner augments");
			context.runOnClient(mc -> ((com.mayhem.client.screen.AugmentPickerScreen) mc.gui.screen()).selectCategory(""));
			context.getInput().typeChars("vampiric");
			context.waitFor(mc -> mc.gui.screen() instanceof com.mayhem.client.screen.AugmentPickerScreen picker
					&& picker.visible().size() == 1);
			context.takeScreenshot(TestScreenshotOptions.of("admin_picker_search"));
			// 첫 줄 클릭(목록 x = 왼쪽 + 148, y = 위 16 + 44)
			int[] firstRow = context.computeOnClient(mc -> new int[] {(mc.gui.screen().width - 420) / 2 + 160, 16 + 44 + 5});
			context.getInput().setCursorPos(firstRow[0] * pickerGui, firstRow[1] * pickerGui);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitForScreen(AdminScreen.class);
			context.clickScreenButton("+A");
			require(waitServer(context, world, s -> data(s).owned().size() == ownedBefore + 1
					&& data(s).owned().containsKey(Mayhem.id("vampiric_strike"))), "admin gave the picked augment");
			context.clickScreenButton("-A");
			require(waitServer(context, world, s -> data(s).owned().size() == ownedBefore), "admin removed the augment");
			context.clickScreenButton("Offer");
			require(waitServer(context, world, s -> data(s).offer().map(o -> o.tier() == com.mayhem.augment.AugmentTier.DIAMOND)
					.orElse(false)), "admin forced a diamond offer");
			context.takeScreenshot(TestScreenshotOptions.of("admin_players"));
			context.clickScreenButton("Monsters");
			context.takeScreenshot(TestScreenshotOptions.of("admin_monster"));

			// 9) 클리어 조건: 대기실로 → 클리어 탭에서 "다이아몬드 1개 모으기" 추가 → 시작 → HUD → 달성 시 종료
			context.clickScreenButton("Game");
			context.clickScreenButton("Back to lobby");
			require(waitServer(context, world, s -> GameState.get(s).phase() == com.mayhem.game.GamePhase.LOBBY), "lobby");
			context.waitTicks(2);
			context.clickScreenButton("Clear");
			context.clickScreenButton("Kill mob");
			context.runOnClient(mc -> mc.gui.screen().children().stream()
					.filter(w -> w instanceof EditBox).map(w -> (EditBox) w).skip(1).findFirst().orElseThrow().setValue("1"));
			context.clickScreenButton("+");
			require(waitServer(context, world, s -> GameState.get(s).clearSettings().conditions().size() == 1),
					"condition added from admin menu");
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("admin_clear"));
			context.setScreen(() -> null);
			world.getServer().runCommand("mayhem start");
			context.waitFor(mc -> com.mayhem.client.ClearHud.state() != null
					&& com.mayhem.client.ClearHud.state().phase() == com.mayhem.game.GamePhase.RUNNING
					&& com.mayhem.client.ClearHud.state().entries().size() == 1);
			context.takeScreenshot(TestScreenshotOptions.of("clear_hud"));
			world.getServer().runCommand("give @a minecraft:diamond 1");
			require(waitServer(context, world, s -> GameState.get(s).phase() == com.mayhem.game.GamePhase.ENDED),
					"collecting the diamond clears the game");
			context.waitFor(mc -> com.mayhem.client.ClearHud.state().phase() == com.mayhem.game.GamePhase.ENDED);
			// 종료 시 결과 화면이 열린다(스킨 머리·처치·사망·레벨·증강)
			context.waitForScreen(com.mayhem.client.screen.GameResultScreen.class);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("game_result"));
			context.setScreen(() -> null);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("cleared"));

			// 10) 배틀로얄: 짧은 설정으로 시작 → HUD → 자기장 축소 → 사망 2번(목숨 2) → 관전·종료 → 대기실 복귀 시 복원
			world.getServer().runCommand("mayhem reset");
			require(waitServer(context, world, s -> GameState.get(s).phase() == com.mayhem.game.GamePhase.LOBBY), "lobby");
			world.getServer().runCommand("mayhem mode battle_royale on");
			double originalBorder = world.getServer().computeOnServer(s -> s.overworld().getWorldBorder().getSize());
			context.getInput().pressKey(AugmentKeys.ADMIN);
			context.waitForScreen(AdminScreen.class);
			context.clickScreenButton("Royale");
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("admin_battle_royale"));
			context.setScreen(() -> null);
			world.getServer().runOnServer(s -> GameState.get(s).setBattleRoyaleSettings(
					new com.mayhem.game.BattleRoyaleSettings(2, 200, 100, 2, 2, 3, 3, 0.5F, 50, 25, 2, true)));
			world.getServer().runCommand("mayhem start");
			context.waitFor(mc -> com.mayhem.client.BattleRoyaleHud.state().active());
			context.waitTicks(5);
			context.takeScreenshot(TestScreenshotOptions.of("br_hud"));
			require(waitServer(context, world, s -> GameState.get(s).battleRoyaleRun().shrinksStarted() >= 1)
					|| waitServer(context, world, s -> GameState.get(s).battleRoyaleRun().shrinksStarted() >= 1),
					"border shrink started");
			context.waitTicks(20);
			context.takeScreenshot(TestScreenshotOptions.of("br_shrink"));

			for (int death = 1; death <= 2; death++) {
				world.getServer().runCommand("kill @a");
				context.waitForScreen(net.minecraft.client.gui.screens.DeathScreen.class);
				context.waitTicks(30);
				context.clickScreenButton("Respawn");
				if (death == 2) {
					// 마지막 사망으로 끝나면 결과 화면은 부활 뒤에 열린다
					context.waitForScreen(com.mayhem.client.screen.GameResultScreen.class);
					require(context.computeOnClient(mc -> ((com.mayhem.client.screen.GameResultScreen) mc.gui.screen())
							.result().players().getFirst().deaths()) == 2, "final death counted in result");
					context.waitTicks(2);
					context.takeScreenshot(TestScreenshotOptions.of("br_result"));
					context.setScreen(() -> null);
				}
				context.waitFor(mc -> mc.gui.screen() == null && mc.player != null && mc.player.isAlive());
				context.waitTicks(5);
			}
			require(waitServer(context, world, s -> GameState.get(s).phase() == com.mayhem.game.GamePhase.ENDED),
					"no survivors ends the game");
			require(world.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().gameMode()
					== net.minecraft.world.level.GameType.SPECTATOR), "eliminated player spectates");
			context.waitTicks(25);
			context.takeScreenshot(TestScreenshotOptions.of("br_eliminated"));

			world.getServer().runCommand("mayhem reset");
			require(waitServer(context, world, s -> s.overworld().getWorldBorder().getSize() == originalBorder
					&& s.getPlayerList().getPlayers().getFirst().gameMode() == net.minecraft.world.level.GameType.SURVIVAL),
					"border and game mode restored on reset");
			world.getServer().runCommand("mayhem mode battle_royale off");

			// 11) 상점·포기: 시작 → 조각 지급 → B로 상점 열어 경험치 꾸러미 구매 → 후보 포기로 조각 획득
			world.getServer().runCommand("mayhem start");
			require(waitServer(context, world, s -> GameState.get(s).phase() == com.mayhem.game.GamePhase.RUNNING), "running");
			// 새 게임 시작 시 이전 게임의 증강·선택권·경험치·조각이 모두 초기화된다
			// (시작 선택권 1개는 새로 받는다)
			require(world.getServer().computeOnServer(s -> data(s).owned().isEmpty() && data(s).tokens() == 1
					&& data(s).xp() == 0 && data(s).fragments() == 0), "new game reset player data");
			context.waitFor(mc -> ClientAugmentState.tokens() == 1 && ClientAugmentState.xp().xp() == 0);
			int fragmentsBefore = world.getServer().computeOnServer(s -> data(s).fragments());
			world.getServer().runOnServer(s -> AugmentService.addFragments(s.getPlayerList().getPlayers().getFirst(), 8));
			context.getInput().pressKey(AugmentKeys.SHOP);
			context.waitForScreen(com.mayhem.client.screen.ShopScreen.class);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("shop"));
			context.clickScreenButton("2");
			require(waitServer(context, world, s -> data(s).fragments() == fragmentsBefore + 6), "bought xp bundle");
			context.getInput().pressKey(AugmentKeys.SHOP);
			context.waitFor(mc -> mc.gui.screen() == null);

			world.getServer().runOnServer(s -> AugmentService.grantTokens(s.getPlayerList().getPlayers().getFirst(), 1));
			context.waitFor(mc -> ClientAugmentState.tokens() > 0 || ClientAugmentState.offer().isPresent());
			context.getInput().pressKey(AugmentKeys.OPEN);
			context.waitForScreen(AugmentScreen.class);
			context.waitTicks(10);
			context.takeScreenshot(TestScreenshotOptions.of("augment_forfeit"));
			context.clickScreenButton("Forfeit +1");
			require(waitServer(context, world, s -> data(s).fragments() == fragmentsBefore + 7 && data(s).offer().isEmpty()),
					"forfeit gives an iron fragment");
			context.waitFor(mc -> mc.gui.screen() == null);

			// 12) 디자인 확인용: 다이아·네더라이트 등장 연출(HIGH) 중간 프레임과 카드 화면
			context.runOnClient(mc -> ClientSettings.get().postEffectLevel = ClientSettings.PostEffectLevel.HIGH);
			for (String tier : List.of("diamond", "netherite")) {
				if (tier.equals("diamond")) {
					world.getServer().runOnServer(s -> GameState.get(s).setTierWeights(new com.mayhem.augment.TierWeights(0, 0, 1)));
					world.getServer().runOnServer(s -> AugmentService.grantTokens(s.getPlayerList().getPlayers().getFirst(), 1));
					context.waitFor(mc -> ClientAugmentState.tokens() > 0);
					context.getInput().pressKey(AugmentKeys.OPEN);
				} else {
					// 네더라이트는 추첨에서 제외되므로 서버에서 직접 후보를 연다
					world.getServer().runOnServer(s -> {
						net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
						p.setAttached(com.mayhem.augment.ModAttachments.PLAYER_AUGMENTS, AugmentService.data(p).withOffer(
								java.util.Optional.of(new com.mayhem.augment.AugmentOffer(com.mayhem.augment.AugmentTier.NETHERITE,
										List.of(new com.mayhem.augment.AugmentOffer.Slot(Mayhem.id("ancient_core"), false))))));
						com.mayhem.network.AugmentNetworking.sync(p);
					});
					context.getInput().pressKey(AugmentKeys.OPEN);
				}
				context.waitForScreen(AugmentScreen.class);
				context.waitTicks(4);
				context.takeScreenshot(TestScreenshotOptions.of("reveal_" + tier + "_early"));
				context.waitTicks(5);
				context.takeScreenshot(TestScreenshotOptions.of("reveal_" + tier + "_mid"));
				context.waitTicks(20);
				context.takeScreenshot(TestScreenshotOptions.of("cards_" + tier));
				context.clickScreenButton("Forfeit +" + (tier.equals("diamond") ? 4 : 8));
				context.waitFor(mc -> mc.gui.screen() == null);
			}

			// 13) 효과 엔진: 액티브 단축바 + 스킬 연출(돌진·충격파·광폭화) + 조건형 패시브(기사회생)
			world.getServer().runOnServer(s -> {
				net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				var data = AugmentService.data(p);
				for (String id : List.of("dash", "shockwave", "berserk", "second_wind")) {
					data = data.withAddedStack(Mayhem.id(id));
				}
				p.setAttached(com.mayhem.augment.ModAttachments.PLAYER_AUGMENTS, data);
				com.mayhem.skill.SkillService.sync(p);
				p.getInventory().setSelectedSlot(0);
			});
			context.waitFor(mc -> com.mayhem.client.ClientSkillState.filledSlots() == 3);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("active_bar"));
			context.getInput().pressKey(AugmentKeys.ACTIVE[0]);
			context.waitFor(mc -> appliedMayhemEffects(mc).stream().anyMatch(id -> id.getPath().startsWith("skill/dash")));
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("skill_dash"));
			context.waitTicks(20);
			context.getInput().pressKey(AugmentKeys.ACTIVE[1]);
			context.waitFor(mc -> appliedMayhemEffects(mc).stream().anyMatch(id -> id.getPath().startsWith("skill/shockwave")));
			context.waitTicks(4);
			context.takeScreenshot(TestScreenshotOptions.of("skill_shockwave"));
			context.waitTicks(20);
			context.getInput().pressKey(AugmentKeys.ACTIVE[2]);
			context.waitFor(mc -> appliedMayhemEffects(mc).stream().anyMatch(id -> id.getPath().startsWith("skill/rage")));
			context.waitTicks(10);
			context.takeScreenshot(TestScreenshotOptions.of("skill_berserk_cooldowns"));
			require(context.computeOnClient(mc -> com.mayhem.client.ClientSkillState.remaining(0) > 0
					&& com.mayhem.client.ClientSkillState.remaining(2) > 0), "cooldowns shown");
			world.getServer().runOnServer(s -> {
				net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				p.setHealth(4F);
				com.mayhem.skill.SkillService.fire(p, com.mayhem.augment.effect.TriggerEffect.Event.LOW_HEALTH, null, 1F);
			});
			context.waitFor(mc -> appliedMayhemEffects(mc).stream().anyMatch(id -> id.getPath().startsWith("skill/rage")
					|| id.getPath().startsWith("skill/second_wind")));
			context.waitTicks(8);
			context.takeScreenshot(TestScreenshotOptions.of("skill_second_wind"));

			// 13-2) 액티브 보관함: 4번째 액티브는 보관함으로, 클릭 장착(교체)·끌어서 해제
			world.getServer().runOnServer(s -> {
				net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				p.setAttached(com.mayhem.augment.ModAttachments.PLAYER_AUGMENTS,
						AugmentService.data(p).withAddedStack(Mayhem.id("teleport")));
				// 앞 단계 충격파의 전투 상태·쿨다운을 비운다(전투 중·쿨다운 중에는 교체 불가)
				com.mayhem.augment.CombatTracker.clear(p);
				com.mayhem.skill.SkillService.resetCooldowns(p);
			});
			context.waitFor(mc -> com.mayhem.client.ClientSkillState.storage().size() == 1
					&& com.mayhem.client.ClientSkillState.remaining(0) == 0 && !com.mayhem.client.ClientSkillState.inCombat());
			context.getInput().pressKey(AugmentKeys.LOADOUT);
			context.waitFor(mc -> mc.gui.screen() instanceof com.mayhem.client.screen.ActiveLoadoutScreen);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("active_loadout"));
			double loadoutGui = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			int[] stored = context.computeOnClient(mc -> ((com.mayhem.client.screen.ActiveLoadoutScreen) mc.gui.screen()).storageCenter(0));
			int[] third = context.computeOnClient(mc -> ((com.mayhem.client.screen.ActiveLoadoutScreen) mc.gui.screen()).slotCenter(2));
			context.getInput().setCursorPos(stored[0] * loadoutGui, stored[1] * loadoutGui);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.getInput().setCursorPos(third[0] * loadoutGui, third[1] * loadoutGui);
			context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitFor(mc -> com.mayhem.client.ClientSkillState.slots().get(2).augment().equals(Mayhem.id("teleport"))
					&& com.mayhem.client.ClientSkillState.storage().stream().anyMatch(e -> e.augment().equals(Mayhem.id("berserk"))));
			int[] first = context.computeOnClient(mc -> ((com.mayhem.client.screen.ActiveLoadoutScreen) mc.gui.screen()).slotCenter(0));
			int[] end = context.computeOnClient(mc -> ((com.mayhem.client.screen.ActiveLoadoutScreen) mc.gui.screen()).storageEnd());
			context.getInput().setCursorPos(first[0] * loadoutGui, first[1] * loadoutGui);
			context.getInput().holdMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(1);
			context.getInput().setCursorPos((first[0] + 10) * loadoutGui, (first[1] + 10) * loadoutGui);
			context.waitTicks(1);
			context.getInput().setCursorPos(end[0] * loadoutGui, end[1] * loadoutGui);
			context.waitTicks(1);
			context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
			context.waitFor(mc -> com.mayhem.client.ClientSkillState.slots().get(0).isEmpty()
					&& com.mayhem.client.ClientSkillState.storage().size() == 2);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("active_loadout_after"));
			context.getInput().pressKey(AugmentKeys.LOADOUT);
			context.waitFor(mc -> mc.gui.screen() == null);
			context.waitTicks(2);
			context.takeScreenshot(TestScreenshotOptions.of("active_bar_empty_slot"));

			// 14) 정예 몹 표시: 강화 1·2·3개 몹의 색별 입자 오라 + 이름 ★
			world.getServer().runOnServer(s -> {
				net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().getFirst();
				p.setYRot(0F);
				p.setXRot(10F);
				p.connection.teleport(p.getX(), p.getY(), p.getZ(), 0F, 10F);
				String[][] sets = {{"toughened"}, {"toughened", "grave_strength"}, {"toughened", "grave_strength", "enraged"}};
				for (int i = 0; i < 3; i++) {
					var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(p.level(),
							net.minecraft.world.entity.EntitySpawnReason.COMMAND);
					zombie.setPos(p.getX() - 2.5 + i * 2.5, p.getY(), p.getZ() + 5);
					zombie.setNoAi(true);
					p.level().addFreshEntity(zombie);
					com.mayhem.monster.MonsterAugments.apply(zombie,
							java.util.Arrays.stream(sets[i]).map(Mayhem::id).toList());
				}
			});
			context.waitTicks(25);
			context.takeScreenshot(TestScreenshotOptions.of("elite_aura"));

			world.getServer().runCommand("mayhem reset");
			world.getServer().runOnServer(s -> GameState.get(s).setTierWeights(com.mayhem.augment.TierWeights.DEFAULT));
		}
		context.runOnClient(mc -> ClientSettings.get().postEffectLevel = ClientSettings.PostEffectLevel.MEDIUM);
	}

	private static List<Identifier> appliedMayhemEffects(net.minecraft.client.Minecraft mc) {
		return mc.gameRenderer.getAppliedPostEffects().stream()
				.filter(id -> id.getNamespace().equals(Mayhem.MOD_ID)).toList();
	}

	private static PlayerAugmentData data(MinecraftServer server) {
		return AugmentService.data(server.getPlayerList().getPlayers().getFirst());
	}

	private static boolean waitServer(ClientGameTestContext context, TestSingleplayerContext world,
			java.util.function.Predicate<MinecraftServer> condition) {
		for (int i = 0; i < 40; i++) {
			if (world.getServer().computeOnServer(condition::test)) {
				return true;
			}
			context.waitTick();
		}
		return false;
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
