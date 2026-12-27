package org.mods.gd656peek;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.mods.gd656peek.client.WallSafeOffsetController;

import static org.junit.jupiter.api.Assertions.*;

class WallSafeOffsetControllerTest {

    @Test
    void wallBlockedPeekNeverPushesPlayerAwayFromCoverOnRelease() {
        WallSafeOffsetController controller = new WallSafeOffsetController();
        final double[] playerX = {0.0};
        final double wallMaxX = 0.05;

        WallSafeOffsetController.HorizontalMover wallClampedMover = (dx, dz) -> {
            double before = playerX[0];
            double next = Math.min(wallMaxX, before + dx);
            playerX[0] = next;
            return new Vec3(next - before, 0.0, dz);
        };

        // Peek left (positive X at yaw=0) with desired offset 0.30, blocked at wall x=0.05
        for (int i = 0; i < 6; i++) {
            controller.applyTick(0.30F, 0.0F, Config.WallSafeDisplacementMode.ANCHORED_RETURN, wallClampedMover);
        }
        assertEquals(0.05, playerX[0], 1.0E-5);

        // Release peek back to 0.0 -> must return precisely to 0.0, NOT -0.25!
        for (int i = 0; i < 6; i++) {
            controller.applyTick(0.0F, 0.0F, Config.WallSafeDisplacementMode.ANCHORED_RETURN, wallClampedMover);
        }
        assertEquals(0.0, playerX[0], 1.0E-5, "Must not shove player away from wall on return");
    }

    @Test
    void anchoredReturnEliminatesYawTurnDrift() {
        WallSafeOffsetController controller = new WallSafeOffsetController();
        final double[] pos = {10.0, 20.0};

        WallSafeOffsetController.HorizontalMover freeMover = (dx, dz) -> {
            pos[0] += dx;
            pos[1] += dz;
            return new Vec3(dx, 0.0, dz);
        };

        // Peek out at yaw = 0 degrees (right vector = +X)
        controller.applyTick(0.30F, 0.0F, Config.WallSafeDisplacementMode.ANCHORED_RETURN, freeMover);
        controller.applyTick(0.30F, 0.0F, Config.WallSafeDisplacementMode.ANCHORED_RETURN, freeMover);
        assertEquals(10.30, pos[0], 1.0E-4);
        assertEquals(20.00, pos[1], 1.0E-4);

        // Turn camera 90 degrees while peeking, then release to 0.0
        controller.applyTick(0.0F, 90.0F, Config.WallSafeDisplacementMode.ANCHORED_RETURN, freeMover);
        controller.applyTick(0.0F, 90.0F, Config.WallSafeDisplacementMode.ANCHORED_RETURN, freeMover);

        // Should return to exact starting coordinates (10.0, 20.0) despite 90-degree turn!
        assertEquals(10.0, pos[0], 1.0E-4);
        assertEquals(20.0, pos[1], 1.0E-4);
    }
}
