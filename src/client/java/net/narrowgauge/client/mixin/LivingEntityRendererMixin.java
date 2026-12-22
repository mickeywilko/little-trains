package net.narrowgauge.client.mixin;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.narrowgauge.client.SeatedVillager;
import net.narrowgauge.entity.Coach;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
	private void narrowgauge$noteSeat(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo info) {
		if (state instanceof VillagerRenderState) {
			state.setData(SeatedVillager.KEY, entity.getVehicle() instanceof Coach);
		}
	}
}
