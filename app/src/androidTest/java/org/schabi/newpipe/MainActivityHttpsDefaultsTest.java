package org.schabi.newpipe;

import static org.junit.Assert.assertSame;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

@RunWith(AndroidJUnit4.class)
public class MainActivityHttpsDefaultsTest {
    @Test
    public void openingTheAppPreservesTheInstalledHttpsPolicy() {
        final HostnameVerifier verifier = HttpsURLConnection.getDefaultHostnameVerifier();
        final SSLSocketFactory sockets = HttpsURLConnection.getDefaultSSLSocketFactory();
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            assertSame(verifier, HttpsURLConnection.getDefaultHostnameVerifier());
            assertSame(sockets, HttpsURLConnection.getDefaultSSLSocketFactory());
        } finally {
            HttpsURLConnection.setDefaultHostnameVerifier(verifier);
            HttpsURLConnection.setDefaultSSLSocketFactory(sockets);
        }
    }
}
