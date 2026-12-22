package net.narrowgauge.gallery;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.CarriageColour;
import net.narrowgauge.entity.Coach;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.LocomotiveColour;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.entity.Wagon;
import org.apache.commons.io.FileUtils;

/** Builds a showcase world of railways in different biomes and photographs them. Run with "runGalleryGameTest". */
public class Gallery implements FabricClientGameTest {
	private record Shot(String name, Vec3 from, Vec3 at, double score) {
	}

	private final List<Mob> stilled = new ArrayList<>();
	private static final String[] FACES = {"steve", "noor", "kai", "zuri", "alex", "efe", "sunny", "makena", "ari"};
	private static final String[] TRADES = {"farmer", "librarian", "cleric", "cartographer", "butcher", "armorer", "shepherd", "fletcher", "fisherman"};
	private static final String[] BLOCKS = {"carved_pumpkin", "chest", "bookshelf", "bee_nest", "azalea", "cake", "melon", "diamond_block"};
	private int trade;
	private int block;
	private int colour;
	private int face;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"gallery".equals(System.getProperty("narrowgauge.role"))) {
			return;
		}
		List<String> wanted = List.of(System.getProperty("narrowgauge.scenes", "").split(","));
		context.runOnClient(client -> {
			client.options.renderDistance().set(Integer.getInteger("narrowgauge.view", 12));
			client.options.simulationDistance().set(6);
			client.options.fov().set(55);
		});
		TestWorldSave added = null;
		String existing = System.getProperty("narrowgauge.world", "");
		if (!existing.isEmpty()) {
			// Adds to a world that already exists: swap its files in for those of a new, empty one.
			try (TestSingleplayerContext empty = context.worldBuilder().create()) {
				added = empty.getWorldSave();
			}
			try {
				FileUtils.deleteDirectory(added.getSaveDirectory().toFile());
				FileUtils.copyDirectory(Path.of(existing).toFile(), added.getSaveDirectory().toFile());
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
		try (TestSingleplayerContext world = added != null ? added.open() : context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setName("Little Trains Showcase");
			settings.setSeed("little trains");
			settings.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
			settings.setDifficulty(Difficulty.PEACEFUL);
			settings.setAllowCommands(true);
		}).create()) {
			TestServerContext server = world.getServer();
			NarrowGauge.LOGGER.info("GALLERY save {}", world.getWorldSave().getSaveDirectory());
			context.getInput().pressKey(options -> options.keyToggleGui);
			server.runCommand("gamemode spectator @a");
			for (Scene scene : Scene.ALL) {
				if (wanted.contains(scene.id()) || wanted.contains("all")) {
					try {
						this.photograph(context, world, scene);
					} catch (RuntimeException | AssertionError e) {
						NarrowGauge.LOGGER.error("GALLERY {} failed", scene.id(), e);
						server.runCommand("tick unfreeze");
					}
				}
			}
			// Pictures from chosen places, each "x y z yaw pitch".
			String[] places = System.getProperty("narrowgauge.look", "").split(";");
			for (int i = 0; i < places.length && !places[i].isBlank(); i++) {
				server.runCommand("tp @a " + places[i]);
				settle(context);
				context.takeScreenshot(TestScreenshotOptions.of("look-" + i).withSize(1280, 720).disableCounterPrefix());
			}
			server.runCommand("gamemode creative @a");
			server.runCommand("time set 1000");
		}
	}

	private void photograph(ClientGameTestContext context, TestSingleplayerContext world, Scene scene) {
		long start = System.currentTimeMillis();
		TestServerContext server = world.getServer();
		RailwayBuilder railway = server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			var found = level.findClosestBiome3d(b -> b.is(scene.biome()), new BlockPos(0, 80, 0), 12000, 64, 64);
			if (found == null) {
				throw new AssertionError("no " + scene.id() + " nearby");
			}
			RailwayBuilder builder = new RailwayBuilder(level, scene);
			builder.build(builder.chooseSite(found.getFirst()));
			return builder;
		});
		long built = System.currentTimeMillis();
		BlockPos middle = railway.rails.get(32);
		server.runCommand("tp @a %d %d %d 180 20".formatted(middle.getX(), middle.getY() + 8, middle.getZ() + 14));
		server.runCommand("time set " + scene.time());
		server.runCommand("weather " + scene.weather());
		context.waitTicks(20);
		settle(context);
		NarrowGauge.LOGGER.info("GALLERY {} landscape ready after {}s", scene.id(), (System.currentTimeMillis() - built) / 1000);
		List<Locomotive> trains = server.computeOnServer(s -> this.trains(s.overworld(), railway));
		context.waitTicks(scene.run() ? 130 : 30);
		if (scene.split()) {
			watchTurns(context, server, railway, trains);
			// Photograph a train just as it turns off.
			server.waitFor(s -> trains.stream().anyMatch(train -> train.standsOnAny(Set.of(railway.rails.get(railway.rails.indexOf(railway.splitAt()) + 6)))), 1200);
		}
		server.runCommand("time set " + scene.time());
		server.runCommand("tick freeze");
		context.waitTicks(3);
		List<Shot> shots = server.computeOnServer(s -> this.shots(s.overworld(), railway, trains));
		for (Shot shot : shots) {
			Vec3 along = shot.at().subtract(shot.from());
			double yaw = Mth.atan2(-along.x, along.z) * Mth.RAD_TO_DEG;
			double pitch = -Mth.atan2(along.y, along.horizontalDistance()) * Mth.RAD_TO_DEG;
			server.runCommand("tp @a %.2f %.2f %.2f %.1f %.1f".formatted(shot.from().x, shot.from().y - 1.62, shot.from().z, yaw, pitch));
			context.waitTicks(12);
			try {
				world.getConnection().waitForChunksRender(false, 300);
			} catch (AssertionError e) {
				NarrowGauge.LOGGER.info("GALLERY {} {} photographed before every chunk was drawn", scene.id(), shot.name());
			}
			context.waitTicks(4);
			context.takeScreenshot(TestScreenshotOptions.of(scene.id() + "-" + shot.name()).withSize(Integer.getInteger("narrowgauge.width", 1920), Integer.getInteger("narrowgauge.width", 1920) * 9 / 16).disableCounterPrefix());
		}
		server.runOnServer(s -> {
			this.stilled.forEach(mob -> mob.setNoAi(false));
			this.stilled.clear();
			// Leave the trains running by themselves for whoever visits.
			trains.forEach(train -> train.startService(railway.board));
		});
		server.runCommand("tick unfreeze");
		context.waitTicks(2);
		NarrowGauge.LOGGER.info("GALLERY {} at {} built {}s total {}s {}", scene.id(), railway.beside(26, 3, 1).toShortString(), (built - start) / 1000,
			(System.currentTimeMillis() - start) / 1000, shots.stream().map(x -> x.name() + "=" + Math.round(x.score() * 10) / 10.0).toList());
	}

	/** Checks that trains really do go one way and then the other. */
	private static void watchTurns(ClientGameTestContext context, TestServerContext server, RailwayBuilder railway, List<Locomotive> trains) {
		List<String> seen = new ArrayList<>();
		List<Integer> ways = new ArrayList<>();
		List<BlockPos> watched = railway.ways();
		for (int i = 0; i < 400 && ways.size() < 7; i++) {
			context.waitTicks(5);
			server.runOnServer(s -> {
				for (int way = 0; way < 2; way++) {
					for (Locomotive train : trains) {
						String sight = train.colour().id() + (way == 0 ? " short" : " long");
						if (train.standsOnAny(Set.of(watched.get(way))) && (seen.isEmpty() || !seen.getLast().equals(sight)) && !(seen.size() > 1 && seen.get(seen.size() - 2).equals(sight))) {
							seen.add(sight);
							ways.add(way);
						}
					}
				}
			});
		}
		NarrowGauge.LOGGER.info("GALLERY split ways taken: {}", seen);
	}

	/** Waits until no more landscape has arrived for a while. */
	private static void settle(ClientGameTestContext context) {
		int before = -1;
		for (int quiet = 0, rounds = 0; quiet < 4 && rounds < 90; rounds++) {
			context.waitTicks(20);
			int now = context.computeOnClient(client -> client.level.getChunkSource().getLoadedChunksCount());
			quiet = now == before ? quiet + 1 : 0;
			before = now;
		}
		NarrowGauge.LOGGER.info("GALLERY {} chunks loaded", before);
	}

	private List<Locomotive> trains(ServerLevel level, RailwayBuilder railway) {
		List<Locomotive> trains = new ArrayList<>();
		Scene scene = railway.scene;
		int wagons = 0;
		// The first train stands at the station, the next on the far side of the loop.
		int[] places = scene.split() ? new int[] {40, 80, 198} : new int[] {scene.run() ? 38 : 43, 38 + railway.rails.size() / 2};
		for (int t = 0; t < scene.trains().size(); t++) {
			int index = places[t] % railway.rails.size();
			while (railway.headings.get(index) != railway.headings.get(index - 2) || railway.headings.get(index) != railway.headings.get(index + 1)) {
				index++;
			}
			Locomotive train = NarrowGauge.LOCOMOTIVE.create(level, EntitySpawnReason.COMMAND);
			if (train.placeOn(railway.rails.get(index), railway.headings.get(index)) == null) {
				throw new AssertionError("no track for a train");
			}
			if (scene.split()) {
				train.setColour(LocomotiveColour.values()[t]);
			}
			level.addFreshEntity(train);
			this.seat(level, train, EntityTypes.MANNEQUIN);
			for (char kind : scene.trains().get(t).toCharArray()) {
				Carriage carriage = (kind == 'W' || kind == 'B' ? NarrowGauge.WAGON : NarrowGauge.COACH).create(level, EntitySpawnReason.COMMAND);
				carriage.setColour(CarriageColour.values()[this.colour++ % CarriageColour.values().length]);
				if (!train.couple(carriage)) {
					NarrowGauge.LOGGER.info("GALLERY {} no room for a carriage", scene.id());
					break;
				}
				level.addFreshEntity(carriage);
				if (kind == 'W') {
					for (EntityType<?> rider : scene.riders().get(wagons++ % scene.riders().size())) {
						this.seat(level, carriage, rider);
					}
				} else if (kind == 'B') {
					command(level, "data merge entity " + carriage.getStringUUID() + " {load:{id:\"minecraft:" + BLOCKS[this.block++ % BLOCKS.length] + "\",count:1},load_turn:1}");
				} else if (kind == 'V') {
					for (int i = 0; i < 3; i++) {
						this.seat(level, carriage, EntityTypes.VILLAGER);
					}
				} else if (kind == 'P') {
					for (int i = 0; i < 2 + railway.random.nextInt(3); i++) {
						this.seat(level, carriage, EntityTypes.MANNEQUIN);
					}
				}
			}
			if (scene.run()) {
				train.startService(railway.board);
			}
			trains.add(train);
		}
		for (int i = 0; i < scene.trackside().size() * 4; i++) {
			BlockPos pos = railway.meadow();
			if (pos != null && scene.trackside().get(i % scene.trackside().size()).spawn(level, pos, EntitySpawnReason.COMMAND) instanceof Mob mob) {
				mob.snapTo(mob.getX(), mob.getY(), mob.getZ(), railway.random.nextFloat() * 360.0F, 0.0F);
				mob.setYBodyRot(mob.getYRot());
				mob.setYHeadRot(mob.getYRot());
				mob.setNoAi(true);
				mob.setPersistenceRequired();
				this.stilled.add(mob);
			}
		}
		return trains;
	}

	private static void command(ServerLevel level, String command) {
		level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(), command);
	}

	private void seat(ServerLevel level, RailVehicle vehicle, EntityType<?> type) {
		if (type == EntityTypes.MANNEQUIN || type == EntityTypes.VILLAGER && vehicle instanceof Coach) {
			String place = "%.2f %.2f %.2f".formatted(vehicle.getX(), vehicle.getY() + 1.0, vehicle.getZ());
			command(level, type == EntityTypes.VILLAGER
				? "summon villager " + place + " {VillagerData:{profession:\"minecraft:" + TRADES[this.trade++ % TRADES.length] + "\",level:3,type:\"minecraft:plains\"},Tags:[\"boarding\"]}"
				: "summon mannequin " + place + " {hide_description:1b,profile:{texture:\"minecraft:entity/player/wide/" + FACES[this.face++ % FACES.length] + "\",model:\"wide\"},Tags:[\"boarding\"]}");
			for (Entity person : level.getEntities((Entity) null, vehicle.getBoundingBox().inflate(3.0), e -> e.entityTags().contains("boarding"))) {
				person.removeTag("boarding");
				person.startRiding(vehicle, true, false);
			}
			return;
		}
		if (type.spawn(level, vehicle.blockPosition().above(2), EntitySpawnReason.COMMAND) instanceof Mob mob) {
			mob.setPersistenceRequired();
			if (!mob.startRiding(vehicle, true, false)) {
				mob.discard();
			}
		}
	}

	/** Tries many camera positions for each kind of picture and keeps the ones with the clearest view. */
	private List<Shot> shots(ServerLevel level, RailwayBuilder railway, List<Locomotive> trains) {
		List<Shot> best = new ArrayList<>();
		for (int t = 0; t < trains.size(); t++) {
			Locomotive train = trains.get(t);
			List<Vec3> vehicles = new ArrayList<>();
			vehicles.add(train.position().add(0.0, 1.0, 0.0));
			List<Wagon> wagons = new ArrayList<>();
			level.getEntitiesOfClass(Carriage.class, train.getBoundingBox().inflate(50.0), c -> c.locomotive() == train)
				.stream().sorted(Comparator.comparingInt(Entity::getId)).forEach(c -> {
					vehicles.add(c.position().add(0.0, 1.0, 0.0));
					if (c instanceof Wagon wagon && wagon.isVehicle()) {
						wagons.add(wagon);
					}
				});
			Vec3 front = vehicles.getFirst();
			Vec3 centre = vehicles.get(vehicles.size() / 2);
			float heading = train.getYRot();
			String suffix = t == 0 ? "" : "-short";
			best.add(this.search(level, "hero" + suffix, front.lerp(vehicles.get(Math.min(2, vehicles.size() - 1)), 0.6), vehicles, heading, 20, 60, 7, 13, 6, 22));
			best.add(this.search(level, "side" + suffix, centre, vehicles, heading, 60, 120, 8, 15, 5, 18));
			if (t == 0) {
				best.add(this.search(level, "wide", centre, vehicles, heading, 0, 180, 28, 46, 14, 32));
				best.add(this.search(level, "low", front.lerp(centre, 0.3), vehicles, heading, 10, 35, 8, 16, 1, 5));
			}
			for (int w = 0; w < Math.min(t == 0 ? 2 : 1, wagons.size()); w++) {
				Wagon wagon = wagons.get(w);
				Vec3 at = wagon.position().add(0.0, 1.3, 0.0);
				best.add(this.search(level, "wagon" + suffix + w, at, List.of(at), wagon.getYRot(), 35, 145, 4, 6, 10, 28));
			}
		}
		Vec3 board = Vec3.atCenterOf(railway.board).add(3.0, 1.0, 1.0);
		best.add(this.search(level, "station", board, List.of(board, Vec3.atCenterOf(railway.beside(34, 4, 2)), Vec3.atCenterOf(railway.beside(40, 1, 1))), 0.0F, 0, 50, 13, 20, 6, 18));
		if (railway.scene.split()) {
			Vec3 split = Vec3.atCenterOf(railway.splitAt());
			best.add(this.search(level, "split", split, List.of(split, split.add(-8.0, 0.0, 0.0), split.add(0.0, 0.0, -8.0)), 90.0F, 100, 180, 9, 14, 25, 45));
			best.add(this.search(level, "overview", split.add(-14.0, 0.0, -4.0), List.of(split), 90.0F, 60, 150, 34, 46, 30, 45));
		}
		best.removeIf(shot -> shot.score() < 0.0);
		return best;
	}

	private Shot search(ServerLevel level, String name, Vec3 at, List<Vec3> subjects, float heading, int from, int to, int near, int far, int low, int high) {
		Shot best = new Shot(name, at, at, -1.0);
		for (int side = -1; side <= 1; side += 2) {
			for (double turn = from; turn <= to; turn += 5.0) {
				for (double distance = near; distance <= far; distance += Math.max(1.0, (far - near) / 4.0)) {
					for (double rise = low; rise <= high; rise += Math.max(2.0, (high - low) / 3.0)) {
						double yaw = (heading + side * turn) * Mth.DEG_TO_RAD;
						double flat = Math.cos(rise * Mth.DEG_TO_RAD) * distance;
						Vec3 eye = at.add(-Math.sin(yaw) * flat, Math.sin(rise * Mth.DEG_TO_RAD) * distance, Math.cos(yaw) * flat);
						double score = score(level, eye, at, subjects);
						if (score > best.score()) {
							best = new Shot(name, eye, at, score);
						}
					}
				}
			}
		}
		return best;
	}

	private static double score(ServerLevel level, Vec3 eye, Vec3 at, List<Vec3> subjects) {
		BlockPos pos = BlockPos.containing(eye);
		if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).getFluidState().isEmpty()) {
			return -1.0;
		}
		Vec3 view = at.subtract(eye).normalize();
		double score = 0.0;
		for (int i = 0; i < subjects.size(); i++) {
			Vec3 subject = subjects.get(i);
			if (subject.subtract(eye).normalize().dot(view) > 0.75 && clear(level, eye, subject)) {
				score += i == 0 ? 4.0 : 6.0 / subjects.size();
			}
		}
		if (score == 0.0) {
			return -1.0;
		}
		// Nothing should block the edges of the picture close to the camera.
		Vec3 right = view.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 up = right.cross(view);
		double reach = Math.min(6.0, eye.distanceTo(at) - 1.0);
		for (double x = -0.8; x <= 0.8; x += 0.4) {
			for (double y = -0.3; y <= 0.45; y += 0.25) {
				Vec3 ray = view.add(right.scale(x)).add(up.scale(y)).normalize();
				if (clear(level, eye, eye.add(ray.scale(reach)))) {
					score += 0.25;
				}
			}
		}
		return score;
	}

	private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}
}
