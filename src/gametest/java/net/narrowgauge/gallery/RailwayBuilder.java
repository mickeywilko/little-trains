package net.narrowgauge.gallery;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.levelgen.Heightmap;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.block.PointsBlock;
import net.narrowgauge.block.StationBlock;
import net.narrowgauge.block.StationBlockEntity;

/** Lays a level loop of track through natural ground, with banks, cuttings, tunnels and bridges as needed. */
final class RailwayBuilder {
	private static final int FLAGS = 2 | 16;
	private static final int W = 64;
	private static final int H = 38;
	/** Corners of the loop, starting along the main straight. */
	private static final int[][] CORNERS = {{0, H}, {W, H}, {W, 14}, {W - 16, 14}, {W - 16, 0}, {12, 0}, {12, 16}, {0, 16}};
	/** The same loop with the last two bends in line, so that a shorter way can run straight between them. */
	private static final int[][] SPLIT_CORNERS = {{0, H}, {W, H}, {W, 16}, {W - 16, 16}, {W - 16, 0}, {12, 0}, {12, 16}, {0, 16}};
	private static final int SPLIT = 102;
	private static final int JOIN = 170;
	private static final int EDGE = 6;

	final ServerLevel level;
	final Scene scene;
	final RandomSource random = RandomSource.create(5);
	final List<BlockPos> rails = new ArrayList<>();
	final List<Direction> headings = new ArrayList<>();
	/** The shorter way at a split, all heading west. */
	private final List<BlockPos> shortcut = new ArrayList<>();
	private final Map<Long, int[]> nearest = new HashMap<>();
	BlockPos board;
	int y;

	RailwayBuilder(ServerLevel level, Scene scene) {
		this.level = level;
		this.scene = scene;
	}

	/** Picks the most suitable patch of the biome near {@code found}. */
	BlockPos chooseSite(BlockPos found) {
		Map<BlockPos, Double> sites = new HashMap<>();
		for (int ox = -256; ox <= 256; ox += 32) {
			for (int oz = -256; oz <= 256; oz += 32) {
				int x0 = found.getX() + ox - W / 2;
				int z0 = found.getZ() + oz - H / 2;
				List<Integer> heights = new ArrayList<>();
				int wrong = 0;
				int wet = 0;
				for (int x = 0; x <= W; x += 16) {
					for (int z = -10; z <= H + 20; z += 17) {
						int top = this.base(x0 + x, z0 + z, Heightmap.Types.WORLD_SURFACE_WG);
						heights.add(top);
						if (this.base(x0 + x, z0 + z, Heightmap.Types.OCEAN_FLOOR_WG) < top) {
							wet++;
						}
						if (!this.level.getUncachedNoiseBiome((x0 + x) >> 2, top >> 2, (z0 + z) >> 2).is(this.scene.biome())) {
							wrong++;
						}
					}
				}
				heights.sort(null);
				int middle = heights.get(heights.size() / 2);
				double cost = heights.stream().mapToDouble(h -> Math.pow(Math.abs(h - middle), 1.3)).sum() + wrong * 40.0;
				cost += this.scene.sea() ? (heights.size() - wet) * 20.0 : wet * 12.0;
				sites.put(new BlockPos(x0, middle + (this.scene.sea() ? 4 : 1), z0), cost);
			}
		}
		for (BlockPos site : sites.keySet().stream().sorted(Comparator.comparingDouble(sites::get)).toList()) {
			if (!this.hasRailway(site)) {
				NarrowGauge.LOGGER.info("GALLERY {} site {} cost {}", this.scene.id(), site.toShortString(), Math.round(sites.get(site)));
				return site;
			}
		}
		throw new AssertionError("no free site");
	}

	/** Whether there is already track in or near this place. */
	private boolean hasRailway(BlockPos site) {
		for (int x = site.getX() - 24; x <= site.getX() + W + 24; x++) {
			for (int z = site.getZ() - 24; z <= site.getZ() + H + 24; z++) {
				int top = this.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
				for (int h = top; h >= top - 1; h--) {
					if (this.level.getBlockState(new BlockPos(x, h, z)).getBlock() instanceof BaseRailBlock) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private int base(int x, int z, Heightmap.Types type) {
		return this.level.getChunkSource().getGenerator().getBaseHeight(x, z, type, this.level, this.level.getChunkSource().randomState());
	}

	void build(BlockPos site) {
		this.y = site.getY();
		this.plan(site);
		for (int along = 20; along <= 48; along++) {
			for (int out = -1; out <= 15; out++) {
				BlockPos pos = this.beside(along, out, 0);
				for (int h = this.level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()); h > this.y - 8; h--) {
					BlockPos at = new BlockPos(pos.getX(), h, pos.getZ());
					if (isTree(this.level.getBlockState(at))) {
						this.clear(at);
					}
				}
			}
		}
		for (int x = site.getX() - EDGE - 10; x <= site.getX() + W + EDGE + 10; x++) {
			for (int z = site.getZ() - EDGE - 10; z <= site.getZ() + H + EDGE + 10; z++) {
				int[] near = this.nearest.get(BlockPos.asLong(x, 0, z));
				if (near != null) {
					this.shapeColumn(x, z, near[0], near[1]);
				}
			}
		}
		this.sweepLeaves(site);
		for (int i = 0; i < this.rails.size(); i++) {
			Direction in = this.headings.get(Math.floorMod(i - 1, this.rails.size()));
			this.set(this.rails.get(i), Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape(in.getOpposite(), this.headings.get(i))));
		}
		this.station();
		if (this.scene.split()) {
			this.split();
			return;
		}
		for (int corner = 0; corner < this.rails.size(); corner += this.rails.size() / 3) {
			this.signal(corner + 6);
		}
	}

	/** Works out every rail, and for the ground around, how far away the nearest rail is. */
	private void plan(BlockPos site) {
		int[][] corners = this.scene.split() ? SPLIT_CORNERS : CORNERS;
		for (int c = 0; c < corners.length; c++) {
			int[] from = corners[c];
			int[] to = corners[(c + 1) % corners.length];
			int dx = Integer.signum(to[0] - from[0]);
			int dz = Integer.signum(to[1] - from[1]);
			Direction heading = Direction.getApproximateNearest(dx, 0.0, dz);
			for (int x = from[0], z = from[1]; x != to[0] || z != to[1]; x += dx, z += dz) {
				this.rails.add(new BlockPos(site.getX() + x, this.y, site.getZ() + z));
				this.headings.add(heading);
			}
		}
		List<BlockPos> all = new ArrayList<>(this.rails);
		if (this.scene.split()) {
			for (BlockPos pos = this.rails.get(SPLIT).west(); !pos.equals(this.rails.get(JOIN)); pos = pos.west()) {
				this.shortcut.add(pos);
			}
			all.addAll(this.shortcut);
		}
		for (int i = 0; i < all.size(); i++) {
			BlockPos rail = all.get(i);
			for (int dx = -EDGE; dx <= EDGE; dx++) {
				for (int dz = -EDGE; dz <= EDGE; dz++) {
					int d = Math.max(Math.abs(dx), Math.abs(dz));
					int[] old = this.nearest.get(BlockPos.asLong(rail.getX() + dx, 0, rail.getZ() + dz));
					if (old == null || d < old[0]) {
						this.nearest.put(BlockPos.asLong(rail.getX() + dx, 0, rail.getZ() + dz), new int[] {d, i});
					}
				}
			}
		}
	}

	private static RailShape shape(Direction a, Direction b) {
		if (a.getAxis() == b.getAxis()) {
			return a.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
		}
		boolean north = a == Direction.NORTH || b == Direction.NORTH;
		boolean east = a == Direction.EAST || b == Direction.EAST;
		return north ? (east ? RailShape.NORTH_EAST : RailShape.NORTH_WEST) : east ? RailShape.SOUTH_EAST : RailShape.SOUTH_WEST;
	}

	private void set(BlockPos pos, BlockState state) {
		this.level.setBlock(pos, state, FLAGS);
	}

	private static boolean isTree(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES);
	}

	/** Height of the highest solid ground, ignoring trees, plants, snow and water. */
	int ground(int x, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, this.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
		while (pos.getY() > this.level.getMinY()) {
			BlockState state = this.level.getBlockState(pos);
			if (!isTree(state) && state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(this.level, pos)) {
				return pos.getY();
			}
			pos.move(Direction.DOWN);
		}
		return pos.getY();
	}

	private void clear(BlockPos pos) {
		BlockState state = this.level.getBlockState(pos);
		if (state.is(BlockTags.LOGS)) {
			this.fell(pos);
		} else if (!state.isAir()) {
			this.set(pos, Blocks.AIR.defaultBlockState());
		}
	}

	/** Takes away a whole tree, so none are left floating. */
	private void fell(BlockPos trunk) {
		ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(trunk));
		int logs = 0;
		while (!todo.isEmpty() && logs < 500) {
			BlockPos pos = todo.poll();
			if (!this.level.getBlockState(pos).is(BlockTags.LOGS)) {
				continue;
			}
			this.set(pos, Blocks.AIR.defaultBlockState());
			logs++;
			for (BlockPos near : BlockPos.betweenClosed(pos.offset(-3, -1, -3), pos.offset(3, 3, 3))) {
				BlockState state = this.level.getBlockState(near);
				if (state.is(BlockTags.LEAVES)) {
					this.set(near.immutable(), Blocks.AIR.defaultBlockState());
				} else if (state.is(BlockTags.LOGS) && near.distManhattan(pos) <= 3 && near.closerThan(pos, 1.8)) {
					todo.add(near.immutable());
				}
			}
		}
	}

	/** Removes leaves that are no longer held up by any tree. */
	private void sweepLeaves(BlockPos site) {
		Map<BlockPos, Integer> held = new HashMap<>();
		ArrayDeque<BlockPos> todo = new ArrayDeque<>();
		List<BlockPos> leaves = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(site.offset(-16, -12, -16), site.offset(W + 16, 34, H + 16))) {
			BlockState state = this.level.getBlockState(pos);
			if (state.is(BlockTags.LEAVES)) {
				leaves.add(pos.immutable());
			} else if (state.is(BlockTags.LOGS)) {
				held.put(pos.immutable(), 0);
				todo.add(pos.immutable());
			}
		}
		while (!todo.isEmpty()) {
			BlockPos pos = todo.poll();
			int distance = held.get(pos) + 1;
			for (Direction direction : Direction.values()) {
				BlockPos next = pos.relative(direction);
				if (distance <= 7 && !held.containsKey(next) && this.level.getBlockState(next).is(BlockTags.LEAVES)) {
					held.put(next, distance);
					todo.add(next);
				}
			}
		}
		for (BlockPos leaf : leaves) {
			// Trees at the very edge may be held by trunks outside the area looked at.
			boolean edge = leaf.getX() < site.getX() - 9 || leaf.getX() > site.getX() + W + 9 || leaf.getZ() < site.getZ() - 9 || leaf.getZ() > site.getZ() + H + 9;
			if (!edge && !held.containsKey(leaf)) {
				this.set(leaf, Blocks.AIR.defaultBlockState());
			}
		}
	}

	private void shapeColumn(int x, int z, int d, int index) {
		int top = this.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
		int bed = this.y - 1;
		if (d <= 3) {
			for (int h = top; h >= this.y; h--) {
				BlockPos pos = new BlockPos(x, h, z);
				BlockState state = this.level.getBlockState(pos);
				if (isTree(state) || h < this.y + 5 && state.getCollisionShape(this.level, pos).isEmpty() && d <= 1) {
					this.clear(pos);
				}
			}
		}
		int ground = this.ground(x, z);
		BlockState surface = this.level.getBlockState(new BlockPos(x, ground, z));
		boolean wet = !this.level.getFluidState(new BlockPos(x, ground + 1, z)).isEmpty();
		if (ground - this.y > 8 && d <= 2) {
			this.tunnel(x, z, d);
			return;
		}
		// A shoulder beside the track, then a slope up or down.
		int slope = Math.max(0, d - 2) * 2;
		if (ground - this.y <= 8 && ground > bed + slope) {
			for (int h = top; h > bed + slope; h--) {
				this.clear(new BlockPos(x, h, z));
			}
			this.set(new BlockPos(x, bed + slope, z), d <= 1 ? this.scene.ballast().defaultBlockState() : surface);
			return;
		}
		boolean bridge = wet || bed - ground > 4;
		if (d <= 1) {
			if (bridge) {
				this.bridge(x, z, d, index, ground);
			} else {
				this.fill(x, z, ground, bed, surface);
				this.set(new BlockPos(x, bed, z), this.scene.ballast().defaultBlockState());
			}
		} else if (!bridge && ground < bed - (d - 2)) {
			this.fill(x, z, ground, bed - (d - 2), surface);
		}
	}

	private void fill(int x, int z, int ground, int top, BlockState surface) {
		BlockState under = surface.is(Blocks.GRASS_BLOCK) || surface.is(Blocks.MYCELIUM) || surface.is(Blocks.PODZOL) ? Blocks.DIRT.defaultBlockState() : surface;
		for (int h = ground; h < top; h++) {
			this.set(new BlockPos(x, h, z), under);
		}
		this.set(new BlockPos(x, top, z), surface);
		BlockPos above = new BlockPos(x, top + 1, z);
		if (!this.level.getBlockState(above).isAir() && !isTree(this.level.getBlockState(above))) {
			this.set(above, Blocks.AIR.defaultBlockState());
		}
	}

	private void tunnel(int x, int z, int d) {
		BlockState lining = this.scene.stone().defaultBlockState();
		for (int h = -1; h <= 4; h++) {
			BlockPos pos = new BlockPos(x, this.y + h, z);
			boolean inside = d <= 1 && h >= 0 && h <= 3;
			this.set(pos, inside ? Blocks.AIR.defaultBlockState() : h == -1 && d <= 1 ? this.scene.ballast().defaultBlockState() : lining);
		}
	}

	private void bridge(int x, int z, int d, int index, int ground) {
		int bed = this.y - 1;
		if (this.scene.trestle()) {
			this.set(new BlockPos(x, bed, z), this.scene.wood().planks().defaultBlockState());
			boolean pier = index % 5 == 0;
			for (int h = bed - 1; h > ground; h--) {
				if (pier && d == 1) {
					this.set(new BlockPos(x, h, z), this.scene.wood().log().defaultBlockState());
				} else if (pier && (bed - h) % 4 == 1 || h == bed - 1 && d == 1) {
					this.set(new BlockPos(x, h, z), this.scene.wood().planks().defaultBlockState());
				}
			}
			return;
		}
		int[] depth = {99, 99, 5, 3, 2, 2, 2, 3, 5};
		int k = depth[index % depth.length];
		for (int h = bed; h > ground && bed - h < k; h--) {
			this.set(new BlockPos(x, h, z), this.scene.stone().defaultBlockState());
		}
	}

	/** Position beside the main straight: {@code along} rails from its start, {@code out} blocks inside the loop, {@code up} above the rail. */
	BlockPos beside(int along, int out, int up) {
		return this.rails.get(along).relative(Direction.NORTH, out).above(up);
	}

	private void base(int along, int out, BlockState floor) {
		BlockPos pos = this.beside(along, out, 0);
		int top = Math.max(this.level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()), this.y + 8);
		for (int h = top; h >= this.y; h--) {
			this.clear(new BlockPos(pos.getX(), h, pos.getZ()));
		}
		int ground = this.ground(pos.getX(), pos.getZ());
		for (int h = this.y - 2; h > ground && (!this.scene.sea() || (along % 6 == 0 && out % 5 == 2) || h > this.y - 3); h--) {
			this.set(new BlockPos(pos.getX(), h, pos.getZ()), this.scene.stone().defaultBlockState());
		}
		this.set(pos.below(), floor);
	}

	private void station() {
		int from = 24;
		int to = 44;
		Scene.Wood wood = this.scene.wood();
		for (int along = from; along <= to; along++) {
			for (int out = 2; out <= 11; out++) {
				boolean platform = out <= 4;
				boolean building = along >= 30 && along <= 38 && out >= 5 && out <= 10;
				if (platform || along >= from + 4 && along <= to - 4) {
					this.base(along, out, building ? wood.planks().defaultBlockState() : this.scene.stone().defaultBlockState());
					if (platform) {
						this.set(this.beside(along, out, 0), (out == 2 ? Blocks.SMOOTH_STONE_SLAB : wood.slab()).defaultBlockState());
					}
				}
			}
		}
		this.building(30, 5, 9, 6);
		for (int along : new int[] {from, from + 4, to - 4, to}) {
			this.set(this.beside(along, 4, 0), wood.planks().defaultBlockState());
			this.set(this.beside(along, 4, 1), wood.fence().defaultBlockState());
			this.set(this.beside(along, 4, 2), wood.fence().defaultBlockState());
			this.set(this.beside(along, 4, 3), Blocks.LANTERN.defaultBlockState());
		}
		this.board = this.beside(27, 3, 0);
		BlockState sign = NarrowGauge.STATION.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH);
		this.set(this.board, sign.setValue(StationBlock.HALF, DoubleBlockHalf.LOWER));
		this.set(this.board.above(), sign.setValue(StationBlock.HALF, DoubleBlockHalf.UPPER));
		if (this.level.getBlockEntity(this.board) instanceof StationBlockEntity station) {
			station.rename(this.scene.station());
		}
	}

	/** A small gabled station house with its door to the platform. */
	private void building(int start, int out0, int length, int width) {
		Scene.Wood wood = this.scene.wood();
		for (int a = 0; a < length; a++) {
			for (int o = 0; o < width; o++) {
				boolean endA = a == 0 || a == length - 1;
				boolean endO = o == 0 || o == width - 1;
				for (int h = 0; h < 4; h++) {
					BlockState state = null;
					if (endA && endO) {
						state = wood.log().defaultBlockState();
					} else if (endA || endO) {
						boolean window = h == 1 && (endO ? a % 2 == 0 && a != length / 2 : o == 2 || o == 3);
						boolean door = o == 0 && a == length / 2 && h < 2;
						state = door ? null : window ? Blocks.GLASS.defaultBlockState() : h == 0 ? this.scene.stone().defaultBlockState() : wood.planks().defaultBlockState();
					}
					if (state != null) {
						this.set(this.beside(start + a, out0 + o, h), state);
					}
				}
			}
			for (int o = -1; o <= width; o++) {
				int rise = Math.min(o + 1, width - o);
				BlockPos pos = this.beside(start + a, out0 + o, 3 + rise);
				Direction facing = o + 1 <= width - o ? Direction.NORTH : Direction.SOUTH;
				this.set(pos, wood.roof().defaultBlockState().setValue(StairBlock.FACING, facing));
				if (a == 0 || a == length - 1) {
					for (int h = 4; h < 3 + rise; h++) {
						this.set(this.beside(start + a, out0 + o, h), wood.planks().defaultBlockState());
					}
				}
			}
		}
		this.set(this.beside(start + length / 2, out0 + 2, 3), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
		this.set(this.beside(start + length / 2, out0 + 2, 4), wood.planks().defaultBlockState());
		for (int a : new int[] {1, length - 2}) {
			this.set(this.beside(start + a, out0 - 1, 0), Blocks.HAY_BLOCK.defaultBlockState());
		}
	}

	/** Lets trains take turns: one goes the long way round, the next takes the shortcut. */
	private void split() {
		for (BlockPos pos : this.shortcut) {
			this.set(pos, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.EAST_WEST));
		}
		BlockState points = NarrowGauge.POINTS.defaultBlockState();
		this.set(this.rails.get(JOIN), points.setValue(PointsBlock.FACING, Direction.EAST));
		this.set(this.rails.get(SPLIT), points.setValue(PointsBlock.FACING, Direction.WEST).setValue(PointsBlock.TURNS, PointsBlock.Turns.WAITING));
		// Before the station, after it, before the split, on the long way after the split and before the join, and past the join.
		for (int index : new int[] {6, 50, 78, SPLIT - 5, SPLIT + 9, JOIN - 6, JOIN + 16}) {
			this.signal(index);
		}
		this.signal(this.shortcut.get(8), Direction.WEST);
		this.signal(this.shortcut.get(this.shortcut.size() - 5), Direction.WEST);
		BlockPos sign = this.rails.get(SPLIT).offset(-3, 0, 2);
		if (this.level.getBlockState(sign.below()).isAir()) {
			this.set(sign.below(), this.scene.wood().planks().defaultBlockState());
		}
		this.set(sign, Blocks.OAK_SIGN.defaultBlockState());
		this.level.getServer().getCommands().performPrefixedCommand(this.level.getServer().createCommandSourceStack().withSuppressedOutput(),
			"data merge block %d %d %d {front_text:{messages:[\"\",\"Trains take\",\"turns here!\",\"\"]},back_text:{messages:[\"\",\"Trains take\",\"turns here!\",\"\"]}}".formatted(sign.getX(), sign.getY(), sign.getZ()));
	}

	/** Where the line splits. */
	BlockPos splitAt() {
		return this.rails.get(SPLIT);
	}

	/** One rail of the shortcut and one of the long way, to see which way a train went. */
	List<BlockPos> ways() {
		return List.of(this.shortcut.get(this.shortcut.size() / 2), this.rails.get((SPLIT + JOIN) / 2));
	}

	private void signal(int index) {
		Direction heading = this.headings.get(index);
		if (this.headings.get(index - 1) != heading || this.headings.get(index + 1) != heading) {
			return;
		}
		this.signal(this.rails.get(index), heading);
	}

	private void signal(BlockPos rail, Direction heading) {
		BlockPos pos = rail.relative(heading.getClockWise());
		this.set(pos, NarrowGauge.SIGNAL.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, heading.getOpposite()));
	}

	/** Open ground near the main straight, away from the track. */
	BlockPos meadow() {
		for (int attempt = 0; attempt < 60; attempt++) {
			BlockPos rail = this.rails.get(this.random.nextInt(W));
			int x = rail.getX() + this.random.nextInt(5);
			int z = rail.getZ() + 3 + this.random.nextInt(7);
			int ground = this.ground(x, z);
			BlockPos pos = new BlockPos(x, ground + 1, z);
			if (Math.abs(ground - this.y) < 5 && this.level.getFluidState(pos).isEmpty() && this.level.getBlockState(pos.above()).isAir()) {
				return pos;
			}
		}
		return null;
	}

	int bounds() {
		return Arrays.stream(CORNERS).mapToInt(c -> c[0]).max().orElse(0);
	}
}
