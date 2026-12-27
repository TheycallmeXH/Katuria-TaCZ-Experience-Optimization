package org.mods.gd656peek;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LeanProjectileTest {
    private static final Vec3 EYE = new Vec3(10, 65.62, 4);
    private static final Vec3 ARROW = EYE.add(0, -0.1, 0);

    @Test
    void bowCrossbowAndThrowablesFollowBothLeanDirections() {
        for (var posture : PeekRestrictions.PeekPosture.values()) {
            for (int side : new int[]{-1, 1}) {
                float offset = ServerConfig.offsetForDirection(side, posture, 0.85f, 0.8f, 0.4f);
                for (int yaw = 0; yaw < 360; yaw += 45) {
                    Vec3 shift = PeekMath.computeWallSafeLeanShift(null, null, EYE, yaw, offset, 0.14);
                    Vec3 moved = PeekMath.projectileOrigin(ARROW, EYE, shift, shift);
                    assertEquals(0, moved.distanceTo(ARROW.add(shift)), 1e-7);
                    assertEquals(moved, PeekMath.projectileOrigin(moved, EYE, shift, shift));
                }
            }
        }
    }

    @Test
    void coverAtEitherHeightLimitsSpawnAndRemoteOriginsStayPut() {
        Vec3 full = new Vec3(0.85, 0, 0);
        Vec3 limited = new Vec3(0.15, 0, 0);
        assertEquals(ARROW.add(limited), PeekMath.projectileOrigin(ARROW, EYE, full, limited));
        assertEquals(ARROW.add(limited), PeekMath.projectileOrigin(ARROW, EYE, limited, full));
        assertEquals(ARROW, PeekMath.projectileOrigin(ARROW, EYE, full, Vec3.ZERO));
        Vec3 remote = ARROW.add(0, 0, 3);
        assertEquals(remote, PeekMath.projectileOrigin(remote, EYE, full, full));
        Vec3 custom = ARROW.add(0.2, 0, 0.3);
        assertEquals(custom, PeekMath.projectileOrigin(custom, EYE, full, full));
        Vec3 forward = ARROW.add(0, 0, 0.3);
        assertEquals(forward.add(full), PeekMath.projectileOrigin(forward, EYE, full, full));
    }
}
