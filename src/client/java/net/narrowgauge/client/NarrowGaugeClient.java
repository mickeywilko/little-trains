package net.narrowgauge.client;

import java.util.Arrays;
import java.util.function.Function;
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
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.LocomotiveColour;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.network.StationNetworking;

public class NarrowGaugeClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Identifier[] engines = Arrays.stream(LocomotiveColour.values()).map(colour -> texture("locomotive_" + colour.id())).toArray(Identifier[]::new);
		register("locomotive", NarrowGauge.LOCOMOTIVE, LocomotiveMesh::create, engine -> engines[((Locomotive) engine).colour().ordinal()]);
		registerCarriage("coach", NarrowGauge.COACH, CoachMesh::create);
		registerCarriage("wagon", NarrowGauge.WAGON, WagonMesh::create);
		BlockEntityRendererRegistry.register(NarrowGauge.STATION_ENTITY, StationRenderer::new);
		ClientPlayNetworking.registerGlobalReceiver(StationNetworking.Open.TYPE, (open, context) -> context.client().gui.setScreen(new StationScreen(open)));
	}

	private static void registerCarriage(String name, EntityType<? extends RailVehicle> type, Supplier<LayerDefinition> mesh) {
		Identifier[] painted = Arrays.stream(CarriageColour.values()).map(colour -> texture(name + "_" + colour.id())).toArray(Identifier[]::new);
		register(name, type, mesh, carriage -> painted[((Carriage) carriage).colour().ordinal()]);
	}

	private static void register(String name, EntityType<? extends RailVehicle> type, Supplier<LayerDefinition> mesh, Function<RailVehicle, Identifier> texture) {
		ModelLayerLocation layer = new ModelLayerLocation(NarrowGauge.id(name), "main");
		ModelLayerRegistry.registerModelLayer(layer, mesh::get);
		Identifier lamps = texture(name + "_lamps");
		EntityRendererRegistry.register(type, context -> new RailVehicleRenderer(context, new RailVehicleModel(context.bakeLayer(layer)), texture, lamps));
	}

	private static Identifier texture(String name) {
		return NarrowGauge.id("textures/entity/" + name + ".png");
	}
}
