package net.narrowgauge.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.narrowgauge.track.Lineside;
import org.jspecify.annotations.Nullable;

/** Semaphore signal. {@code FACING} is the side drivers see, so it applies to trains heading the opposite way. */
public class SignalBlock extends HorizontalDirectionalBlock {
	public static final BooleanProperty CLEAR = BooleanProperty.create("clear");
	private static final int UPDATE_TICKS = 8;
	private static final VoxelShape SHAPE = Block.box(5.0, 0.0, 5.0, 11.0, 32.0, 11.0);
	private static final VoxelShape COLLISION = Block.box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0);

	public SignalBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH).setValue(CLEAR, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, CLEAR);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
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
		boolean clear = Lineside.isClear(level, pos, state, null);
		if (clear != state.getValue(CLEAR)) {
			level.setBlock(pos, state.setValue(CLEAR, clear), Block.UPDATE_CLIENTS);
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
