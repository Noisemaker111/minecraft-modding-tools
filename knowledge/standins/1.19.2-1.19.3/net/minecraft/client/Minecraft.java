package mmt.standin.net.minecraft.client;

import net.minecraft.client.resources.ClientPackSource;

/**
 * In 1.19.2 Minecraft kept the ClientPackSource it put in the repository. In 1.19.3 its
 * constructor still installs that source, but only the repository retains it.
 */
public final class Minecraft {

    private Minecraft() {}

    public static ClientPackSource getClientPackSource(net.minecraft.client.Minecraft self) {
        for (Object source : self.getResourcePackRepository().sources) {
            if (source instanceof ClientPackSource clientSource) {
                return clientSource;
            }
        }
        throw new IllegalStateException("Minecraft's resource pack repository has no client pack source");
    }
}
