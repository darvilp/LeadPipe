package org.schabi.newpipe.util;

import static androidx.car.app.connection.CarConnection.CONNECTION_TYPE_NATIVE;
import static androidx.car.app.connection.CarConnection.CONNECTION_TYPE_NOT_CONNECTED;
import static androidx.car.app.connection.CarConnection.CONNECTION_TYPE_PROJECTION;

import androidx.annotation.MainThread;
import androidx.annotation.Nullable;
import androidx.lifecycle.Observer;

/** Routes new playback to the active service and stops the previous service on a transition. */
public final class CarConnectionState implements Observer<Integer> {
    private boolean androidAutoEnabled;
    private boolean connected;
    private volatile boolean usingCarPlayer;
    @Nullable private Runnable phonePlayerStop;
    @Nullable private Runnable carPlayerStop;

    public boolean isUsingCarPlayer() {
        return usingCarPlayer;
    }

    @MainThread
    public void setAndroidAutoEnabled(final boolean enabled) {
        androidAutoEnabled = enabled;
        updatePlayerService();
    }

    @MainThread
    public void setPhonePlayerStop(@Nullable final Runnable stop) {
        phonePlayerStop = stop;
    }

    @MainThread
    public void setCarPlayerStop(@Nullable final Runnable stop) {
        carPlayerStop = stop;
    }

    @MainThread
    @Override
    public void onChanged(@Nullable final Integer connectionType) {
        if (connectionType == null) {
            return;
        }
        switch (connectionType) {
            case CONNECTION_TYPE_NOT_CONNECTED:
                connected = false;
                break;
            case CONNECTION_TYPE_NATIVE:
            case CONNECTION_TYPE_PROJECTION:
                connected = true;
                break;
            default:
                return;
        }
        updatePlayerService();
    }

    private void updatePlayerService() {
        final boolean useCarPlayer = androidAutoEnabled && connected;
        if (usingCarPlayer == useCarPlayer) {
            return;
        }
        final Runnable stop = usingCarPlayer ? carPlayerStop : phonePlayerStop;
        usingCarPlayer = useCarPlayer;
        if (stop != null) {
            stop.run();
        }
    }
}
