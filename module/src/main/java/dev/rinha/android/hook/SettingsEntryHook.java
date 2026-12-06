package dev.rinha.android.hook;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import dev.rinha.android.ModuleBuildInfo;
import dev.rinha.android.export.ExportCoordinator;
import dev.rinha.android.i18n.RinhaStrings;
import dev.rinha.android.runtime.HookRegistration;
import dev.rinha.android.runtime.MethodCall;
import dev.rinha.android.runtime.MethodHook;
import dev.rinha.android.runtime.ModuleContext;
import dev.rinha.android.runtime.ModuleFeature;
import dev.rinha.android.storage.ModuleConfigStore;
import dev.rinha.android.ui.ExportDialogs;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Injects a standalone "Rinha" entry row into Apple Music's native Settings screen
 * ({@code SettingsViewModel.getPreferenceItems}) via pure structural reflection.
 *
 * Never mutates Apple Music's returned list and only deduplicates its own
 * {@link RinhaEntryHandler} row, ensuring 100% conflict-free coexistence if AM++
 * or other modules are enabled simultaneously.
 */
public final class SettingsEntryHook implements ModuleFeature {
    private static final String SETTINGS_VM_CLASS =
        "com.apple.android.music.settings2.model.SettingsViewModel";
    private static final int CATEGORY_MASK_NO_TITLE_NO_FOOTER = 0x3B;
    private static final int ACTION_ROW_MASK_CUSTOM_ENABLED = 0x142;

    private final ModuleContext runtime;
    private final ModuleConfigStore configStore;
    private final ExportCoordinator coordinator;
    private final DownloadQualityHook downloadQualityHook;
    private final List<ModuleFeature> allFeatures;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<HookRegistration> registrations = new ArrayList<>();
    private final Map<Object, Boolean> activeVms = Collections.synchronizedMap(new WeakHashMap<>());

    private volatile boolean installed;
    private Contract contract;

    public SettingsEntryHook(
        ModuleContext runtime,
        ModuleConfigStore configStore,
        ExportCoordinator coordinator,
        DownloadQualityHook downloadQualityHook,
        List<ModuleFeature> allFeatures
    ) {
        this.runtime = runtime;
        this.configStore = configStore;
        this.coordinator = coordinator;
        this.downloadQualityHook = downloadQualityHook;
        this.allFeatures = allFeatures;
    }

    @Override
    public String id() {
        return "settings-entry";
    }

    @Override
    public String displayName() {
        return RinhaStrings.featureSettingsEntryName();
    }

    @Override
    public boolean isActive() {
        return installed;
    }

    @Override
    public String statusSummary() {
        return installed ? RinhaStrings.featureSettingsEntryActive() : RinhaStrings.featureInactive();
    }

    @Override
    public void install(ModuleContext context) {
        if (installed) {
            return;
        }
        try {
            this.contract = Contract.resolve(runtime.getHostClassLoader());
            registrations.add(runtime.getHooks().hook(
                contract.getPreferenceItems,
                new MethodHook() {
                    @Override
                    public void after(MethodCall call) {
                        if (call.getThrowable() != null) {
                            return;
                        }
                        try {
                            Object transformed = transformSettingsItems(call.getReceiver(), call.getResult());
                            if (transformed != null && transformed != call.getResult()) {
                                call.returnResult(transformed);
                            }
                        } catch (Throwable error) {
                            runtime.log("SettingsViewModel.getPreferenceItems hook error", error);
                        }
                    }
                }
            ));
            installed = true;
            runtime.log("Installed native SettingsViewModel Rinha entry row", null);
        } catch (Throwable error) {
            uninstall();
            runtime.log("SettingsViewModel entry integration skipped (unsupported host build)", error);
        }
    }

    @Override
    public void uninstall() {
        installed = false;
        for (HookRegistration reg : registrations) {
            try {
                reg.close();
            } catch (Throwable ignored) {
            }
        }
        registrations.clear();
        activeVms.clear();
    }

    private Object transformSettingsItems(Object vm, Object originalResult) throws Exception {
        if (contract == null || !(originalResult instanceof List)) {
            return originalResult;
        }
        List<?> originalCategories = (List<?>) originalResult;
        // Apple Music returns an empty list before preferencesStateFlow initializes; keep native.
        if (originalCategories.isEmpty()) {
            return originalResult;
        }
        if (vm != null) {
            activeVms.put(vm, Boolean.TRUE);
        }

        Object rinhaCategory = buildRinhaCategory();
        List<Object> merged = new ArrayList<>(originalCategories.size() + 1);
        merged.add(rinhaCategory);
        for (Object cat : originalCategories) {
            if (!isRinhaCategory(cat)) {
                merged.add(cat);
            }
        }
        return merged;
    }

    private Object buildRinhaCategory() throws Exception {
        Object callback = Proxy.newProxyInstance(
            runtime.getHostClassLoader(),
            new Class<?>[] {contract.function0Class},
            new RinhaEntryHandler(contract.kotlinUnit, this::openModuleHub, runtime)
        );
        String qualityTag = configStore.isAskDownloadQuality()
            ? RinhaStrings.settingsRowAskTag()
            : configStore.getDefaultDownloadQuality().shortLabel();
        String subtitle = qualityTag + " · " + configStore.compactDirectoryLabel();
        Object row = contract.actionCtor.newInstance(
            RinhaStrings.settingsRowTitle(),
            subtitle,
            true,
            "v" + ModuleBuildInfo.VERSION_NAME,
            null,
            callback,
            ACTION_ROW_MASK_CUSTOM_ENABLED
        );
        return contract.categoryCtor.newInstance(
            null,
            Collections.singletonList(row),
            null,
            CATEGORY_MASK_NO_TITLE_NO_FOOTER
        );
    }

    private boolean isRinhaCategory(Object value) {
        if (value == null || !contract.categoryClass.isInstance(value)) {
            return false;
        }
        try {
            Object rowsObj = contract.categoryItemsField.get(value);
            if (!(rowsObj instanceof List)) {
                return false;
            }
            List<?> rows = (List<?>) rowsObj;
            if (rows.size() != 1) {
                return false;
            }
            Object row = rows.get(0);
            if (row == null || !contract.actionClass.isInstance(row)) {
                return false;
            }
            Object cb = contract.actionCallbackField.get(row);
            return cb != null
                && Proxy.isProxyClass(cb.getClass())
                && Proxy.getInvocationHandler(cb) instanceof RinhaEntryHandler;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void openModuleHub() {
        mainHandler.post(() -> {
            Activity activity = runtime.getActivityTracker().getResumedActivity();
            if (activity == null) {
                coordinator.postUserFeedback(RinhaStrings.errOpenHubNoActivity());
                return;
            }
            boolean nativeAtmos = downloadQualityHook != null
                ? downloadQualityHook.isDeviceNativeAtmosSupported()
                : DownloadQualityHook.probeNativeAtmosSupport(runtime.getHostClassLoader());
            coordinator.ensureScannedAsync();
            ExportDialogs.showModuleHubDialog(
                activity,
                runtime,
                configStore,
                coordinator,
                nativeAtmos,
                allFeatures
            );
        });
    }

    private static final class RinhaEntryHandler implements InvocationHandler {
        private final Object unit;
        private final Runnable onOpen;
        private final ModuleContext runtime;

        RinhaEntryHandler(Object unit, Runnable onOpen, ModuleContext runtime) {
            this.unit = unit;
            this.onOpen = onOpen;
            this.runtime = runtime;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("invoke".equals(name) && method.getParameterCount() == 0) {
                try {
                    if (onOpen != null) {
                        onOpen.run();
                    }
                } catch (Throwable error) {
                    runtime.log("Rinha settings entry click error", error);
                }
                return unit;
            }
            if ("equals".equals(name) && method.getParameterCount() == 1) {
                return proxy == args[0];
            }
            if ("hashCode".equals(name) && method.getParameterCount() == 0) {
                return System.identityHashCode(proxy);
            }
            if ("toString".equals(name) && method.getParameterCount() == 0) {
                return "rinha_standalone_settings_entry";
            }
            return unit;
        }
    }

    private static final class Contract {
        final Method getPreferenceItems;
        final Class<?> function0Class;
        final Object kotlinUnit;
        final Class<?> categoryClass;
        final Constructor<?> categoryCtor;
        final Field categoryItemsField;
        final Class<?> actionClass;
        final Constructor<?> actionCtor;
        final Field actionCallbackField;

        private Contract(
            Method getPreferenceItems,
            Class<?> function0Class,
            Object kotlinUnit,
            Class<?> categoryClass,
            Constructor<?> categoryCtor,
            Field categoryItemsField,
            Class<?> actionClass,
            Constructor<?> actionCtor,
            Field actionCallbackField
        ) {
            this.getPreferenceItems = getPreferenceItems;
            this.function0Class = function0Class;
            this.kotlinUnit = kotlinUnit;
            this.categoryClass = categoryClass;
            this.categoryCtor = categoryCtor;
            this.categoryItemsField = categoryItemsField;
            this.actionClass = actionClass;
            this.actionCtor = actionCtor;
            this.actionCallbackField = actionCallbackField;
        }

        static Contract resolve(ClassLoader loader) throws Exception {
            Class<?> settingsVmClass = loader.loadClass(SETTINGS_VM_CLASS);

            Method getPrefItems = null;
            for (Method m : settingsVmClass.getDeclaredMethods()) {
                if ("getPreferenceItems".equals(m.getName())
                    && !Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == List.class) {
                    getPrefItems = m;
                    getPrefItems.setAccessible(true);
                    break;
                }
            }
            if (getPrefItems == null) {
                throw new NoSuchMethodException("SettingsViewModel.getPreferenceItems not found");
            }

            Method getDataCategory = null;
            for (Method m : settingsVmClass.getDeclaredMethods()) {
                if ("getDataCategory".equals(m.getName())
                    && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 1) {
                    getDataCategory = m;
                    break;
                }
            }
            if (getDataCategory == null) {
                throw new NoSuchMethodException("SettingsViewModel.getDataCategory not found");
            }
            Class<?> function0Class = getDataCategory.getParameterTypes()[0];
            Class<?> categoryClass = getDataCategory.getReturnType();

            Class<?> unitClass = loader.loadClass("kotlin.Unit");
            Object kotlinUnit = null;
            for (Field f : unitClass.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == unitClass) {
                    f.setAccessible(true);
                    kotlinUnit = f.get(null);
                    if (kotlinUnit != null) {
                        break;
                    }
                }
            }
            if (kotlinUnit == null) {
                throw new IllegalStateException("kotlin.Unit singleton not found");
            }

            Constructor<?> categoryCtor = categoryClass.getDeclaredConstructor(
                String.class, List.class, CharSequence.class, Integer.TYPE
            );
            categoryCtor.setAccessible(true);
            Field categoryItemsField = firstFieldOfType(categoryClass, List.class);

            Class<?> modelOuter = categoryClass.getEnclosingClass();
            if (modelOuter == null) {
                throw new IllegalStateException("Category enclosing class missing");
            }
            Class<?> actionClass = null;
            Constructor<?> actionCtor = null;
            for (Class<?> nested : modelOuter.getDeclaredClasses()) {
                for (Class<?> rowCandidate : nested.getDeclaredClasses()) {
                    for (Constructor<?> c : rowCandidate.getDeclaredConstructors()) {
                        Class<?>[] p = c.getParameterTypes();
                        if (p.length == 7
                            && p[0] == String.class
                            && p[1] == String.class
                            && p[2] == Boolean.TYPE
                            && p[3] == String.class
                            && !p[4].isPrimitive()
                            && p[5] == function0Class
                            && p[6] == Integer.TYPE) {
                            c.setAccessible(true);
                            actionClass = rowCandidate;
                            actionCtor = c;
                            break;
                        }
                    }
                    if (actionCtor != null) {
                        break;
                    }
                }
                if (actionCtor != null) {
                    break;
                }
            }
            if (actionClass == null || actionCtor == null) {
                throw new NoSuchMethodException("Settings action row constructor not found");
            }
            Field actionCallbackField = firstFieldOfType(actionClass, function0Class);

            return new Contract(
                getPrefItems,
                function0Class,
                kotlinUnit,
                categoryClass,
                categoryCtor,
                categoryItemsField,
                actionClass,
                actionCtor,
                actionCallbackField
            );
        }

        private static Field firstFieldOfType(Class<?> cls, Class<?> type) throws NoSuchFieldException {
            for (Field f : cls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == type) {
                    f.setAccessible(true);
                    return f;
                }
            }
            throw new NoSuchFieldException("No field of type " + type.getName() + " on " + cls.getName());
        }
    }
}
