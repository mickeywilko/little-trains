package net.narrowgauge;

import java.util.function.Function;
import net.minecraft.world.damagesource.DamageTypes;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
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
import net.narrowgauge.network.StationNetworking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NarrowGauge implements ModInitializer {
	public static final String MOD_ID = "narrowgauge";
	public static final Logger LOGGER = LoggerFactory.getLogger("Little Trains");

	public static final EntityType<Locomotive> LOCOMOTIVE = vehicle("locomotive", Locomotive::new, 1.9F);
	public static final EntityType<Coach> COACH = vehicle("coach", Coach::new, 1.9F);
	public static final EntityType<Wagon> WAGON = vehicle("wagon", Wagon::new, 1.0F);

	public static final Item LOCOMOTIVE_ITEM = item("locomotive", LOCOMOTIVE);
	public static final Item COACH_ITEM = item("coach", COACH);
	public static final Item WAGON_ITEM = item("wagon", WAGON);

	public static final Block SIGNAL = block("signal", SignalBlock::new);
	public static final Block STATION = block("station", StationBlock::new);
	public static final Block POINTS = block("points", PointsBlock::new, BlockBehaviour.Properties.of().noCollision().strength(0.7F).sound(SoundType.METAL));
	public static final Item POINTS_ITEM = blockItem("points", POINTS);
	public static final Item SIGNAL_ITEM = blockItem("signal", SIGNAL);
	public static final Item STATION_ITEM = blockItem("station", STATION);
	public static final BlockEntityType<StationBlockEntity> STATION_ENTITY = Registry.register(
		BuiltInRegistries.BLOCK_ENTITY_TYPE, id("station"), FabricBlockEntityTypeBuilder.create(StationBlockEntity::new, STATION).build()
	);

	public static final SoundEvent WHISTLE_SOUND = sound("whistle");
	public static final SoundEvent CHUFF_SOUND = sound("chuff");
	public static final SoundEvent CHIME_SOUND = sound("chime");
	public static final SoundEvent COUPLE_SOUND = sound("couple");

	@Override
	public void onInitialize() {
		// Tunnel roofs never hurt anyone riding a train, however tall they are.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(source.is(DamageTypes.IN_WALL) && entity.getVehicle() instanceof RailVehicle));
		StationNetworking.register();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("railway"), FabricCreativeModeTab.builder()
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

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	private static <T extends RailVehicle> EntityType<T> vehicle(String name, EntityType.EntityFactory<T> factory, float height) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
		// Narrower than the models look, so trains on neighbouring tracks can pass each other.
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(factory, MobCategory.MISC)
			.noLootTable()
			.sized(1.25F, height)
			.clientTrackingRange(10)
			.updateInterval(1)
			.build(key));
	}

	private static Item item(String name, EntityType<? extends RailVehicle> type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new RailVehicleItem(type, new Item.Properties().stacksTo(1).setId(key)));
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory) {
		return block(name, factory, BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(1.0F).sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.POPPED));
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
	}

	private static Item blockItem(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(key)));
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id(name), SoundEvent.createVariableRangeEvent(id(name)));
	}
}
