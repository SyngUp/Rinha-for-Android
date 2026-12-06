package dev.rinha.android.runtime;

public interface MethodHook {
    default void before(MethodCall call) {}

    default void after(MethodCall call) {}
}
