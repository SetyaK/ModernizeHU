package com.carhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    private static boolean bootHandled = false;

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i("ModernizeHU", "BootReceiver: " + intent.getAction());
        if (bootHandled) return;

        UserManager um = (UserManager) context.getSystemService(Context.USER_SERVICE);
        if (um != null && !um.isUserUnlocked()) return;
        bootHandled = true;

        final PendingResult pending = goAsync();
        Handler h = new Handler(Looper.getMainLooper());
        Runnable launch = () -> {
            Intent i = new Intent(context, HomeActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(i);
        };
        launch.run();
        h.postDelayed(() -> {
            launch.run();
            pending.finish();
        }, 2500);
    }
}
