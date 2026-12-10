package mmt.standin.net.minecraft.data.recipes;

import com.google.gson.JsonObject;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeSerializer;

/**
 * 1.20.2's FinishedRecipe describes data generators that add their fields to a JSON object with a registered serializer
 * id. In 1.20.3, RecipeOutput accepts a recipe, its id and advancement separately and encodes the recipe through its
 * codec, as described in Fabric's 1.20.3 update post (https://fabricmc.net/2023/11/30/1203.html). Keep the old interface
 * for generators and callers that still exchange the old representation.
 */
public interface FinishedRecipe {

    void serializeRecipeData(JsonObject json);

    default JsonObject serializeRecipe() {
        JsonObject json = new JsonObject();
        json.addProperty("type", BuiltInRegistries.RECIPE_SERIALIZER.getKey(type()).toString());
        serializeRecipeData(json);
        return json;
    }

    ResourceLocation id();

    RecipeSerializer type();

    AdvancementHolder advancement();
}
