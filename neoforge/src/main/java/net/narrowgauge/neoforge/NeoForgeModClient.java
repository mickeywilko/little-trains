package net.narrowgauge.neoforge;

import net.narrowgauge.NarrowGauge;
import net.narrowgauge.client.NarrowGaugeClient;
import net.narrowgauge.client.StationRenderer;
import net.narrowgauge.network.StationNetworking;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

@Mod(value = NarrowGauge.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeModClient {
	public NeoForgeModClient(IEventBus bus) {
		NarrowGaugeClient.start(message -> ClientPacketDistributor.sendToServer(message));
		bus.addListener(EntityRenderersEvent.RegisterLayerDefinitions.class, event -> NarrowGaugeClient.registerShapes(event::registerLayerDefinition));
		bus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> {
			NarrowGaugeClient.registerVehicles(event::registerEntityRenderer);
			event.registerBlockEntityRenderer(NarrowGauge.STATION_ENTITY, StationRenderer::new);
		});
		bus.addListener(RegisterClientPayloadHandlersEvent.class, event ->
			event.register(StationNetworking.Open.TYPE, (open, context) -> NarrowGaugeClient.open(open)));
	}
}
