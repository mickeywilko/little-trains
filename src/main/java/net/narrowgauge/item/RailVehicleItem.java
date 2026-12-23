package net.narrowgauge.item;

import java.util.function.Supplier;
import java.util.Comparator;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.track.Track;
import org.jspecify.annotations.Nullable;

/** Places a locomotive on a rail, or couples a carriage to a train or carriage close by. */
public class RailVehicleItem extends Item {
	/** How many rails away from a train or carriage a new one may be placed; it then moves up and couples. */
	private static final int COUPLING_REACH = 5;

	private final Supplier<? extends EntityType<? extends RailVehicle>> type;

	public RailVehicleItem(Supplier<? extends EntityType<? extends RailVehicle>> type, Item.Properties properties) {
		super(properties);
		this.type = type;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		if (Track.shapeAt(level, pos) == null) {
			return InteractionResult.PASS;
		}
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		RailVehicle vehicle = this.create(level, context.getItemInHand());
		if (vehicle instanceof Carriage carriage) {
			RailVehicle neighbour = nearestOnTrack(level, pos);
			if (neighbour == null) {
				refuse(context.getPlayer(), "message.narrowgauge.too_far");
				return InteractionResult.FAIL;
			}
			return add(server, neighbour, carriage, Vec3.atBottomCenterOf(pos), context.getPlayer(), context.getItemInHand());
		}
		if (vehicle == null
			|| !level.getEntitiesOfClass(RailVehicle.class, new AABB(pos).deflate(0.1)).isEmpty()
			|| vehicle.placeOn(pos, context.getHorizontalDirection()) == null) {
			return InteractionResult.FAIL;
		}
		server.addFreshEntity(vehicle);
		server.gameEvent(context.getPlayer(), GameEvent.ENTITY_PLACE, pos);
		context.getItemInHand().consume(1, context.getPlayer());
		if (vehicle instanceof Locomotive locomotive) {
			locomotive.coupleLooseCarriages();
		}
		return InteractionResult.SUCCESS;
	}

	/** The closest vehicle on the same line as the rail at {@code pos}, or null if none is near enough to couple to. */
	private static @Nullable RailVehicle nearestOnTrack(Level level, BlockPos pos) {
		Set<BlockPos> rails = Track.within(level, pos, COUPLING_REACH);
		Vec3 centre = Vec3.atBottomCenterOf(pos);
		return level.getEntitiesOfClass(RailVehicle.class, new AABB(pos).inflate(COUPLING_REACH + 2.0))
			.stream()
			.filter(vehicle -> vehicle.standsOnAny(rails))
			.min(Comparator.comparingDouble(vehicle -> vehicle.distanceToSqr(centre)))
			.orElse(null);
	}

	/** Couples a new carriage to the train {@code neighbour} belongs to, or to a loose neighbour on the side nearest {@code near}. */
	private static InteractionResult add(
		ServerLevel level, RailVehicle neighbour, Carriage carriage, Vec3 near, @Nullable Player player, ItemStack stack
	) {
		Locomotive locomotive = neighbour.locomotive();
		if (locomotive != null) {
			locomotive.coupleLooseCarriages();
			if (locomotive.carriageCount() >= Locomotive.MAX_CARRIAGES) {
				refuse(player, "message.narrowgauge.train_full");
				return InteractionResult.FAIL;
			}
			if (!locomotive.hasRoomBehind() || !locomotive.couple(carriage)) {
				refuse(player, "message.narrowgauge.no_room");
				return InteractionResult.FAIL;
			}
		} else if (!(neighbour instanceof Carriage loose) || !carriage.placeBeside(loose, near)) {
			refuse(player, "message.narrowgauge.no_room");
			return InteractionResult.FAIL;
		}
		carriage.setOldPosAndRot();
		level.addFreshEntity(carriage);
		level.gameEvent(player, GameEvent.ENTITY_PLACE, carriage.position());
		stack.consume(1, player);
		if (player != null) {
			player.sendOverlayMessage(locomotive == null
				? Component.translatable("message.narrowgauge.coupled_loose")
				: Component.translatable("message.narrowgauge.coupled", locomotive.carriageCount()));
		}
		return InteractionResult.SUCCESS;
	}

	private static void refuse(@Nullable Player player, String message) {
		if (player != null) {
			Component reason = Component.translatable(message);
			player.sendOverlayMessage(reason.copy().withStyle(ChatFormatting.RED));
			NarrowGauge.LOGGER.info("{} could not place a carriage near {}: {}",
				player.getName().getString(), player.blockPosition().toShortString(), message.substring(message.lastIndexOf('.') + 1));
		}
	}

	private @Nullable RailVehicle create(Level level, ItemStack stack) {
		RailVehicle vehicle = this.type.get().create(level, EntitySpawnReason.SPAWN_ITEM_USE);
		if (vehicle != null && stack.getCustomName() != null) {
			vehicle.setCustomName(stack.getCustomName());
		}
		return vehicle;
	}

	/** If the player is holding a carriage, couples it to the clicked train or carriage. Null if this doesn't apply. */
	public static @Nullable InteractionResult extendTrain(RailVehicle clicked, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!(stack.getItem() instanceof RailVehicleItem item) || player.isPassenger()) {
			return null;
		}
		if (!(clicked.level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		if (!(item.create(level, stack) instanceof Carriage carriage)) {
			return InteractionResult.PASS;
		}
		return add(level, clicked, carriage, player.position(), player, stack);
	}
}
