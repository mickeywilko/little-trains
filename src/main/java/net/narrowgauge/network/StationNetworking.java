package net.narrowgauge.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.entity.Locomotive;
import org.jspecify.annotations.Nullable;

/** Messages behind the station board screen. */
public final class StationNetworking {
	private static final double REACH_SQUARED = 100.0;

	/** Server to client: show the screen for this station. */
	public record Open(BlockPos pos, String name, boolean trainHere, boolean inService) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(NarrowGauge.id("open_station"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Open::pos,
			ByteBufCodecs.STRING_UTF8, Open::name,
			ByteBufCodecs.BOOL, Open::trainHere,
			ByteBufCodecs.BOOL, Open::inService,
			Open::new
		);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Client to server: rename the station, and optionally start or stop the train standing there. */
	public record Update(BlockPos pos, String name, boolean toggleService) implements CustomPacketPayload {
		public static final Type<Update> TYPE = new Type<>(NarrowGauge.id("update_station"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Update> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Update::pos,
			ByteBufCodecs.stringUtf8(StationBlockEntity.MAX_NAME_LENGTH), Update::name,
			ByteBufCodecs.BOOL, Update::toggleService,
			Update::new
		);

		@Override
		public Type<Update> type() {
			return TYPE;
		}
	}

	private StationNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Update.TYPE, Update.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Update.TYPE, (update, context) -> handle(context.player(), update));
	}

	public static void open(ServerPlayer player, BlockPos pos) {
		if (player.level().getBlockEntity(pos) instanceof StationBlockEntity station && ServerPlayNetworking.canSend(player, Open.TYPE)) {
			Locomotive train = trainAt(player.level(), pos);
			ServerPlayNetworking.send(player, new Open(pos, station.name(), train != null, train != null && train.inService()));
		}
	}

	private static void handle(ServerPlayer player, Update update) {
		ServerLevel level = player.level();
		if (!level.isLoaded(update.pos())
			|| player.distanceToSqr(Vec3.atCenterOf(update.pos())) > REACH_SQUARED
			|| !player.mayBuild()
			|| !(level.getBlockEntity(update.pos()) instanceof StationBlockEntity station)) {
			return;
		}
		if (!station.name().equals(update.name())) {
			station.rename(update.name());
		}
		if (update.toggleService()) {
			Locomotive train = trainAt(level, update.pos());
			if (train == null) {
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.no_train"));
			} else if (train.inService()) {
				train.endService();
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.service_stopped"));
			} else {
				train.startService(update.pos());
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.service_started"));
			}
		}
	}

	public static @Nullable Locomotive trainAt(ServerLevel level, BlockPos station) {
		for (Locomotive locomotive : level.getEntities(EntityTypeTest.forClass(Locomotive.class), l -> !l.isRemoved())) {
			if (locomotive.isAt(station)) {
				return locomotive;
			}
		}
		return null;
	}
}
