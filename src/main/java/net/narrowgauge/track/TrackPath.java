package net.narrowgauge.track;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The stretch of track a train is standing on, ordered tail to head.
 *
 * <p>The train remembers its route instead of re-reading the rails each tick, so carriages always follow the
 * locomotive through a junction even if the points change underneath them.
 */
public final class TrackPath {
	private final ArrayList<TrackSegment> segments = new ArrayList<>();
	/** Distance from the start of the first segment to the front of the train. */
	private double head;

	public TrackPath(TrackSegment start, double head) {
		this.segments.add(start);
		this.head = head;
	}

	public TrackPath(List<TrackSegment> segments, double head) {
		this.segments.addAll(segments);
		this.head = head;
	}

	public List<TrackSegment> segments() {
		return List.copyOf(this.segments);
	}

	public double head() {
		return this.head;
	}

	private double totalLength() {
		double total = 0.0;
		for (TrackSegment segment : this.segments) {
			total += segment.length();
		}
		return total;
	}

	/** Makes sure track is known up to {@code distance} ahead of the front of the train. Returns how far it reaches. */
	public double extendAhead(Level level, double distance, Track.Turn turn) {
		double reach = this.totalLength() - this.head;
		while (reach < distance) {
			TrackSegment next = Track.next(level, this.segments.getLast(), turn);
			if (next == null) {
				break;
			}
			this.segments.add(next);
			reach += next.length();
		}
		return reach;
	}

	/** Makes sure track is known for {@code distance} behind the front of the train. Returns how far it reaches. */
	public double extendBehind(Level level, double distance, Track.Turn turn) {
		while (this.head < distance) {
			TrackSegment next = Track.next(level, this.segments.getFirst().reversed(), turn);
			if (next == null) {
				break;
			}
			this.segments.addFirst(next.reversed());
			this.head += next.length();
		}
		return this.head;
	}

	/** Moves the front of the train; the caller has already checked the track reaches that far. */
	public void move(double distance) {
		this.head += distance;
	}

	/** Forgets track the train has left, keeping {@code length} behind the front. */
	public void trim(double length) {
		while (this.segments.size() > 1 && this.head - this.segments.getFirst().length() >= length) {
			this.head -= this.segments.removeFirst().length();
		}
		while (this.segments.size() > 1 && this.totalLength() - this.segments.getLast().length() >= this.head) {
			this.segments.removeLast();
		}
	}

	/** The train's track in the order it is travelled, trailing end first, when moving forwards or backwards. */
	public List<TrackSegment> inTravelOrder(boolean forwards) {
		return forwards ? List.copyOf(this.segments) : this.segments.reversed().stream().map(TrackSegment::reversed).toList();
	}

	/** Distance from the start of {@link #inTravelOrder} to the leading end of a train {@code length} long. */
	public double leadingEnd(boolean forwards, double length) {
		return forwards ? this.head : this.totalLength() - (this.head - length);
	}

	/** False once a rail under the train has been dug up. */
	public boolean isIntact(Level level) {
		for (TrackSegment segment : this.segments) {
			BlockPos pos = segment.pos();
			if (level.isLoaded(pos) && Track.shapeAt(level, pos) == null) {
				return false;
			}
		}
		return true;
	}

	/** World position {@code behind} blocks back from the front of the train. */
	public Vec3 pointBehind(double behind) {
		double distance = this.head - behind;
		for (int i = 0; i < this.segments.size(); i++) {
			TrackSegment segment = this.segments.get(i);
			if (distance <= segment.length() || i == this.segments.size() - 1) {
				return segment.pointAt(distance);
			}
			distance -= segment.length();
		}
		throw new IllegalStateException("empty path");
	}
}
