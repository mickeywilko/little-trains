package net.narrowgauge.client.mixin;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.narrowgauge.client.SeatedVillager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VillagerModel.class)
abstract class VillagerModelMixin extends EntityModel<VillagerRenderState> {
	@Shadow
	@Final
	private ModelPart rightLeg;
	@Shadow
	@Final
	private ModelPart leftLeg;

	private VillagerModelMixin(ModelPart root) {
		super(root);
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/VillagerRenderState;)V", at = @At("TAIL"))
	private void narrowgauge$sit(VillagerRenderState state, CallbackInfo info) {
		if (!Boolean.TRUE.equals(state.getData(SeatedVillager.KEY))) {
			return;
		}
		this.rightLeg.xRot = -1.45F;
		this.leftLeg.xRot = -1.45F;
		// The robe reaches the knees; tuck it up so that it does not hang through the seat.
		ModelPart body = this.root().hasChild("body") ? this.root().getChild("body") : null;
		if (body != null && body.hasChild("jacket")) {
			body.getChild("jacket").yScale = 0.65F;
		}
	}
}
