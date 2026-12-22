package net.narrowgauge.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.item.RailVehicleItem;
import net.narrowgauge.track.Track;
import net.narrowgauge.track.TrackPath;
import net.narrowgauge.track.TrackSegment;
import org.jspecify.annotations.Nullable;

/** Anything a locomotive can pull. Stands still until coupled. */
public abstract class Carriage extends RailVehicle {
	public static final double LENGTH = 2.0;
	/** How close creatures must be to hop in. */
	protected static final double REACH = 4.0;

	private static final EntityDataAccessor<Boolean> DATA_COUPLED = SynchedEntityData.defineId(Carriage.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> DATA_COLOUR = SynchedEntityData.defineId(Carriage.class, EntityDataSerializers.INT);

	private @Nullable UUID locomotiveId;
	/** Stops an uncoupled carriage from instantly coupling again; cleared once the locomotive has pulled away. */
	private @Nullable UUID uncoupledFrom;

	protected Carriage(EntityType<?> type, Level level) {
		super(type, level);
		if (!level.isClientSide()) {
			this.setColour(CarriageColour.byIndex(this.random.nextInt(CarriageColour.values().length)));
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_COUPLED, false);
		entityData.define(DATA_COLOUR, 0);
	}

	public CarriageColour colour() {
		return CarriageColour.byIndex(this.entityData.get(DATA_COLOUR));
	}

	public void setColour(CarriageColour colour) {
		this.entityData.set(DATA_COLOUR, colour.ordinal());
	}

	/** Whether the front of this carriage is hooked to the vehicle ahead. */
	public boolean isCoupled() {
		return this.entityData.get(DATA_COUPLED);
	}

	private void setCoupled(boolean coupled) {
		this.entityData.set(DATA_COUPLED, coupled);
	}

	/** Places this new carriage against a loose one, at whichever end is closer to {@code near}. False if there is no room. */
	public boolean placeBeside(Carriage other, Vec3 near) {
		Vec3 forward = other.toWorldOffset(new Vec3(0.0, 0.0, 1.0));
		boolean inFront = near.subtract(other.position()).dot(forward) > 0.0;
		TrackPath path = other.trackFromCentre(inFront ? forward : forward.reverse());
		double distance = LENGTH + Locomotive.COUPLING;
		if (path == null || path.extendAhead(this.level(), distance + LENGTH / 2.0, Track.Turn.NONE) < distance + LENGTH / 2.0 - 0.5) {
			return false;
		}
		Vec3 place = path.pointBehind(-distance);
		if (!this.level().getEntitiesOfClass(RailVehicle.class, AABB.ofSize(place, 1.2, 1.0, 1.2), v -> v != other).isEmpty()) {
			return false;
		}
		this.settleOn(path, -distance);
		if (inFront) {
			other.setCoupled(true);
		} else {
			// The path led away from the other carriage; turn round to face it.
			this.setRot(this.getYRot() + 180.0F, -this.getXRot());
			this.setCoupled(true);
		}
		this.level().playSound(null, this, NarrowGauge.COUPLE_SOUND, SoundSource.NEUTRAL, 0.8F, 1.0F);
		return true;
	}

	/** The track from the middle of this carriage in the given direction. */
	private @Nullable TrackPath trackFromCentre(Vec3 along) {
		Direction heading = Direction.getApproximateNearest(along.x, 0.0, along.z);
		TrackSegment segment = Track.at(this.level(), this.blockPosition(), heading);
		if (segment == null) {
			segment = Track.at(this.level(), this.blockPosition().below(), heading);
		}
		if (segment == null) {
			return null;
		}
		double best = 0.0;
		for (double d = 0.0; d <= segment.length(); d += 0.02) {
			if (segment.pointAt(d).distanceToSqr(this.position()) < segment.pointAt(best).distanceToSqr(this.position())) {
				best = d;
			}
		}
		return new TrackPath(segment, best);
	}

	@Override
	public double length() {
		return LENGTH;
	}

	@Override
	public double bogieSpacing() {
		return 1.1;
	}

	@Override
	public @Nullable Locomotive locomotive() {
		return this.locomotiveId != null && this.level().getEntity(this.locomotiveId) instanceof Locomotive locomotive ? locomotive : null;
	}

	void setLocomotive(Locomotive locomotive) {
		this.locomotiveId = locomotive.getUUID();
		this.uncoupledFrom = null;
		this.setCoupled(true);
	}

	void release(Locomotive locomotive) {
		this.locomotiveId = null;
		this.uncoupledFrom = locomotive.getUUID();
		this.setSyncedSpeed(0.0F);
	}

	boolean wasJustUncoupledFrom(Locomotive locomotive) {
		return locomotive.getUUID().equals(this.uncoupledFrom);
	}

	void follow(TrackPath path, double behind, float speed) {
		this.settleOn(path, behind);
		this.setSyncedSpeed(speed);
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide() && this.isCoupled() && this.locomotiveId == null && this.tickCount % 5 == 0 && !this.touchesVehicleAhead()) {
			this.setCoupled(false);
		}
		if (!this.level().isClientSide() && this.uncoupledFrom != null && this.tickCount % 5 == 0 && !this.isTrainNear(this.uncoupledFrom)) {
			this.uncoupledFrom = null;
		}
	}

	private boolean touchesVehicleAhead() {
		Vec3 ahead = this.position().add(this.toWorldOffset(new Vec3(0.0, 0.0, LENGTH + Locomotive.COUPLING)));
		return this.level()
			.getEntitiesOfClass(Carriage.class, AABB.ofSize(ahead, 1.0, 1.0, 1.0), c -> c != this)
			.stream()
			.anyMatch(c -> c.position().distanceTo(ahead) < 0.7);
	}

	/** Unhooks the front end only; carriages behind stay hooked to each other. */
	void unhook() {
		this.setCoupled(false);
	}

	private boolean isTrainNear(UUID locomotiveId) {
		return this.level()
			.getEntitiesOfClass(RailVehicle.class, this.getBoundingBox().inflate(1.9))
			.stream()
			.map(RailVehicle::locomotive)
			.anyMatch(locomotive -> locomotive != null && locomotive.getUUID().equals(locomotiveId));
	}

	@Override
	public final InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		InteractionResult extended = RailVehicleItem.extendTrain(this, player, hand);
		if (extended != null) {
			return extended;
		}
		if (player.isSecondaryUseActive()) {
			if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty()) {
				return InteractionResult.PASS;
			}
			if (!this.level().isClientSide()) {
				Locomotive locomotive = this.locomotive();
				if (locomotive == null) {
					return InteractionResult.PASS;
				}
				locomotive.uncouple(this);
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.uncoupled"));
			}
			return InteractionResult.SUCCESS;
		}
		return this.use(player);
	}

	protected abstract InteractionResult use(Player player);

	protected InteractionResult board(Player player) {
		return !this.level().isClientSide() && player.startRiding(this) ? InteractionResult.SUCCESS_SERVER : InteractionResult.CONSUME;
	}

	/** Whether this kind of carriage has a place for a friendly creature like this. */
	protected abstract boolean suits(Mob creature);

	/** The message for a creature that does not suit. */
	protected abstract String unsuitable();

	/** How far a creature aboard is turned away from the front. */
	protected float turnOf(Mob passenger) {
		return 0.0F;
	}

	private boolean welcomes(Mob creature) {
		return creature.isAlive() && !(creature instanceof Enemy) && !(creature instanceof WaterAnimal)
			&& this.suits(creature) && !creature.isPassenger() && !creature.isVehicle();
	}

	protected List<Mob> creaturesNear(double reach) {
		List<Mob> creatures = new ArrayList<>(this.level().getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(reach), this::welcomes));
		creatures.sort(Comparator.comparingDouble(this::distanceToSqr));
		return creatures;
	}

	/** Puts the creature from a spawn egg straight aboard, if it may ride. Returns the message to show. */
	protected String hatch(ItemStack egg, Player player) {
		ServerLevel level = (ServerLevel) this.level();
		EntityType<?> type = SpawnEggItem.getType(egg);
		// Try one out first, so that nothing appears on the track that cannot get in.
		if (type == null || !type.canSpawn(level) || !(type.create(level, EntitySpawnReason.SPAWN_ITEM_USE) instanceof Mob sample)
			|| sample instanceof Enemy || sample instanceof WaterAnimal) {
			return "friends_only";
		}
		if (!this.welcomes(sample)) {
			return this.unsuitable();
		}
		if (!this.canAddPassenger(sample)) {
			return "wagon_full";
		}
		Entity creature = type.spawn(level, egg, player, this.blockPosition(), EntitySpawnReason.SPAWN_ITEM_USE, false, false);
		if (creature == null) {
			return "friends_only";
		}
		egg.consume(1, player);
		creature.startRiding(this, true, true);
		return "hopped_in";
	}

	/** Lets in as many as fit. Returns whether anyone got in. */
	protected boolean welcomeAboard(List<Mob> creatures, Player player) {
		boolean any = false;
		for (Mob creature : creatures) {
			if (this.canAddPassenger(creature) && creature.startRiding(this, true, true)) {
				any = true;
				if (creature.getLeashHolder() == player) {
					creature.removeLeash();
					if (!player.hasInfiniteMaterials()) {
						player.spawnAtLocation((ServerLevel) this.level(), Items.LEAD);
					}
				}
			}
		}
		if (any) {
			player.sendOverlayMessage(Component.translatable("message.narrowgauge.hopped_in"));
		}
		return any;
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
		super.positionRider(passenger, moveFunction);
		if (passenger instanceof Mob creature) {
			float facing = this.getYRot() + this.turnOf(creature);
			passenger.setYRot(facing);
			passenger.setYBodyRot(facing);
			passenger.setYHeadRot(Mth.rotateIfNecessary(passenger.getYHeadRot(), facing, 60.0F));
		}
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (!this.level().isClientSide() && reason.shouldDestroy()) {
			Locomotive locomotive = this.locomotive();
			if (locomotive != null) {
				locomotive.uncouple(this);
			}
		}
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putString("colour", this.colour().id());
		output.putBoolean("coupled", this.isCoupled());
		output.storeNullable("locomotive", UUIDUtil.CODEC, this.locomotiveId);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		// Carriages from before there were colours keep the random one they were just given.
		this.setColour(CarriageColour.byId(input.getStringOr("colour", ""), this.colour()));
		this.locomotiveId = input.read("locomotive", UUIDUtil.CODEC).orElse(null);
		this.setCoupled(input.getBooleanOr("coupled", this.locomotiveId != null));
	}
}
