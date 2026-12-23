package net.narrowgauge.fabric;

import java.util.function.Supplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.narrowgauge.NarrowGauge;
import net.narrowgauge.Platform;
import net.narrowgauge.network.StationNetworking;

public class FabricMod implements ModInitializer, Platform {
	@Override
	public void onInitialize() {
		NarrowGauge.start(this);
		NarrowGauge.register(FabricMod::add);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !NarrowGauge.isSafe(entity, source));
		PayloadTypeRegistry.clientboundPlay().register(StationNetworking.Open.TYPE, StationNetworking.Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(StationNetworking.Update.TYPE, StationNetworking.Update.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(StationNetworking.Update.TYPE, (update, context) -> StationNetworking.handle(context.player(), update));
	}

	@SuppressWarnings("unchecked")
	private static <T> void add(ResourceKey<? extends Registry<T>> registry, Identifier id, Supplier<T> value) {
		Registry.register((Registry<T>) BuiltInRegistries.REGISTRY.getValue(registry.identifier()), id, value.get());
	}

	@Override
	public <T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> factory, Block block) {
		return FabricBlockEntityTypeBuilder.create(factory::create, block).build();
	}

	@Override
	public CreativeModeTab.Builder creativeTab() {
		return FabricCreativeModeTab.builder();
	}

	@Override
	public void send(ServerPlayer player, CustomPacketPayload message) {
		if (ServerPlayNetworking.canSend(player, message.type())) {
			ServerPlayNetworking.send(player, message);
		}
	}
}
