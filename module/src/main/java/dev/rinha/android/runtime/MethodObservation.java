package dev.rinha.android.runtime;

import java.lang.reflect.Member;

/**
 * Read-only invocation view for observers that inspect calls without altering flow.
 */
public interface MethodObservation {
    Member getMember();

    Object getReceiver();

    Object[] getArguments();

    Object getResult();

    Throwable getThrowable();
}
