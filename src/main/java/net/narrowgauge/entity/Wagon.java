package net.narrowgauge.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import org.jspecify.annotations.Nullable;

/** Open wagon that gives animals, villagers and players a ride. */
public class Wagon extends Carriage {
	private static final int PLACES = 4;
	/** How close animals and villagers must be to hop in, and how close if they are on the player's lead. */
	private static final double REACH = 4.0;
	private static final double LEAD_REACH = 10.0;
	private static final double FLOOR = 8.5 / 16.0;
	private static final double SITTING = 0.68;

	/** Things put in this wagon back when it was a chest, kept until someone comes to collect them. */
	private final SimpleContainer oldLoad = new SimpleContainer(27);

	public Wagon(EntityType<?> type, Level level) {
		super(type, level);
	}

	public SimpleContainer oldLoad() {
		return this.oldLoad;
	}

	/** Places taken up: cows and the like need a whole row, horses the whole wagon. */
	private static int size(Entity passenger) {
		if (passenger instanceof Player || passenger.getBbWidth() <= 0.7F) {
			return 1;
		}
		return passenger.getBbWidth() <= 1.0F ? 2 : PLACES;
	}

	/** The first of the four places (front pair, then rear pair) for each passenger, or null if they do not all fit. */
	private static @Nullable List<Integer> arrange(List<Entity> passengers) {
		boolean[] taken = new boolean[PLACES];
		List<Integer> places = new ArrayList<>();
		for (Entity passenger : passengers) {
			int size = size(passenger);
			int place = 0;
			while (place < PLACES && (taken[place] || size > 1 && taken[place + 1] || size > 2 && taken[place + 2])) {
				place += size;
			}
			if (place >= PLACES) {
				return null;
			}
			for (int i = 0; i < size; i++) {
				taken[place + i] = true;
			}
			places.add(place);
		}
		return places;
	}

	private int placeOf(Entity passenger) {
		List<Integer> places = arrange(this.getPassengers());
		int index = this.getPassengers().indexOf(passenger);
		return places == null || index < 0 ? 0 : places.get(index);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		List<Entity> everyone = new ArrayList<>(this.getPassengers());
		everyone.add(passenger);
		return arrange(everyone) != null;
	}

	@Override
	protected List<Vec3> seats() {
		return List.of(new Vec3(-0.27, SITTING, 0.25), new Vec3(0.27, SITTING, 0.25), new Vec3(-0.27, SITTING, -0.65), new Vec3(0.27, SITTING, -0.65));
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		int place = this.placeOf(passenger);
		if (!(passenger instanceof Mob)) {
			return this.toWorldOffset(this.seats().get(place));
		}
		int size = size(passenger);
		double right = size == 1 ? (place % 2 == 0 ? -0.25 : 0.25) : 0.0;
		double forward = size == PLACES ? 0.0 : place < 2 ? 0.48 : -0.48;
		// Creatures stand on the floor.
		return this.toWorldOffset(new Vec3(right, FLOOR, forward)).add(0.0, passenger.getVehicleAttachmentPoint(this).y, 0.0);
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
		super.positionRider(passenger, moveFunction);
		if (passenger instanceof Mob) {
			// Big animals stand back to back, looking out over the ends, so they do not overlap.
			float facing = this.getYRot() + (size(passenger) == 2 && this.placeOf(passenger) >= 2 ? 180.0F : 0.0F);
			passenger.setYRot(facing);
			passenger.setYBodyRot(facing);
			passenger.setYHeadRot(Mth.rotateIfNecessary(passenger.getYHeadRot(), facing, 60.0F));
		}
	}

	/** Friendly creatures only, and none too big for the wagon. */
	private static boolean welcomes(Mob creature) {
		return creature.isAlive() && !(creature instanceof Enemy) && !(creature instanceof WaterAnimal)
			&& creature.getBbWidth() <= 1.5F && creature.getBbHeight() <= 2.0F && !creature.isPassenger() && !creature.isVehicle();
	}

	private List<Mob> creaturesNear(double reach) {
		List<Mob> creatures = new ArrayList<>(this.level().getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(reach), Wagon::welcomes));
		creatures.sort(Comparator.comparingDouble(this::distanceToSqr));
		return creatures;
	}

	/**
	 * A spawn egg puts its creature in the wagon. Animals on the player's lead hop in. Otherwise an empty-handed player climbs in, and a player holding anything
	 * lets out whoever is aboard, or if nobody is, invites in the animals and villagers standing nearby.
	 */
	@Override
	protected InteractionResult use(Player player) {
		if (this.level().isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!this.oldLoad.isEmpty()) {
			Containers.dropContents(this.level(), player, this.oldLoad);
			this.oldLoad.clearContent();
			player.sendOverlayMessage(Component.translatable("message.narrowgauge.old_load"));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (player.getMainHandItem().getItem() instanceof SpawnEggItem && player.mayBuild()) {
			player.sendOverlayMessage(Component.translatable("message.narrowgauge." + this.hatch(player.getMainHandItem(), player)));
			return InteractionResult.SUCCESS_SERVER;
		}
		List<Mob> led = this.creaturesNear(LEAD_REACH);
		led.removeIf(creature -> creature.getLeashHolder() != player);
		boolean waiting = Math.abs(this.syncedSpeed()) < 0.01F;
		if (waiting && this.welcomeAboard(led, player)) {
			return InteractionResult.SUCCESS_SERVER;
		}
		if (player.getMainHandItem().isEmpty() && player.getVehicle() != this && this.canAddPassenger(player)) {
			return this.board(player);
		}
		String message;
		List<Entity> creatures = this.getPassengers().stream().filter(Mob.class::isInstance).toList();
		if (!waiting) {
			message = "wagon_moving";
		} else if (!creatures.isEmpty()) {
			creatures.forEach(Entity::stopRiding);
			message = "everybody_out";
		} else if (this.welcomeAboard(this.creaturesNear(REACH), player)) {
			return InteractionResult.SUCCESS_SERVER;
		} else {
			message = this.canAddPassenger(player) ? "nobody_near" : "wagon_full";
		}
		player.sendOverlayMessage(Component.translatable("message.narrowgauge." + message));
		return InteractionResult.SUCCESS_SERVER;
	}

	/** Puts the creature from a spawn egg straight into the wagon, if it may ride. Returns the message to show. */
	private String hatch(ItemStack egg, Player player) {
		ServerLevel level = (ServerLevel) this.level();
		EntityType<?> type = SpawnEggItem.getType(egg);
		// Try one out first, so that nothing appears on the track that cannot get in.
		if (type == null || !type.canSpawn(level) || !(type.create(level, EntitySpawnReason.SPAWN_ITEM_USE) instanceof Mob sample)
			|| sample instanceof Enemy || sample instanceof WaterAnimal) {
			return "friends_only";
		}
		if (!welcomes(sample)) {
			return "too_big";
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
	private boolean welcomeAboard(List<Mob> creatures, Player player) {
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
	public void remove(Entity.RemovalReason reason) {
		if (!this.level().isClientSide() && reason.shouldDestroy()) {
			Containers.dropContents(this.level(), this, this.oldLoad);
		}
		super.remove(reason);
	}

	@Override
	protected Item getDropItem() {
		return NarrowGauge.WAGON_ITEM;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (!this.oldLoad.isEmpty()) {
			ContainerHelper.saveAllItems(output, this.oldLoad.getItems());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.oldLoad.clearContent();
		ContainerHelper.loadAllItems(input, this.oldLoad.getItems());
	}
}
