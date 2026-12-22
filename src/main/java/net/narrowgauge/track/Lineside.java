package net.narrowgauge.track;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.narrowgauge.block.SignalBlock;
import net.narrowgauge.block.StationBlock;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.RailVehicle;
import org.jspecify.annotations.Nullable;

/** Finds the signals and stations beside a piece of track, and works out whether signals are clear. */
public final class Lineside {
	/** How far from the rail a station board may stand, leaving room for a platform. */
	private static final int STATION_REACH = 3;
	/** How far from the rail a signal may stand. It belongs to the nearest track. */
	private static final int SIGNAL_REACH = 3;
	/** Longest section a signal looks along, in rails. */
	private static final int MAX_SECTION = 400;

	private Lineside() {
	}

	/** The station board beside this segment, if any. */
	public static @Nullable BlockPos stationBeside(Level level, TrackSegment segment) {
		if (segment.isCurve()) {
			return null;
		}
		for (Direction side : new Direction[] {segment.front().getClockWise(), segment.front().getCounterClockWise()}) {
			for (int out = 1; out <= STATION_REACH; out++) {
				for (int up = 0; up <= 2; up++) {
					BlockPos pos = segment.pos().relative(side, out).above(up);
					BlockState state = level.getBlockState(pos);
					if (state.getBlock() instanceof StationBlock && state.getValue(StationBlock.HALF) == DoubleBlockHalf.LOWER) {
						return pos;
					}
				}
			}
		}
		return null;
	}

	/** The signal a train sees on entering this segment, if any. */
	public static @Nullable BlockPos signalBeside(Level level, TrackSegment segment) {
		if (segment.isCurve()) {
			return null;
		}
		Direction heading = segment.front();
		for (int out = 1; out <= SIGNAL_REACH; out++) {
			for (Direction side : new Direction[] {heading.getCounterClockWise(), heading.getClockWise()}) {
				for (int up = 0; up <= 2; up++) {
					BlockPos pos = segment.pos().relative(side, out).above(up);
					BlockState state = level.getBlockState(pos);
					if (state.getBlock() instanceof SignalBlock && state.getValue(HorizontalDirectionalBlock.FACING) == heading.getOpposite()) {
						TrackSegment rail = railFor(level, pos, state);
						if (rail != null && rail.pos().equals(segment.pos())) {
							return pos;
						}
					}
				}
			}
		}
		return null;
	}

	/** The rail a signal controls, pointing the way its trains go: the nearest, or if two are as near, the one on its right. */
	public static @Nullable TrackSegment railFor(Level level, BlockPos signal, BlockState state) {
		Direction heading = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
		for (int out = 1; out <= SIGNAL_REACH; out++) {
			for (Direction side : new Direction[] {heading.getClockWise(), heading.getCounterClockWise()}) {
				for (int down = 0; down <= 2; down++) {
					TrackSegment rail = Track.at(level, signal.relative(side, out).below(down), heading);
					if (rail != null && rail.front() == heading) {
						return rail;
					}
				}
			}
		}
		return null;
	}

	/** True if the section past a signal is empty and it is not held at danger by redstone. {@code ignoring} is the train asking. */
	public static boolean isClear(ServerLevel level, BlockPos signal, BlockState state, @Nullable Locomotive ignoring) {
		TrackSegment start = railFor(level, signal, state);
		if (start == null || level.hasNeighborSignal(signal)) {
			return false;
		}
		Set<BlockPos> section = section(level, start);
		for (RailVehicle vehicle : level.getEntities(EntityTypeTest.forClass(RailVehicle.class), v -> !v.isRemoved())) {
			Locomotive locomotive = vehicle.locomotive();
			if ((locomotive == null || locomotive != ignoring) && vehicle.standsOnAny(section)) {
				return false;
			}
		}
		return true;
	}

	/** Every rail from {@code start} to the next signal facing the same way, down all branches of any junction. */
	private static Set<BlockPos> section(Level level, TrackSegment start) {
		Set<BlockPos> rails = new HashSet<>();
		Set<TrackSegment> seen = new HashSet<>();
		Deque<TrackSegment> queue = new ArrayDeque<>();
		queue.add(start);
		seen.add(start);
		while (!queue.isEmpty() && seen.size() < MAX_SECTION) {
			TrackSegment segment = queue.remove();
			rails.add(segment.pos());
			for (Track.Turn turn : Track.Turn.values()) {
				TrackSegment next = Track.next(level, segment, turn);
				if (next != null && signalBeside(level, next) == null && seen.add(next)) {
					queue.add(next);
				}
			}
		}
		return rails;
	}
}
