package mmt.standin.net.minecraft.world.item.crafting;

import com.google.gson.JsonElement;
import com.google.gson.JsonSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.function.Function;
import net.minecraft.Util;

/**
 * 1.20.1 Ingredient.fromJson read an item, a tag, or a list of alternatives. The overload without
 * a flag accepted an empty array. In 1.20.2, CODEC and CODEC_NONEMPTY decode those two forms of
 * the same JSON grammar. Fabric's 1.20.2 update notes describe the switch to codecs.
 */
public final class Ingredient {

    private Ingredient() {}

    public static net.minecraft.world.item.crafting.Ingredient fromJson(JsonElement json) {
        return fromJson(json, true);
    }

    public static net.minecraft.world.item.crafting.Ingredient fromJson(JsonElement json, boolean allowEmpty) {
        if (json == null || json.isJsonNull()) {
            throw new JsonSyntaxException("Item cannot be null");
        }
        Codec codec = allowEmpty ? net.minecraft.world.item.crafting.Ingredient.CODEC : net.minecraft.world.item.crafting.Ingredient.CODEC_NONEMPTY;
        Function<String, JsonSyntaxException> invalidJson = JsonSyntaxException::new;
        return (net.minecraft.world.item.crafting.Ingredient) Util.getOrThrow(codec.parse(JsonOps.INSTANCE, json), invalidJson);
    }
}
