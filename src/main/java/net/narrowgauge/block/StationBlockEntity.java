package net.narrowgauge.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.narrowgauge.NarrowGauge;

/** Remembers the station's name. */
public class StationBlockEntity extends BlockEntity {
	public static final int MAX_NAME_LENGTH = 32;
	private static final String DEFAULT_NAME = "Station";

	private String name = DEFAULT_NAME;

	public StationBlockEntity(BlockPos pos, BlockState state) {
		super(NarrowGauge.STATION_ENTITY, pos, state);
	}

	public String name() {
		return this.name;
	}

	public void rename(String name) {
		String trimmed = name.strip();
		this.name = trimmed.isEmpty() ? DEFAULT_NAME : trimmed.substring(0, Math.min(trimmed.length(), MAX_NAME_LENGTH));
		this.setChanged();
		if (this.level != null) {
			this.level.sendBlockUpdated(this.getBlockPos(), this.getBlockState(), this.getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putString("name", this.name);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.name = input.getStringOr("name", DEFAULT_NAME);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return this.saveCustomOnly(registries);
	}
}
