package net.narrowgauge;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** The few things that Fabric, Forge and NeoForge each do in their own way. */
public interface Platform {
	<T extends BlockEntity> BlockEntityType<T> blockEntity(BlockEntityType.BlockEntitySupplier<T> factory, Block block);

	CreativeModeTab.Builder creativeTab();

	/** Sends a message to a player, or does nothing if their game does not have this mod. */
	void send(ServerPlayer player, CustomPacketPayload message);
}
