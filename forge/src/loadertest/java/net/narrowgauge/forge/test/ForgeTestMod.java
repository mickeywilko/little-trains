package net.narrowgauge.forge.test;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.RegisterEvent;
import net.narrowgauge.test.LoaderTests;
import net.narrowgauge.test.Tour;

@Mod(LoaderTests.MOD_ID)
public final class ForgeTestMod {
	public ForgeTestMod(FMLJavaModLoadingContext context) {
		RegisterEvent.getBus(context.getModBusGroup()).addListener(event -> LoaderTests.register(event::register));
		if (FMLEnvironment.dist == Dist.CLIENT) {
			TickEvent.ClientTickEvent.Post.BUS.addListener(event -> Tour.tick());
		}
	}
}
