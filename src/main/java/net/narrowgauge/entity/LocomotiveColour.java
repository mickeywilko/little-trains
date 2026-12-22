package net.narrowgauge.entity;

import java.util.Locale;

/** Paint for engines. Each needs a texture of the same name from tools/make_assets.py. */
public enum LocomotiveColour {
	GREEN, CRIMSON, BLUE, BLACK;

	private static final LocomotiveColour[] ALL = values();

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	static LocomotiveColour byIndex(int index) {
		return ALL[Math.floorMod(index, ALL.length)];
	}

	static LocomotiveColour byId(String id, LocomotiveColour fallback) {
		for (LocomotiveColour colour : ALL) {
			if (colour.id().equals(id)) {
				return colour;
			}
		}
		return fallback;
	}
}
