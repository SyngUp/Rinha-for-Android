package dev.rinha.android.runtime;

public interface HookRegistration extends AutoCloseable {
    @Override
    void close();
}
