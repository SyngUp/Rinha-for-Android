package dev.rinha.android.runtime;

import java.lang.reflect.Member;

/**
 * Mutable invocation context for before/after method interception.
 * Framework-agnostic across libxposed API 102 and legacy Xposed API 82.
 */
public interface MethodCall {
    Member getMember();

    Object getReceiver();

    Object[] getArguments();

    Object getResult();

    Throwable getThrowable();

    void returnResult(Object value);

    void throwException(Throwable error);
}
