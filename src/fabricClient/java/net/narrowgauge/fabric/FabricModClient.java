package net.narrowgauge.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.client.NarrowGaugeClient;
import net.narrowgauge.client.StationRenderer;
import net.narrowgauge.network.StationNetworking;

public class FabricModClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		NarrowGaugeClient.start(ClientPlayNetworking::send);
		NarrowGaugeClient.registerShapes((layer, mesh) -> ModelLayerRegistry.registerModelLayer(layer, mesh::get));
		NarrowGaugeClient.registerVehicles(EntityRendererRegistry::register);
		BlockEntityRendererRegistry.register(NarrowGauge.STATION_ENTITY, StationRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(StationNetworking.Open.TYPE, (open, context) -> NarrowGaugeClient.open(open));
	}
}
