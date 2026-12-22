package net.narrowgauge.gallery;

import java.util.List;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * One railway to build and photograph.
 *
 * @param trains each train's carriages from the front: P is a coach with people, C an empty coach, V a coach of villagers, W a wagon of animals, B a wagon with a block
 * @param riders who travels in the wagons, one entry per wagon in turn
 * @param run    whether the trains are photographed on the move rather than at the station
 */
record Scene(String id, ResourceKey<Biome> biome, String station, int time, String weather, boolean run, List<String> trains,
	List<List<EntityType<?>>> riders, List<EntityType<?>> trackside, Wood wood, Block ballast, Block stone, boolean trestle, boolean sea) {

	record Wood(Block planks, Block log, Block stairs, Block slab, Block fence, Block roof) {
	}

	/** Whether the line splits in two and joins up again, with trains taking turns. */
	boolean split() {
		return this.id.equals("split");
	}

	private static final Wood OAK = new Wood(Blocks.OAK_PLANKS, Blocks.OAK_LOG, Blocks.OAK_STAIRS, Blocks.OAK_SLAB, Blocks.OAK_FENCE, Blocks.DARK_OAK_STAIRS);
	private static final Wood SPRUCE = new Wood(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_LOG, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_SLAB, Blocks.SPRUCE_FENCE, Blocks.DARK_OAK_STAIRS);
	private static final Wood CHERRY = new Wood(Blocks.CHERRY_PLANKS, Blocks.CHERRY_LOG, Blocks.CHERRY_STAIRS, Blocks.CHERRY_SLAB, Blocks.CHERRY_FENCE, Blocks.SPRUCE_STAIRS);
	private static final Wood JUNGLE = new Wood(Blocks.JUNGLE_PLANKS, Blocks.JUNGLE_LOG, Blocks.JUNGLE_STAIRS, Blocks.JUNGLE_SLAB, Blocks.JUNGLE_FENCE, Blocks.MANGROVE_STAIRS);
	private static final Wood ACACIA = new Wood(Blocks.ACACIA_PLANKS, Blocks.ACACIA_LOG, Blocks.ACACIA_STAIRS, Blocks.ACACIA_SLAB, Blocks.ACACIA_FENCE, Blocks.BRICK_STAIRS);
	private static final Wood BIRCH = new Wood(Blocks.BIRCH_PLANKS, Blocks.BIRCH_LOG, Blocks.BIRCH_STAIRS, Blocks.BIRCH_SLAB, Blocks.BIRCH_FENCE, Blocks.BRICK_STAIRS);

	static final List<Scene> ALL = List.of(
		new Scene("cherry", Biomes.CHERRY_GROVE, "Blossom Halt", 1500, "clear", true, List.of("PCPCPCPCPC", "WW"),
			List.of(List.of(EntityTypes.SHEEP, EntityTypes.SHEEP), List.of(EntityTypes.PIG, EntityTypes.RABBIT, EntityTypes.RABBIT)),
			List.of(EntityTypes.SHEEP, EntityTypes.PIG), CHERRY, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("autumn", Biomes.DAPPLED_FOREST, "Maple Bend", 2000, "clear", true, List.of("CPPCPP", "WWW"),
			List.of(List.of(EntityTypes.FOX, EntityTypes.FOX, EntityTypes.RABBIT, EntityTypes.RABBIT), List.of(EntityTypes.PIG, EntityTypes.SHEEP), List.of(EntityTypes.COW, EntityTypes.VILLAGER)),
			List.of(EntityTypes.FOX, EntityTypes.PIG), SPRUCE, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("snow", Biomes.SNOWY_TAIGA, "Snowdrop Junction", 1000, "clear", true, List.of("PPWWPW", "WC"),
			List.of(List.of(EntityTypes.FOX, EntityTypes.FOX, EntityTypes.WOLF), List.of(EntityTypes.SHEEP, EntityTypes.SHEEP), List.of(EntityTypes.VILLAGER, EntityTypes.VILLAGER, EntityTypes.CHICKEN)),
			List.of(EntityTypes.FOX, EntityTypes.RABBIT), SPRUCE, Blocks.GRAVEL, Blocks.STONE_BRICKS, true, false),
		new Scene("desert", Biomes.DESERT, "Sandy Bottom", 11200, "clear", true, List.of("PW", "WWWW"),
			List.of(List.of(EntityTypes.VILLAGER, EntityTypes.VILLAGER, EntityTypes.CHICKEN, EntityTypes.CHICKEN), List.of(EntityTypes.LLAMA, EntityTypes.VILLAGER), List.of(EntityTypes.DONKEY)),
			List.of(EntityTypes.CAMEL, EntityTypes.RABBIT), ACACIA, Blocks.GRAVEL, Blocks.CUT_SANDSTONE, false, false),
		new Scene("jungle", Biomes.JUNGLE, "Parrot Creek", 3000, "clear", true, List.of("WWPPW", "PP"),
			List.of(List.of(EntityTypes.PANDA), List.of(EntityTypes.PARROT, EntityTypes.OCELOT, EntityTypes.PARROT, EntityTypes.PARROT), List.of(EntityTypes.CHICKEN, EntityTypes.PARROT, EntityTypes.PIG)),
			List.of(EntityTypes.PANDA, EntityTypes.PARROT), JUNGLE, Blocks.GRAVEL, Blocks.MOSSY_STONE_BRICKS, true, false),
		new Scene("savanna", Biomes.SAVANNA, "Acacia Road", 11800, "clear", true, List.of("WWWWWWWW", "PPP"),
			List.of(List.of(EntityTypes.HORSE), List.of(EntityTypes.COW, EntityTypes.COW), List.of(EntityTypes.LLAMA, EntityTypes.LLAMA), List.of(EntityTypes.ARMADILLO, EntityTypes.ARMADILLO, EntityTypes.SHEEP), List.of(EntityTypes.DONKEY)),
			List.of(EntityTypes.HORSE, EntityTypes.ARMADILLO, EntityTypes.LLAMA), ACACIA, Blocks.GRAVEL, Blocks.BRICKS, false, false),
		new Scene("badlands", Biomes.BADLANDS, "Red Rock Canyon", 1200, "clear", true, List.of("PPPPWWWWCCCC", "W"),
			List.of(List.of(EntityTypes.COW, EntityTypes.COW), List.of(EntityTypes.PIG, EntityTypes.PIG), List.of(EntityTypes.VILLAGER, EntityTypes.VILLAGER, EntityTypes.VILLAGER)),
			List.of(EntityTypes.ARMADILLO), OAK, Blocks.GRAVEL, Blocks.CUT_RED_SANDSTONE, false, false),
		new Scene("sea", Biomes.WARM_OCEAN, "Coral Pier", 23400, "clear", true, List.of("PPPPPPPP", "WPW"),
			List.of(List.of(EntityTypes.CAT, EntityTypes.CAT, EntityTypes.VILLAGER), List.of(EntityTypes.PARROT, EntityTypes.PARROT, EntityTypes.CHICKEN)),
			List.of(), BIRCH, Blocks.GRAVEL, Blocks.SMOOTH_SANDSTONE, false, true),
		new Scene("mushroom", Biomes.MUSHROOM_FIELDS, "Toadstool Lane", 5000, "clear", true, List.of("WWW", "PCP"),
			List.of(List.of(EntityTypes.MOOSHROOM, EntityTypes.MOOSHROOM), List.of(EntityTypes.VILLAGER, EntityTypes.VILLAGER, EntityTypes.MOOSHROOM)),
			List.of(EntityTypes.MOOSHROOM, EntityTypes.MOOSHROOM), SPRUCE, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("flowers", Biomes.FLOWER_FOREST, "Bumblebee Bridge", 2500, "clear", false, List.of("PWPWP", "CCCC"),
			List.of(List.of(EntityTypes.COW, EntityTypes.VILLAGER, EntityTypes.CHICKEN), List.of(EntityTypes.SHEEP, EntityTypes.PIG)),
			List.of(EntityTypes.RABBIT, EntityTypes.SHEEP, EntityTypes.COW), OAK, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("dusk", Biomes.PLAINS, "Lantern Green", 12900, "clear", false, List.of("PPPP", "WW"),
			List.of(List.of(EntityTypes.CAT, EntityTypes.WOLF, EntityTypes.VILLAGER), List.of(EntityTypes.HORSE)),
			List.of(EntityTypes.HORSE, EntityTypes.COW), SPRUCE, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("split", Biomes.PLAINS, "Two Way Junction", 3000, "clear", true, List.of("PW", "WW", "PP"),
			List.of(List.of(EntityTypes.SHEEP, EntityTypes.SHEEP), List.of(EntityTypes.COW, EntityTypes.CHICKEN), List.of(EntityTypes.PIG, EntityTypes.PIG)),
			List.of(EntityTypes.SHEEP, EntityTypes.COW), OAK, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("villagers", Biomes.CHERRY_GROVE, "Petal Halt", 2000, "clear", true, List.of("VVV"),
			List.of(), List.of(EntityTypes.SHEEP, EntityTypes.PIG), CHERRY, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false),
		new Scene("blocks", Biomes.FLOWER_FOREST, "Market Lane", 2500, "clear", true, List.of("BBBBBB"),
			List.of(), List.of(EntityTypes.RABBIT, EntityTypes.SHEEP), OAK, Blocks.GRAVEL, Blocks.STONE_BRICKS, false, false)
	);
}
