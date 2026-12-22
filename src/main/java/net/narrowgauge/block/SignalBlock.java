package net.narrowgauge.block;

import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.narrowgauge.track.Lineside;
import net.narrowgauge.track.Track;
import org.jspecify.annotations.Nullable;

/** Semaphore signal. {@code FACING} is the side drivers see, so it applies to trains heading the opposite way. */
public class SignalBlock extends HorizontalDirectionalBlock {
	/** Where the arm points, as the driver sees it. Short is for a signal squeezed between two tracks. */
	public enum Arm implements StringRepresentable {
		LEFT, RIGHT, SHORT;

		@Override
		public String getSerializedName() {
			return this.name().toLowerCase(Locale.ROOT);
		}
	}

	public static final BooleanProperty CLEAR = BooleanProperty.create("clear");
	public static final EnumProperty<Arm> ARM = EnumProperty.create("arm", Arm.class);
	private static final int UPDATE_TICKS = 8;
	private static final VoxelShape SHAPE = Block.box(5.0, 0.0, 5.0, 11.0, 32.0, 11.0);
	private static final VoxelShape COLLISION = Block.box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0);

	public SignalBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CLEAR, false).setValue(ARM, Arm.LEFT));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, CLEAR, ARM);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Direction facing = context.getHorizontalDirection().getOpposite();
		return this.defaultBlockState().setValue(FACING, facing).setValue(ARM, arm(context.getLevel(), context.getClickedPos(), facing));
	}

	/** Points the arm away from any track right beside the signal, so it never touches a passing train. */
	private static Arm arm(Level level, BlockPos pos, Direction facing) {
		boolean left = isTrack(level, pos.relative(facing.getClockWise()));
		boolean right = isTrack(level, pos.relative(facing.getCounterClockWise()));
		return !left ? Arm.LEFT : right ? Arm.SHORT : Arm.RIGHT;
	}

	private static boolean isTrack(Level level, BlockPos pos) {
		return Track.shapeAt(level, pos) != null || Track.shapeAt(level, pos.below()) != null || Track.shapeAt(level, pos.above()) != null;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
		if (!level.isClientSide() && by instanceof Player player && Lineside.railFor(level, pos, state) == null) {
			player.sendOverlayMessage(Component.translatable("message.narrowgauge.signal_needs_track"));
		}
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (!oldState.is(this)) {
			level.scheduleTick(pos, this, 1);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockState right = state.setValue(CLEAR, Lineside.isClear(level, pos, state, null)).setValue(ARM, arm(level, pos, state.getValue(FACING)));
		if (right != state) {
			level.setBlock(pos, right, Block.UPDATE_CLIENTS);
		}
		level.scheduleTick(pos, this, UPDATE_TICKS);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return COLLISION;
	}
}
