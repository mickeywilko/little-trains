package net.narrowgauge;

import java.util.function.Supplier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.narrowgauge.block.PointsBlock;
import net.narrowgauge.block.SignalBlock;
import net.narrowgauge.block.StationBlock;
import net.narrowgauge.block.StationBlockEntity;
import net.narrowgauge.entity.Coach;
import net.narrowgauge.entity.Locomotive;
import net.narrowgauge.entity.RailVehicle;
import net.narrowgauge.entity.Wagon;
import net.narrowgauge.item.RailVehicleItem;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Everything the mod adds to the game. Each mod loader has a small class of its own that starts this. */
public final class NarrowGauge {
	public static final String MOD_ID = "narrowgauge";
	public static final Logger LOGGER = LoggerFactory.getLogger("Little Trains");

	// Filled in by register, when the loader is ready for them.
	public static EntityType<Locomotive> LOCOMOTIVE;
	public static EntityType<Coach> COACH;
	public static EntityType<Wagon> WAGON;

	public static Item LOCOMOTIVE_ITEM;
	public static Item COACH_ITEM;
	public static Item WAGON_ITEM;

	public static Block SIGNAL;
	public static Block STATION;
	public static Block POINTS;
	public static Item POINTS_ITEM;
	public static Item SIGNAL_ITEM;
	public static Item STATION_ITEM;
	public static BlockEntityType<StationBlockEntity> STATION_ENTITY;

	public static SoundEvent WHISTLE_SOUND;
	public static SoundEvent CHUFF_SOUND;
	public static SoundEvent CHIME_SOUND;
	public static SoundEvent COUPLE_SOUND;

	private static Platform platform;

	private NarrowGauge() {
	}

	/** Adds one thing to a registry. Forge and NeoForge only make it when they reach that registry. */
	@FunctionalInterface
	public interface Registrar {
		<T> void add(ResourceKey<? extends Registry<T>> registry, Identifier id, Supplier<T> value);
	}

	public static void start(Platform platform) {
		NarrowGauge.platform = platform;
	}

	public static Platform platform() {
		return platform;
	}

	public static void register(Registrar to) {
		to.add(Registries.BLOCK, id("signal"), () -> SIGNAL = new SignalBlock(wooden("signal")));
		to.add(Registries.BLOCK, id("station"), () -> STATION = new StationBlock(wooden("station")));
		to.add(Registries.BLOCK, id("points"), () -> POINTS = new PointsBlock(BlockBehaviour.Properties.of()
			.noCollision().strength(0.7F).sound(SoundType.METAL).setId(ResourceKey.create(Registries.BLOCK, id("points")))));

		to.add(Registries.ENTITY_TYPE, id("locomotive"), () -> LOCOMOTIVE = vehicle("locomotive", Locomotive::new, 1.9F));
		to.add(Registries.ENTITY_TYPE, id("coach"), () -> COACH = vehicle("coach", Coach::new, 1.9F));
		to.add(Registries.ENTITY_TYPE, id("wagon"), () -> WAGON = vehicle("wagon", Wagon::new, 1.0F));

		to.add(Registries.ITEM, id("locomotive"), () -> LOCOMOTIVE_ITEM = new RailVehicleItem(() -> LOCOMOTIVE, item("locomotive").stacksTo(1)));
		to.add(Registries.ITEM, id("coach"), () -> COACH_ITEM = new RailVehicleItem(() -> COACH, item("coach").stacksTo(1)));
		to.add(Registries.ITEM, id("wagon"), () -> WAGON_ITEM = new RailVehicleItem(() -> WAGON, item("wagon").stacksTo(1)));
		to.add(Registries.ITEM, id("points"), () -> POINTS_ITEM = new BlockItem(POINTS, item("points").useBlockDescriptionPrefix()));
		to.add(Registries.ITEM, id("signal"), () -> SIGNAL_ITEM = new BlockItem(SIGNAL, item("signal").useBlockDescriptionPrefix()));
		to.add(Registries.ITEM, id("station"), () -> STATION_ITEM = new BlockItem(STATION, item("station").useBlockDescriptionPrefix()));

		to.add(Registries.BLOCK_ENTITY_TYPE, id("station"), () -> STATION_ENTITY = platform.blockEntity(StationBlockEntity::new, STATION));

		to.add(Registries.SOUND_EVENT, id("whistle"), () -> WHISTLE_SOUND = sound("whistle"));
		to.add(Registries.SOUND_EVENT, id("chuff"), () -> CHUFF_SOUND = sound("chuff"));
		to.add(Registries.SOUND_EVENT, id("chime"), () -> CHIME_SOUND = sound("chime"));
		to.add(Registries.SOUND_EVENT, id("couple"), () -> COUPLE_SOUND = sound("couple"));

		to.add(Registries.CREATIVE_MODE_TAB, id("railway"), () -> platform.creativeTab()
			.title(Component.translatable("itemGroup.narrowgauge.railway"))
			.icon(() -> new ItemStack(LOCOMOTIVE_ITEM))
			.displayItems((parameters, output) -> {
				output.accept(LOCOMOTIVE_ITEM);
				output.accept(COACH_ITEM);
				output.accept(WAGON_ITEM);
				output.accept(POINTS_ITEM);
				output.accept(STATION_ITEM);
				output.accept(SIGNAL_ITEM);
				output.accept(Items.RAIL);
				output.accept(Items.LEVER);
			})
			.build());
	}

	/** Tunnel roofs never hurt anyone riding a train, however tall they are. */
	public static boolean isSafe(LivingEntity entity, DamageSource source) {
		return source.is(DamageTypes.IN_WALL) && entity.getVehicle() instanceof RailVehicle;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	private static <T extends RailVehicle> EntityType<T> vehicle(String name, EntityType.EntityFactory<T> factory, float height) {
		// Narrower than the models look, so trains on neighbouring tracks can pass each other.
		return EntityType.Builder.of(factory, MobCategory.MISC)
			.noLootTable()
			.sized(1.25F, height)
			.clientTrackingRange(10)
			.updateInterval(1)
			.build(ResourceKey.create(Registries.ENTITY_TYPE, id(name)));
	}

	private static Item.Properties item(String name) {
		return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
	}

	private static BlockBehaviour.Properties wooden(String name) {
		return BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(1.0F).sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.POPPED)
			.setId(ResourceKey.create(Registries.BLOCK, id(name)));
	}

	private static SoundEvent sound(String name) {
		return SoundEvent.createVariableRangeEvent(id(name));
	}
}
