package net.narrowgauge.entity;

import java.util.Locale;

/** Paint for coaches and wagons. Each needs textures of the same name from tools/make_assets.py. */
public enum CarriageColour {
	MAROON, SCARLET, ORANGE, MUSTARD, GREEN, TEAL, SKY, NAVY, PURPLE, PINK;

	private static final CarriageColour[] ALL = values();

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	static CarriageColour byIndex(int index) {
		return ALL[Math.floorMod(index, ALL.length)];
	}

	static CarriageColour byId(String id, CarriageColour fallback) {
		for (CarriageColour colour : ALL) {
			if (colour.id().equals(id)) {
				return colour;
			}
		}
		return fallback;
	}
}
