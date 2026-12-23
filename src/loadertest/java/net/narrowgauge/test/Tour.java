package net.narrowgauge.test;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.client.StationScreen;
import net.narrowgauge.entity.Coach;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.entity.Wagon;

/**
 * Plays the mod in the real game on Forge or NeoForge: builds a train by clicking, fills it, names a station and rides away.
 * Runs in a flat world when the game is started with -Dnarrowgauge.tour=true, and saves pictures in the screenshots folder.
 */
public final class Tour {
	private static final BlockPos STATION = new BlockPos(9, -60, 3);
	private static int ticks = -1;
	private static int waiting;
	private static double start;

	private Tour() {
	}

	public static void tick() {
		Minecraft client = Minecraft.getInstance();
		if (!Boolean.getBoolean("narrowgauge.tour")) {
			return;
		}
		if (client.player == null || client.getSingleplayerServer() == null) {
			answerQuestions(client);
			return;
		}
		try {
			step(client, client.player, client.getSingleplayerServer(), ++ticks);
		} catch (Throwable e) {
			NarrowGauge.LOGGER.error("TOUR FAILED at tick {}", ticks, e);
			client.stop();
		}
	}

	/** The test world was made with another loader, so the game may ask whether to open it. */
	private static void answerQuestions(Minecraft client) {
		Screen screen = client.gui.screen();
		if (screen == null || ++waiting % 40 != 0) {
			return;
		}
		List<Button> buttons = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
		NarrowGauge.LOGGER.info("TOUR waiting at {} \"{}\" {}", screen.getClass().getSimpleName(), screen.getTitle().getString(),
			buttons.stream().map(button -> button.getMessage().getString()).toList());
		if (!(screen instanceof TitleScreen)) {
			buttons.stream().filter(button -> button.active && button.getMessage().getString().matches("(?i).*(proceed|i know what|yes|continue|without backup).*"))
				.findFirst().ifPresent(button -> button.onPress(new KeyEvent(257, 0, 0)));
		}
	}

	private static void step(Minecraft client, LocalPlayer player, MinecraftServer server, int tick) {
		switch (tick) {
			case 20 -> {
				client.options.pauseOnLostFocus = false;
				client.gui.setScreen(null);
				run(server, "gamemode creative @a", "time set 2000", "weather clear", "kill @e[type=!player]",
					"fill -5 -61 -10 60 -61 12 grass_block", "fill -5 -60 -10 60 -50 12 air", "fill 0 -60 0 55 -60 0 rail[shape=east_west]",
					"tp @a 9.5 -60 2.5 180 40");
			}
			case 50 -> hold(server, "narrowgauge:locomotive");
			case 60 -> clickBlock(client, new BlockPos(12, -60, 0));
			case 70 -> hold(server, "narrowgauge:coach");
			case 80 -> clickBlock(client, new BlockPos(9, -60, 0));
			case 100 -> hold(server, "narrowgauge:wagon");
			case 110 -> clickBlock(client, new BlockPos(6, -60, 0));
			case 130 -> hold(server, "villager_spawn_egg");
			case 140, 150, 160 -> click(client, Coach.class);
			case 170 -> hold(server, "carved_pumpkin");
			case 180 -> click(client, Wagon.class);
			case 190 -> hold(server, "narrowgauge:station");
			case 200 -> clickBlock(client, STATION.below());
			case 210 -> {
				hold(server, "air");
				check(count(server, Locomotive.class) == 1 && count(server, Coach.class) == 1 && count(server, Wagon.class) == 1, "the train was not built");
				Coach coach = client.level.getEntitiesOfClass(Coach.class, player.getBoundingBox().inflate(30)).getFirst();
				Wagon wagon = client.level.getEntitiesOfClass(Wagon.class, player.getBoundingBox().inflate(30)).getFirst();
				check(coach.getPassengers().size() == 3, "villagers aboard: " + coach.getPassengers().size());
				check(!wagon.load().isEmpty(), "the wagon is empty");
				check(coach.locomotive() != null || server.overworld().getEntities(EntityTypeTest.forClass(Coach.class), c -> c.locomotive() != null).size() == 1, "the coach is not coupled");
			}
			case 220 -> {
				if (!(client.gui.screen() instanceof StationScreen)) {
					clickBlock(client, STATION);
				}
			}
			case 235 -> {
				check(client.gui.screen() instanceof StationScreen, "the station screen did not open");
				client.gui.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).findFirst().orElseThrow().setValue("Test Halt");
			}
			case 240 -> picture(client, "1-station-screen");
			case 245 -> {
				List<Button> buttons = client.gui.screen().children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
				client.gui.screen().children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow();
				buttons.getLast().onPress(new KeyEvent(257, 0, 0));
			}
			case 260 -> {
				String name = server.submit(() -> server.overworld().getBlockEntity(STATION) instanceof StationBlockEntity station ? station.name() : "no station").join();
				check(name.equals("Test Halt"), "the station is called " + name);
				run(server, "gamemode spectator @a", "tp @a 8.5 -58.8 5.5 180 14");
			}
			case 285 -> picture(client, "2-train");
			case 290 -> run(server, "tp @a 9.2 -59.6 -3.2 0 8");
			case 310 -> picture(client, "3-villagers");
			case 315 -> run(server, "gamemode creative @a", "tp @a 12 -60 2.5 180 30");
			case 335 -> click(client, Locomotive.class);
			case 350 -> {
				check(player.getVehicle() instanceof Locomotive, "the player is not driving");
				start = player.getX();
				client.options.keyUp.setDown(true);
			}
			case 400 -> picture(client, "4-driving");
			case 420 -> {
				client.options.keyUp.setDown(false);
				double distance = Math.abs(player.getX() - start);
				check(distance > 5, "the train only moved " + distance);
				NarrowGauge.LOGGER.info("TOUR PASSED, drove {} blocks", Math.round(distance));
				client.stop();
			}
			default -> {
			}
		}
	}

	private static void run(MinecraftServer server, String... commands) {
		server.execute(() -> {
			for (String command : commands) {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
			}
		});
	}

	private static void hold(MinecraftServer server, String item) {
		run(server, "item replace entity @a weapon.mainhand with " + item);
	}

	private static void clickBlock(Minecraft client, BlockPos pos) {
		client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(pos).add(0, pos.getY() < -60 ? 1 : 0.1, 0), Direction.UP, pos, false));
	}

	private static <T extends RailVehicle> void click(Minecraft client, Class<T> type) {
		Entity vehicle = client.level.getEntitiesOfClass(type, client.player.getBoundingBox().inflate(30)).getFirst();
		client.gameMode.interact(client.player, vehicle, new EntityHitResult(vehicle, vehicle.position().add(0, 0.5, 0)), InteractionHand.MAIN_HAND);
	}

	private static int count(MinecraftServer server, Class<? extends Entity> type) {
		return server.overworld().getEntities(EntityTypeTest.forClass(type), e -> true).size();
	}

	private static void picture(Minecraft client, String name) {
		Screenshot.grab(client.gameDirectory, "tour-" + name + ".png", client.gameRenderer.mainRenderTarget(), 1, message -> {
		});
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
