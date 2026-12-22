package net.narrowgauge.test;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.CarriageColour;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.LocomotiveColour;
import net.narrowgauge.entity.Wagon;

/** Plays the mod through the real client: places a train with items, boards it, drives it and takes pictures. */
public class TrainClientTest implements FabricClientGameTest {
	private static Locomotive locomotive(MinecraftServer server) {
		List<? extends Locomotive> all = server.overworld().getEntities(EntityTypeTest.forClass(Locomotive.class), l -> true);
		if (all.size() != 1) {
			throw new AssertionError("expected one locomotive, found " + all.size());
		}
		return all.getFirst();
	}

	private static void use(ClientGameTestContext context) {
		context.waitTicks(6);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(6);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getProperty("narrowgauge.role") != null) {
			return;
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String command : new String[] {
				"gamemode creative @a", "time set 2000", "weather clear", "kill @e[type=!player]",
				"fill -3 -61 -6 28 -61 16 grass_block", "fill -3 -60 -6 28 -50 16 air",
				"fill 1 -60 0 23 -60 0 rail[shape=east_west]", "fill 1 -60 10 23 -60 10 rail[shape=east_west]",
				"fill 0 -60 1 0 -60 9 rail[shape=north_south]", "fill 24 -60 1 24 -60 9 rail[shape=north_south]",
				"setblock 0 -60 0 rail[shape=south_east]", "setblock 24 -60 0 rail[shape=south_west]",
				"setblock 0 -60 10 rail[shape=north_east]", "setblock 24 -60 10 rail[shape=north_west]",
				"fill 9 -60 10 14 -60 10 stone_bricks", "fill 9 -59 10 14 -59 10 rail[shape=east_west]",
				"setblock 8 -60 10 rail[shape=ascending_east]", "setblock 15 -60 10 rail[shape=ascending_west]",
				"give @a narrowgauge:locomotive", "tp @a 12.5 -60 2.5 180 40"
			}) {
				server.runCommand(command);
			}
			context.waitTicks(20);

			// Place the locomotive on the rail facing east, by clicking like a player would.
			server.runCommand("tp @a 11.2 -60 0.5 -90 50");
			context.waitTicks(5);
			context.getInput().lookAt(new BlockPos(13, -60, 0));
			use(context);
			server.runOnServer(s -> locomotive(s));

			// Click the train with a coach and then a wagon to extend it.
			server.runCommand("item replace entity @a weapon.mainhand with narrowgauge:coach");
			server.runCommand("tp @a 13.5 -60 2.8 180 20");
			use(context);
			server.runCommand("item replace entity @a weapon.mainhand with narrowgauge:wagon");
			use(context);
			int count = server.computeOnServer(s -> locomotive(s).carriageCount());
			check(count == 2, "expected two carriages, found " + count);
			server.runCommand("item replace entity @a weapon.mainhand with air");

			// A click with something in hand invites nearby animals and villagers aboard.
			server.runCommand("item replace entity @a weapon.mainhand with wheat");
			server.runCommand("execute at @e[type=narrowgauge:wagon] run summon cow ~ ~ ~-2 {NoAI:1b}");
			server.runCommand("execute at @e[type=narrowgauge:wagon] run summon chicken ~ ~ ~-2.5 {NoAI:1b}");
			server.runCommand("execute at @e[type=narrowgauge:wagon] run summon chicken ~ ~ ~-3 {NoAI:1b}");
			context.waitTicks(5);
			server.runCommand("execute at @e[type=narrowgauge:wagon] run tp @a ~ ~ ~2.8 180 20");
			use(context);
			int aboard = server.computeOnServer(s -> s.overworld().getEntities(EntityTypeTest.forClass(Wagon.class), w -> true)
				.getFirst().getPassengers().size());
			check(aboard == 3, "expected three in the wagon, found " + aboard);
			use(context);
			server.runCommand("kill @e[type=chicken]");
			server.runCommand("kill @e[type=cow]");
			context.waitTicks(25);
			for (String egg : new String[] {"cow", "villager", "chicken"}) {
				server.runCommand("item replace entity @a weapon.mainhand with " + egg + "_spawn_egg");
				use(context);
			}
			aboard = server.computeOnServer(s -> s.overworld().getEntities(EntityTypeTest.forClass(Wagon.class), w -> true)
				.getFirst().getPassengers().size());
			check(aboard == 3, "expected three from eggs in the wagon, found " + aboard);
			server.runCommand("item replace entity @a weapon.mainhand with air");

			// Portraits.
			context.getInput().pressKey(options -> options.keyToggleGui);
			server.runCommand("tp @a 16.6 -58.6 3.9 125 16");
			context.waitTicks(20);
			context.takeScreenshot("1-front-quarter");
			server.runCommand("tp @a 11 -59.4 5.2 180 6");
			context.waitTicks(10);
			context.takeScreenshot("2-side");
			server.runCommand("tp @a 5.5 -57.5 3.6 -120 28");
			context.waitTicks(10);
			context.takeScreenshot("3-rear-quarter");
			context.getInput().pressKey(options -> options.keyToggleGui);

			// Board and drive with the real keys.
			server.runCommand("tp @a 13.5 -60 2.8 180 20");
			use(context);
			check(server.computeOnServer(s -> locomotive(s).isVehicle()), "did not board");
			context.waitTicks(10);
			float view = context.computeOnClient(client -> client.player.getYRot());
			check(Math.abs(Mth.wrapDegrees(view + 90.0F)) < 1.0F, "driver should face forwards, but faces " + view);
			context.takeScreenshot("4-cab-view");
			context.getInput().holdKeyFor(options -> options.keyUp, 45);
			double speed = server.computeOnServer(s -> locomotive(s).speed());
			check(speed > 0.2, "W did not drive the train: " + speed);
			for (int i = 0; i < 4; i++) {
				context.waitTicks(5);
				context.takeScreenshot("4-cab-moving-" + i);
			}
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			for (int i = 0; i < 5; i++) {
				context.waitTicks(16);
				context.takeScreenshot("5-driving-" + i);
			}
			check(server.computeOnServer(s -> locomotive(s).speed()) > 0.2, "train did not keep its speed");
			context.getInput().pressKey(options -> options.keyJump);
			context.getInput().holdKeyFor(options -> options.keyDown, 30);
			check(server.computeOnServer(s -> locomotive(s).speed()) <= 0.0, "S did not brake");

			// On the hill, seen from trackside.
			server.runCommand("ride @p dismount");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			context.waitTicks(10);
			context.takeScreenshot("6-after");

			// Station names of all lengths must fit their boards.
			String[] names = {"Halt", "TINY STATION", "Harbour Junction", "Llanfairpwllgwyngyllgogerychwyrn", "The Old Slate Quarry Upper Halt", "WWWWWWWW WWWWWWWW WWWWWWWW WWWWW"};
			server.runCommand("fill -3 -60 18 12 -50 30 air");
			for (int i = 0; i < names.length; i++) {
				String at = " " + (2 * (i % 3)) + " %d " + (i < 3 ? 24 : 21) + " narrowgauge:station[facing=north,half=%s]";
				int y = i < 3 ? -58 : -60;
				server.runCommand("setblock" + at.formatted(y, "lower"));
				server.runCommand("setblock" + at.formatted(y + 1, "upper"));
				BlockPos pos = new BlockPos(2 * (i % 3), y, i < 3 ? 24 : 21);
				String name = names[i];
				server.runOnServer(s -> ((StationBlockEntity) s.overworld().getBlockEntity(pos)).rename(name));
			}
			context.getInput().pressKey(options -> options.keyToggleGui);
			server.runCommand("gamemode spectator @a");
			server.runCommand("tp @a 2.5 -59.6 17.8 0 0");
			context.waitTicks(15);
			context.takeScreenshot("7-station-names");

			// Every colour, on a coach and on a wagon.
			server.runCommand("fill -20 -60 40 20 -50 70 air");
			server.runCommand("fill -14 -60 60 14 -60 60 rail[shape=east_west]");
			server.runCommand("fill -14 -60 56 14 -60 56 rail[shape=east_west]");
			server.runOnServer(s -> {
				for (CarriageColour colour : CarriageColour.values()) {
					for (int row = 0; row < 2; row++) {
						Carriage carriage = (row == 0 ? NarrowGauge.WAGON : NarrowGauge.COACH).create(s.overworld(), EntitySpawnReason.COMMAND);
						carriage.placeOn(new BlockPos(-12 + 5 * (colour.ordinal() / 2) + (colour.ordinal() % 2) * 2, -60, 56 + 4 * row), Direction.EAST);
						carriage.setColour(colour);
						s.overworld().addFreshEntity(carriage);
					}
				}
			});
			server.runCommand("tp @a -0.5 -57 46.5 0 16");
			context.waitTicks(15);
			context.takeScreenshot("8-colours");

			// Engines from the front and carriages from behind, by day and by night.
			server.runCommand("fill -20 -60 40 20 -50 70 air");
			server.runCommand("kill @e[type=narrowgauge:coach]");
			server.runCommand("kill @e[type=narrowgauge:wagon]");
			for (int i = 0; i < 6; i++) {
				server.runCommand("fill %1$d -60 50 %1$d -60 58 rail[shape=north_south]".formatted(-8 + 3 * i));
			}
			server.runOnServer(s -> {
				for (LocomotiveColour colour : LocomotiveColour.values()) {
					Locomotive engine = NarrowGauge.LOCOMOTIVE.create(s.overworld(), EntitySpawnReason.COMMAND);
					engine.placeOn(new BlockPos(-8 + 3 * colour.ordinal(), -60, 54), Direction.NORTH);
					engine.setColour(colour);
					s.overworld().addFreshEntity(engine);
				}
				for (int i = 0; i < 2; i++) {
					Carriage carriage = (i == 0 ? NarrowGauge.WAGON : NarrowGauge.COACH).create(s.overworld(), EntitySpawnReason.COMMAND);
					carriage.placeOn(new BlockPos(4 + 3 * i, -60, 54), Direction.SOUTH);
					s.overworld().addFreshEntity(carriage);
				}
			});
			server.runCommand("tp @a 1.5 -57.6 46.5 0 15");
			context.waitTicks(15);
			context.takeScreenshot("8-lamps-day");
			server.runCommand("time set 18000");
			context.waitTicks(25);
			context.takeScreenshot("8-lamps-night");
			server.runCommand("time set 6000");

			// Points set straight, left and right, as seen by an approaching driver.
			server.runCommand("fill -20 -60 80 20 -50 100 air");
			int x = -4;
			for (String exit : new String[] {"right", "straight", "left"}) {
				server.runCommand("fill %d -60 82 %d -60 90 rail[shape=north_south]".formatted(x, x));
				server.runCommand("setblock %d -60 86 rail[shape=east_west]".formatted(x - 1));
				server.runCommand("setblock %d -60 86 rail[shape=east_west]".formatted(x + 1));
				server.runCommand("setblock %d -60 86 narrowgauge:points[facing=south,exit=%s]".formatted(x, exit));
				x += 4;
			}
			server.runCommand("tp @a 0.5 -58 81 0 35");
			context.waitTicks(15);
			context.takeScreenshot("9-points");
		}
	}
}
