package net.narrowgauge.forge;

import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegisterEvent;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.Platform;
import net.narrowgauge.network.StationNetworking;

@Mod(NarrowGauge.MOD_ID)
public final class ForgeMod implements Platform {
	/** Shows the station screen. Only the client fills this in, as a server has no screens. */
	static Consumer<StationNetworking.Open> openStation = open -> {};

	static final Channel<CustomPacketPayload> CHANNEL = ChannelBuilder.named(NarrowGauge.id("main")).networkProtocolVersion(1).payloadChannel()
		.play()
			.clientbound().addMain(StationNetworking.Open.TYPE, StationNetworking.Open.CODEC, (open, context) -> openStation.accept(open))
			.serverbound().addMain(StationNetworking.Update.TYPE, StationNetworking.Update.CODEC, (update, context) -> StationNetworking.handle(context.getSender(), update))
		.build();

	public ForgeMod(FMLJavaModLoadingContext context) {
		NarrowGauge.start(this);
		RegisterEvent.getBus(context.getModBusGroup()).addListener(event -> NarrowGauge.register(event::register));
		LivingAttackEvent.BUS.addListener((LivingAttackEvent event) -> { return NarrowGauge.isSafe(event.getEntity(), event.getSource()); });
		if (FMLEnvironment.dist == Dist.CLIENT) {
			ForgeModClient.start();
		}
	}

	@Override
	public <T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> factory, Block block) {
		return new BlockEntityType<>(factory, Set.of(block));
	}

	@Override
	public CreativeModeTab.Builder creativeTab() {
		return CreativeModeTab.builder();
	}

	@Override
	public void send(ServerPlayer player, CustomPacketPayload message) {
		if (CHANNEL.isRemotePresent(player.connection.getConnection())) {
			CHANNEL.send(message, PacketDistributor.PLAYER.with(player));
		}
	}
}
