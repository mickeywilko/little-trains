package net.narrowgauge.entity;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import org.jspecify.annotations.Nullable;

/** Open wagon that gives animals, villagers and players a ride, or shows off a single block. */
public class Wagon extends Carriage {
	private static final int PLACES = 4;
	/** How close animals must be to hop in if they are on the player's lead. */
	private static final double LEAD_REACH = 10.0;
	private static final double FLOOR = 8.5 / 16.0;
	private static final double SITTING = 0.68;

	private static final EntityDataAccessor<ItemStack> DATA_LOAD = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.ITEM_STACK);
	private static final EntityDataAccessor<Integer> DATA_LOAD_TURN = SynchedEntityData.defineId(Wagon.class, EntityDataSerializers.INT);

	/** Things put in this wagon back when it was a chest, kept until someone comes to collect them. */
	private final SimpleContainer oldLoad = new SimpleContainer(27);

	public Wagon(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_LOAD, ItemStack.EMPTY);
		entityData.define(DATA_LOAD_TURN, 0);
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
		if (!this.load().isEmpty()) {
			return false;
		}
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

	/** Big animals stand back to back, looking out over the ends, so they do not overlap. */
	@Override
	protected float turnOf(Mob passenger) {
		return size(passenger) == 2 && this.placeOf(passenger) >= 2 ? 180.0F : 0.0F;
	}

	@Override
	protected boolean suits(Mob creature) {
		return creature.getBbWidth() <= 1.5F && creature.getBbHeight() <= 2.0F;
	}

	@Override
	protected String unsuitable() {
		return "too_big";
	}

	/** The block on display, or empty. */
	public ItemStack load() {
		return this.entityData.get(DATA_LOAD);
	}

	/** Which way the block looks, in quarter turns to the right from the front of the wagon. */
	public int loadTurn() {
		return this.entityData.get(DATA_LOAD_TURN);
	}

	private void setLoad(ItemStack load, int turn) {
		this.entityData.set(DATA_LOAD, load);
		this.entityData.set(DATA_LOAD_TURN, turn);
	}

	/** How the block on display looks, with its face to the front, or null if there is none. */
	public @Nullable BlockState loadState() {
		if (!(this.load().getItem() instanceof BlockItem item)) {
			return null;
		}
		BlockState state = item.getBlock().defaultBlockState();
		if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
			state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		} else if (state.hasProperty(BlockStateProperties.FACING) && state.getValue(BlockStateProperties.FACING).getAxis().isHorizontal()) {
			state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
		}
		return state.hasProperty(BlockStateProperties.ATTACH_FACE) ? state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR) : state;
	}

	/** Seeds and food are for tempting animals, not for display. */
	private static boolean isBlock(ItemStack stack) {
		return stack.getItem() instanceof BlockItem item && !stack.has(DataComponents.FOOD)
			&& !(item.getBlock() instanceof CropBlock) && !(item.getBlock() instanceof StemBlock);
	}

	/** Only what fits in one block's space and can be seen there. */
	private static boolean fits(ItemStack stack) {
		Block block = ((BlockItem) stack.getItem()).getBlock();
		BlockState state = block.defaultBlockState();
		return !state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && !state.hasProperty(BlockStateProperties.BED_PART)
			&& !(block instanceof GameMasterBlock) && !(block instanceof MultifaceBlock) && !(block instanceof VineBlock)
			&& state.getRenderShape() != RenderShape.INVISIBLE
			&& state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y) <= 1.0;
	}

	/** Puts the held block in the wagon, looking at the player. Returns the message to show. */
	private String putIn(ItemStack held, Player player) {
		if (!fits(held)) {
			return "too_big";
		}
		Vec3 towards = player.position().subtract(this.position());
		double forward = towards.dot(this.toWorldOffset(new Vec3(0.0, 0.0, 1.0)));
		double right = towards.dot(this.toWorldOffset(new Vec3(1.0, 0.0, 0.0)));
		int turn = Math.abs(forward) > Math.abs(right) ? (forward > 0.0 ? 0 : 2) : right > 0.0 ? 1 : 3;
		BlockState state = ((BlockItem) held.getItem()).getBlock().defaultBlockState();
		this.setLoad(held.copyWithCount(1), turn);
		held.consume(1, player);
		this.level().playSound(null, this, state.getSoundType().getPlaceSound(), SoundSource.NEUTRAL, 1.0F, 0.8F);
		return "block_loaded";
	}

	/** Hands the block to the player, whose hand is empty. */
	private void takeOut(Player player) {
		ItemStack load = this.load().copy();
		BlockState state = ((BlockItem) load.getItem()).getBlock().defaultBlockState();
		this.setLoad(ItemStack.EMPTY, 0);
		player.setItemInHand(InteractionHand.MAIN_HAND, load);
		this.level().playSound(null, this, state.getSoundType().getBreakSound(), SoundSource.NEUTRAL, 1.0F, 0.8F);
	}

	/**
	 * A spawn egg puts its creature in the wagon. Animals on the player's lead hop in. Otherwise an empty-handed player climbs in, and a player holding anything
	 * lets out whoever is aboard, or if nobody is, invites in the animals and villagers standing nearby. A block goes in an empty wagon, and an empty hand
	 * takes it out again.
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
		boolean waiting = Math.abs(this.syncedSpeed()) < 0.01F;
		if (!this.load().isEmpty()) {
			if (!waiting) {
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.wagon_moving"));
			} else if (!player.getMainHandItem().isEmpty()) {
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.block_loaded"));
			} else if (player.mayBuild()) {
				this.takeOut(player);
			}
			return InteractionResult.SUCCESS_SERVER;
		}
		if (player.getMainHandItem().getItem() instanceof SpawnEggItem && player.mayBuild()) {
			player.sendOverlayMessage(Component.translatable("message.narrowgauge." + this.hatch(player.getMainHandItem(), player)));
			return InteractionResult.SUCCESS_SERVER;
		}
		List<Mob> led = this.creaturesNear(LEAD_REACH);
		led.removeIf(creature -> creature.getLeashHolder() != player);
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
		} else if (isBlock(player.getMainHandItem()) && player.mayBuild() && !this.isVehicle()) {
			message = this.putIn(player.getMainHandItem(), player);
		} else if (this.welcomeAboard(this.creaturesNear(REACH), player)) {
			return InteractionResult.SUCCESS_SERVER;
		} else {
			message = this.canAddPassenger(player) ? "nobody_near" : "wagon_full";
		}
		player.sendOverlayMessage(Component.translatable("message.narrowgauge." + message));
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (!this.level().isClientSide() && reason.shouldDestroy()) {
			Containers.dropContents(this.level(), this, this.oldLoad);
			if (!this.load().isEmpty()) {
				this.spawnAtLocation((ServerLevel) this.level(), this.load().copy());
				this.setLoad(ItemStack.EMPTY, 0);
			}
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
		if (!this.load().isEmpty()) {
			output.store("load", ItemStack.CODEC, this.load());
			output.putInt("load_turn", this.loadTurn());
		}
		if (!this.oldLoad.isEmpty()) {
			ContainerHelper.saveAllItems(output, this.oldLoad.getItems());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setLoad(input.read("load", ItemStack.CODEC).orElse(ItemStack.EMPTY), input.getIntOr("load_turn", 0));
		this.oldLoad.clearContent();
		ContainerHelper.loadAllItems(input, this.oldLoad.getItems());
	}
}
