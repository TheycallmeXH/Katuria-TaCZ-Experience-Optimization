package com.katuria.taczopt.animation.legs;

/**
 * 8-way directional locomotion sectors plus tactical gun-idle stance and inactive state.
 * <p>
 * Angles follow Minecraft's horizontal body-relative coordinate frame:
 * {@code 0° = Forward}, {@code +45° = Forward-Right}, {@code +90° = Right},
 * {@code +135° = Backward-Right}, {@code ±180° = Backward}, {@code -135° = Backward-Left},
 * {@code -90° = Left}, {@code -45° = Forward-Left}.
 */
public enum LegMotion {
    NONE(Double.NaN, -1),
    GUN_IDLE(Double.NaN, -1),
    WALK_FORWARD(0.0, 0),
    WALK_FORWARD_RIGHT(45.0, 1),
    WALK_RIGHT(90.0, 2),
    WALK_BACKWARD_RIGHT(135.0, 3),
    WALK_BACKWARD(180.0, 4),
    WALK_BACKWARD_LEFT(-135.0, 5),
    WALK_LEFT(-90.0, 6),
    WALK_FORWARD_LEFT(-45.0, 7);

    /**
     * All 8 directional walk sectors ordered clockwise in 45-degree increments starting from Forward (0°).
     */
    private static final LegMotion[] DIRECTIONAL_CLOCKWISE = {
            WALK_FORWARD,
            WALK_FORWARD_RIGHT,
            WALK_RIGHT,
            WALK_BACKWARD_RIGHT,
            WALK_BACKWARD,
            WALK_BACKWARD_LEFT,
            WALK_LEFT,
            WALK_FORWARD_LEFT
    };

    private final double directionAngleDeg;
    private final int sectorIndex;

    LegMotion(double directionAngleDeg, int sectorIndex) {
        this.directionAngleDeg = directionAngleDeg;
        this.sectorIndex = sectorIndex;
    }

    public double directionAngleDeg() {
        return this.directionAngleDeg;
    }

    public int sectorIndex() {
        return this.sectorIndex;
    }

    public boolean isDirectionalWalk() {
        return this.sectorIndex >= 0;
    }

    /**
     * Returns the directional motion for a clockwise sector index (wrapped modulo 8).
     */
    public static LegMotion bySectorIndex(int index) {
        int wrapped = index % DIRECTIONAL_CLOCKWISE.length;
        if (wrapped < 0) {
            wrapped += DIRECTIONAL_CLOCKWISE.length;
        }
        return DIRECTIONAL_CLOCKWISE[wrapped];
    }

    /**
     * Resolves the nearest of the 8 directional movement sectors to {@code relativeAngleDeg}.
     */
    public static LegMotion nearest(double relativeAngleDeg) {
        if (!Double.isFinite(relativeAngleDeg)) {
            return WALK_FORWARD;
        }
        double positive = positiveMod360(relativeAngleDeg);
        int sector = (int) Math.floor((positive + 22.5) / 45.0) & 7;
        return DIRECTIONAL_CLOCKWISE[sector];
    }

    /**
     * Wraps an angle in degrees into {@code [-180.0, 180.0)}.
     */
    public static double wrapDegrees(double degrees) {
        double wrapped = degrees % 360.0;
        if (wrapped >= 180.0) {
            wrapped -= 360.0;
        }
        if (wrapped < -180.0) {
            wrapped += 360.0;
        }
        return wrapped;
    }

    /**
     * Shortest unsigned angular distance in degrees between two headings.
     */
    public static double angularDistanceDegrees(double aDeg, double bDeg) {
        return Math.abs(wrapDegrees(aDeg - bDeg));
    }

    /**
     * Wraps an angle in degrees into {@code [0.0, 360.0)}.
     */
    public static double positiveMod360(double degrees) {
        double wrapped = degrees % 360.0;
        return wrapped < 0.0 ? wrapped + 360.0 : wrapped;
    }
}
