package dev.rinha.android.xposed;

import android.app.Application;
import android.util.Log;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.rinha.android.RinhaModuleRuntime;
import dev.rinha.android.runtime.HookBridge;
import dev.rinha.android.runtime.HookRegistration;
import dev.rinha.android.runtime.MethodCall;
import dev.rinha.android.runtime.MethodHook;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Legacy Xposed API 82 entry point (LSPosed / LSPatch / EdXposed / compat layers).
 * Registered in {@code assets/xposed_init}.
 */
public final class LegacyXposedEntry implements IXposedHookZygoteInit, IXposedHookLoadPackage {
    private static final String TARGET_PACKAGE = "com.apple.android.music";
    private static final String LOG_TAG = "RinhaAM";

    private static volatile String moduleApkPath = "";
    private final AtomicBoolean bootstrapHooked = new AtomicBoolean(false);

    @Override
    public void initZygote(StartupParam startupParam) {
        if (startupParam != null && startupParam.modulePath != null) {
            moduleApkPath = startupParam.modulePath;
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || !TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }
        String mainProcess = (lpparam.appInfo != null && lpparam.appInfo.processName != null
            && !lpparam.appInfo.processName.isEmpty())
            ? lpparam.appInfo.processName
            : lpparam.packageName;
        if (lpparam.processName != null && !mainProcess.equals(lpparam.processName)) {
            return;
        }
        if (!bootstrapHooked.compareAndSet(false, true)) {
            return;
        }

        final HookBridge bridge = new LegacyHookBridge();
        final ClassLoader hostClassLoader = lpparam.classLoader;
        final String appClassName = lpparam.appInfo != null ? lpparam.appInfo.className : null;

        bridge.log("Legacy Xposed entry attached in " + lpparam.processName
            + " (" + bridge.getFrameworkInfo() + ")", null);

        Set<Method> onCreateMethods = collectApplicationOnCreateMethods(hostClassLoader, appClassName);
        for (Method onCreate : onCreateMethods) {
            bridge.hook(onCreate, new MethodHook() {
                @Override
                public void after(MethodCall call) {
                    Object receiver = call.getReceiver();
                    if (!(receiver instanceof Application)) {
                        return;
                    }
                    Application app = (Application) receiver;
                    if (!TARGET_PACKAGE.equals(app.getPackageName())) {
                        return;
                    }
                    RinhaModuleRuntime.startOnce(
                        app,
                        hostClassLoader,
                        bridge,
                        moduleApkPath,
                        ""
                    );
                }
            });
        }
    }

    private static Set<Method> collectApplicationOnCreateMethods(ClassLoader loader, String appClassName) {
        Set<Method> methods = new LinkedHashSet<>();
        if (appClassName != null && !appClassName.isEmpty() && loader != null) {
            try {
                Class<?> appCls = loader.loadClass(appClassName);
                if (Application.class.isAssignableFrom(appCls)) {
                    methods.add(appCls.getDeclaredMethod("onCreate"));
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            methods.add(Application.class.getDeclaredMethod("onCreate"));
        } catch (Throwable ignored) {
        }
        return methods;
    }

    private static final class LegacyHookBridge implements HookBridge {
        private final String frameworkInfo;

        LegacyHookBridge() {
            int ver = 82;
            try {
                ver = XposedBridge.getXposedVersion();
            } catch (Throwable ignored) {
            }
            this.frameworkInfo = "Xposed API " + ver + " (Legacy)";
        }

        @Override
        public HookRegistration hook(Member target, MethodHook callback) {
            final AtomicBoolean active = new AtomicBoolean(true);
            final XC_MethodHook.Unhook unhook = XposedBridge.hookMethod(target, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!active.get()) {
                        return;
                    }
                    callback.before(new LegacyMethodCall(param));
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!active.get()) {
                        return;
                    }
                    callback.after(new LegacyMethodCall(param));
                }
            });
            return () -> {
                if (active.compareAndSet(true, false) && unhook != null) {
                    try {
                        unhook.unhook();
                    } catch (Throwable ignored) {
                    }
                }
            };
        }

        @Override
        public void log(String message, Throwable error) {
            if (error == null) {
                Log.i(LOG_TAG, message);
                try {
                    XposedBridge.log("[" + LOG_TAG + "] " + message);
                } catch (Throwable ignored) {
                }
            } else {
                Log.e(LOG_TAG, message, error);
                try {
                    XposedBridge.log("[" + LOG_TAG + "] " + message);
                    XposedBridge.log(error);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        public String getFrameworkInfo() {
            return frameworkInfo;
        }
    }

    private static final class LegacyMethodCall implements MethodCall {
        private final XC_MethodHook.MethodHookParam param;

        LegacyMethodCall(XC_MethodHook.MethodHookParam param) {
            this.param = param;
        }

        @Override
        public Member getMember() {
            return param.method;
        }

        @Override
        public Object getReceiver() {
            return param.thisObject;
        }

        @Override
        public Object[] getArguments() {
            return param.args;
        }

        @Override
        public Object getResult() {
            return param.getResult();
        }

        @Override
        public Throwable getThrowable() {
            return param.getThrowable();
        }

        @Override
        public void returnResult(Object value) {
            param.setResult(value);
        }

        @Override
        public void throwException(Throwable error) {
            param.setThrowable(error);
        }
    }
}
