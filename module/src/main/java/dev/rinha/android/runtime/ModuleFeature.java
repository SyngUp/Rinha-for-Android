package dev.rinha.android.runtime;

/**
 * Pluggable feature unit inside the standalone Rinha Apple Music module.
 * Each feature installs with fail-open isolation so future am-hook capabilities
 * (e.g., ALAC verification, Dolby Atmos JOC rendering, motion cover export,
 * lyrics enhancements) can be added cleanly alongside existing features.
 */
public interface ModuleFeature {
    String id();

    String displayName();

    void install(ModuleContext context);

    void uninstall();

    boolean isActive();

    String statusSummary();
}
