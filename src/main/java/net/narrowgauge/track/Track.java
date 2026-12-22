package net.narrowgauge.track;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.narrowgauge.block.PointsBlock;
import org.jspecify.annotations.Nullable;

/** Reads ordinary Minecraft rails as a network of {@link TrackSegment}s. */
public final class Track {
	/** Which way the driver wants to go at the next junction. */
	public enum Turn { NONE, LEFT, RIGHT }

	private Track() {
	}

	/** Whether a rail of this shape has one of its two ends on the given side. */
	public static boolean hasEnd(RailShape shape, Direction side) {
		return first(shape) == side || second(shape) == side;
	}

	public static @Nullable RailShape shapeAt(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof BaseRailBlock rail ? state.getValue(rail.getShapeProperty()) : null;
	}

	/** The segment for the rail at {@code pos}, pointing as near as possible to {@code heading}. */
	public static @Nullable TrackSegment at(Level level, BlockPos pos, Direction heading) {
		RailShape shape = shapeAt(level, pos);
		if (shape == null) {
			return null;
		}
		Direction a = first(shape);
		Direction b = second(shape);
		boolean towardsA = heading == a || heading == b.getOpposite() && heading != b;
		return towardsA ? segment(pos, shape, b, a) : segment(pos, shape, a, b);
	}

	/** The segment that follows {@code from}, or null at the end of the line or the edge of loaded chunks. */
	public static @Nullable TrackSegment next(Level level, TrackSegment from, Turn turn) {
		Direction heading = from.front();
		BlockPos ahead = from.pos().relative(heading);
		if (from.frontUp()) {
			ahead = ahead.above();
		}
		if (!level.isLoaded(ahead)) {
			return null;
		}

		Direction back = heading.getOpposite();
		RailShape shape = shapeAt(level, ahead);
		if (shape == null) {
			// The track may drop away: a slope one block lower whose high end meets us.
			BlockPos below = ahead.below();
			RailShape lower = shapeAt(level, below);
			return lower != null && high(lower) == back ? segment(below, lower, back, heading) : null;
		}

		Direction high = high(shape);
		if (high != null) {
			// Only enterable along its own axis, and from the low end at this height.
			return high == heading ? segment(ahead, shape, back, heading) : null;
		}

		BlockState state = level.getBlockState(ahead);
		if (state.getBlock() instanceof PointsBlock) {
			// Arriving at the single end takes the way that is set; every other way in leads out of the single end.
			Direction facing = state.getValue(PointsBlock.FACING);
			Direction out = heading == facing ? state.getValue(PointsBlock.EXIT).from(facing) : facing.getOpposite();
			return new TrackSegment(ahead, back, out, false, false);
		}

		if (turn != Turn.NONE && level.getBlockState(ahead).is(Blocks.RAIL)) {
			Direction wanted = turn == Turn.LEFT ? heading.getCounterClockWise() : heading.getClockWise();
			if (leadsAway(level, ahead, wanted)) {
				return new TrackSegment(ahead, back, wanted, false, false);
			}
		}

		Direction a = first(shape);
		Direction b = second(shape);
		if (a == back) {
			return segment(ahead, shape, a, b);
		}
		if (b == back) {
			return segment(ahead, shape, b, a);
		}
		// Joining from the side: run straight across. This makes flat crossings and trailing junctions work.
		return new TrackSegment(ahead, back, heading, false, false);
	}

	/** Every rail within {@code steps} rails of {@code pos} along the line, in both directions. */
	public static Set<BlockPos> within(Level level, BlockPos pos, int steps) {
		Set<BlockPos> rails = new HashSet<>();
		Set<TrackSegment> edge = new HashSet<>();
		for (Direction heading : Direction.Plane.HORIZONTAL) {
			TrackSegment start = at(level, pos, heading);
			if (start != null) {
				edge.add(start);
				rails.add(start.pos());
			}
		}
		for (int i = 0; i < steps; i++) {
			Set<TrackSegment> further = new HashSet<>();
			for (TrackSegment segment : edge) {
				for (Turn turn : Turn.values()) {
					TrackSegment next = next(level, segment, turn);
					if (next != null) {
						further.add(next);
						rails.add(next.pos());
					}
				}
			}
			edge = further;
		}
		return rails;
	}

	/** True if the line stops after {@code from}, rather than carrying on into chunks that are not loaded. */
	public static boolean isEndOfLine(Level level, TrackSegment from) {
		BlockPos ahead = from.pos().relative(from.front());
		return level.isLoaded(ahead) && next(level, from, Turn.NONE) == null;
	}

	/** True if there is a rail next to {@code pos} on side {@code side} that lines up with it. */
	public static boolean leadsAway(Level level, BlockPos pos, Direction side) {
		BlockPos neighbour = pos.relative(side);
		Direction back = side.getOpposite();
		RailShape shape = shapeAt(level, neighbour);
		if (shape == null) {
			RailShape lower = shapeAt(level, neighbour.below());
			return lower != null && high(lower) == back;
		}
		Direction high = high(shape);
		if (high != null) {
			return high == side;
		}
		return first(shape) == back || second(shape) == back;
	}

	private static TrackSegment segment(BlockPos pos, RailShape shape, Direction back, Direction front) {
		Direction high = high(shape);
		return new TrackSegment(pos.immutable(), back, front, high == back, high == front);
	}

	private static @Nullable Direction high(RailShape shape) {
		return switch (shape) {
			case ASCENDING_NORTH -> Direction.NORTH;
			case ASCENDING_SOUTH -> Direction.SOUTH;
			case ASCENDING_EAST -> Direction.EAST;
			case ASCENDING_WEST -> Direction.WEST;
			default -> null;
		};
	}

	private static Direction first(RailShape shape) {
		return switch (shape) {
			case NORTH_SOUTH, ASCENDING_NORTH, ASCENDING_SOUTH, NORTH_EAST, NORTH_WEST -> Direction.NORTH;
			case SOUTH_EAST, SOUTH_WEST -> Direction.SOUTH;
			case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST -> Direction.EAST;
		};
	}

	private static Direction second(RailShape shape) {
		return switch (shape) {
			case NORTH_SOUTH, ASCENDING_NORTH, ASCENDING_SOUTH -> Direction.SOUTH;
			case EAST_WEST, ASCENDING_EAST, ASCENDING_WEST, NORTH_WEST, SOUTH_WEST -> Direction.WEST;
			case NORTH_EAST, SOUTH_EAST -> Direction.EAST;
		};
	}
}
