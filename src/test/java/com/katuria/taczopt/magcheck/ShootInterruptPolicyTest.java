package com.katuria.taczopt.magcheck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShootInterruptPolicyTest {
    @Test
    void fireableRoundRespectsOpenBoltAndChamberedRules() {
        // Closed-bolt gun with 0 in mag + 1 chambered -> fireable!
        assertTrue(ShootInterruptPolicy.hasFireableRound(false, true, 0));
        // Open-bolt gun never has +1 chambered
        assertFalse(ShootInterruptPolicy.hasFireableRound(true, true, 0));
        assertTrue(ShootInterruptPolicy.hasFireableRound(true, false, 1));
        // Empty gun (0 mag, 0 barrel) -> not fireable
        assertFalse(ShootInterruptPolicy.hasFireableRound(false, false, 0));
        assertFalse(ShootInterruptPolicy.hasFireableRound(true, false, 0));
        // Normal loaded mag -> fireable
        assertTrue(ShootInterruptPolicy.hasFireableRound(false, false, 12));
    }

    @Test
    void reloadInterruptRequiresConfigActiveReloadAndFireableRound() {
        // Default disabled -> never interrupts
        assertFalse(ShootInterruptPolicy.canInterruptReloadOnShoot(false, true, false, true, 10));
        // Enabled, not reloading -> no-op
        assertFalse(ShootInterruptPolicy.canInterruptReloadOnShoot(true, false, false, true, 10));
        // Enabled, reloading, 0 rounds -> must NOT cancel empty reload!
        assertFalse(ShootInterruptPolicy.canInterruptReloadOnShoot(true, true, false, false, 0));
        assertFalse(ShootInterruptPolicy.canInterruptReloadOnShoot(true, true, true, true, 0));
        // Enabled, reloading, chambered round on closed-bolt -> CAN cancel!
        assertTrue(ShootInterruptPolicy.canInterruptReloadOnShoot(true, true, false, true, 0));
        // Enabled, reloading, rounds in mag -> CAN cancel!
        assertTrue(ShootInterruptPolicy.canInterruptReloadOnShoot(true, true, true, false, 5));
    }

    @Test
    void magCheckShootBlockingHonorsInterruptCheckOnShootToggle() {
        // interruptCheckOnShoot = true -> never blocks shooting
        assertFalse(ShootInterruptPolicy.shouldBlockShootDuringMagCheck(true, false, true));
        // interruptCheckOnShoot = false & active non-aborting -> blocks shooting
        assertTrue(ShootInterruptPolicy.shouldBlockShootDuringMagCheck(true, false, false));
        // Already aborting or inactive -> does not block shooting
        assertFalse(ShootInterruptPolicy.shouldBlockShootDuringMagCheck(true, true, false));
        assertFalse(ShootInterruptPolicy.shouldBlockShootDuringMagCheck(false, false, false));
    }

    @Test
    void configDefaultsPreserveStockReloadAndSmoothCheckInterrupt() {
        assertTrue(MagCheckConfig.interruptCheckOnShoot);
        assertFalse(MagCheckConfig.interruptReloadOnShoot);
    }
}
