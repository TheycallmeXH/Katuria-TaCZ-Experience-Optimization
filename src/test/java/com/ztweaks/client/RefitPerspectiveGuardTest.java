package com.ztweaks.client;

import com.ztweaks.client.ZtRefitTakeover.PerspectiveGuard;
import com.ztweaks.client.ZtRefitTakeover.RefitPerspective;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefitPerspectiveGuardTest {

    @Test
    void openFromFirstPersonDoesNotOverrideOrRestore() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(RefitPerspective.FIRST_PERSON, applied::add);
        assertFalse(guard.hasSaved());
        assertNull(guard.savedPerspective());
        assertTrue(applied.isEmpty());

        assertFalse(guard.onExitRefit(applied::add));
        assertTrue(applied.isEmpty());
    }

    @Test
    void openFromThirdPersonBackSwitchesToFirstPersonAndRestoresBack() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_BACK, applied::add);
        assertTrue(guard.hasSaved());
        assertEquals(RefitPerspective.THIRD_PERSON_BACK, guard.savedPerspective());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON), applied);

        assertTrue(guard.onExitRefit(applied::add));
        assertFalse(guard.hasSaved());
        assertNull(guard.savedPerspective());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON, RefitPerspective.THIRD_PERSON_BACK), applied);
    }

    @Test
    void openFromThirdPersonFrontSwitchesToFirstPersonAndRestoresFront() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_FRONT, applied::add);
        assertEquals(RefitPerspective.THIRD_PERSON_FRONT, guard.savedPerspective());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON), applied);

        assertTrue(guard.onExitRefit(applied::add));
        assertFalse(guard.hasSaved());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON, RefitPerspective.THIRD_PERSON_FRONT), applied);
    }

    @Test
    void openFromShoulderSurfingRestoresShoulderSurfing() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(RefitPerspective.SHOULDER_SURFING, applied::add);
        assertEquals(RefitPerspective.SHOULDER_SURFING, guard.savedPerspective());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON), applied);

        assertTrue(guard.onExitRefit(applied::add));
        assertEquals(List.of(RefitPerspective.FIRST_PERSON, RefitPerspective.SHOULDER_SURFING), applied);
    }

    @Test
    void doubleOpenIsIdempotentAndPreservesOriginalPerspective() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_BACK, applied::add);
        // Re-entering while already in first-person must keep THIRD_PERSON_BACK and not re-apply
        guard.onEnterRefit(RefitPerspective.FIRST_PERSON, applied::add);
        assertEquals(RefitPerspective.THIRD_PERSON_BACK, guard.savedPerspective());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON), applied);

        // If another mod flipped to THIRD_PERSON_FRONT mid-refit, re-apply FIRST_PERSON without overwriting saved
        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_FRONT, applied::add);
        assertEquals(RefitPerspective.THIRD_PERSON_BACK, guard.savedPerspective());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON, RefitPerspective.FIRST_PERSON), applied);

        assertTrue(guard.onExitRefit(applied::add));
        assertEquals(RefitPerspective.THIRD_PERSON_BACK, applied.get(applied.size() - 1));
    }

    @Test
    void reopenMidCloseRestoresAndSavesCleanly() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        // Open from 3P back -> close -> reopen immediately from restored 3P back -> final close
        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_BACK, applied::add);
        assertTrue(guard.onExitRefit(applied::add));
        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_BACK, applied::add);
        assertTrue(guard.hasSaved());
        assertEquals(RefitPerspective.THIRD_PERSON_BACK, guard.savedPerspective());
        assertTrue(guard.onExitRefit(applied::add));
        assertFalse(guard.hasSaved());

        assertEquals(List.of(
                RefitPerspective.FIRST_PERSON,
                RefitPerspective.THIRD_PERSON_BACK,
                RefitPerspective.FIRST_PERSON,
                RefitPerspective.THIRD_PERSON_BACK
        ), applied);
    }

    @Test
    void exitIsIdempotentAndResetClearsStateWithoutApplying() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(RefitPerspective.SHOULDER_SURFING, applied::add);
        assertTrue(guard.onExitRefit(applied::add));
        // Second exit (e.g., disconnect after screen already closed) is a safe no-op
        assertFalse(guard.onExitRefit(applied::add));
        assertEquals(2, applied.size());

        // Reset clears saved state immediately without invoking callback
        guard.onEnterRefit(RefitPerspective.THIRD_PERSON_FRONT, applied::add);
        assertTrue(guard.hasSaved());
        guard.reset();
        assertFalse(guard.hasSaved());
        assertNull(guard.savedPerspective());
        assertFalse(guard.isSwitching());
        assertFalse(guard.onExitRefit(applied::add));
        assertEquals(3, applied.size());
    }

    @Test
    void switchingFlagIsTrueInsideCallbackAndClearedEvenOnException() {
        PerspectiveGuard guard = new PerspectiveGuard();
        assertFalse(guard.isSwitching());

        boolean[] seenDuringEnter = {false};
        guard.onEnterRefit(RefitPerspective.SHOULDER_SURFING, target -> {
            seenDuringEnter[0] = guard.isSwitching();
            assertEquals(RefitPerspective.FIRST_PERSON, target);
        });
        assertTrue(seenDuringEnter[0]);
        assertFalse(guard.isSwitching());

        assertThrows(IllegalStateException.class, () -> guard.onExitRefit(target -> {
            assertTrue(guard.isSwitching());
            throw new IllegalStateException("boom");
        }));
        assertFalse(guard.isSwitching());
        assertFalse(guard.hasSaved());
    }

    @Test
    void failedEnterDoesNotLeaveASecondRestoreForLogout() {
        PerspectiveGuard guard = new PerspectiveGuard();
        assertThrows(IllegalArgumentException.class, () ->
                guard.onEnterRefit(RefitPerspective.SHOULDER_SURFING, target -> {
                    throw new IllegalArgumentException("object is not an instance of declaring class");
                }));
        assertFalse(guard.isSwitching());
        assertFalse(guard.hasSaved());
        assertFalse(guard.onExitRefit(target -> { throw new AssertionError("unexpected restore"); }));
    }

    @Test
    void perspectiveEventCannotReenterOrOverwriteTheActiveSwitch() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();
        guard.onEnterRefit(RefitPerspective.SHOULDER_SURFING, target -> {
            applied.add(target);
            guard.onEnterRefit(RefitPerspective.THIRD_PERSON_FRONT, applied::add);
            assertFalse(guard.onExitRefit(applied::add));
            assertTrue(guard.isSwitching());
        });
        assertTrue(guard.onExitRefit(target -> {
            applied.add(target);
            guard.onEnterRefit(RefitPerspective.THIRD_PERSON_BACK, applied::add);
        }));
        assertFalse(guard.hasSaved());
        assertEquals(List.of(RefitPerspective.FIRST_PERSON, RefitPerspective.SHOULDER_SURFING), applied);
    }

    @Test
    void nullPerspectiveTreatedAsFirstPerson() {
        PerspectiveGuard guard = new PerspectiveGuard();
        List<RefitPerspective> applied = new ArrayList<>();

        guard.onEnterRefit(null, applied::add);
        assertFalse(guard.hasSaved());
        assertTrue(applied.isEmpty());
    }
}
