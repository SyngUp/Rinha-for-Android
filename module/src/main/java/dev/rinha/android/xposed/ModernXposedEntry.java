package dev.rinha.android.xposed;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.util.Log;
import dev.rinha.android.RinhaModuleRuntime;
import dev.rinha.android.runtime.HookBridge;
import dev.rinha.android.runtime.HookRegistration;
import dev.rinha.android.runtime.MethodCall;
import dev.rinha.android.runtime.MethodHook;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Executable;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Modern libxposed API 102 entry point (Vector / modern LSPosed).
 * Registered in {@code META-INF/xposed/java_init.list}.
 */
public final class ModernXposedEntry extends XposedModule {
    private static final String TARGET_PACKAGE = "com.apple.android.music";
    private static final String LOG_TAG = "RinhaAM";

    private final AtomicBoolean bootstrapHooked = new AtomicBoolean(false);
    private volatile String processName = "";
    private volatile String moduleApkPath = "";
    private volatile String moduleNativeLibDir = "";

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param != null && param.getProcessName() != null ? param.getProcessName() : "";
        try {
            ApplicationInfo info = getModuleApplicationInfo();
            if (info != null) {
                if (info.sourceDir != null && !info.sourceDir.isEmpty()) {
                    moduleApkPath = info.sourceDir;
                } else if (info.publicSourceDir != null) {
                    moduleApkPath = info.publicSourceDir;
                }
                if (info.nativeLibraryDir != null) {
                    moduleNativeLibDir = info.nativeLibraryDir;
                }
            }
        } catch (Throwable ignored) {
        }
        log(
            Log.INFO,
            LOG_TAG,
            "ModernXposedEntry loaded in " + processName
                + "; framework=" + getFrameworkName()
                + " API=" + getApiVersion()
        );
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if (param == null || !TARGET_PACKAGE.equals(param.getPackageName())) {
            return;
        }
        if (!param.isFirstPackage()) {
            return;
        }
        ApplicationInfo appInfo = param.getApplicationInfo();
        String mainProcess = (appInfo != null && appInfo.processName != null && !appInfo.processName.isEmpty())
            ? appInfo.processName
            : param.getPackageName();
        if (!processName.isEmpty() && !mainProcess.equals(processName)) {
            return;
        }
        if (!bootstrapHooked.compareAndSet(false, true)) {
            return;
        }

        final HookBridge bridge = new ModernHookBridge(this);
        final ClassLoader hostClassLoader = param.getClassLoader();
        final String appClassName = appInfo != null ? appInfo.className : null;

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
                        moduleNativeLibDir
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

    private static final class ModernHookBridge implements HookBridge {
        private final XposedModule module;
        private final String frameworkInfo;

        ModernHookBridge(XposedModule module) {
            this.module = module;
            String name = "libxposed";
            int api = 102;
            try {
                String fn = module.getFrameworkName();
                if (fn != null && !fn.isEmpty()) {
                    name = fn;
                }
                api = module.getApiVersion();
            } catch (Throwable ignored) {
            }
            this.frameworkInfo = name + " (libxposed API " + api + ")";
        }

        @Override
        public HookRegistration hook(Member target, MethodHook callback) {
            if (!(target instanceof Executable)) {
                throw new IllegalArgumentException("Hook target must be Executable: " + target);
            }
            final Executable executable = (Executable) target;
            final AtomicBoolean active = new AtomicBoolean(true);
            final XposedInterface.HookHandle handle = module.hook(executable).intercept(chain -> {
                if (!active.get()) {
                    return chain.proceed();
                }
                List<Object> rawArgs = chain.getArgs();
                Object[] args = rawArgs == null ? new Object[0] : rawArgs.toArray(new Object[0]);
                ModernMethodCall call = new ModernMethodCall(executable, chain.getThisObject(), args);
                callback.before(call);
                if (!call.shouldReturnEarly()) {
                    try {
                        call.setInvocationResult(chain.proceed(call.getArguments()));
                    } catch (Throwable error) {
                        call.setInvocationThrowable(error);
                    }
                }
                callback.after(call);
                Throwable thrown = call.getThrowable();
                if (thrown != null) {
                    throw thrown;
                }
                return call.getResult();
            });
            return () -> {
                if (active.compareAndSet(true, false) && handle != null) {
                    try {
                        handle.unhook();
                    } catch (Throwable ignored) {
                    }
                }
            };
        }

        @Override
        public void log(String message, Throwable error) {
            try {
                if (error == null) {
                    module.log(Log.INFO, LOG_TAG, message);
                } else {
                    module.log(Log.ERROR, LOG_TAG, message, error);
                }
            } catch (Throwable ignored) {
                if (error == null) {
                    Log.i(LOG_TAG, message);
                } else {
                    Log.e(LOG_TAG, message, error);
                }
            }
        }

        @Override
        public String getFrameworkInfo() {
            return frameworkInfo;
        }
    }

    private static final class ModernMethodCall implements MethodCall {
        private final Member member;
        private final Object receiver;
        private final Object[] args;
        private boolean returnEarly;
        private Object result;
        private Throwable throwable;

        ModernMethodCall(Member member, Object receiver, Object[] args) {
            this.member = member;
            this.receiver = receiver;
            this.args = args;
        }

        @Override
        public Member getMember() {
            return member;
        }

        @Override
        public Object getReceiver() {
            return receiver;
        }

        @Override
        public Object[] getArguments() {
            return args;
        }

        @Override
        public Object getResult() {
            return result;
        }

        @Override
        public Throwable getThrowable() {
            return throwable;
        }

        @Override
        public void returnResult(Object value) {
            this.result = value;
            this.throwable = null;
            this.returnEarly = true;
        }

        @Override
        public void throwException(Throwable error) {
            this.throwable = error;
            if (error != null) {
                this.returnEarly = true;
            }
        }

        boolean shouldReturnEarly() {
            return returnEarly;
        }

        void setInvocationResult(Object value) {
            this.result = value;
        }

        void setInvocationThrowable(Throwable error) {
            this.throwable = error;
        }
    }
}
