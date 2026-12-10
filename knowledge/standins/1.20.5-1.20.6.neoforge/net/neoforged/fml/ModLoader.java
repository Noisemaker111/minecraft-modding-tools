package mmt.standin.net.neoforged.fml;

/** FancyModLoader 3.0.18's addWarning now adds a warning-severity issue in FancyModLoader 3.0.45. */
public final class ModLoader {
    private ModLoader() {}

    public static void addWarning(ModLoadingWarning warning) {
        net.neoforged.fml.ModLoader.addLoadingIssue(warning.loadingIssue());
    }
}
