package net.narrowgauge.client;

import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Villagers have no sitting pose of their own, so those in a coach are given one. */
public final class SeatedVillager {
	public static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "narrowgauge seated villager");

	private SeatedVillager() {
	}
}
