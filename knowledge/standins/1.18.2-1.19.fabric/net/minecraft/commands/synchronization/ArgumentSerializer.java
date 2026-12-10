package mmt.standin.net.minecraft.commands.synchronization;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 1.18.2's argument serializer interface. In 1.19, ArgumentTypeInfo serializes templates
 * instead of arguments. ArgumentTypes adapts the old interface at registration.
 */
public interface ArgumentSerializer {

    void serializeToNetwork(ArgumentType argument, FriendlyByteBuf buffer);

    ArgumentType deserializeFromNetwork(FriendlyByteBuf buffer);

    void serializeToJson(ArgumentType argument, JsonObject json);
}
