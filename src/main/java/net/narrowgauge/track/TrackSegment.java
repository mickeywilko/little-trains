package net.narrowgauge.track;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * One block's worth of track, travelled from the {@code back} edge to the {@code front} edge.
 * {@code backUp}/{@code frontUp} say whether that edge is the high end of a slope.
 */
public record TrackSegment(BlockPos pos, Direction back, Direction front, boolean backUp, boolean frontUp) {
	public static final Codec<TrackSegment> CODEC = RecordCodecBuilder.create(i -> i.group(
		BlockPos.CODEC.fieldOf("pos").forGetter(TrackSegment::pos),
		Direction.CODEC.fieldOf("back").forGetter(TrackSegment::back),
		Direction.CODEC.fieldOf("front").forGetter(TrackSegment::front),
		Codec.BOOL.fieldOf("back_up").forGetter(TrackSegment::backUp),
		Codec.BOOL.fieldOf("front_up").forGetter(TrackSegment::frontUp)
	).apply(i, TrackSegment::new));

	/** Height of the rail surface above the bottom of the block. */
	private static final double RAIL_HEIGHT = 0.0625;

	public boolean isCurve() {
		return this.back.getAxis() != this.front.getAxis();
	}

	public double length() {
		if (this.isCurve()) {
			return Math.PI / 4.0;
		}
		return this.backUp || this.frontUp ? Math.sqrt(2.0) : 1.0;
	}

	public TrackSegment reversed() {
		return new TrackSegment(this.pos, this.front, this.back, this.frontUp, this.backUp);
	}

	/** World position {@code distance} blocks along from the back edge. */
	public Vec3 pointAt(double distance) {
		double t = Math.clamp(distance / this.length(), 0.0, 1.0);
		double x;
		double z;
		if (this.isCurve()) {
			// Quarter circle of radius 0.5 around the block corner shared by both edges.
			double angle = t * Math.PI / 2.0;
			double alongBack = 0.5 - 0.5 * Math.sin(angle);
			double alongFront = 0.5 - 0.5 * Math.cos(angle);
			x = 0.5 + this.back.getStepX() * alongBack + this.front.getStepX() * alongFront;
			z = 0.5 + this.back.getStepZ() * alongBack + this.front.getStepZ() * alongFront;
		} else {
			x = 0.5 + this.front.getStepX() * (t - 0.5);
			z = 0.5 + this.front.getStepZ() * (t - 0.5);
		}
		double y = RAIL_HEIGHT + (this.backUp ? 1.0 - t : 0.0) + (this.frontUp ? t : 0.0);
		return new Vec3(this.pos.getX() + x, this.pos.getY() + y, this.pos.getZ() + z);
	}
}
