package net.narrowgauge.entity;

import java.util.List;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.narrowgauge.NarrowGauge;

/** Open-sided passenger coach with two benches for two. */
public class Coach extends Carriage {
	private static final List<Vec3> SEATS = List.of(
		new Vec3(-0.3, 0.7, 0.3), new Vec3(0.3, 0.7, 0.3), new Vec3(-0.3, 0.7, -0.6), new Vec3(0.3, 0.7, -0.6)
	);

	public Coach(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Override
	protected List<Vec3> seats() {
		return SEATS;
	}

	@Override
	protected InteractionResult use(Player player) {
		if (player.getVehicle() == this || !this.canAddPassenger(player)) {
			return InteractionResult.PASS;
		}
		return this.board(player);
	}

	@Override
	protected Item getDropItem() {
		return NarrowGauge.COACH_ITEM;
	}
}
