package net.narrowgauge.forge;

import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.network.PacketDistributor;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.client.NarrowGaugeClient;
import net.narrowgauge.client.StationRenderer;

final class ForgeModClient {
	private ForgeModClient() {
	}

	static void start() {
		NarrowGaugeClient.start(message -> ForgeMod.CHANNEL.send(message, PacketDistributor.SERVER.noArg()));
		ForgeMod.openStation = NarrowGaugeClient::open;
		EntityRenderersEvent.RegisterLayerDefinitions.BUS.addListener(event -> NarrowGaugeClient.registerShapes(event::registerLayerDefinition));
		EntityRenderersEvent.RegisterRenderers.BUS.addListener(event -> {
			NarrowGaugeClient.registerVehicles(event::registerEntityRenderer);
			event.registerBlockEntityRenderer(NarrowGauge.STATION_ENTITY, StationRenderer::new);
		});
	}
}
