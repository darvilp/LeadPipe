package org.schabi.newpipe.util;

import static androidx.car.app.connection.CarConnection.CONNECTION_TYPE_NATIVE;
import static androidx.car.app.connection.CarConnection.CONNECTION_TYPE_NOT_CONNECTED;
import static androidx.car.app.connection.CarConnection.CONNECTION_TYPE_PROJECTION;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class CarConnectionStateTest {
    private final CarConnectionState state = new CarConnectionState();
    private final List<String> stops = new ArrayList<>();

    public CarConnectionStateTest() {
        state.setAndroidAutoEnabled(true);
        state.setPhonePlayer(null, () -> stops.add("phone"));
        state.setCarPlayer(null, () -> stops.add("car"));
    }

    @Test
    public void mediaKeysOnlyLookUpTheCurrentServiceAndNeverFallBackToTheOldOne() {
        final List<String> lookups = new ArrayList<>();
        state.setPhonePlayer(() -> {
            lookups.add("phone");
            return null;
        }, null);
        state.setCarPlayer(() -> {
            lookups.add("car");
            return null;
        }, null);

        state.getActivePlayer();
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.getActivePlayer();
        state.setCarPlayer(null, null);
        state.getActivePlayer();
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);
        state.getActivePlayer();
        assertEquals(List.of("phone", "car", "phone"), lookups);
    }

    @Test
    public void boundBrowserPreviewsAfterThePhoneCheckpointAndAgainOnReconnect() {
        state.setCarPlayer(null, () -> stops.add("car"), () -> stops.add("preview"));
        assertTrue(stops.isEmpty());
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.onChanged(CONNECTION_TYPE_NATIVE);
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        assertEquals(List.of("phone", "preview", "car", "phone", "preview"), stops);
    }

    @Test
    public void browserBoundAfterConnectionPreviewsOnceAndUnregistersOnDestroy() {
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.setCarPlayer(null, null, () -> stops.add("preview"));
        state.setCarPlayer(null, null);
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        assertEquals(List.of("phone", "preview", "phone"), stops);
    }

    @Test
    public void missingOrUnknownStateDoesNotSwitchServices() {
        state.onChanged(null);
        state.onChanged(-1);
        assertFalse(state.isUsingCarPlayer());
        assertTrue(stops.isEmpty());

        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.onChanged(null);
        state.onChanged(-1);
        assertTrue(state.isUsingCarPlayer());
        assertEquals(List.of("phone"), stops);
    }

    @Test
    public void disconnectStopsOnlyTheCarPlayerAndOnlyOnce() {
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);

        assertFalse(state.isUsingCarPlayer());
        assertEquals(List.of("phone", "car"), stops);
    }

    @Test
    public void switchingBetweenCarConnectionTypesKeepsTheSamePlayer() {
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.onChanged(CONNECTION_TYPE_NATIVE);

        assertTrue(state.isUsingCarPlayer());
        assertEquals(List.of("phone"), stops);
    }

    @Test
    public void disabledAndroidAutoLeavesPhonePlaybackAlone() {
        state.setAndroidAutoEnabled(false);
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        assertFalse(state.isUsingCarPlayer());
        assertTrue(stops.isEmpty());

        state.setAndroidAutoEnabled(true);
        state.setAndroidAutoEnabled(false);
        assertFalse(state.isUsingCarPlayer());
        assertEquals(List.of("phone", "car"), stops);
    }

    @Test
    public void absentServicesAreNotStartedOnAConnectionChange() {
        state.setPhonePlayer(null, null);
        state.setCarPlayer(null, null);
        state.onChanged(CONNECTION_TYPE_PROJECTION);
        state.onChanged(CONNECTION_TYPE_NOT_CONNECTED);

        assertFalse(state.isUsingCarPlayer());
        assertTrue(stops.isEmpty());
    }
}
