package dev.rinha.android.runtime;

public interface MethodObserver {
    default void before(MethodObservation observation) {}

    default void after(MethodObservation observation) {}
}
