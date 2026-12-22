package net.narrowgauge.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;

/** Shared by all rolling stock: spins parts named {@code wheel_N}, swings {@code rods}, and shows {@code load} and {@code coupling} when needed. */
public class RailVehicleModel extends EntityModel<RailVehicleRenderState> {
	private static final float CRANK_RADIUS = 1.5F;

	private final List<ModelPart> wheels = new ArrayList<>();
	private final @Nullable ModelPart rods;
	private final @Nullable ModelPart coupling;

	public RailVehicleModel(ModelPart root) {
		super(root);
		for (int i = 0; root.hasChild("wheel_" + i); i++) {
			this.wheels.add(root.getChild("wheel_" + i));
		}
		this.rods = root.hasChild("rods") ? root.getChild("rods") : null;
		this.coupling = root.hasChild("coupling") ? root.getChild("coupling") : null;
	}

	@Override
	public void setupAnim(RailVehicleRenderState state) {
		super.setupAnim(state);
		for (ModelPart wheel : this.wheels) {
			float radius = 24.0F - wheel.y;
			wheel.xRot = state.rolled * 16.0F / radius;
		}
		if (this.coupling != null) {
			this.coupling.visible = state.coupled;
		}
		if (this.rods != null) {
			float angle = state.rolled * 16.0F / (24.0F - this.rods.y);
			this.rods.y -= CRANK_RADIUS * (float) Math.sin(-angle);
			this.rods.z -= CRANK_RADIUS * (float) Math.cos(angle);
		}
	}
}
