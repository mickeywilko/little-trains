package net.narrowgauge.client.mixin;

import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.narrowgauge.client.SeatedVillager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(VillagerRenderState.class)
abstract class VillagerRenderStateMixin implements SeatedVillager {
	@Unique
	private boolean narrowgauge$seated;

	@Override
	public boolean narrowgauge$isSeated() {
		return this.narrowgauge$seated;
	}

	@Override
	public void narrowgauge$setSeated(boolean seated) {
		this.narrowgauge$seated = seated;
	}
}
