package net.narrowgauge.test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.block.PointsBlock;
import net.narrowgauge.block.SignalBlock;
import net.narrowgauge.block.StationBlock;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.CarriageColour;
import net.narrowgauge.entity.LocomotiveColour;
import net.narrowgauge.entity.Coach;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.entity.Wagon;
import net.narrowgauge.track.TrackPath;
import net.narrowgauge.track.Track;

public class TrainTests {
	private static final double BEHIND_CARRIAGE = Carriage.LENGTH + Locomotive.COUPLING;
	private static final double BEHIND_LOCOMOTIVE = (Locomotive.LENGTH + Carriage.LENGTH) / 2.0 + Locomotive.COUPLING;

	private static final Input FORWARD = new Input(true, false, false, false, false, false, false);
	private static final Input BACK = new Input(false, true, false, false, false, false, false);
	private static final Input FORWARD_LEFT = new Input(true, false, true, false, false, false, false);
	private static final Input FORWARD_RIGHT = new Input(true, false, false, true, false, false, false);

	private static void rail(GameTestHelper helper, int x, int y, int z, RailShape shape) {
		BlockPos pos = helper.absolutePos(new BlockPos(x, y, z));
		// Tracks run past the edge of the test plot, so keep their chunks loaded.
		// Entities freeze in a chunk until its neighbours are loaded too, so load those now rather than whenever the computer gets to it.
		int chunkX = pos.getX() >> 4;
		int chunkZ = pos.getZ() >> 4;
		if (helper.getLevel().setChunkForced(chunkX, chunkZ, true)) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					helper.getLevel().getChunk(chunkX + dx, chunkZ + dz);
				}
			}
		}
		helper.getLevel().setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 2 | 16 | 512);
		// Test plots are walled in with barriers, which would stop the trains.
		helper.getLevel().setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 2 | 16 | 512);
		helper.getLevel().setBlock(pos, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape), 2 | 16 | 512);
	}

	private static void eastWest(GameTestHelper helper, int x0, int x1, int z) {
		for (int x = x0; x <= x1; x++) {
			rail(helper, x, 1, z, RailShape.EAST_WEST);
		}
	}

	private static Locomotive locomotive(GameTestHelper helper, int x, int z, Direction heading) {
		Locomotive locomotive = NarrowGauge.LOCOMOTIVE.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		helper.assertTrue(locomotive.placeOn(helper.absolutePos(new BlockPos(x, 1, z)), heading) != null, "locomotive did not find the rail");
		helper.getLevel().addFreshEntity(locomotive);
		return locomotive;
	}

	private static <T extends Carriage> T couple(GameTestHelper helper, Locomotive locomotive, T carriage) {
		helper.assertTrue(locomotive.couple(carriage), "carriage would not couple");
		helper.getLevel().addFreshEntity(carriage);
		return carriage;
	}

	private static Coach coach(GameTestHelper helper) {
		return NarrowGauge.COACH.create(helper.getLevel(), EntitySpawnReason.COMMAND);
	}

	private static Wagon wagon(GameTestHelper helper) {
		return NarrowGauge.WAGON.create(helper.getLevel(), EntitySpawnReason.COMMAND);
	}

	private static ServerPlayer driver(GameTestHelper helper, Locomotive locomotive, Input input) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		helper.assertTrue(player.startRiding(locomotive, true, false), "driver could not board");
		player.setLastClientInput(input);
		return player;
	}

	private static void near(GameTestHelper helper, double actual, double expected, double tolerance, String what) {
		helper.assertTrue(Math.abs(actual - expected) <= tolerance, what + ": expected " + expected + " but was " + actual);
	}

	private static double localX(GameTestHelper helper, RailVehicle vehicle) {
		return helper.relativeVec(vehicle.position()).x;
	}

	@GameTest(maxTicks = 200, padding = 24)
	public void haulsCarriagesAndStopsAtEndOfLine(GameTestHelper helper) {
		eastWest(helper, 0, 23, 2);
		Locomotive locomotive = locomotive(helper, 7, 2, Direction.EAST);
		Coach first = couple(helper, locomotive, coach(helper));
		Wagon second = couple(helper, locomotive, wagon(helper));
		ServerPlayer driver = driver(helper, locomotive, FORWARD);
		helper.runAfterDelay(150, () -> {
			near(helper, locomotive.speed(), 0.0, 1.0E-6, "speed at the buffers");
			near(helper, localX(helper, locomotive), 24.0 - Locomotive.LENGTH / 2.0, 0.01, "locomotive position");
			near(helper, localX(helper, locomotive) - localX(helper, first), BEHIND_LOCOMOTIVE, 0.01, "locomotive to coach");
			near(helper, localX(helper, first) - localX(helper, second), BEHIND_CARRIAGE, 0.01, "coach to wagon");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 700, padding = 24)
	public void staysTogetherRoundBendsAndOverHill(GameTestHelper helper) {
		// An oval with a one-block hill on the far side.
		eastWest(helper, 1, 13, 0);
		eastWest(helper, 1, 13, 6);
		for (int z = 1; z <= 5; z++) {
			rail(helper, 0, 1, z, RailShape.NORTH_SOUTH);
			rail(helper, 14, 1, z, RailShape.NORTH_SOUTH);
		}
		rail(helper, 0, 1, 0, RailShape.SOUTH_EAST);
		rail(helper, 14, 1, 0, RailShape.SOUTH_WEST);
		rail(helper, 0, 1, 6, RailShape.NORTH_EAST);
		rail(helper, 14, 1, 6, RailShape.NORTH_WEST);
		rail(helper, 4, 1, 6, RailShape.ASCENDING_EAST);
		for (int x = 5; x <= 8; x++) {
			helper.setBlock(x, 1, 6, Blocks.STONE);
			rail(helper, x, 2, 6, RailShape.EAST_WEST);
		}
		rail(helper, 9, 1, 6, RailShape.ASCENDING_WEST);

		Locomotive locomotive = locomotive(helper, 9, 0, Direction.EAST);
		List<RailVehicle> train = new ArrayList<>(List.of(locomotive));
		train.add(couple(helper, locomotive, coach(helper)));
		train.add(couple(helper, locomotive, wagon(helper)));
		ServerPlayer driver = driver(helper, locomotive, FORWARD);
		double[] highest = {0.0};
		double[] travelled = {0.0};
		Vec3[] last = {locomotive.position()};
		helper.onEachTick(() -> {
			highest[0] = Math.max(highest[0], helper.relativeVec(locomotive.position()).y);
			double step = last[0].distanceTo(locomotive.position());
			helper.assertTrue(step < 0.75, "locomotive jumped " + step);
			travelled[0] += step;
			last[0] = locomotive.position();
			for (int i = 1; i < train.size(); i++) {
				double gap = train.get(i - 1).position().distanceTo(train.get(i).position());
				helper.assertTrue(gap > 1.5 && gap < BEHIND_LOCOMOTIVE + 0.03, "gap before vehicle " + i + " was " + gap);
			}
		});
		// One lap forwards, then change direction and go back round the other way.
		helper.runAfterDelay(250, () -> {
			helper.assertTrue(travelled[0] > 45.0, "only went " + travelled[0]);
			near(helper, highest[0], 2.0625, 0.05, "top of the hill");
			driver.setLastClientInput(BACK);
		});
		helper.runAfterDelay(500, () -> {
			near(helper, locomotive.speed(), -Locomotive.MAX_REVERSE_SPEED, 1.0E-6, "reverse speed");
			helper.assertTrue(locomotive.carriageCount() == 2, "lost a carriage");
			driver.discard();
			helper.succeed();
		});
	}

	private void junction(GameTestHelper helper, Input input, double endX, double endZ) {
		// Heading east, with branches to the north (left) and south (right) at x = 10.
		eastWest(helper, 0, 18, 9);
		for (int i = 1; i <= 8; i++) {
			rail(helper, 10, 1, 9 - i, RailShape.NORTH_SOUTH);
			rail(helper, 10, 1, 9 + i, RailShape.NORTH_SOUTH);
		}
		Locomotive locomotive = locomotive(helper, 5, 9, Direction.EAST);
		Coach coach = couple(helper, locomotive, coach(helper));
		ServerPlayer driver = driver(helper, locomotive, input);
		helper.runAfterDelay(130, () -> {
			Vec3 at = helper.relativeVec(locomotive.position());
			near(helper, at.x, endX, 0.02, "end x");
			near(helper, at.z, endZ, 0.02, "end z");
			near(helper, coach.position().distanceTo(locomotive.position()), BEHIND_LOCOMOTIVE, 0.02, "coach followed");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200, padding = 24)
	public void junctionStraightOn(GameTestHelper helper) {
		this.junction(helper, FORWARD, 19.0 - Locomotive.LENGTH / 2.0, 9.5);
	}

	@GameTest(maxTicks = 200, padding = 24)
	public void junctionLeft(GameTestHelper helper) {
		this.junction(helper, FORWARD_LEFT, 10.5, 1.0 + Locomotive.LENGTH / 2.0);
	}

	@GameTest(maxTicks = 200, padding = 24)
	public void junctionRight(GameTestHelper helper) {
		this.junction(helper, FORWARD_RIGHT, 10.5, 18.0 - Locomotive.LENGTH / 2.0);
	}

	@GameTest(maxTicks = 300, padding = 24)
	public void backsOntoLooseCarriageAndUncouples(GameTestHelper helper) {
		eastWest(helper, 0, 20, 2);
		Coach coach = coach(helper);
		coach.placeOn(helper.absolutePos(new BlockPos(3, 1, 2)), Direction.EAST);
		helper.getLevel().addFreshEntity(coach);
		Locomotive locomotive = locomotive(helper, 10, 2, Direction.EAST);
		ServerPlayer driver = driver(helper, locomotive, BACK);
		helper.runAfterDelay(80, () -> {
			helper.assertTrue(coach.locomotive() == locomotive, "did not couple up");
			locomotive.uncouple(coach);
		});
		helper.runAfterDelay(85, () -> {
			helper.assertTrue(coach.locomotive() == null, "coupled straight back up");
			driver.setLastClientInput(FORWARD);
		});
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(locomotive.carriageCount() == 0, "still coupled");
			helper.assertTrue(localX(helper, locomotive) - localX(helper, coach) > 8.0, "coach was dragged along");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(padding = 24)
	public void breakingMiddleCarriageSplitsTrain(GameTestHelper helper) {
		eastWest(helper, 0, 20, 2);
		Locomotive locomotive = locomotive(helper, 16, 2, Direction.EAST);
		Coach first = couple(helper, locomotive, coach(helper));
		Wagon middle = couple(helper, locomotive, wagon(helper));
		Coach last = couple(helper, locomotive, coach(helper));
		middle.oldLoad().setItem(0, new ItemStack(Items.DIAMOND, 5));
		helper.runAfterDelay(2, () -> {
			middle.kill(helper.getLevel());
			helper.assertTrue(locomotive.carriageCount() == 1, "carriages left: " + locomotive.carriageCount());
			helper.assertTrue(first.locomotive() == locomotive, "front coach should stay coupled");
			helper.assertTrue(last.locomotive() == null, "rear coach should be loose");
			boolean dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, middle.getBoundingBox().inflate(2.0))
				.stream().anyMatch(item -> item.getItem().is(Items.DIAMOND));
			helper.assertTrue(dropped, "load was not dropped");
			helper.succeed();
		});
	}

	@GameTest(padding = 24)
	public void trainSurvivesSaving(GameTestHelper helper) {
		eastWest(helper, 0, 20, 2);
		Locomotive original = locomotive(helper, 12, 2, Direction.EAST);
		couple(helper, original, wagon(helper)).oldLoad().setItem(3, new ItemStack(Items.COAL, 7));
		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		original.saveWithoutId(saved);
		Locomotive loaded = NarrowGauge.LOCOMOTIVE.create(helper.getLevel(), EntitySpawnReason.LOAD);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved.buildResult()));
		helper.assertTrue(loaded.carriageCount() == 1, "carriage list was not saved");
		TagValueOutput again = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		loaded.saveWithoutId(again);
		helper.assertValueEqual(again.buildResult(), saved.buildResult(), "saved data");
		helper.succeed();
	}

	@GameTest(maxTicks = 60, padding = 24)
	public void ridersSitInTheirSeatsAndStepOffBeside(GameTestHelper helper) {
		eastWest(helper, 0, 12, 4);
		for (int x = 0; x <= 12; x++) {
			for (int z = 0; z <= 8; z++) {
				if (z != 4) {
					helper.setBlock(x, 0, z, Blocks.STONE);
				}
			}
		}
		Locomotive locomotive = locomotive(helper, 6, 4, Direction.EAST);
		ServerPlayer driver = driver(helper, locomotive, Input.EMPTY);
		helper.runAfterDelay(5, () -> {
			locomotive.positionRider(driver);
			near(helper, localX(helper, locomotive) - helper.relativeVec(driver.position()).x, 0.6, 0.01, "driver sits in the cab");
			driver.stopRiding();
			Vec3 off = helper.relativeVec(driver.position());
			near(helper, Math.abs(off.z - 4.5), 1.0, 0.35, "stepped off beside the track");
			near(helper, off.y, 1.0, 0.01, "standing on the ground");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(padding = 24)
	public void diggingUpTrackStopsTrain(GameTestHelper helper) {
		eastWest(helper, 0, 12, 2);
		Locomotive locomotive = locomotive(helper, 6, 2, Direction.EAST);
		helper.setBlock(6, 1, 2, Blocks.AIR);
		helper.assertTrue(Track.shapeAt(helper.getLevel(), helper.absolutePos(new BlockPos(6, 1, 2))) == null, "rail still there");
		ServerPlayer driver = driver(helper, locomotive, FORWARD);
		double before = localX(helper, locomotive);
		helper.runAfterDelay(15, () -> {
			near(helper, localX(helper, locomotive), before, 1.0E-6, "stays put");
			driver.discard();
			helper.succeed();
		});
	}

	private static BlockPos signal(GameTestHelper helper, int x, int z, Direction facing) {
		BlockPos pos = helper.absolutePos(new BlockPos(x, 1, z));
		helper.getLevel().setBlock(pos, NarrowGauge.SIGNAL.defaultBlockState().setValue(SignalBlock.FACING, facing), 2);
		return pos;
	}

	private static BlockPos station(GameTestHelper helper, int x, int z, String name) {
		BlockPos pos = helper.absolutePos(new BlockPos(x, 1, z));
		helper.getLevel().setBlock(pos, NarrowGauge.STATION.defaultBlockState(), 2);
		helper.getLevel().setBlock(pos.above(), NarrowGauge.STATION.defaultBlockState().setValue(StationBlock.HALF, DoubleBlockHalf.UPPER), 2);
		((StationBlockEntity) helper.getLevel().getBlockEntity(pos)).rename(name);
		return pos;
	}

	private static boolean showsClear(GameTestHelper helper, BlockPos signal) {
		return helper.getLevel().getBlockState(signal).getValue(SignalBlock.CLEAR);
	}

	@GameTest(maxTicks = 300, padding = 24)
	public void signalHoldsTrainUntilSectionIsEmpty(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		BlockPos signal = signal(helper, 15, 1, Direction.WEST);
		Locomotive parked = locomotive(helper, 22, 2, Direction.EAST);
		Locomotive train = locomotive(helper, 5, 2, Direction.EAST);
		ServerPlayer driver = driver(helper, train, FORWARD);
		helper.runAfterDelay(120, () -> {
			helper.assertFalse(showsClear(helper, signal), "signal should be at danger");
			near(helper, localX(helper, train), 15.0 - 0.3 - Locomotive.LENGTH / 2.0, 0.03, "stopped at the signal");
			parked.discard();
		});
		helper.runAfterDelay(132, () -> helper.assertTrue(showsClear(helper, signal) || localX(helper, train) > 14.0, "signal should clear"));
		helper.runAfterDelay(200, () -> {
			helper.assertTrue(localX(helper, train) > 17.0, "train did not carry on");
			helper.assertFalse(showsClear(helper, signal), "signal should protect the train that passed it");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200, padding = 24)
	public void signalsOnlyApplyToTheirOwnDirection(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		BlockPos other = signal(helper, 12, 1, Direction.EAST);
		BlockPos held = signal(helper, 22, 1, Direction.WEST);
		helper.getLevel().setBlock(held.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
		Locomotive train = locomotive(helper, 5, 2, Direction.EAST);
		ServerPlayer driver = driver(helper, train, FORWARD);
		helper.runAfterDelay(150, () -> {
			helper.assertFalse(showsClear(helper, held), "redstone should hold the signal at danger");
			near(helper, localX(helper, train), 22.0 - 0.3 - Locomotive.LENGTH / 2.0, 0.03, "passed the first signal, stopped at the second");
			helper.assertTrue(showsClear(helper, other), "nothing is in the way of westbound trains here");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 1000, padding = 24)
	public void serviceShuttlesBetweenStations(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		BlockPos west = station(helper, 5, 4, "West");
		station(helper, 24, 4, "East");
		Locomotive train = locomotive(helper, 6, 2, Direction.EAST);
		Coach coach = couple(helper, train, coach(helper));
		helper.assertTrue(train.isAt(west), "train should be at the west station");
		train.startService(west);
		List<Double> stops = new ArrayList<>();
		boolean[] moving = {false};
		helper.onEachTick(() -> {
			boolean now = train.speed() != 0.0;
			if (moving[0] && !now) {
				// Middle of the whole train.
				double front = localX(helper, train) + Locomotive.LENGTH / 2.0;
				double rear = localX(helper, coach) - Carriage.LENGTH / 2.0;
				stops.add((front + rear) / 2.0);
			}
			moving[0] = now;
		});
		helper.succeedWhen(() -> {
			helper.assertTrue(stops.size() >= 4, "stops so far: " + stops);
			near(helper, stops.get(0), 24.5, 0.05, "first stop, at East");
			near(helper, stops.get(1), 31.0 - (Locomotive.LENGTH + BEHIND_CARRIAGE) / 2.0, 0.05, "turned back at the end of the line");
			near(helper, stops.get(2), 24.5, 0.05, "back at East");
			near(helper, stops.get(3), 5.5, 0.05, "back at West");
			helper.assertTrue(train.inService(), "service ended by itself");
		});
	}

	@GameTest(maxTicks = 300, padding = 24)
	public void driverCoastsIntoStationOrRunsThrough(GameTestHelper helper) {
		eastWest(helper, 0, 40, 2);
		station(helper, 14, 0, "First");
		station(helper, 28, 0, "Second");
		Locomotive train = locomotive(helper, 3, 2, Direction.EAST);
		ServerPlayer driver = driver(helper, train, FORWARD);
		helper.onEachTick(() -> {
			if (localX(helper, train) > 17.0) {
				driver.setLastClientInput(Input.EMPTY);
			}
		});
		helper.runAfterDelay(200, () -> {
			near(helper, localX(helper, train), 28.5, 0.03, "ran through the first station and stopped at the second");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 800, padding = 24)
	public void twoTrainsShareALoopSafely(GameTestHelper helper) {
		eastWest(helper, 1, 13, 0);
		eastWest(helper, 1, 13, 6);
		for (int z = 1; z <= 5; z++) {
			rail(helper, 0, 1, z, RailShape.NORTH_SOUTH);
			rail(helper, 14, 1, z, RailShape.NORTH_SOUTH);
		}
		rail(helper, 0, 1, 0, RailShape.SOUTH_EAST);
		rail(helper, 14, 1, 0, RailShape.SOUTH_WEST);
		rail(helper, 0, 1, 6, RailShape.NORTH_EAST);
		rail(helper, 14, 1, 6, RailShape.NORTH_WEST);
		signal(helper, 7, -1, Direction.WEST);
		signal(helper, 15, 3, Direction.NORTH);
		signal(helper, 7, 7, Direction.EAST);
		signal(helper, -1, 3, Direction.SOUTH);
		Locomotive one = locomotive(helper, 3, 0, Direction.EAST);
		Locomotive two = locomotive(helper, 11, 6, Direction.WEST);
		one.startService(one.blockPosition());
		two.startService(two.blockPosition());
		double[] travelled = {0.0, 0.0};
		helper.onEachTick(() -> {
			travelled[0] += Math.abs(one.speed());
			travelled[1] += Math.abs(two.speed());
			double apart = one.position().distanceTo(two.position());
			helper.assertTrue(apart > 2.3, "trains came within " + apart);
		});
		helper.runAfterDelay(700, () -> {
			helper.assertTrue(travelled[0] > 80.0 && travelled[1] > 80.0, "trains got stuck: " + travelled[0] + ", " + travelled[1]);
			helper.succeed();
		});
	}

	@GameTest
	public void stationBreaksAsOneAndDropsOnce(GameTestHelper helper) {
		BlockPos lower = station(helper, 2, 2, "Short");
		BlockPos upper = lower.above();
		helper.getLevel().destroyBlock(upper, true);
		helper.assertTrue(helper.getLevel().getBlockState(lower).isAir(), "bottom half left behind");
		helper.assertItemEntityCountIs(NarrowGauge.STATION_ITEM, new BlockPos(2, 1, 2), 3.0, 1);
		lower = station(helper, 5, 5, "Short");
		helper.getLevel().destroyBlock(lower, true);
		helper.assertTrue(helper.getLevel().getBlockState(lower.above()).isAir(), "top half left behind");
		helper.assertItemEntityCountIs(NarrowGauge.STATION_ITEM, new BlockPos(5, 1, 5), 2.0, 1);
		helper.succeed();
	}

	@GameTest(padding = 24)
	public void carriagesSeatFour(GameTestHelper helper) {
		eastWest(helper, 0, 20, 2);
		Locomotive train = locomotive(helper, 14, 2, Direction.EAST);
		for (Carriage carriage : List.of(couple(helper, train, coach(helper)), couple(helper, train, wagon(helper)))) {
			List<Vec3> places = new ArrayList<>();
			for (int i = 0; i < 5; i++) {
				ServerPlayer rider = helper.makeMockServerPlayerInLevel();
				helper.assertTrue(rider.startRiding(carriage) == i < 4, "rider " + i + " of " + carriage);
				if (i < 4) {
					carriage.positionRider(rider);
					places.add(rider.position());
				}
			}
			for (int a = 0; a < 4; a++) {
				for (int b = 0; b < a; b++) {
					helper.assertTrue(places.get(a).distanceTo(places.get(b)) > 0.5, "two riders share a seat");
				}
			}
			carriage.getPassengers().forEach(Entity::discard);
		}
		helper.succeed();
	}

	private static boolean place(GameTestHelper helper, ServerPlayer player, Item item, int x, int z) {
		BlockPos pos = helper.absolutePos(new BlockPos(x, 1, z));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		return player.getMainHandItem()
			.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)))
			.consumesAction();
	}

	private static List<Carriage> carriages(GameTestHelper helper, int z) {
		return helper.getLevel()
			.getEntitiesOfClass(Carriage.class, new AABB(helper.absolutePos(new BlockPos(0, 1, z))).inflate(0, 1, 0).expandTowards(40, 0, 0))
			.stream().sorted(Comparator.comparingDouble(RailVehicle::getX)).toList();
	}

	@GameTest(padding = 24)
	public void carriagesSnapOnOnlyWhenClose(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		eastWest(helper, 0, 30, 4);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		helper.assertFalse(place(helper, player, NarrowGauge.COACH_ITEM, 10, 2), "coach placed on empty track");
		Locomotive train = locomotive(helper, 20, 2, Direction.EAST);
		helper.assertFalse(place(helper, player, NarrowGauge.COACH_ITEM, 10, 2), "coach placed too far away");
		helper.assertFalse(place(helper, player, NarrowGauge.COACH_ITEM, 19, 4), "coach placed on a different line");
		helper.assertTrue(carriages(helper, 2).isEmpty() && carriages(helper, 4).isEmpty(), "refused coach was left behind");
		helper.assertTrue(place(helper, player, NarrowGauge.COACH_ITEM, 15, 2), "coach refused near the train");
		helper.assertTrue(place(helper, player, NarrowGauge.WAGON_ITEM, 13, 2), "wagon refused near the coach");
		List<Carriage> placed = carriages(helper, 2);
		helper.assertTrue(placed.size() == 2 && train.carriageCount() == 2, "not coupled to the train");
		near(helper, train.getX() - placed.get(1).getX(), BEHIND_LOCOMOTIVE, 0.01, "coach against the locomotive");
		near(helper, placed.get(1).getX() - placed.get(0).getX(), BEHIND_CARRIAGE, 0.01, "wagon against the coach");
		helper.assertTrue(placed.stream().allMatch(Carriage::isCoupled), "coupling not shown");
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 100, padding = 24)
	public void looseCarriagesCoupleTogetherAndToALocomotive(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		Coach first = coach(helper);
		first.placeOn(helper.absolutePos(new BlockPos(10, 1, 2)), Direction.EAST);
		helper.getLevel().addFreshEntity(first);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		helper.assertTrue(place(helper, player, NarrowGauge.WAGON_ITEM, 7, 2), "wagon refused behind a loose coach");
		helper.assertTrue(place(helper, player, NarrowGauge.WAGON_ITEM, 13, 2), "wagon refused in front of a loose coach");
		List<Carriage> loose = carriages(helper, 2);
		helper.assertTrue(loose.size() == 3, "expected three carriages");
		near(helper, loose.get(1).getX() - loose.get(0).getX(), BEHIND_CARRIAGE, 0.03, "rear wagon against the coach");
		near(helper, loose.get(2).getX() - loose.get(1).getX(), BEHIND_CARRIAGE, 0.03, "front wagon against the coach");
		helper.runAfterDelay(20, () -> {
			helper.assertTrue(loose.get(0).isCoupled() && loose.get(1).isCoupled() && !loose.get(2).isCoupled(), "loose couplings shown wrongly");
			player.setYRot(-90.0F);
			helper.assertTrue(place(helper, player, NarrowGauge.LOCOMOTIVE_ITEM, 15, 2), "locomotive refused");
			Locomotive train = helper.getLevel().getEntitiesOfClass(Locomotive.class, loose.get(2).getBoundingBox().inflate(3.0)).getFirst();
			helper.assertTrue(train.carriageCount() == 3, "coupled " + train.carriageCount() + " of 3");
			train.uncouple(loose.get(1));
			helper.assertTrue(loose.get(2).isCoupled() && !loose.get(1).isCoupled() && loose.get(0).isCoupled(), "uncoupling shown wrongly");
			player.discard();
			helper.succeed();
		});
	}

	@GameTest(padding = 24)
	public void carriageColoursVaryAndAreRemembered(GameTestHelper helper) {
		Set<CarriageColour> seen = EnumSet.noneOf(CarriageColour.class);
		for (int i = 0; i < 300; i++) {
			seen.add(coach(helper).colour());
		}
		helper.assertTrue(seen.size() == 10, "only saw " + seen);
		for (CarriageColour colour : CarriageColour.values()) {
			Coach coach = coach(helper);
			coach.setColour(colour);
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
			coach.saveWithoutId(output);
			Coach loaded = coach(helper);
			loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), output.buildResult()));
			helper.assertTrue(loaded.colour() == colour, colour + " came back as " + loaded.colour());
		}
		helper.succeed();
	}

	@GameTest(padding = 24)
	public void engineColoursVaryAndAreRemembered(GameTestHelper helper) {
		Set<LocomotiveColour> seen = EnumSet.noneOf(LocomotiveColour.class);
		for (int i = 0; i < 100; i++) {
			seen.add(NarrowGauge.LOCOMOTIVE.create(helper.getLevel(), EntitySpawnReason.COMMAND).colour());
		}
		helper.assertTrue(seen.size() == 4, "only saw " + seen);
		for (LocomotiveColour colour : LocomotiveColour.values()) {
			for (boolean old : new boolean[] {false, true}) {
				Locomotive engine = NarrowGauge.LOCOMOTIVE.create(helper.getLevel(), EntitySpawnReason.COMMAND);
				engine.setColour(colour);
				TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
				engine.saveWithoutId(output);
				CompoundTag tag = output.buildResult();
				if (old) {
					tag.remove("colour");
				}
				Locomotive loaded = NarrowGauge.LOCOMOTIVE.create(helper.getLevel(), EntitySpawnReason.COMMAND);
				loaded.setColour(LocomotiveColour.BLUE);
				loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
				LocomotiveColour expected = old ? LocomotiveColour.GREEN : colour;
				helper.assertTrue(loaded.colour() == expected, "expected " + expected + " but came back as " + loaded.colour());
			}
		}
		helper.succeed();
	}

	/** Trains saved with the old, closer spacing can find themselves too long for the track behind them. */
	@GameTest(maxTicks = 80, padding = 24)
	public void trainMovesUpWhenTrackBehindIsTooShort(GameTestHelper helper) {
		eastWest(helper, 0, 20, 2);
		Locomotive train = locomotive(helper, 3, 2, Direction.EAST);
		double needed = Locomotive.LENGTH + BEHIND_CARRIAGE;
		Coach coach = couple(helper, train, coach(helper));
		helper.runAfterDelay(40, () -> {
			near(helper, localX(helper, train), needed - Locomotive.LENGTH / 2.0, 0.02, "moved up to fit");
			near(helper, localX(helper, train) - localX(helper, coach), BEHIND_LOCOMOTIVE, 0.01, "spacing");
			helper.succeed();
		});
	}

	/** Single line from the west, splitting at x = 10 to the east, north (left) and south (right). */
	private static BlockPos points(GameTestHelper helper) {
		eastWest(helper, 0, 9, 9);
		eastWest(helper, 11, 20, 9);
		for (int i = 1; i <= 8; i++) {
			rail(helper, 10, 1, 9 - i, RailShape.NORTH_SOUTH);
			rail(helper, 10, 1, 9 + i, RailShape.NORTH_SOUTH);
		}
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setYRot(-90.0F);
		BlockPos pos = helper.absolutePos(new BlockPos(10, 1, 9));
		helper.getLevel().setBlock(pos.below(), Blocks.STONE.defaultBlockState(), 3);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(NarrowGauge.POINTS_ITEM));
		player.getMainHandItem().useOn(new UseOnContext(
			player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos.below()), Direction.UP, pos.below(), false)));
		player.discard();
		BlockState state = helper.getLevel().getBlockState(pos);
		helper.assertTrue(state.is(NarrowGauge.POINTS) && state.getValue(PointsBlock.FACING) == Direction.EAST, "points not placed: " + state);
		helper.assertTrue(exit(helper, pos) == PointsBlock.Exit.STRAIGHT, "should start straight on");
		return pos;
	}

	private static PointsBlock.Exit exit(GameTestHelper helper, BlockPos points) {
		return helper.getLevel().getBlockState(points).getValue(PointsBlock.EXIT);
	}

	private static void click(GameTestHelper helper, BlockPos pos) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		helper.getLevel().getBlockState(pos).useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
		player.discard();
	}

	private void throughPoints(GameTestHelper helper, int clicks, Input input, double endX, double endZ, PointsBlock.Exit expected) {
		BlockPos points = points(helper);
		for (int i = 0; i < clicks; i++) {
			click(helper, points);
		}
		Locomotive train = locomotive(helper, 5, 9, Direction.EAST);
		Coach coach = couple(helper, train, coach(helper));
		ServerPlayer driver = driver(helper, train, input);
		boolean[] tried = {false};
		helper.onEachTick(() -> {
			if (!tried[0] && coach.standsOnAny(Set.of(points))) {
				tried[0] = true;
				click(helper, points);
				helper.assertTrue(exit(helper, points) == expected, "points moved under a train");
			}
		});
		helper.runAfterDelay(140, () -> {
			helper.assertTrue(tried[0], "never crossed the points");
			Vec3 at = helper.relativeVec(train.position());
			near(helper, at.x, endX, 0.02, "end x");
			near(helper, at.z, endZ, 0.02, "end z");
			near(helper, coach.position().distanceTo(train.position()), BEHIND_LOCOMOTIVE, 0.02, "coach followed");
			// And back again: a trailing train always returns to the single line.
			driver.setLastClientInput(new Input(false, true, false, false, false, false, false));
		});
		helper.runAfterDelay(340, () -> {
			near(helper, helper.relativeVec(coach.position()).z, 9.5, 0.02, "back on the single line");
			helper.assertTrue(localX(helper, coach) < 3.0, "did not get back to the start: " + localX(helper, coach));
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 400, padding = 24)
	public void pointsStraight(GameTestHelper helper) {
		this.throughPoints(helper, 0, FORWARD, 21.0 - Locomotive.LENGTH / 2.0, 9.5, PointsBlock.Exit.STRAIGHT);
	}

	@GameTest(maxTicks = 400, padding = 24)
	public void pointsClickedLeft(GameTestHelper helper) {
		this.throughPoints(helper, 1, FORWARD, 10.5, 1.0 + Locomotive.LENGTH / 2.0, PointsBlock.Exit.LEFT);
	}

	@GameTest(maxTicks = 400, padding = 24)
	public void pointsClickedRight(GameTestHelper helper) {
		this.throughPoints(helper, 2, FORWARD, 10.5, 18.0 - Locomotive.LENGTH / 2.0, PointsBlock.Exit.RIGHT);
	}

	@GameTest(maxTicks = 400, padding = 24)
	public void driverSwitchesPoints(GameTestHelper helper) {
		this.throughPoints(helper, 0, new Input(true, false, false, true, false, false, false), 10.5, 18.0 - Locomotive.LENGTH / 2.0, PointsBlock.Exit.RIGHT);
	}

	/** Three clicks: left, right, then taking turns. */
	@GameTest(maxTicks = 500, padding = 24)
	public void pointsTakeTurns(GameTestHelper helper) {
		BlockPos points = points(helper);
		for (int i = 0; i < 3; i++) {
			click(helper, points);
		}
		helper.assertTrue(exit(helper, points) == PointsBlock.Exit.STRAIGHT, "should start straight on");
		Locomotive first = locomotive(helper, 6, 9, Direction.EAST);
		Coach coach = couple(helper, first, coach(helper));
		ServerPlayer[] secondDriver = {null};
		ServerPlayer firstDriver = driver(helper, first, FORWARD);
		helper.onEachTick(() -> {
			if (secondDriver[0] == null && coach.standsOnAny(Set.of(points))) {
				helper.assertTrue(exit(helper, points) == PointsBlock.Exit.STRAIGHT, "points moved under a train");
			}
		});
		Locomotive[] second = {null};
		helper.runAfterDelay(120, () -> {
			near(helper, helper.relativeVec(first.position()).z, 9.5, 0.02, "first train goes straight on");
			helper.assertTrue(exit(helper, points) == PointsBlock.Exit.LEFT, "should be set left for the next train, not " + exit(helper, points));
			second[0] = locomotive(helper, 5, 9, Direction.EAST);
			secondDriver[0] = driver(helper, second[0], FORWARD);
		});
		helper.runAfterDelay(240, () -> {
			near(helper, helper.relativeVec(second[0].position()).x, 10.5, 0.02, "second train turns off");
			helper.assertTrue(helper.relativeVec(second[0].position()).z < 6.0, "second train goes left");
			helper.assertTrue(exit(helper, points) == PointsBlock.Exit.RIGHT, "should be set right for the next train, not " + exit(helper, points));
			firstDriver.setLastClientInput(BACK);
		});
		helper.runAfterDelay(420, () -> {
			helper.assertTrue(localX(helper, first) < 8.0, "first train did not come back: " + localX(helper, first));
			helper.assertTrue(exit(helper, points) == PointsBlock.Exit.RIGHT, "a train coming back should not use up a turn");
			click(helper, points);
			helper.assertTrue(exit(helper, points) == PointsBlock.Exit.STRAIGHT, "a click should end taking turns");
			firstDriver.discard();
			secondDriver[0].discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200, padding = 24)
	public void signalWorksFromFurtherAway(GameTestHelper helper) {
		eastWest(helper, 0, 30, 4);
		BlockPos signal = signal(helper, 15, 1, Direction.WEST);
		locomotive(helper, 22, 4, Direction.EAST);
		Locomotive train = locomotive(helper, 5, 4, Direction.EAST);
		ServerPlayer driver = driver(helper, train, FORWARD);
		helper.runAfterDelay(120, () -> {
			helper.assertFalse(showsClear(helper, signal), "signal should be at danger");
			near(helper, localX(helper, train), 15.0 - 0.3 - Locomotive.LENGTH / 2.0, 0.03, "stopped at the signal");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40, padding = 24)
	public void signalArmsKeepClearOfTheTrack(GameTestHelper helper) {
		eastWest(helper, 0, 20, 4);
		eastWest(helper, 0, 20, 6);
		BlockPos left = signal(helper, 5, 3, Direction.WEST);
		BlockPos right = signal(helper, 5, 7, Direction.WEST);
		BlockPos between = signal(helper, 5, 5, Direction.WEST);
		helper.runAfterDelay(20, () -> {
			for (var expected : java.util.Map.of(left, SignalBlock.Arm.LEFT, right, SignalBlock.Arm.RIGHT, between, SignalBlock.Arm.SHORT).entrySet()) {
				helper.assertTrue(helper.getLevel().getBlockState(expected.getKey()).getValue(SignalBlock.ARM) == expected.getValue(), "arm should be " + expected.getValue());
				helper.assertTrue(showsClear(helper, expected.getKey()), "should be clear");
			}
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 40, padding = 24)
	public void pointsFollowRedstoneAndKeepTheirShape(GameTestHelper helper) {
		BlockPos points = points(helper);
		// The game bends rails towards new neighbours; points must ignore that.
		for (BlockPos beside : List.of(points.north(), points.south(), points.east(), points.west())) {
			helper.getLevel().setBlock(beside, Blocks.AIR.defaultBlockState(), 3);
			helper.getLevel().setBlock(beside, Blocks.RAIL.defaultBlockState(), 3);
		}
		BlockState state = helper.getLevel().getBlockState(points);
		helper.assertTrue(state.getValue(PointsBlock.SHAPE) == RailShape.EAST_WEST || state.getValue(PointsBlock.EXIT) != PointsBlock.Exit.STRAIGHT, "bent: " + state);
		helper.getLevel().setBlock(points.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
		helper.runAfterDelay(5, () -> {
			PointsBlock.Exit powered = exit(helper, points);
			helper.assertTrue(powered == PointsBlock.Exit.RIGHT, "powered points set to " + powered);
			click(helper, points);
			helper.assertTrue(exit(helper, points) == powered, "clicked while held by redstone");
			helper.getLevel().setBlock(points.below(), Blocks.STONE.defaultBlockState(), 3);
		});
		helper.runAfterDelay(12, () -> {
			helper.assertTrue(exit(helper, points) == PointsBlock.Exit.STRAIGHT, "did not return: " + exit(helper, points));
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 300, padding = 24)
	public void waitsForBlockOnTheTrack(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		BlockPos block = helper.absolutePos(new BlockPos(15, 2, 2));
		helper.getLevel().setBlock(block, Blocks.STONE.defaultBlockState(), 2);
		// Things without a solid shape, and tunnel roofs, are no obstacle.
		helper.getLevel().setBlock(helper.absolutePos(new BlockPos(10, 3, 2)), Blocks.STONE.defaultBlockState(), 2);
		Locomotive train = locomotive(helper, 4, 2, Direction.EAST);
		ServerPlayer driver = driver(helper, train, FORWARD);
		double[] sharpest = {0.0, 0.0};
		helper.onEachTick(() -> {
			if (localX(helper, train) < 14.0) {
				sharpest[0] = Math.max(sharpest[0], sharpest[1] - train.speed());
				sharpest[1] = train.speed();
			}
		});
		helper.runAfterDelay(150, () -> {
			near(helper, localX(helper, train), 15.0 - 0.5 - Locomotive.LENGTH / 2.0, 0.03, "stopped short of the block");
			helper.assertTrue(sharpest[0] < 0.08, "stopped sharply: " + sharpest[0]);
			helper.getLevel().setBlock(block, Blocks.AIR.defaultBlockState(), 2);
		});
		helper.runAfterDelay(240, () -> {
			helper.assertTrue(localX(helper, train) > 18.0, "did not carry on once the block had gone");
			driver.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 400, padding = 24)
	public void waitsForAnimalThenEasesItAside(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		for (int x = 0; x <= 30; x++) {
			for (int z = 0; z <= 4; z++) {
				if (z != 2) {
					helper.getLevel().setBlock(helper.absolutePos(new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState(), 2);
				}
			}
		}
		Cow cow = EntityTypes.COW.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		cow.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(15, 1, 2))));
		cow.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
		helper.getLevel().addFreshEntity(cow);
		float health = cow.getHealth();
		Locomotive train = locomotive(helper, 4, 2, Direction.EAST);
		ServerPlayer driver = driver(helper, train, FORWARD);
		int[] stopped = {0};
		helper.onEachTick(() -> {
			if (helper.getTick() > 20 && train.speed() == 0.0 && localX(helper, train) < 15.0) {
				stopped[0]++;
			}
		});
		helper.runAfterDelay(300, () -> {
			helper.assertTrue(stopped[0] >= 40 && stopped[0] <= 60, "waited " + stopped[0] + " ticks");
			helper.assertTrue(localX(helper, train) > 20.0, "stuck behind the cow at " + localX(helper, train));
			helper.assertTrue(cow.isAlive() && cow.getHealth() == health, "cow was hurt");
			helper.assertTrue(Math.abs(helper.relativeVec(cow.position()).z - 2.5) > 0.7, "cow still on the track");
			cow.discard();
			driver.discard();
			helper.succeed();
		});
	}

	private static <T extends Mob> T creature(GameTestHelper helper, EntityType<T> type, double x, double z) {
		T creature = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		creature.snapTo(helper.absoluteVec(new Vec3(x, 1.0, z)));
		creature.setNoAi(true);
		helper.getLevel().addFreshEntity(creature);
		return creature;
	}

	private static void click(ServerPlayer player, Carriage carriage, Item held) {
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(held));
		carriage.interact(player, InteractionHand.MAIN_HAND, carriage.position());
	}

	@GameTest(maxTicks = 160, padding = 24)
	public void animalsAndVillagersRideInTheWagon(GameTestHelper helper) {
		eastWest(helper, 0, 30, 2);
		Locomotive train = locomotive(helper, 6, 2, Direction.EAST);
		Wagon wagon = couple(helper, train, wagon(helper));
		double x = localX(helper, wagon);
		Mob zombie = creature(helper, EntityTypes.ZOMBIE, x, 1.0);
		Mob cow = creature(helper, EntityTypes.COW, x, 4.0);
		Mob villager = creature(helper, EntityTypes.VILLAGER, x, 4.5);
		Mob chicken = creature(helper, EntityTypes.CHICKEN, x, 5.0);
		Mob pig = creature(helper, EntityTypes.PIG, x, 5.6);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		helper.onEachTick(() -> {
			for (Mob rider : List.of(cow, villager, chicken)) {
				if (rider.isAlive() && rider.getLastDamageSource() != null) {
					helper.fail(rider + " hurt by " + rider.getLastDamageSource() + " at " + helper.relativeVec(rider.position()) + " riding " + rider.isPassenger()
						+ " eye block " + helper.getLevel().getBlockState(BlockPos.containing(rider.getEyePosition())) + " tick " + helper.getTick());
				}
			}
		});
		player.snapTo(helper.absoluteVec(new Vec3(x, 1.0, 5.0)));
		helper.runAfterDelay(3, () -> {
			click(player, wagon, Items.WHEAT);
			helper.assertValueEqual(wagon.getPassengers(), List.<Entity>of(cow, villager, chicken), "aboard");
			helper.assertTrue(!zombie.isPassenger() && !pig.isPassenger(), "someone got in who should not");
			click(player, wagon, Items.AIR);
			helper.assertTrue(!player.isPassenger(), "player squeezed into a full wagon");
			helper.assertTrue(wagon.getPassengers().isEmpty(), "they did not hop out");
			click(player, wagon, Items.WHEAT);
			helper.assertTrue(wagon.getPassengers().size() == 3, "they did not hop back in");
			player.startRiding(train, true, false);
			player.setLastClientInput(FORWARD);
		});
		helper.runAfterDelay(100, () -> {
			helper.assertTrue(localX(helper, wagon) > x + 8.0, "train did not move");
			for (Mob rider : List.of(cow, villager, chicken)) {
				helper.assertTrue(rider.isAlive() && rider.getHealth() == rider.getMaxHealth(), rider + " was hurt by " + rider.getLastDamageSource() + " health " + rider.getHealth() + " of " + rider.getMaxHealth());
				helper.assertTrue(rider.position().distanceTo(wagon.position()) < 1.1, rider + " was left behind");
				near(helper, rider.getY() - wagon.getY(), 8.5 / 16.0, 0.05, "stands on the floor");
			}
			List.of(zombie, cow, villager, chicken, pig, player).forEach(Entity::discard);
			helper.succeed();
		});
	}

	@GameTest(padding = 24)
	public void ledAnimalsHopInAndTheLeadComesBack(GameTestHelper helper) {
		eastWest(helper, 0, 12, 2);
		Wagon wagon = couple(helper, locomotive(helper, 10, 2, Direction.EAST), wagon(helper));
		double x = localX(helper, wagon);
		Mob stranger = creature(helper, EntityTypes.PIG, x, 3.8);
		Mob cow = creature(helper, EntityTypes.COW, x, 5.0);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(x, 1.0, 5.0)));
		cow.setLeashedTo(player, true);
		helper.runAfterDelay(2, () -> {
			click(player, wagon, Items.AIR);
			helper.assertValueEqual(wagon.getPassengers(), List.<Entity>of(cow), "aboard");
			helper.assertTrue(!cow.isLeashed(), "still on the lead");
			click(player, wagon, Items.AIR);
			helper.assertTrue(player.getVehicle() == wagon, "no room for the player beside the cow");
			List.of(stranger, cow, player).forEach(Entity::discard);
			helper.succeed();
		});
	}

	@GameTest(padding = 24)
	public void thingsFromOldChestWagonsAreHandedBack(GameTestHelper helper) {
		eastWest(helper, 0, 12, 2);
		Wagon wagon = couple(helper, locomotive(helper, 10, 2, Direction.EAST), wagon(helper));
		wagon.oldLoad().setItem(5, new ItemStack(Items.DIAMOND, 5));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(helper.absoluteVec(new Vec3(8.0, 1.0, 5.0)));
		click(player, wagon, Items.AIR);
		int diamonds = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2.0))
			.stream().filter(item -> item.getItem().is(Items.DIAMOND)).mapToInt(item -> item.getItem().getCount()).sum();
		helper.assertValueEqual(diamonds, 5, "diamonds handed back");
		helper.assertTrue(wagon.oldLoad().isEmpty(), "things were duplicated");
		player.discard();
		helper.succeed();
	}

	private static void lay(GameTestHelper helper, ServerPlayer player, Item item, int x, int z, float yaw) {
		BlockPos ground = helper.absolutePos(new BlockPos(x, 0, z));
		helper.getLevel().setBlock(ground, Blocks.STONE.defaultBlockState(), 3);
		player.setYRot(yaw);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
		player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(ground), Direction.UP, ground, false)));
	}

	private static void shape(GameTestHelper helper, int x, int z, RailShape expected, String what) {
		helper.assertValueEqual(Track.shapeAt(helper.getLevel(), helper.absolutePos(new BlockPos(x, 1, z))), expected, what);
	}

	/** Side tracks laid every way a player might, on both sides of points heading south (yaw 0) at 3, 3. */
	@GameTest(padding = 8)
	public void sideTracksAlwaysJoinThePoints(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		BlockPos points = helper.absolutePos(new BlockPos(3, 1, 3));
		for (int out : new int[] {1, -1}) {
			Direction side = out > 0 ? Direction.EAST : Direction.WEST;
			for (int straight = 1; straight <= 3; straight++) {
				for (int turn : new int[] {1, -1}) {
					for (float yaw : new float[] {0.0F, -90.0F * out}) {
						for (boolean swap : new boolean[] {false, true}) {
							for (int x = 0; x < 7; x++) {
								for (int z = 0; z < 7; z++) {
									helper.setBlock(x, 1, z, Blocks.AIR);
								}
							}
							for (int z = 0; z <= 6; z++) {
								lay(helper, player, z == 3 && !swap ? NarrowGauge.POINTS_ITEM : Items.RAIL, 3, z, 0.0F);
							}
							for (int i = 1; i <= straight; i++) {
								lay(helper, player, Items.RAIL, 3 + out * i, 3, yaw);
							}
							for (int i = 1; i <= 2; i++) {
								lay(helper, player, Items.RAIL, 3 + out * straight, 3 + turn * i, 0.0F);
							}
							if (swap) {
								helper.setBlock(3, 1, 3, Blocks.AIR);
								lay(helper, player, NarrowGauge.POINTS_ITEM, 3, 3, 0.0F);
							}
							String how = side + ", " + straight + " straight, turn " + turn + ", yaw " + yaw + ", swapped in " + swap;
							helper.assertTrue(Track.leadsAway(helper.getLevel(), points, side), "side not joined: " + how);
							helper.assertTrue(Track.leadsAway(helper.getLevel(), points, Direction.SOUTH), "straight not joined: " + how);
							TrackPath path = new TrackPath(Track.at(helper.getLevel(), points.relative(side), side), 0.0);
							helper.assertTrue(path.extendAhead(helper.getLevel(), 20.0, Track.Turn.NONE) > straight, "side track is broken: " + how);
						}
					}
				}
			}
		}
		player.discard();
		helper.succeed();
	}

	@GameTest(padding = 8)
	public void pointsLeaveATrackAlongsideAlone(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		for (int z = 0; z <= 7; z++) {
			lay(helper, player, z == 3 ? NarrowGauge.POINTS_ITEM : Items.RAIL, 3, z, 0.0F);
		}
		// One line laid forwards past the points, the other backwards.
		for (int i = 1; i <= 6; i++) {
			lay(helper, player, Items.RAIL, 4, i, 0.0F);
			lay(helper, player, Items.RAIL, 2, 7 - i, 180.0F);
		}
		for (int z = 1; z <= 6; z++) {
			shape(helper, 4, z, RailShape.NORTH_SOUTH, "line on the left at " + z);
			shape(helper, 2, z, RailShape.NORTH_SOUTH, "line on the right at " + z);
			shape(helper, 3, z, RailShape.NORTH_SOUTH, "main line at " + z);
		}
		player.discard();
		helper.succeed();
	}

	@GameTest(padding = 24)
	public void spawnEggsFillTheWagon(GameTestHelper helper) {
		eastWest(helper, 0, 12, 2);
		Wagon wagon = couple(helper, locomotive(helper, 6, 2, Direction.EAST), wagon(helper));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(3.0, 1.0, 5.0)));
		AABB around = wagon.getBoundingBox().inflate(6.0);
		Item[] eggs = {Items.ZOMBIE_SPAWN_EGG, Items.CAMEL_SPAWN_EGG, Items.VILLAGER_SPAWN_EGG, Items.COW_SPAWN_EGG, Items.PIG_SPAWN_EGG, Items.CHICKEN_SPAWN_EGG, Items.VILLAGER_SPAWN_EGG};
		int[] aboard = {0, 0, 1, 2, 2, 3, 3};
		for (int i = 0; i < eggs.length; i++) {
			int before = wagon.getPassengers().size();
			click(player, wagon, eggs[i]);
			helper.assertValueEqual(wagon.getPassengers().size(), aboard[i], "aboard after egg " + i);
			helper.assertValueEqual(helper.getLevel().getEntitiesOfClass(Mob.class, around).size(), aboard[i], "creatures about after egg " + i);
			helper.assertValueEqual(player.getMainHandItem().isEmpty(), aboard[i] > before, "egg used up " + i);
		}
		List.copyOf(wagon.getPassengers()).forEach(Entity::discard);
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 60, padding = 24)
	public void villagersRideInTheCoach(GameTestHelper helper) {
		eastWest(helper, 0, 12, 2);
		Coach coach = couple(helper, locomotive(helper, 6, 2, Direction.EAST), coach(helper));
		double x = localX(helper, coach);
		Mob cow = creature(helper, EntityTypes.COW, x, 4.0);
		Mob one = creature(helper, EntityTypes.VILLAGER, x, 4.5);
		Mob two = creature(helper, EntityTypes.VILLAGER, x + 1.0, 4.5);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(x, 1.0, 5.0)));
		click(player, coach, Items.STICK);
		helper.assertTrue(one.getVehicle() == coach && two.getVehicle() == coach, "villagers should get in");
		helper.assertTrue(!cow.isPassenger() && !player.isPassenger(), "nobody else should");
		click(player, coach, Items.STICK);
		helper.assertTrue(!one.isPassenger() && !two.isPassenger(), "villagers should get out");
		helper.assertTrue(Math.abs(helper.relativeVec(one.position()).z - 2.5) > 0.9, "got out onto the track");
		one.discard();
		two.discard();
		click(player, coach, Items.COW_SPAWN_EGG);
		helper.assertTrue(coach.getPassengers().isEmpty(), "cows may not ride in a coach");
		click(player, coach, Items.VILLAGER_SPAWN_EGG);
		helper.assertValueEqual(coach.getPassengers().size(), 1, "aboard after a villager egg");
		// An empty hand still means sitting down, beside the villager.
		click(player, coach, Items.AIR);
		helper.assertTrue(player.getVehicle() == coach && coach.getPassengers().size() == 2, "player should sit down");
		player.stopRiding();
		List.copyOf(coach.getPassengers()).forEach(Entity::discard);
		// With no villagers about, whatever is held does not matter.
		click(player, coach, Items.STICK);
		helper.assertTrue(player.getVehicle() == coach, "player should sit down with something in hand");
		cow.discard();
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 60, padding = 24)
	public void wagonCarriesOneBlock(GameTestHelper helper) {
		eastWest(helper, 0, 12, 2);
		Wagon wagon = couple(helper, locomotive(helper, 6, 2, Direction.EAST), wagon(helper));
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.snapTo(helper.absoluteVec(new Vec3(localX(helper, wagon), 1.0, 5.0)));
		for (Item unsuitable : new Item[] {Items.OAK_DOOR, Items.VINE, Items.BARRIER, NarrowGauge.SIGNAL.asItem(), Items.CARROT, Items.WHEAT_SEEDS, Items.STICK}) {
			click(player, wagon, unsuitable);
			helper.assertTrue(wagon.load().isEmpty() && player.getMainHandItem().getCount() == 1, unsuitable + " should not go in");
		}
		// What is inside a shulker box must come back with it.
		ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 3))));
		player.setItemInHand(InteractionHand.MAIN_HAND, box.copy());
		wagon.interact(player, InteractionHand.MAIN_HAND, wagon.position());
		helper.assertTrue(player.getMainHandItem().isEmpty() && ItemStack.matches(wagon.load(), box), "box should go in");
		// The player stands to the south, on the right of a train heading east.
		helper.assertValueEqual(wagon.loadTurn(), 1, "turned towards the player");
		Mob villager = creature(helper, EntityTypes.VILLAGER, localX(helper, wagon), 4.5);
		click(player, wagon, Items.STICK);
		helper.assertTrue(!villager.isPassenger() && !wagon.load().isEmpty(), "nobody rides with a block");
		villager.discard();
		TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		wagon.saveWithoutId(saved);
		Wagon loaded = wagon(helper);
		loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), saved.buildResult()));
		helper.assertTrue(ItemStack.matches(loaded.load(), box) && loaded.loadTurn() == 1, "block should be saved");
		click(player, wagon, Items.AIR);
		helper.assertTrue(wagon.load().isEmpty() && ItemStack.matches(player.getMainHandItem(), box), "box should come back");
		click(player, wagon, Items.PUMPKIN);
		helper.assertFalse(wagon.load().isEmpty(), "pumpkin should go in");
		AABB around = wagon.getBoundingBox().inflate(3.0);
		wagon.discard();
		helper.assertValueEqual(helper.getLevel().getEntitiesOfClass(ItemEntity.class, around, e -> e.getItem().is(Items.PUMPKIN)).size(), 1, "pumpkins dropped");
		player.discard();
		helper.succeed();
	}
}
