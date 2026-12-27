package io.github.jukey17.hardcoreresetcycle;

/** Where a spectator is placed. Plain numbers, so the geometry is unit tested without a server. */
record View(double x, double y, double z, float yaw, float pitch) {
	interface Open {
		/** Whether the block that contains the point lets the camera through. */
		boolean at(double x, double y, double z);
	}

	private static final double STEP = 0.25;
	private static final int STEPS = 20;
	private static final double PITCH = 35;
	/** The eyes of a spectator above the feet. */
	private static final double EYES = 1.62;
	/** The void hurts spectators too, from this far below the bottom of the world. */
	private static final int VOID_DEPTH = 64;

	/** Up to 5 blocks behind and above the eyes, looking down at them; nearer when a block is in the way. */
	static View behind(double x, double y, double z, float yaw, Open open) {
		double flat = Math.cos(Math.toRadians(PITCH));
		double dx = Math.sin(Math.toRadians(yaw)) * flat * STEP;
		double dy = Math.sin(Math.toRadians(PITCH)) * STEP;
		double dz = -Math.cos(Math.toRadians(yaw)) * flat * STEP;
		int n = 0;
		while (n < STEPS && open.at(x + dx * (n + 1), y + dy * (n + 1), z + dz * (n + 1))) {
			n++;
		}
		return new View(x + dx * n, y + dy * n - EYES, z + dz * n, yaw, (float) PITCH);
	}

	/** The height to watch from after a death without a survivor: above the void when it was in its damage. */
	static int aboveVoid(int y, int bottom) {
		return y < bottom - VOID_DEPTH ? bottom : y;
	}
}
