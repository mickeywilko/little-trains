package net.narrowgauge.block;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.track.Track;

/**
 * A rail where one line splits into two or three. Trains heading the way it {@code FACING}s take the set {@code EXIT};
 * trains coming back from any branch always join the single line.
 */
public class PointsBlock extends BaseRailBlock {
	public enum Exit implements StringRepresentable {
		STRAIGHT, LEFT, RIGHT;

		@Override
		public String getSerializedName() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		public Direction from(Direction facing) {
			return switch (this) {
				case STRAIGHT -> facing;
				case LEFT -> facing.getCounterClockWise();
				case RIGHT -> facing.getClockWise();
			};
		}
	}

	/** Whether trains take turns: each one that splits off here leaves the points set another way for the next. */
	public enum Turns implements StringRepresentable {
		OFF, WAITING, PASSING;

		@Override
		public String getSerializedName() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<Exit> EXIT = EnumProperty.create("exit", Exit.class);
	public static final EnumProperty<Turns> TURNS = EnumProperty.create("turns", Turns.class);
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	/** Always follows from the facing and exit; the game's own rail code needs it. */
	public static final EnumProperty<RailShape> SHAPE = BlockStateProperties.RAIL_SHAPE;
	private static final int RETRY_TICKS = 10;
	/** How often to look whether a train has gone by. */
	private static final int PASSING_TICKS = 4;

	public PointsBlock(BlockBehaviour.Properties properties) {
		super(false, properties);
		this.registerDefaultState(withShape(this.defaultBlockState()
			.setValue(FACING, Direction.NORTH).setValue(EXIT, Exit.STRAIGHT).setValue(TURNS, Turns.OFF).setValue(POWERED, false).setValue(WATERLOGGED, false)));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, EXIT, TURNS, POWERED, SHAPE, WATERLOGGED);
	}

	@Override
	public Property<RailShape> getShapeProperty() {
		return SHAPE;
	}

	private static BlockState withShape(BlockState state) {
		Direction in = state.getValue(FACING).getOpposite();
		Direction out = state.getValue(EXIT).from(state.getValue(FACING));
		return state.setValue(SHAPE, shape(in, out));
	}

	private static RailShape shape(Direction a, Direction b) {
		if (a.getAxis() == b.getAxis()) {
			return a.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
		}
		boolean north = a == Direction.NORTH || b == Direction.NORTH;
		boolean east = a == Direction.EAST || b == Direction.EAST;
		return north ? (east ? RailShape.NORTH_EAST : RailShape.NORTH_WEST) : east ? RailShape.SOUTH_EAST : RailShape.SOUTH_WEST;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = super.getStateForPlacement(context).setValue(FACING, context.getHorizontalDirection());
		return withShape(state.setValue(EXIT, exits(context.getLevel(), context.getClickedPos(), state).getFirst()));
	}

	/** The ways out that have track. Straight on if there is none yet. */
	private static List<Exit> exits(Level level, BlockPos pos, BlockState state) {
		List<Exit> exits = new ArrayList<>();
		for (Exit exit : Exit.values()) {
			if (Track.leadsAway(level, pos, exit.from(state.getValue(FACING)))) {
				exits.add(exit);
			}
		}
		return exits.isEmpty() ? List.of(Exit.STRAIGHT) : exits;
	}

	/** Neighbouring rails try to bend this one towards themselves; put it back. */
	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		BlockState right = withShape(state);
		if (right != state) {
			level.setBlock(pos, right, Block.UPDATE_ALL);
		} else if (!oldState.is(this)) {
			this.updateState(state, level, pos, this);
		}
	}

	/** Called when something next to the points changes, once it is known they still have ground under them. */
	@Override
	protected void updateState(BlockState state, Level level, BlockPos pos, Block neighbour) {
		for (Exit exit : Exit.values()) {
			this.join(level, pos, exit.from(state.getValue(FACING)));
		}
		boolean powered = level.hasNeighborSignal(pos);
		List<Exit> exits = exits(level, pos, state);
		if (powered != state.getValue(POWERED)) {
			// Without redstone the first way out is set, with it the last.
			Exit exit = powered ? exits.getLast() : exits.getFirst();
			if (state.getValue(EXIT) != exit && isOccupied(level, pos)) {
				level.scheduleTick(pos, this, RETRY_TICKS);
				return;
			}
			this.set(level, pos, state.setValue(POWERED, powered), exit);
		} else if (!exits.contains(state.getValue(EXIT)) && !isOccupied(level, pos)) {
			this.set(level, pos, state, exits.getFirst());
		}
	}

	/**
	 * Rails bend away from the points as soon as they find another rail to follow. If the one on this side has a loose
	 * end, bend that end back here. A rail with track at both ends belongs to some other line and is left alone.
	 */
	private void join(Level level, BlockPos pos, Direction side) {
		BlockPos beside = pos.relative(side);
		BlockState rail = level.getBlockState(beside);
		if (!rail.is(Blocks.RAIL) || Track.leadsAway(level, pos, side)) {
			return;
		}
		List<Direction> joined = Direction.Plane.HORIZONTAL.stream()
			.filter(end -> Track.hasEnd(rail.getValue(RailBlock.SHAPE), end) && isJoined(level, beside, end))
			.toList();
		if (joined.size() > 1) {
			return;
		}
		Direction keep = joined.isEmpty() ? side : joined.getFirst();
		if (Track.shapeAt(level, beside.relative(keep).above()) != null) {
			return; // Goes uphill, which a bend cannot.
		}
		if (isOccupied(level, beside)) {
			level.scheduleTick(pos, this, RETRY_TICKS);
			return;
		}
		level.setBlock(beside, rail.setValue(RailBlock.SHAPE, shape(side.getOpposite(), keep)), Block.UPDATE_ALL);
	}

	/** Whether the rail at {@code pos} meets another one at its {@code end}. */
	private static boolean isJoined(Level level, BlockPos pos, Direction end) {
		for (int dy = -1; dy <= 1; dy++) {
			BlockPos next = pos.relative(end).above(dy);
			RailShape shape = Track.shapeAt(level, next);
			if (shape != null && (level.getBlockState(next).getBlock() instanceof PointsBlock || Track.hasEnd(shape, end.getOpposite()))) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (state.getValue(TURNS) == Turns.PASSING) {
			if (isOccupied(level, pos)) {
				level.scheduleTick(pos, this, PASSING_TICKS);
			} else {
				Exit exit = state.getValue(POWERED) ? state.getValue(EXIT) : after(exits(level, pos, state), state.getValue(EXIT));
				this.set(level, pos, state.setValue(TURNS, Turns.WAITING), exit);
			}
		}
		this.updateState(level.getBlockState(pos), level, pos, this);
	}

	private static Exit after(List<Exit> exits, Exit exit) {
		return exits.get((exits.indexOf(exit) + 1) % exits.size());
	}

	/** Called while the front of a train is on the points, having come in from the side {@code from}. */
	public void entered(Level level, BlockPos pos, BlockState state, Direction from) {
		if (state.getValue(TURNS) == Turns.WAITING && from == state.getValue(FACING).getOpposite()) {
			level.setBlock(pos, state.setValue(TURNS, Turns.PASSING), Block.UPDATE_CLIENTS);
			level.scheduleTick(pos, this, PASSING_TICKS);
		}
	}

	private void set(Level level, BlockPos pos, BlockState state, Exit exit) {
		boolean moved = state.getValue(EXIT) != exit;
		level.setBlock(pos, withShape(state.setValue(EXIT, exit)), Block.UPDATE_ALL);
		if (moved) {
			level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6F, 0.7F);
		}
	}

	private static boolean isOccupied(Level level, BlockPos pos) {
		Set<BlockPos> rail = Set.of(pos);
		// Wide enough to find a locomotive whose train is still crossing.
		return !level.getEntitiesOfClass(RailVehicle.class, new AABB(pos).inflate(2.0), vehicle -> {
			RailVehicle leader = vehicle.locomotive();
			return vehicle.standsOnAny(rail) || leader != null && leader.standsOnAny(rail);
		}).isEmpty();
	}

	/** Lets an approaching driver choose the way, if there is track there and nothing is holding the points. */
	public void choose(Level level, BlockPos pos, Exit exit) {
		BlockState state = level.getBlockState(pos);
		if (!state.getValue(POWERED) && state.getValue(EXIT) != exit && exits(level, pos, state).contains(exit) && !isOccupied(level, pos)) {
			this.set(level, pos, state, exit);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide()) {
			List<Exit> exits = exits(level, pos, state);
			String message;
			if (state.getValue(POWERED)) {
				message = "points_powered";
			} else if (isOccupied(level, pos)) {
				message = "points_occupied";
			} else if (exits.size() < 2) {
				message = "points_need_branch";
			} else {
				// Each way in turn, then taking turns, then round again.
				boolean turns = state.getValue(TURNS) == Turns.OFF && state.getValue(EXIT) == exits.getLast();
				Exit exit = state.getValue(TURNS) == Turns.OFF ? after(exits, state.getValue(EXIT)) : exits.getFirst();
				this.set(level, pos, state.setValue(TURNS, turns ? Turns.WAITING : Turns.OFF), exit);
				message = turns ? "points_turns" : "points_" + exit.getSerializedName();
			}
			player.sendOverlayMessage(Component.translatable("message.narrowgauge." + message));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return withShape(state.setValue(FACING, rotation.rotate(state.getValue(FACING))));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		Exit exit = switch (state.getValue(EXIT)) {
			case STRAIGHT -> Exit.STRAIGHT;
			case LEFT -> mirror == Mirror.NONE ? Exit.LEFT : Exit.RIGHT;
			case RIGHT -> mirror == Mirror.NONE ? Exit.RIGHT : Exit.LEFT;
		};
		return withShape(state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(EXIT, exit));
	}
}
