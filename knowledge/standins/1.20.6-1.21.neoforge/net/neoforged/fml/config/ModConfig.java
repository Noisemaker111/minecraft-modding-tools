package mmt.standin.net.neoforged.fml.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.neoforged.fml.config.IConfigSpec;

/**
 * FML 3.0.45 (NeoForge 20.6.144) returned the live, nullable CommentedConfig.
 * FML 4.0.23 (NeoForge 21.0.167) stores the same data in the nullable loaded
 * configuration.
 */
public final class ModConfig {
    private ModConfig() {}

    public static CommentedConfig getConfigData(net.neoforged.fml.config.ModConfig self) {
        IConfigSpec.ILoadedConfig loaded = self.getLoadedConfig();
        return loaded == null ? null : loaded.config();
    }
}
