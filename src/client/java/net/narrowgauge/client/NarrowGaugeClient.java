package net.narrowgauge.client;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.client.model.CoachMesh;
import net.narrowgauge.client.model.LocomotiveMesh;
import net.narrowgauge.client.model.WagonMesh;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.CarriageColour;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.network.StationNetworking;

public class NarrowGaugeClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		register("locomotive", NarrowGauge.LOCOMOTIVE, LocomotiveMesh::create);
		register("coach", NarrowGauge.COACH, CoachMesh::create);
		register("wagon", NarrowGauge.WAGON, WagonMesh::create);
		BlockEntityRendererRegistry.register(NarrowGauge.STATION_ENTITY, StationRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(StationNetworking.Open.TYPE, (open, context) -> context.client().gui.setScreen(new StationScreen(open)));
	}

	private static void register(String name, EntityType<? extends RailVehicle> type, Supplier<LayerDefinition> mesh) {
		ModelLayerLocation layer = new ModelLayerLocation(NarrowGauge.id(name), "main");
		ModelLayerRegistry.registerModelLayer(layer, mesh::get);
		Identifier plain = texture(name);
		Map<CarriageColour, Identifier> painted = new EnumMap<>(CarriageColour.class);
		for (CarriageColour colour : CarriageColour.values()) {
			painted.put(colour, texture(name + "_" + colour.id()));
		}
		EntityRendererRegistry.register(type, context -> new RailVehicleRenderer(
			context,
			new RailVehicleModel(context.bakeLayer(layer)),
			vehicle -> vehicle instanceof Carriage carriage ? painted.get(carriage.colour()) : plain
		));
	}

	private static Identifier texture(String name) {
		return NarrowGauge.id("textures/entity/" + name + ".png");
	}
}
