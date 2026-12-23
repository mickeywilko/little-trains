package net.narrowgauge.test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Stands in for Fabric's annotation of the same name, so that Forge and NeoForge can run the same tests. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface GameTest {
	int maxTicks() default 20;

	int padding() default 0;
}
