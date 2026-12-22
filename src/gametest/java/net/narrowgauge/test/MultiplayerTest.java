package net.narrowgauge.test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.EntityHitResult;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.client.StationScreen;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.Coach;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.Wagon;

/** Two real clients: a host opens a world to the network, a guest joins, and both ride one train between stations. */
public class MultiplayerTest implements FabricClientGameTest {
	private static final int PORT = 25599;
	private static final int PATIENCE = 20 * 90;
	private static final BlockPos FIRST = new BlockPos(14, -60, 3);
	private static final BlockPos SECOND = new BlockPos(48, -60, 3);

	@Override
	public void runTest(ClientGameTestContext context) {
		String role = System.getProperty("narrowgauge.role");
		if ("host".equals(role)) {
			this.host(context);
		} else if ("guest".equals(role)) {
			this.guest(context);
		}
	}

	private static Locomotive train(MinecraftServer server) {
		return server.overworld().getEntities(EntityTypeTest.forClass(Locomotive.class), l -> true).getFirst();
	}

	private static void use(ClientGameTestContext context) {
		context.waitTicks(8);
		context.getInput().pressKey(options -> options.keyUse);
		context.waitTicks(8);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

	private void host(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			for (String command : new String[] {
				"gamemode creative @a", "time set 2000", "weather clear", "kill @e[type=!player]",
				"fill -3 -60 -6 66 -52 12 air", "fill 0 -60 0 60 -60 0 rail[shape=east_west]",
				"fill 9 -60 2 20 -60 2 smooth_stone_slab", "fill 43 -60 2 54 -60 2 smooth_stone_slab",
				"setblock 14 -60 3 narrowgauge:station[facing=north,half=lower]",
				"setblock 14 -59 3 narrowgauge:station[facing=north,half=upper]",
				"setblock 48 -60 3 narrowgauge:station[facing=north,half=lower]",
				"setblock 48 -59 3 narrowgauge:station[facing=north,half=upper]",
				"setblock 26 -60 -1 narrowgauge:signal[facing=west]", "setblock 36 -60 -1 narrowgauge:signal[facing=west]",
				"give @a narrowgauge:locomotive", "tp @a 14.5 -60 1.6 -90 40"
			}) {
				server.runCommand(command);
			}
			context.waitTicks(20);
			context.getInput().lookAt(new BlockPos(16, -60, 0));
			use(context);
			for (String carriage : new String[] {"coach", "wagon"}) {
				server.runCommand("item replace entity @a weapon.mainhand with narrowgauge:" + carriage);
				server.runCommand("tp @a 16.5 -60 2.8 180 20");
				use(context);
			}
			server.runCommand("item replace entity @a weapon.mainhand with air");
			server.runCommand("tp @a 13.3 -60 2.9 180 28");
			context.waitTicks(8);
			context.takeScreenshot("0-seats");
			check(server.computeOnServer(s -> train(s).carriageCount()) == 2, "train was not assembled");

			// Name the station by typing into its screen.
			server.runCommand("tp @a 14.5 -60 6 180 0");
			use(context);
			context.waitForScreen(StationScreen.class);
			context.getInput().typeChars("Emlyn Halt");
			context.waitTicks(2);
			context.takeScreenshot("1-station-screen");
			context.clickScreenButton("gui.done");
			context.waitTicks(10);
			String name = server.computeOnServer(s -> ((StationBlockEntity) s.overworld().getBlockEntity(FIRST)).name());
			check(name.equals("Emlyn Halt"), "station was named " + name);
			server.runOnServer(s -> ((StationBlockEntity) s.overworld().getBlockEntity(SECOND)).rename("Harbour Junction"));

			// A villager in the coach and a pumpkin in a spare wagon, for the guest to see.
			server.runCommand("summon villager 14 -60 5");
			server.runCommand("ride @e[type=villager,limit=1] mount @e[type=narrowgauge:coach,limit=1]");
			server.runCommand("summon narrowgauge:wagon 14 -60 9 {load:{id:\"minecraft:carved_pumpkin\",count:1},load_turn:1}");

			boolean open = server.computeOnServer(s -> {
				s.setUsesAuthentication(false);
				return s.publishServer(MinecraftServer.MultiplayerScope.LAN, true, PORT);
			});
			check(open, "could not open the world to the network");
			server.waitFor(s -> s.getPlayerCount() == 2, PATIENCE);
			// Stand the guest beside the coach; they climb in themselves.
			server.runCommand("gamemode creative Guest");
			server.runCommand("tp Guest 14.1 -60 2.8 180 20");
			server.waitFor(s -> s.getPlayerList().getPlayerByName("Guest").getVehicle() instanceof Coach, PATIENCE);

			// Start the service from the board, then climb into the wagon.
			server.runCommand("tp Host 14.5 -60 6 180 0");
			use(context);
			context.waitForScreen(StationScreen.class);
			context.clickScreenButton("screen.narrowgauge.station.start_service");
			context.waitTicks(3);
			check(server.computeOnServer(s -> train(s).inService()), "service did not start");
			double wagon = server.computeOnServer(s -> s.overworld().getEntities(EntityTypeTest.forClass(Wagon.class), w -> w.locomotive() != null).getFirst().getX());
			server.runCommand("tp Host " + wagon + " -60 2.4 180 35");
			context.waitTicks(3);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(5);
			check(context.computeOnClient(client -> client.player.getVehicle() instanceof Wagon), "host did not climb into the wagon");
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.takeScreenshot("2-both-aboard");
			server.waitFor(s -> train(s).getX() > 30.0, PATIENCE);
			context.takeScreenshot("3-under-way");
			server.waitFor(s -> train(s).getX() > 45.0 && train(s).speed() == 0.0, PATIENCE);
			context.waitTicks(5);
			double middle = server.computeOnServer(s -> train(s).getX() + Locomotive.LENGTH / 2.0 - (3 * Carriage.LENGTH + 0.25 + 2 * Locomotive.COUPLING) / 2.0);
			check(Math.abs(middle - 48.5) < 0.05, "stopped with its middle at " + middle);
			context.takeScreenshot("4-arrived");
			server.runCommand("ride Host dismount");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			server.runCommand("tp Host 44.5 -59 -5.5 -40 8");
			context.waitTicks(10);
			context.takeScreenshot("5-guest-seen-by-host");
			server.runCommand("tp Host 22.5 -60 0.5 -110 -4");
			context.waitTicks(10);
			context.takeScreenshot("6-signal");
			server.waitFor(s -> s.getPlayerCount() == 1, PATIENCE);
		}
	}

	private void guest(ClientGameTestContext context) {
		boolean up = false;
		for (int i = 0; i < 90 && !up; i++) {
			try (Socket socket = new Socket()) {
				socket.connect(new InetSocketAddress("127.0.0.1", PORT), 500);
				up = true;
			} catch (IOException e) {
				try {
					Thread.sleep(1000);
				} catch (InterruptedException interrupted) {
					throw new AssertionError(interrupted);
				}
			}
		}
		check(up, "host never opened its world");
		String address = "127.0.0.1:" + PORT;
		context.runOnClient(client -> ConnectScreen.startConnecting(
			new TitleScreen(), client, ServerAddress.parseString(address), new ServerData("Host", address, ServerData.Type.OTHER), false, null
		));
		context.waitFor(client -> client.player != null && Math.abs(client.player.getX() - 14.1) < 0.1 && client.player.getZ() > 2.5, PATIENCE);
		// Joining shows a loading screen that swallows clicks.
		context.waitFor(client -> client.gui.screen() == null
			&& client.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Coach, 400);
		use(context);
		context.waitFor(client -> client.player.getVehicle() instanceof Coach, 100);
		check(context.computeOnClient(client -> client.player.getVehicle().getPassengers().stream().anyMatch(Villager.class::isInstance)), "guest sees no villager in the coach");
		check(context.computeOnClient(client -> client.level.getEntitiesOfClass(Wagon.class, client.player.getBoundingBox().inflate(20.0)).stream()
			.anyMatch(wagon -> wagon.load().is(Items.CARVED_PUMPKIN))), "guest sees no pumpkin in the wagon");
		double start = context.computeOnClient(client -> client.player.getX());
		context.waitFor(client -> client.player.getX() > start + 12.0, PATIENCE);
		context.takeScreenshot("guest-1-riding");
		// The ride must look smooth from here too: no jumps between ticks.
		double last = context.computeOnClient(client -> client.player.getX());
		for (int i = 0; i < 40; i++) {
			context.waitTick();
			double now = context.computeOnClient(client -> client.player.getX());
			check(Math.abs(now - last) < 1.0, "guest jumped " + (now - last));
			last = now;
		}
		context.waitFor(client -> client.player.getX() > 47.0, PATIENCE);
		context.waitTicks(120);
		check(context.computeOnClient(client -> client.player.getVehicle() instanceof Coach), "guest fell off");
		context.takeScreenshot("guest-2-arrived");
		context.runOnClient(client -> client.disconnect(new TitleScreen(), false));
		context.waitTicks(20);
	}
}
