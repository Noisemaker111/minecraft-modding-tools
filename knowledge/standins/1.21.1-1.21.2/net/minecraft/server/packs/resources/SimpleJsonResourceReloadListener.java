package mmt.standin.net.minecraft.server.packs.resources;

import com.google.gson.Gson;
import com.mojang.serialization.JsonOps;
import java.util.Map;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ExtraCodecs;

/**
 * 1.21.1's SimpleJsonResourceReloadListener(Gson, String) and scanDirectory(ResourceManager, String, Gson, Map) on 1.21.2.
 *
 * Read from both releases: 1.21.1 parsed JSON files in directory into Map<ResourceLocation, JsonElement> using Gson.
 * 1.21.2 switched SimpleJsonResourceReloadListener to take a Codec (or DynamicOps + Codec) and directory, with
 * ExtraCodecs.JSON parsing directly to JsonElement. Passing ExtraCodecs.JSON (and JsonOps.INSTANCE in scanDirectory)
 * produces the exact same Map<ResourceLocation, JsonElement> as 1.21.1.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): SimpleJsonResourceReloadListener now uses Codec instead of Gson.
 */
public abstract class SimpleJsonResourceReloadListener extends net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener {

    public SimpleJsonResourceReloadListener(Gson gson, String directory) {
        super(ExtraCodecs.JSON, directory);
    }

    public static void scanDirectory(ResourceManager resourceManager, String directory, Gson gson, Map output) {
        net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener.scanDirectory(resourceManager, directory, JsonOps.INSTANCE, ExtraCodecs.JSON, output);
    }
}
