package net.narrowgauge.client;

import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;

public class RailVehicleRenderState extends EntityRenderState {
	public float yRot;
	public float xRot;
	/** Distance the wheels have rolled, in blocks. */
	public float rolled;
	public Identifier texture;
	public boolean coupled;
	public float hurtTime;
	public float damage;
	public int hurtDir;
	/** The block on display in a wagon; empty if there is none. */
	public final BlockModelRenderState load = new BlockModelRenderState();
	public int loadTurn;
}
