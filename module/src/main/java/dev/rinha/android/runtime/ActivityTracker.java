package dev.rinha.android.runtime;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import java.lang.ref.WeakReference;

/**
 * Tracks the currently resumed host Activity so any feature can safely anchor
 * bottom-sheet dialogs without registering redundant lifecycle callbacks.
 */
public final class ActivityTracker {
    private final Application application;
    private volatile WeakReference<Activity> resumedActivity = new WeakReference<>(null);
    private Application.ActivityLifecycleCallbacks callbacks;

    public ActivityTracker(Application application) {
        this.application = application;
    }

    public synchronized void start() {
        if (callbacks != null) {
            return;
        }
        callbacks = new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

            @Override
            public void onActivityStarted(Activity activity) {}

            @Override
            public void onActivityResumed(Activity activity) {
                resumedActivity = new WeakReference<>(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {}

            @Override
            public void onActivityStopped(Activity activity) {}

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

            @Override
            public void onActivityDestroyed(Activity activity) {
                Activity cur = resumedActivity.get();
                if (cur == activity) {
                    resumedActivity = new WeakReference<>(null);
                }
            }
        };
        application.registerActivityLifecycleCallbacks(callbacks);
    }

    public synchronized void stop() {
        if (callbacks != null) {
            try {
                application.unregisterActivityLifecycleCallbacks(callbacks);
            } catch (Throwable ignored) {
            }
            callbacks = null;
        }
        resumedActivity = new WeakReference<>(null);
    }

    public Activity getResumedActivity() {
        Activity act = resumedActivity.get();
        if (act != null && !act.isFinishing() && !act.isDestroyed()) {
            return act;
        }
        return null;
    }

    public void updateResumedActivity(Activity activity) {
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            resumedActivity = new WeakReference<>(activity);
        }
    }
}
