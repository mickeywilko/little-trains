package net.narrowgauge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.function.Function;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.narrowgauge.entity.Carriage;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.entity.Wagon;

public class RailVehicleRenderer extends EntityRenderer<RailVehicle, RailVehicleRenderState> {
	private static final BlockDisplayContext LOAD = BlockDisplayContext.create();
	private static final float WAGON_FLOOR = 8.6F / 16.0F;
	/** Just small enough to sit between the wagon's sides. */
	private static final float LOAD_SIZE = 0.94F;

	private final BlockModelResolver blocks;
	private final RailVehicleModel model;
	private final Function<RailVehicle, Identifier> texture;
	/** Drawn over the model at full brightness, so lamps shine in the dark. */
	private final RenderType lamps;

	public RailVehicleRenderer(EntityRendererProvider.Context context, RailVehicleModel model, Function<RailVehicle, Identifier> texture, Identifier lamps) {
		super(context);
		this.blocks = context.getBlockModelResolver();
		this.model = model;
		this.texture = texture;
		this.lamps = RenderTypes.eyes(lamps);
		this.shadowRadius = 0.8F;
	}

	@Override
	public RailVehicleRenderState createRenderState() {
		return new RailVehicleRenderState();
	}

	@Override
	public void extractRenderState(RailVehicle vehicle, RailVehicleRenderState state, float partialTicks) {
		super.extractRenderState(vehicle, state, partialTicks);
		state.yRot = Mth.rotLerp(partialTicks, vehicle.yRotO, vehicle.getYRot());
		state.xRot = vehicle.getXRot(partialTicks);
		state.rolled = vehicle.rolled(partialTicks);
		state.texture = this.texture.apply(vehicle);
		state.coupled = vehicle instanceof Carriage carriage && carriage.isCoupled();
		state.hurtTime = vehicle.getHurtTime() - partialTicks;
		state.damage = Math.max(vehicle.getDamage() - partialTicks, 0.0F);
		state.hurtDir = vehicle.getHurtDir();
		BlockState load = vehicle instanceof Wagon wagon ? wagon.loadState() : null;
		if (load == null) {
			state.load.clear();
		} else {
			this.blocks.update(state.load, load, LOAD);
			state.loadTurn = ((Wagon) vehicle).loadTurn();
		}
	}

	@Override
	public void submit(RailVehicleRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, 180.0F - state.yRot);
		poseStack.rotateDegrees(Axis.XP, -state.xRot);
		if (state.hurtTime > 0.0F) {
			poseStack.rotateDegrees(Axis.ZP, Mth.sin(state.hurtTime) * state.hurtTime * state.damage / 40.0F * state.hurtDir);
		}
		if (!state.load.isEmpty()) {
			poseStack.pushPose();
			poseStack.translate(0.0F, WAGON_FLOOR, 0.0F);
			poseStack.rotateDegrees(Axis.YP, -90.0F * state.loadTurn);
			poseStack.scale(LOAD_SIZE, LOAD_SIZE, LOAD_SIZE);
			poseStack.translate(-0.5F, 0.0F, -0.5F);
			state.load.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
			poseStack.popPose();
		}
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, EntityModel.MODEL_Y_OFFSET, 0.0F);
		collector.submitModel(this.model, state, poseStack, state.texture, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		collector.order(1).submitModel(this.model, state, poseStack, this.lamps, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}

	@Override
	protected AABB getBoundingBoxForCulling(RailVehicle vehicle, float partialTicks) {
		return super.getBoundingBoxForCulling(vehicle, partialTicks).inflate(1.0);
	}
}
