package io.github.jukey17.hardcoreresetcycle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ViewTest {
	private static final double FLAT = 5 * Math.cos(Math.toRadians(35));
	private static final double UP = 5 * Math.sin(Math.toRadians(35));

	private static void assertAt(double x, double y, double z, View view) {
		assertEquals(x, view.x(), 1e-6);
		assertEquals(y, view.y() + 1.62, 1e-6);
		assertEquals(z, view.z(), 1e-6);
	}

	@Test
	void fiveBlocksBehindAndAbove() {
		// Yaw 0 looks to +z and yaw 90 to -x.
		View south = View.behind(0, 70, 0, 0, (x, y, z) -> true);
		assertAt(0, 70 + UP, -FLAT, south);
		assertEquals(0, south.yaw());
		assertEquals(35, south.pitch());
		assertAt(FLAT, 70 + UP, 0, View.behind(0, 70, 0, 90, (x, y, z) -> true));
	}

	@Test
	void stopsBeforeAWall() {
		assertAt(0, 70, 0, View.behind(0, 70, 0, 0, (x, y, z) -> false));
		View near = View.behind(0, 70, 0, 0, (x, y, z) -> z > -1);
		double steps = Math.floor(1 / (FLAT / 20));
		assertAt(0, 70 + UP / 20 * steps, -FLAT / 20 * steps, near);
	}

	@Test
	void startsAboveTheVoidDamage() {
		assertEquals(-64, View.aboveVoid(-129, -64));
		assertEquals(-128, View.aboveVoid(-128, -64));
		assertEquals(0, View.aboveVoid(-65, 0));
		assertEquals(-64, View.aboveVoid(-64, 0));
	}
}
