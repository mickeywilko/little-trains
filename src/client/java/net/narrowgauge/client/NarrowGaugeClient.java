package net.narrowgauge.client;

import java.util.Arrays;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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

/** How everything looks. Each mod loader has a small class of its own that starts this. */
public final class NarrowGaugeClient {
	private static Consumer<CustomPacketPayload> server;

	private NarrowGaugeClient() {
	}

	/** Starts the client, given a way to send messages to the server. */
	public static void start(Consumer<CustomPacketPayload> toServer) {
		server = toServer;
	}

	static void sendToServer(CustomPacketPayload message) {
		server.accept(message);
	}

	public static void open(StationNetworking.Open station) {
		Minecraft.getInstance().gui.setScreen(new StationScreen(station));
	}

	public static void registerShapes(BiConsumer<ModelLayerLocation, Supplier<LayerDefinition>> to) {
		to.accept(layer("locomotive"), LocomotiveMesh::create);
		to.accept(layer("coach"), CoachMesh::create);
		to.accept(layer("wagon"), WagonMesh::create);
	}

	public static void registerVehicles(BiConsumer<EntityType<? extends RailVehicle>, EntityRendererProvider<RailVehicle>> to) {
		Identifier[] engines = Arrays.stream(LocomotiveColour.values()).map(colour -> texture("locomotive_" + colour.id())).toArray(Identifier[]::new);
		to.accept(NarrowGauge.LOCOMOTIVE, renderer("locomotive", engine -> engines[((Locomotive) engine).colour().ordinal()]));
		to.accept(NarrowGauge.COACH, carriage("coach"));
		to.accept(NarrowGauge.WAGON, carriage("wagon"));
	}

	private static EntityRendererProvider<RailVehicle> carriage(String name) {
		Identifier[] painted = Arrays.stream(CarriageColour.values()).map(colour -> texture(name + "_" + colour.id())).toArray(Identifier[]::new);
		return renderer(name, carriage -> painted[((Carriage) carriage).colour().ordinal()]);
	}

	private static EntityRendererProvider<RailVehicle> renderer(String name, Function<RailVehicle, Identifier> texture) {
		Identifier lamps = texture(name + "_lamps");
		return context -> new RailVehicleRenderer(context, new RailVehicleModel(context.bakeLayer(layer(name))), texture, lamps);
	}

	private static ModelLayerLocation layer(String name) {
		return new ModelLayerLocation(NarrowGauge.id(name), "main");
	}

	private static Identifier texture(String name) {
		return NarrowGauge.id("textures/entity/" + name + ".png");
	}
}
