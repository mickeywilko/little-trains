package net.narrowgauge.test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.narrowgauge.NarrowGauge;

/** Offers every test in TrainTests to the game. The Gradle build writes the settings file that goes with each. */
public final class LoaderTests {
	public static final String MOD_ID = "narrowgauge_test";

	private LoaderTests() {
	}

	public static void register(NarrowGauge.Registrar to) {
		TrainTests tests = new TrainTests();
		for (Method method : TrainTests.class.getMethods()) {
			if (method.isAnnotationPresent(GameTest.class)) {
				String name = method.getName().replaceAll("([A-Z])", "_$1").toLowerCase(java.util.Locale.ROOT);
				to.add(Registries.TEST_FUNCTION, Identifier.fromNamespaceAndPath(MOD_ID, name), () -> helper -> run(tests, method, helper));
			}
		}
	}

	private static void run(TrainTests tests, Method method, GameTestHelper helper) {
		try {
			method.invoke(tests, helper);
		} catch (InvocationTargetException e) {
			throw LoaderTests.<RuntimeException>same(e.getCause());
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	@SuppressWarnings("unchecked")
	private static <E extends Throwable> E same(Throwable cause) throws E {
		throw (E) cause;
	}
}
