package mmt.standin.net.minecraft.world.item.crafting;

import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.serialization.JsonOps;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;

/**
 * 1.20.1 RecipeManager.fromJson returned the parsed recipe directly. In 1.20.2 the manager's parser
 * is protected and puts the recipe and its resource id in a RecipeHolder. Both versions resolve the
 * JSON's type through the recipe serializer registry and report an unknown serializer as invalid JSON.
 * The 1.20.2 parser decodes with the serializer's codec because the manager now owns the id.
 * Fabric's 1.20.2 update notes (https://fabricmc.net/2023/09/12/1202.html) describe the move to codecs.
 */
public final class RecipeManager {

    private RecipeManager() {}

    public static Recipe fromJson(ResourceLocation id, JsonObject json) {
        String type = GsonHelper.getAsString(json, "type");
        Optional<?> registered = BuiltInRegistries.RECIPE_SERIALIZER.getOptional(new ResourceLocation(type));
        RecipeSerializer serializer = (RecipeSerializer) registered
            .orElseThrow(() -> new JsonSyntaxException("Invalid or unsupported recipe type '" + type + "'"));
        Function<String, JsonSyntaxException> invalidJson = JsonSyntaxException::new;
        return (Recipe) Util.getOrThrow(serializer.codec().parse(JsonOps.INSTANCE, json), invalidJson);
    }
}
