package net.narrowgauge.entity;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.track.Track;
import net.narrowgauge.track.TrackPath;
import net.narrowgauge.track.TrackSegment;
import org.jspecify.annotations.Nullable;

/** Anything that runs on the narrow gauge: sits on two bogies and carries passengers in fixed seats. */
public abstract class RailVehicle extends VehicleEntity {
	/** Signed speed in blocks per tick, positive when moving the way the vehicle faces. */
	private static final EntityDataAccessor<Float> DATA_SPEED = SynchedEntityData.defineId(RailVehicle.class, EntityDataSerializers.FLOAT);

	/** How far the wheels have rolled, in blocks. Client only. */
	private float rolled;
	private float rolledOld;

	protected RailVehicle(EntityType<?> type, Level level) {
		super(type, level);
		this.blocksBuilding = true;
	}

	/** Overall length in blocks. */
	public abstract double length();

	/** Distance between the two points where the vehicle touches the track. */
	public abstract double bogieSpacing();

	/** Seat positions as (right, up, forward) in blocks from the vehicle's centre at rail height. */
	protected abstract List<Vec3> seats();

	/** The locomotive hauling this vehicle, the vehicle itself if it is one, or null. */
	public abstract @Nullable Locomotive locomotive();

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_SPEED, 0.0F);
	}

	public float syncedSpeed() {
		return this.entityData.get(DATA_SPEED);
	}

	protected void setSyncedSpeed(float speed) {
		this.entityData.set(DATA_SPEED, speed);
	}

	public float rolled(float partialTicks) {
		return Mth.lerp(partialTicks, this.rolledOld, this.rolled);
	}

	/** Whether any part of this vehicle is over one of {@code rails}. */
	public boolean standsOnAny(Set<BlockPos> rails) {
		for (double along : new double[] {-0.9, 0.0, 0.9}) {
			BlockPos pos = BlockPos.containing(this.position().add(this.toWorldOffset(new Vec3(0.0, 0.0, along))));
			if (rails.contains(pos) || rails.contains(pos.below())) {
				return true;
			}
		}
		return false;
	}

	/** Puts a newly built vehicle on the rail at {@code pos}. Returns the track it occupies, or null if there is none. */
	public @Nullable TrackPath placeOn(BlockPos pos, Direction heading) {
		TrackSegment start = Track.at(this.level(), pos, heading);
		if (start == null) {
			return null;
		}
		double length = this.length();
		TrackPath path = new TrackPath(start, start.length() / 2.0 + length / 2.0);
		double ahead = path.extendAhead(this.level(), 0.0, Track.Turn.NONE);
		if (ahead < 0.0) {
			path.move(ahead);
		}
		double behind = path.extendBehind(this.level(), length, Track.Turn.NONE);
		if (behind < length) {
			double wanted = length - behind;
			path.move(Math.max(0.0, Math.min(wanted, path.extendAhead(this.level(), wanted, Track.Turn.NONE))));
		}
		path.trim(length);
		this.settleOn(path, length / 2.0);
		this.setOldPosAndRot();
		return path;
	}

	/** Moves this vehicle so its centre is {@code behind} blocks back from the head of {@code path}. */
	protected void settleOn(TrackPath path, double behind) {
		Vec3 front = path.pointBehind(behind - this.bogieSpacing() / 2.0);
		Vec3 rear = path.pointBehind(behind + this.bogieSpacing() / 2.0);
		Vec3 along = front.subtract(rear);
		this.setPos(front.add(rear).scale(0.5));
		if (along.lengthSqr() > 1.0E-4) {
			float yaw = (float) (Mth.atan2(-along.x, along.z) * Mth.RAD_TO_DEG);
			float pitch = (float) (-Mth.atan2(along.y, along.horizontalDistance()) * Mth.RAD_TO_DEG);
			this.setRot(yaw, pitch);
		}
	}

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 3);
	}

	@Override
	public void tick() {
		if (this.getHurtTime() > 0) {
			this.setHurtTime(this.getHurtTime() - 1);
		}
		if (this.getDamage() > 0.0F) {
			this.setDamage(this.getDamage() - 1.0F);
		}
		super.tick();
		if (this.level().isClientSide()) {
			this.rolledOld = this.rolled;
			this.rolled += this.syncedSpeed();
		}
	}

	/** Turns a (right, up, forward) offset into world axes, following the vehicle's heading and slope. */
	public Vec3 toWorldOffset(Vec3 local) {
		double pitch = -this.getXRot() * Mth.DEG_TO_RAD;
		double yaw = this.getYRot() * Mth.DEG_TO_RAD;
		double up = local.y * Math.cos(pitch) + local.z * Math.sin(pitch);
		double forward = local.z * Math.cos(pitch) - local.y * Math.sin(pitch);
		return new Vec3(
			-Math.sin(yaw) * forward - Math.cos(yaw) * local.x,
			up,
			Math.cos(yaw) * forward - Math.sin(yaw) * local.x
		);
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		List<Vec3> seats = this.seats();
		int index = Math.clamp(this.getPassengers().indexOf(passenger), 0, seats.size() - 1);
		return this.toWorldOffset(seats.get(index));
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().size() < this.seats().size();
	}

	@Override
	protected void addPassenger(Entity passenger) {
		super.addPassenger(passenger);
		if (this.level().isClientSide() && passenger.isLocalInstanceAuthoritative()) {
			// Sit down facing the way the train is going.
			passenger.setYRot(this.getYRot());
			passenger.setXRot(10.0F);
			passenger.setYHeadRot(this.getYRot());
		}
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
		super.positionRider(passenger, moveFunction);
		if (this.level().isClientSide() && passenger.isLocalInstanceAuthoritative()) {
			// Carry the rider's view round bends with the train.
			float turned = Mth.wrapDegrees(this.getYRot() - this.yRotO);
			passenger.setYRot(passenger.getYRot() + turned);
			passenger.setYHeadRot(passenger.getYHeadRot() + turned);
		}
		passenger.setYBodyRot(this.getYRot());
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		// Step off to one side, never onto the track or the roof.
		for (double side : new double[] {1.3, -1.3}) {
			Vec3 beside = this.position().add(this.toWorldOffset(new Vec3(side, 0.0, 0.0)));
			for (int dy : new int[] {0, 1, -1, -2}) {
				BlockPos pos = BlockPos.containing(beside.x, this.getY() + dy, beside.z);
				double floor = this.level().getBlockFloorHeight(pos);
				if (DismountHelper.isBlockFloorValid(floor)) {
					Vec3 target = Vec3.upFromBottomCenterOf(pos, floor);
					if (DismountHelper.canDismountTo(this.level(), target, passenger, Pose.STANDING)) {
						passenger.setPose(Pose.STANDING);
						return target;
					}
				}
			}
		}
		return super.getDismountLocationForPassenger(passenger);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		// Riders swinging their arms about must not break the train they are sitting in.
		Entity attacker = source.getEntity();
		if (attacker != null && attacker.getVehicle() instanceof RailVehicle) {
			return false;
		}
		return super.hurtServer(level, source, damage);
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	/** Bounding boxes are square and narrow; reach out to the ends so clicking any visible part works. */
	@Override
	public float getPickRadius() {
		return (float) (this.length() - this.getBbWidth()) / 2.0F;
	}

	@Override
	public boolean canUsePortal(boolean ignorePassenger) {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return super.shouldRenderAtSqrDistance(distance / 4.0);
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(this.getDropItem());
	}
}
