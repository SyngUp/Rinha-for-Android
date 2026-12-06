package dev.rinha.android.runtime;

import java.lang.reflect.Member;

/**
 * Unified hooking & logging facade backed by either libxposed API 102 (Vector / modern LSPosed)
 * or legacy Xposed API 82 (classic LSPosed / LSPatch).
 */
public interface HookBridge {
    HookRegistration hook(Member target, MethodHook callback);

    default HookRegistration observe(Member target, MethodObserver observer) {
        return hook(target, new MethodHook() {
            @Override
            public void before(MethodCall call) {
                observer.before(asObservation(call));
            }

            @Override
            public void after(MethodCall call) {
                observer.after(asObservation(call));
            }
        });
    }

    void log(String message, Throwable error);

    String getFrameworkInfo();

    static MethodObservation asObservation(MethodCall call) {
        return new MethodObservation() {
            @Override
            public Member getMember() {
                return call.getMember();
            }

            @Override
            public Object getReceiver() {
                return call.getReceiver();
            }

            @Override
            public Object[] getArguments() {
                return call.getArguments();
            }

            @Override
            public Object getResult() {
                return call.getResult();
            }

            @Override
            public Throwable getThrowable() {
                return call.getThrowable();
            }
        };
    }
}
