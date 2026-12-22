package net.narrowgauge.entity;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;

/** Open-sided passenger coach with two benches for two. */
public class Coach extends Carriage {
	private static final double SEAT = 0.7;
	/** Height of a seated villager's feet, were they standing up. */
	private static final double FEET = 0.05;
	private static final double BABY_FEET = 0.42;
	private static final List<Vec3> SEATS = List.of(
		new Vec3(-0.3, SEAT, 0.3), new Vec3(0.3, SEAT, 0.3), new Vec3(-0.3, SEAT, -0.6), new Vec3(0.3, SEAT, -0.6)
	);

	public Coach(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Override
	protected List<Vec3> seats() {
		return SEATS;
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		Vec3 seat = super.getPassengerAttachmentPoint(passenger, dimensions, scale);
		if (!(passenger instanceof Mob creature)) {
			return seat;
		}
		// Villagers are drawn sitting; this puts their hips on the bench.
		return seat.add(0.0, (creature.isBaby() ? BABY_FEET : FEET) - SEAT + passenger.getVehicleAttachmentPoint(this).y, 0.0);
	}

	@Override
	protected boolean suits(Mob creature) {
		return creature instanceof AbstractVillager;
	}

	@Override
	protected String unsuitable() {
		return "villagers_only";
	}

	/**
	 * An empty-handed player sits down. For a player holding anything, villagers aboard get out, or if there are none, those standing nearby get in; if there
	 * is nobody to move, the player sits down after all. A villager spawn egg puts one straight in a seat.
	 */
	@Override
	protected InteractionResult use(Player player) {
		ItemStack held = player.getMainHandItem();
		boolean egg = held.getItem() instanceof SpawnEggItem && player.mayBuild();
		if (player.getVehicle() == this && !egg) {
			return InteractionResult.PASS;
		}
		if (this.level().isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (egg) {
			player.sendOverlayMessage(Component.translatable("message.narrowgauge." + this.hatch(held, player)));
			return InteractionResult.SUCCESS_SERVER;
		}
		if (!held.isEmpty() && Math.abs(this.syncedSpeed()) < 0.01F) {
			List<Entity> villagers = this.getPassengers().stream().filter(Mob.class::isInstance).toList();
			if (!villagers.isEmpty()) {
				villagers.forEach(Entity::stopRiding);
				player.sendOverlayMessage(Component.translatable("message.narrowgauge.everybody_out"));
				return InteractionResult.SUCCESS_SERVER;
			}
			if (this.welcomeAboard(this.creaturesNear(REACH), player)) {
				return InteractionResult.SUCCESS_SERVER;
			}
		}
		return this.canAddPassenger(player) ? this.board(player) : InteractionResult.PASS;
	}

	@Override
	protected Item getDropItem() {
		return NarrowGauge.COACH_ITEM;
	}
}
