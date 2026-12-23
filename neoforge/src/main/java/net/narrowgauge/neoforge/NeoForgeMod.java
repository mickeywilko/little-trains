package net.narrowgauge.neoforge;

import java.util.Set;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.Platform;
import net.narrowgauge.network.StationNetworking;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(NarrowGauge.MOD_ID)
public final class NeoForgeMod implements Platform {
	public NeoForgeMod(IEventBus bus) {
		NarrowGauge.start(this);
		bus.addListener(RegisterEvent.class, event -> NarrowGauge.register(event::register));
		bus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("1")
			.playToClient(StationNetworking.Open.TYPE, StationNetworking.Open.CODEC)
			.playToServer(StationNetworking.Update.TYPE, StationNetworking.Update.CODEC,
				(update, context) -> StationNetworking.handle((ServerPlayer) context.player(), update)));
		NeoForge.EVENT_BUS.addListener(LivingIncomingDamageEvent.class, event -> {
			if (NarrowGauge.isSafe(event.getEntity(), event.getSource())) {
				event.setCanceled(true);
			}
		});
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
		if (player.connection.hasChannel(message)) {
			PacketDistributor.sendToPlayer(player, message);
		}
	}
}
