package net.narrowgauge.neoforge.test;

import net.narrowgauge.test.LoaderTests;
import net.narrowgauge.test.Tour;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(LoaderTests.MOD_ID)
public final class NeoForgeTestMod {
	public NeoForgeTestMod(IEventBus bus) {
		bus.addListener(RegisterEvent.class, event -> LoaderTests.register(event::register));
		if (FMLEnvironment.getDist() == Dist.CLIENT) {
			NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> Tour.tick());
		}
	}
}
