package com.ztweaks.client;

import com.ztweaks.client.ZtRefitTakeover.RefitPerspective;
import com.ztweaks.client.ZtRefitTakeover.ShoulderSwitch;
import org.junit.jupiter.api.Test;

import static com.ztweaks.client.ZtRefitTakeover.RefitPerspective.*;
import static org.junit.jupiter.api.Assertions.*;

class RefitShoulderSwitchTest {
    interface Api {
        void changePerspective(RefitPerspective perspective);
    }

    // Shoulder Surfing 5.4.0's legacy factory returns an adapter, not the concrete client.
    static class Adapter implements Api {
        RefitPerspective current;

        public void changePerspective(RefitPerspective perspective) {
            current = perspective;
        }
    }

    static class Client extends Adapter {
        boolean lookAtTarget = true;

        public void changePerspective(RefitPerspective perspective, boolean lookAtTarget) {
            this.lookAtTarget = lookAtTarget;
            current = perspective;
        }
    }

    private final ShoulderSwitch bridge = ShoulderSwitch.resolve(Api.class, Client.class, RefitPerspective.class);

    RefitShoulderSwitchTest() throws NoSuchMethodException {}

    @Test
    void enterFromLegacyAdapter() throws ReflectiveOperationException {
        Adapter adapter = new Adapter();
        bridge.apply(adapter, FIRST_PERSON);
        assertEquals(FIRST_PERSON, adapter.current);
    }

    @Test
    void restoreThroughLegacyAdapter() throws ReflectiveOperationException {
        Adapter adapter = new Adapter();
        bridge.apply(adapter, SHOULDER_SURFING);
        assertEquals(SHOULDER_SURFING, adapter.current);
    }

    @Test
    void concreteClientAvoidsCrosshairSnap() throws ReflectiveOperationException {
        Client client = new Client();
        bridge.apply(client, FIRST_PERSON);
        assertEquals(FIRST_PERSON, client.current);
        assertFalse(client.lookAtTarget);
    }

    @Test
    void interfaceOnlyClientCanSwitchBothWays() throws ReflectiveOperationException {
        ShoulderSwitch apiOnly = ShoulderSwitch.resolve(Api.class, Adapter.class, RefitPerspective.class);
        Adapter adapter = new Adapter();
        for (RefitPerspective target : RefitPerspective.values()) {
            assertTrue(apiOnly.apply(adapter, target));
            assertEquals(target, adapter.current);
        }
    }

    @Test
    void unavailableClientOrWrongEnumRequestsVanillaFallback() throws ReflectiveOperationException {
        assertFalse(bridge.apply(null, FIRST_PERSON));
        assertFalse(bridge.apply(new Object(), FIRST_PERSON));
        assertFalse(bridge.apply(new Client(), "FIRST_PERSON"));
    }

    @Test
    void repeatedOpenAndDisconnectRestoresExactlyOnce() {
        var guard = new ZtRefitTakeover.PerspectiveGuard();
        Adapter adapter = new Adapter();
        for (int i = 0; i < 1000; i++) {
            for (RefitPerspective original : new RefitPerspective[]{THIRD_PERSON_FRONT, THIRD_PERSON_BACK, SHOULDER_SURFING}) {
                adapter.current = original;
                guard.onEnterRefit(original, target -> assertDoesNotThrow(() -> bridge.apply(adapter, target)));
                assertEquals(FIRST_PERSON, adapter.current);
                guard.onEnterRefit(adapter.current, target -> fail("duplicate switch"));
                assertTrue(guard.onExitRefit(target -> assertDoesNotThrow(() -> bridge.apply(adapter, target))));
                assertEquals(original, adapter.current);
                assertFalse(guard.onExitRefit(target -> fail("duplicate restore")));
            }
        }
    }
}
