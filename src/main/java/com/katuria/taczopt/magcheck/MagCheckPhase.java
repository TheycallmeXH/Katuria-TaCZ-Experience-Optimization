package com.katuria.taczopt.magcheck;

/**
 * Lifecycle phase of a tactical magazine check sequence.
 */
public enum MagCheckPhase {
    IDLE,
    EXTRACT,
    INSPECT,
    RESEAT,
    ABORTING
}
