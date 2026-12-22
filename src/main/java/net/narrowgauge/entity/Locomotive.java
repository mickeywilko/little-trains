package net.narrowgauge.entity;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import net.minecraft.world.level.block.state.BlockState;
import net.narrowgauge.block.PointsBlock;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.item.RailVehicleItem;
import net.narrowgauge.track.Lineside;
import net.narrowgauge.track.Track;
import net.narrowgauge.track.TrackPath;
import net.narrowgauge.track.TrackSegment;
import org.jspecify.annotations.Nullable;

/** The engine. It alone moves the train: carriages are placed along its {@link TrackPath}. */
public class Locomotive extends RailVehicle {
	public static final double LENGTH = 2.25;
	/** Gap between vehicles. */
	public static final double COUPLING = 0.6;
	public static final int MAX_CARRIAGES = 12;

	public static final double MAX_SPEED = 0.4;
	public static final double MAX_REVERSE_SPEED = 0.2;
	private static final double ACCELERATION = 0.006;
	private static final double BRAKING = 0.016;
	/** Pause at a standstill before S or W starts moving the train the other way. */
	private static final int DIRECTION_CHANGE_TICKS = 10;
	private static final double SERVICE_SPEED = 0.3;
	/** How far ahead the driver can see signals and stations; more than the braking distance at full speed. */
	private static final double SIGHTING_DISTANCE = 9.0;
	/** Gentler than {@link #BRAKING}, for stopping at an exact spot. */
	private static final double STOPPING = 0.012;
	private static final double SIGNAL_MARGIN = 0.3;
	/** How long to wait for an animal or player to move before nudging them aside at walking pace, so a train is never stuck. */
	private static final int PATIENCE_TICKS = 50;
	private static final double NUDGING_SPEED = 0.1;
	private static final double OBSTACLE_MARGIN = 0.5;
	private static final int MESSAGE_TICKS = 40;
	private static final int STATION_DWELL = 120;
	private static final int TURNBACK_DWELL = 40;
	private static final double BLOCKS_PER_CHUFF = 1.6;
	private static final Vec3 CHIMNEY = new Vec3(0.0, 1.85, 0.8);
	/** Extra height of the smoke for someone aboard, whose eyes are level with the chimney: it starts above the cab window. */
	private static final double SMOKE_CLEARANCE = 1.4;
	private static final List<Vec3> SEATS = List.of(new Vec3(0.0, 0.7, -0.6));

	private static final EntityDataAccessor<Integer> DATA_COLOUR = SynchedEntityData.defineId(Locomotive.class, EntityDataSerializers.INT);

	private @Nullable TrackPath path;
	private final List<UUID> carriages = new ArrayList<>();
	private final Set<UUID> greeted = new HashSet<>();
	private double speed;
	private int directionHold;
	private double sinceChuff;
	private boolean whistleHeld;

	/** Running by itself between stations. */
	private boolean service;
	/** Which way the service is running: 1 locomotive first, -1 locomotive last. */
	private int serviceDirection = 1;
	/** Ticks left standing at a station or the end of the line. */
	private int dwell;
	/** Ticks spent stopped for the creature ahead. */
	private int waited;
	/** Why the train last stopped unexpectedly, so each problem is only logged once. */
	private @Nullable String problem;
	/** The last station stopped at, ignored until the train has left it. */
	private @Nullable BlockPos calledAt;

	public Locomotive(EntityType<?> type, Level level) {
		super(type, level);
		if (!level.isClientSide()) {
			this.setColour(LocomotiveColour.byIndex(this.random.nextInt(LocomotiveColour.values().length)));
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_COLOUR, 0);
	}

	public LocomotiveColour colour() {
		return LocomotiveColour.byIndex(this.entityData.get(DATA_COLOUR));
	}

	public void setColour(LocomotiveColour colour) {
		this.entityData.set(DATA_COLOUR, colour.ordinal());
	}

	@Override
	public double length() {
		return LENGTH;
	}

	@Override
	public double bogieSpacing() {
		return 1.25;
	}

	@Override
	protected List<Vec3> seats() {
		return SEATS;
	}

	@Override
	public Locomotive locomotive() {
		return this;
	}

	public double speed() {
		return this.speed;
	}

	public int carriageCount() {
		return this.carriages.size();
	}

	private static double trainLength(int carriages) {
		return LENGTH + carriages * (COUPLING + Carriage.LENGTH);
	}

	@Override
	public @Nullable TrackPath placeOn(BlockPos pos, Direction heading) {
		this.path = super.placeOn(pos, heading);
		return this.path;
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.puffSmoke();
		} else {
			this.drive();
		}
	}

	private void drive() {
		if (this.path == null) {
			// Summoned with a command rather than placed with the item.
			BlockPos pos = this.blockPosition();
			if (this.placeOn(pos, this.getDirection()) == null && this.placeOn(pos.below(), this.getDirection()) == null) {
				return;
			}
		}

		Input input = Input.EMPTY;
		boolean driven = false;
		if (this.getFirstPassenger() instanceof ServerPlayer driver) {
			input = driver.getLastClientInput();
			driven = true;
			if (this.greeted.add(driver.getUUID())) {
				driver.sendSystemMessage(Component.translatable("message.narrowgauge.controls"));
			}
		}
		this.whistle(input.jump());
		this.choosePoints(input);
		if (this.service && (input.forward() || input.backward())) {
			this.endService();
			this.announce(Component.translatable("message.narrowgauge.driver_took_over"));
		}
		if (this.service) {
			this.runService();
		} else {
			this.regulate(input, driven);
		}
		if (this.speed != 0.0 && this.path.isIntact(this.level())) {
			this.obeyLineside(input);
		}

		if (this.speed != 0.0 && this.path.isIntact(this.level())) {
			double moved = this.advance(input);
			if (moved != 0.0) {
				this.chuff(Math.abs(moved));
			}
		} else {
			if (this.speed != 0.0) {
				this.logProblem("the track under it is broken");
			}
			this.speed = 0.0;
		}
		this.makeRoomForTrain();
		this.arrangeTrain();
	}

	/** If the track behind is too short for the whole train, eases it forwards until the last carriage fits. */
	private void makeRoomForTrain() {
		double length = trainLength(this.carriages.size());
		double missing = length - this.path.extendBehind(this.level(), length, Track.Turn.NONE);
		if (missing > 1.0E-6 && this.path.isIntact(this.level()) && !this.blockedByVehicle(true, length)) {
			double step = Math.min(missing, 0.05);
			this.path.move(Math.clamp(this.path.extendAhead(this.level(), step, Track.Turn.NONE), 0.0, step));
		}
	}

	/** Regulator and brake. Speed holds when the keys are released, so nobody has to keep W pressed. */
	private void regulate(Input input, boolean driven) {
		if (this.directionHold > 0) {
			this.directionHold--;
		}
		int wanted = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		if (!driven) {
			this.brake(BRAKING / 2.0);
		} else if (wanted != 0 && this.speed * wanted < 0.0) {
			this.brake(BRAKING);
			if (this.speed == 0.0) {
				this.directionHold = DIRECTION_CHANGE_TICKS;
			}
		} else if (wanted != 0 && this.directionHold == 0) {
			this.speed = Math.clamp(this.speed + wanted * ACCELERATION, -MAX_REVERSE_SPEED, MAX_SPEED);
		}
	}

	private void brake(double amount) {
		this.speed = Math.signum(this.speed) * Math.max(0.0, Math.abs(this.speed) - amount);
	}

	/** Switches points just ahead when the driver holds left or right. */
	private void choosePoints(Input input) {
		boolean forwards = this.speed > 0.0;
		Track.Turn turn = turn(input, forwards);
		if (turn == Track.Turn.NONE || this.speed == 0.0) {
			return;
		}
		TrackSegment segment = this.path.inTravelOrder(forwards).getLast();
		for (int i = 0; i < 4 && segment != null; i++) {
			BlockPos ahead = segment.pos().relative(segment.front());
			BlockState state = this.level().getBlockState(ahead);
			if (state.getBlock() instanceof PointsBlock points && state.getValue(PointsBlock.FACING) == segment.front()) {
				points.choose(this.level(), ahead, turn == Track.Turn.LEFT ? PointsBlock.Exit.LEFT : PointsBlock.Exit.RIGHT);
				return;
			}
			segment = Track.next(this.level(), segment, turn);
		}
	}

	private static Track.Turn turn(Input input, boolean forwards) {
		if (input.left() == input.right()) {
			return Track.Turn.NONE;
		}
		// The driver still faces forwards when backing up, so their left is then the train's right.
		return input.left() == forwards ? Track.Turn.LEFT : Track.Turn.RIGHT;
	}

	public boolean inService() {
		return this.service;
	}

	/** Sets the train running by itself, starting from {@code station}. */
	public void startService(BlockPos station) {
		this.service = true;
		this.calledAt = station.immutable();
		this.dwell = TURNBACK_DWELL;
	}

	public void endService() {
		this.service = false;
		this.dwell = 0;
	}

	/** Whether any of the train is standing beside this station board. */
	public boolean isAt(BlockPos station) {
		return this.path != null
			&& this.path.segments().stream().anyMatch(segment -> station.equals(Lineside.stationBeside(this.level(), segment)));
	}

	@Override
	public boolean standsOnAny(Set<BlockPos> rails) {
		return this.path == null ? super.standsOnAny(rails) : this.path.segments().stream().anyMatch(segment -> rails.contains(segment.pos()));
	}

	private void runService() {
		if (this.dwell > 0) {
			this.speed = 0.0;
			if (--this.dwell == 0) {
				this.level().playSound(null, this, NarrowGauge.WHISTLE_SOUND, SoundSource.NEUTRAL, 1.5F, 1.0F);
			}
			return;
		}
		double target = this.serviceDirection * SERVICE_SPEED;
		this.speed += Math.clamp(target - this.speed, -ACCELERATION, ACCELERATION);
	}

	/** Looks along the line and slows down for signals at danger, stations and, in service, the end of the track. */
	private void obeyLineside(Input input) {
		boolean forwards = this.speed > 0.0;
		// A driver who keeps the regulator open runs through without stopping. Shunting backwards ignores stations.
		boolean callAtStations = this.service || forwards && !input.forward();
		double length = trainLength(this.carriages.size());
		List<TrackSegment> line = this.path.inTravelOrder(forwards);
		double offset = -this.path.leadingEnd(forwards, length);

		double signalStop = Double.MAX_VALUE;
		double stationStop = Double.MAX_VALUE;
		double lineEnd = Double.MAX_VALUE;
		double obstacleStop = Double.MAX_VALUE;
		Component blocker = null;
		boolean creature = false;
		BlockPos station = null;
		boolean stillAtLastStation = false;
		int index = 0;
		TrackSegment segment = line.getFirst();
		while (offset < SIGHTING_DISTANCE) {
			if (offset > -1.0E-6 && signalStop == Double.MAX_VALUE) {
				BlockPos signal = Lineside.signalBeside(this.level(), segment);
				if (signal != null && !Lineside.isClear((ServerLevel) this.level(), signal, this.level().getBlockState(signal), this)) {
					signalStop = Math.max(0.0, offset - SIGNAL_MARGIN);
				}
			}
			// Only what is still in front matters; the rest of the train has already passed.
			if (offset + segment.length() > 0.0 && blocker == null) {
				BlockPos above = segment.pos().above();
				BlockState block = this.level().getBlockState(above);
				Entity onTrack = this.creatureOn(segment);
				if (!block.getCollisionShape(this.level(), above).isEmpty()) {
					blocker = block.getBlock().getName();
				} else if (onTrack != null) {
					blocker = onTrack.getDisplayName();
					creature = true;
				}
				if (blocker != null) {
					obstacleStop = Math.max(0.0, offset - OBSTACLE_MARGIN);
				}
			}
			BlockPos board = Lineside.stationBeside(this.level(), segment);
			if (board != null && board.equals(this.calledAt)) {
				stillAtLastStation = true;
			} else if (board != null && station == null) {
				// Line the middle of the train up with the board.
				double stop = offset + segment.length() / 2.0 + length / 2.0;
				if (stop > -SIGNAL_MARGIN) {
					station = board;
					stationStop = Math.max(0.0, stop);
				}
			}
			offset += segment.length();
			index++;
			TrackSegment next = index < line.size() ? line.get(index) : Track.next(this.level(), segment, turn(input, forwards));
			if (next == null) {
				if (Track.isEndOfLine(this.level(), segment)) {
					lineEnd = Math.max(0.0, offset);
				}
				break;
			}
			segment = next;
		}
		if (!stillAtLastStation) {
			this.calledAt = null;
		}

		if (blocker == null) {
			this.waited = 0;
		} else if (creature && this.waited >= PATIENCE_TICKS) {
			// They had their chance: creep forward and ease them off the track.
			this.speed = Math.clamp(this.speed, -NUDGING_SPEED, NUDGING_SPEED);
		} else if (obstacleStop <= Math.min(signalStop, callAtStations ? stationStop : Double.MAX_VALUE)) {
			if (this.stopWithin(obstacleStop)) {
				this.reportObstacle(blocker, creature);
				this.waited++;
			}
			return;
		}

		if (station != null && callAtStations && Math.min(stationStop, lineEnd) <= signalStop) {
			if (this.stopWithin(Math.min(stationStop, lineEnd))) {
				this.callAt(station, lineEnd - stationStop < 1.0);
			}
		} else if (signalStop < Double.MAX_VALUE) {
			if (this.stopWithin(signalStop) && !this.service && this.tickCount % 20 == 0) {
				this.announce(Component.translatable("message.narrowgauge.signal_at_danger"));
			}
		} else if (this.service && lineEnd < Double.MAX_VALUE && this.stopWithin(lineEnd)) {
			this.serviceDirection = -this.serviceDirection;
			this.dwell = TURNBACK_DWELL;
		} else if (!this.service && lineEnd < 0.02) {
			this.logProblem("end of the track");
			if (this.tickCount % MESSAGE_TICKS == 0) {
				this.announce(Component.translatable("message.narrowgauge.end_of_track"));
			}
		} else if (blocker == null) {
			this.problem = null;
		}
	}

	private @Nullable Entity creatureOn(TrackSegment segment) {
		AABB space = new AABB(segment.pos()).expandTowards(0.0, 1.0, 0.0).deflate(0.1);
		List<LivingEntity> creatures = this.level().getEntitiesOfClass(LivingEntity.class, space, e -> e.isAlive() && !e.isPassenger() && !e.isSpectator());
		return creatures.isEmpty() ? null : creatures.getFirst();
	}

	/** Writes a problem to the console, unless it was the last one written. Returns whether it is new. */
	private boolean logProblem(String description) {
		if (description.equals(this.problem)) {
			return false;
		}
		this.problem = description;
		NarrowGauge.LOGGER.info("Train at {} stopped: {}", this.blockPosition().toShortString(), description);
		return true;
	}

	/** Tells everyone aboard, and anyone near a train running by itself, what is in the way. */
	private void reportObstacle(Component blocker, boolean creature) {
		if (this.logProblem(blocker.getString() + " on the track")) {
			this.level().playSound(null, this, NarrowGauge.WHISTLE_SOUND, SoundSource.NEUTRAL, 1.5F, 1.0F);
		} else if (this.tickCount % MESSAGE_TICKS != 0) {
			return;
		}
		Component message = Component.translatable("message.narrowgauge." + (creature ? "creature_on_track" : "block_on_track"), blocker);
		this.announce(message);
		if (this.service) {
			for (ServerPlayer player : ((ServerLevel) this.level()).players()) {
				if (!(player.getVehicle() instanceof RailVehicle) && player.distanceToSqr(this) < 32.0 * 32.0) {
					player.sendOverlayMessage(message);
				}
			}
		}
	}

	/** Eases the speed down so the train stops {@code distance} from here. Returns true once it is there. */
	private boolean stopWithin(double distance) {
		if (distance <= 0.02) {
			this.speed = 0.0;
			return true;
		}
		double limit = Math.min(Math.sqrt(2.0 * STOPPING * distance) + 0.01, distance);
		this.speed = Math.clamp(this.speed, -limit, limit);
		return false;
	}

	private void callAt(BlockPos station, boolean terminus) {
		this.calledAt = station.immutable();
		this.dwell = this.service ? STATION_DWELL : 0;
		if (terminus) {
			this.serviceDirection = this.serviceDirection > 0 ? -1 : 1;
		}
		this.level().playSound(null, station, NarrowGauge.CHIME_SOUND, SoundSource.BLOCKS, 1.0F, 1.0F);
		if (this.level().getBlockEntity(station) instanceof StationBlockEntity board) {
			this.announce(Component.translatable("message.narrowgauge.arrived", board.name()));
		}
	}

	/** Shows a message to everyone on the train. */
	private void announce(Component message) {
		List<Entity> riders = new ArrayList<>(this.getPassengers());
		for (UUID id : this.carriages) {
			if (this.level().getEntity(id) instanceof Carriage carriage) {
				riders.addAll(carriage.getPassengers());
			}
		}
		for (Entity rider : riders) {
			if (rider instanceof ServerPlayer player) {
				player.sendOverlayMessage(message);
			}
		}
	}

	/** Moves the train along the track by up to one tick's travel. Returns how far it went. */
	private double advance(Input input) {
		boolean forwards = this.speed > 0.0;
		double length = trainLength(this.carriages.size());
		if (this.blockedByVehicle(forwards, length)) {
			this.speed = 0.0;
			return 0.0;
		}

		double step = Math.abs(this.speed);
		double room;
		if (forwards) {
			room = this.path.extendAhead(this.level(), step, turn(input, true));
		} else {
			room = this.path.extendBehind(this.level(), length + step, turn(input, false)) - length;
		}
		if (room < step) {
			step = Math.max(0.0, room);
			this.speed = 0.0;
		}
		double moved = forwards ? step : -step;
		this.path.move(moved);
		this.path.trim(length);
		TrackSegment leading = this.path.inTravelOrder(forwards).getLast();
		BlockState rail = this.level().getBlockState(leading.pos());
		if (rail.getBlock() instanceof PointsBlock points) {
			points.entered(this.level(), leading.pos(), rail, leading.back());
		}
		this.nudgeBystanders(forwards, length);
		return moved;
	}

	/** Stops short of other rolling stock, or couples up when backing onto a loose carriage. */
	private boolean blockedByVehicle(boolean forwards, double length) {
		Vec3 end = this.path.pointBehind(forwards ? 0.0 : length);
		AABB contact = AABB.ofSize(end.add(0.0, 0.5, 0.0), 0.6, 0.8, 0.6);
		for (RailVehicle other : this.level().getEntitiesOfClass(RailVehicle.class, contact)) {
			if (other.locomotive() == this) {
				continue;
			}
			if (!forwards && !this.service && other instanceof Carriage carriage && carriage.locomotive() == null) {
				if (carriage.wasJustUncoupledFrom(this)) {
					continue;
				}
				this.couple(carriage);
				this.coupleLooseCarriages();
			}
			return true;
		}
		return false;
	}

	private void nudgeBystanders(boolean forwards, double length) {
		Vec3 end = this.path.pointBehind(forwards ? 0.0 : length);
		Vec3 inner = this.path.pointBehind(forwards ? 0.5 : length - 0.5);
		Vec3 heading = end.subtract(inner).normalize();
		AABB box = AABB.ofSize(end.add(0.0, 0.8, 0.0), 1.0, 1.4, 1.0);
		for (LivingEntity bystander : this.level().getEntitiesOfClass(LivingEntity.class, box, e -> !e.isPassenger() && !e.isSpectator())) {
			Vec3 offset = bystander.position().subtract(end);
			double side = heading.x * offset.z - heading.z * offset.x >= 0.0 ? 1.0 : -1.0;
			Vec3 aside = new Vec3(-heading.z * side, 0.0, heading.x * side);
			bystander.setDeltaMovement(heading.scale(Math.abs(this.speed)).add(aside.scale(0.3)).add(0.0, 0.15, 0.0));
			bystander.syncVelocity = true;
		}
	}

	private void arrangeTrain() {
		this.settleOn(this.path, LENGTH / 2.0);
		this.setSyncedSpeed((float) this.speed);
		for (int i = 0; i < this.carriages.size(); i++) {
			// A carriage in an unloaded chunk keeps its place and catches up when it loads.
			if (this.level().getEntity(this.carriages.get(i)) instanceof Carriage carriage) {
				if (carriage.locomotive() != this) {
					this.releaseFrom(i);
					return;
				}
				carriage.follow(this.path, trainLength(i) + COUPLING + Carriage.LENGTH / 2.0, (float) this.speed);
			}
		}
	}

	/** Adds a carriage to the back of the train. Returns false if there is no room for it. */
	public boolean couple(Carriage carriage) {
		int count = this.carriages.size();
		if (this.path == null || count >= MAX_CARRIAGES) {
			return false;
		}
		double length = trainLength(count + 1);
		if (this.path.extendBehind(this.level(), length, Track.Turn.NONE) < length - 0.5) {
			return false;
		}
		this.carriages.add(carriage.getUUID());
		carriage.setLocomotive(this);
		carriage.follow(this.path, length - Carriage.LENGTH / 2.0, (float) this.speed);
		this.level().playSound(null, carriage, NarrowGauge.COUPLE_SOUND, SoundSource.NEUTRAL, 0.8F, 1.0F);
		return true;
	}

	/** Couples up any loose carriages standing close behind the train, one after another. */
	public void coupleLooseCarriages() {
		Carriage next = this.looseCarriageBehind();
		while (next != null && this.couple(next)) {
			next = this.looseCarriageBehind();
		}
	}

	private @Nullable Carriage looseCarriageBehind() {
		Vec3 place = this.nextPlace();
		if (place == null) {
			return null;
		}
		return this.level()
			.getEntitiesOfClass(Carriage.class, AABB.ofSize(place, 2.0, 2.0, 2.0))
			.stream()
			.filter(c -> c.locomotive() == null && !c.wasJustUncoupledFrom(this) && c.position().distanceTo(place) < 1.2)
			.min(Comparator.comparingDouble(c -> c.distanceToSqr(place)))
			.orElse(null);
	}

	/** Whether another carriage would fit behind the train without touching anything. */
	public boolean hasRoomBehind() {
		Vec3 place = this.nextPlace();
		return place != null
			&& this.level().getEntitiesOfClass(RailVehicle.class, AABB.ofSize(place, 1.2, 1.0, 1.2), v -> v.locomotive() != this).isEmpty();
	}

	/** Where the middle of one more carriage would be, or null if the track is too short. */
	private @Nullable Vec3 nextPlace() {
		if (this.path == null) {
			return null;
		}
		int count = this.carriages.size();
		double length = trainLength(count + 1);
		boolean fits = this.path.extendBehind(this.level(), length, Track.Turn.NONE) >= length - 0.5;
		Vec3 place = fits ? this.path.pointBehind(length - Carriage.LENGTH / 2.0) : null;
		this.path.trim(trainLength(count));
		return place;
	}

	/** Uncouples {@code carriage} and everything behind it. */
	public void uncouple(Carriage carriage) {
		int index = this.carriages.indexOf(carriage.getUUID());
		if (index >= 0) {
			this.releaseFrom(index);
			this.level().playSound(null, carriage, NarrowGauge.COUPLE_SOUND, SoundSource.NEUTRAL, 0.8F, 0.8F);
		}
	}

	private void releaseFrom(int index) {
		while (this.carriages.size() > index) {
			if (this.level().getEntity(this.carriages.removeLast()) instanceof Carriage carriage && carriage.locomotive() == this) {
				carriage.release(this);
				if (this.carriages.size() == index) {
					carriage.unhook();
				}
			}
		}
	}

	private void whistle(boolean pressed) {
		if (pressed && !this.whistleHeld) {
			this.level().playSound(null, this, NarrowGauge.WHISTLE_SOUND, SoundSource.NEUTRAL, 2.0F, 1.0F);
		}
		this.whistleHeld = pressed;
	}

	private void chuff(double distance) {
		this.sinceChuff += distance;
		if (this.sinceChuff >= BLOCKS_PER_CHUFF) {
			this.sinceChuff %= BLOCKS_PER_CHUFF;
			float pitch = 0.9F + this.random.nextFloat() * 0.15F;
			this.level().playSound(null, this, NarrowGauge.CHUFF_SOUND, SoundSource.NEUTRAL, 0.5F, pitch);
		}
	}

	private void puffSmoke() {
		float speed = Math.abs(this.syncedSpeed());
		if (this.random.nextFloat() < 0.06F + speed) {
			boolean aboard = this.level().players().stream().anyMatch(player -> player.isLocalPlayer() && player.getVehicle() instanceof RailVehicle);
			Vec3 top = this.position().add(this.toWorldOffset(CHIMNEY)).add(0.0, aboard ? SMOKE_CLEARANCE : 0.0, 0.0);
			this.level().addParticle(
				speed > 0.0F ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.SMOKE,
				top.x, top.y, top.z, 0.0, 0.06, 0.0
			);
		}
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		InteractionResult extended = RailVehicleItem.extendTrain(this, player, hand);
		if (extended != null) {
			return extended;
		}
		if (player.isSecondaryUseActive() || this.isVehicle()) {
			return InteractionResult.PASS;
		}
		return !this.level().isClientSide() && player.startRiding(this) ? InteractionResult.SUCCESS_SERVER : InteractionResult.CONSUME;
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (!this.level().isClientSide() && reason.shouldDestroy()) {
			this.releaseFrom(0);
		}
		super.remove(reason);
	}

	@Override
	protected Item getDropItem() {
		return NarrowGauge.LOCOMOTIVE_ITEM;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putString("colour", this.colour().id());
		output.putDouble("speed", this.speed);
		output.putBoolean("service", this.service);
		output.putInt("service_direction", this.serviceDirection);
		output.putInt("dwell", this.dwell);
		output.storeNullable("called_at", BlockPos.CODEC, this.calledAt);
		output.store("carriages", UUIDUtil.CODEC.listOf(), List.copyOf(this.carriages));
		if (this.path != null) {
			output.store("track", TrackSegment.CODEC.listOf(), this.path.segments());
			output.putDouble("head", this.path.head());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		// Every engine was green before there were colours. One summoned by command has no saved speed, and keeps its random colour.
		boolean saved = input.read("speed", Codec.DOUBLE).isPresent();
		this.setColour(LocomotiveColour.byId(input.getStringOr("colour", ""), saved ? LocomotiveColour.GREEN : this.colour()));
		this.speed = Math.clamp(input.getDoubleOr("speed", 0.0), -MAX_SPEED, MAX_SPEED);
		this.service = input.getBooleanOr("service", false);
		this.serviceDirection = input.getIntOr("service_direction", 1) < 0 ? -1 : 1;
		this.dwell = Math.max(0, input.getIntOr("dwell", 0));
		this.calledAt = input.read("called_at", BlockPos.CODEC).orElse(null);
		this.carriages.clear();
		input.read("carriages", UUIDUtil.CODEC.listOf()).ifPresent(this.carriages::addAll);
		this.path = input.read("track", TrackSegment.CODEC.listOf())
			.filter(segments -> !segments.isEmpty())
			.map(segments -> new TrackPath(segments, input.getDoubleOr("head", 0.0)))
			.orElse(null);
	}
}
