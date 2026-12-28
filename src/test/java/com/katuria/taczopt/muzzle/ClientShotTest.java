package com.katuria.taczopt.muzzle;

import com.katuria.taczopt.recoil.RecoilWeaponKind;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ClientShotTest {
    @Test
    void postEventIsOneRoundEvenWhenCallbacksAreBatched() {
        var tracker = new MuzzleHeatTracker();
        var key = new MuzzleHeatKey(1, "shotgun");
        var profile = MuzzleHeatProfile.of(6, 14, 8);
        Object shot = new Object();
        assertTrue(tracker.recordShot(key, profile, 1, 2, 200, shot));
        for (int i = 0; i < 8; i++) assertFalse(tracker.recordShot(key, profile, 1, 2, 200, shot));
        assertTrue(tracker.recordShot(key, profile, 1, 2, 200, new Object()));
        assertEquals(2.0 / 14, tracker.getHeat(key, 2), 1e-9);
        tracker.remove(key);
        assertEquals(0, tracker.getHeat(key, 2));
    }

    @Test
    void sevenProfilesKeepTheirExistingGraceForOrdinaryFullAutoFire() {
        var settings = MuzzleHeatSettings.defaults();
        for (var kind : RecoilWeaponKind.values()) {
            if (kind == RecoilWeaponKind.RPG) continue;
            double base = settings.effectiveGraceSeconds(kind);
            assertEquals(base, MuzzleHeatSettings.cycleGrace(base, 750, 0, 30, 3));
        }
        assertEquals(.45, MuzzleHeatSettings.cycleGrace(.45, 0, Double.NaN, 1, Double.POSITIVE_INFINITY));
        assertEquals(5, MuzzleHeatSettings.cycleGrace(.45, 1, 0, 1, 20));
    }

    @Test
    void slowDefaultPackGunsCanHeatAcrossMandatoryReloads() {
        assertGlows(RecoilWeaponKind.PISTOL, 50, 0, 12, 2.48, 1.2); // HK Mk23
        assertGlows(RecoilWeaponKind.SNIPER, 90, 2.5, 1, 2.5, 2.7); // Springfield 1873
        assertGlows(RecoilWeaponKind.SHOTGUN, 200, 0, 2, 2.3, 2.5); // DB Long
    }

    private static void assertGlows(RecoilWeaponKind kind, int rpm, double bolt, int capacity,
                                   double reload, double interval) {
        var settings = MuzzleHeatSettings.defaults();
        var profile = MuzzleHeatSettings.defaultProfileFor(kind);
        var tracker = new MuzzleHeatTracker();
        var key = new MuzzleHeatKey(1, kind.name());
        double grace = MuzzleHeatSettings.cycleGrace(settings.effectiveGraceSeconds(kind), rpm, bolt, capacity, reload);
        int shots = profile.redStartShots() + 1;
        for (int n = 1; n <= shots; n++)
            assertTrue(tracker.recordShot(key, profile, grace, n * interval, (long) (n * interval * 1e9)));
        assertTrue(tracker.getGlow(key, shots * interval, 1).isVisible());
    }

    @Test
    void slotAndEntityAreIndependentEvenForNonPlayerHolders() {
        assertNotEquals(MuzzleHeatRuntime.address(7, 0), MuzzleHeatRuntime.address(7, 1));
        assertNotEquals(MuzzleHeatRuntime.address(7, -1), MuzzleHeatRuntime.address(8, -1));
    }

    @Test
    void ammoSyncDoesNotConflateReplacementOrAttachmentChange() {
        CompoundTag old = new CompoundTag();
        old.putString("GunId", "tacz:m4a1");
        old.putInt("GunCurrentAmmoCount", 30);
        CompoundTag next = old.copy();
        assertTrue(MuzzleHeatRuntime.sameModel(old, next));
        assertFalse(MuzzleHeatRuntime.ammoUpdate(old, next));
        next.putInt("GunCurrentAmmoCount", 29);
        next.putBoolean("HasBulletInBarrel", true);
        assertTrue(MuzzleHeatRuntime.ammoUpdate(old, next));
        next.putString("AttachmentMUZZLE", "suppressor");
        assertFalse(MuzzleHeatRuntime.ammoUpdate(old, next));
        assertFalse(MuzzleHeatRuntime.sameModel(next, old));
        next.remove("AttachmentMUZZLE");
        next.putString("display", "different name");
        assertFalse(MuzzleHeatRuntime.ammoUpdate(next, old));
        assertFalse(MuzzleHeatRuntime.ammoUpdate(old, next));
        assertFalse(MuzzleHeatRuntime.ammoUpdate(old, null));
    }
}
