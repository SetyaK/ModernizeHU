package com.carhome;

import android.os.Build;
import android.util.Log;

import org.conscrypt.Conscrypt;

import java.security.Security;

final class Tls {

    private static boolean installed;

    private Tls() {
    }

    static void install() {
        if (installed || Build.VERSION.SDK_INT >= 29) return;
        installed = true;
        try {
            Security.insertProviderAt(Conscrypt.newProvider(), 1);
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            Log.w("Tls", "Conscrypt unavailable, using the system's TLS", e);
        }
    }
}
