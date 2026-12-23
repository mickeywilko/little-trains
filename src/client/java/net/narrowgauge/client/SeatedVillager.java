package net.narrowgauge.client;

/** Villagers have no sitting pose of their own, so those in a coach are given one. Every villager's render state has this flag. */
public interface SeatedVillager {
	boolean narrowgauge$isSeated();

	void narrowgauge$setSeated(boolean seated);
}
