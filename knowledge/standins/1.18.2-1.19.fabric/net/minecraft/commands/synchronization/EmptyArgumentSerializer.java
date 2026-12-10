package mmt.standin.net.minecraft.commands.synchronization;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 1.18.2's EmptyArgumentSerializer, which writes no parameters and creates the argument from a supplier.
 * 1.19 calls this a context-free singleton argument type. Keep the old supplier for the legacy serializer interface.
 */
public class EmptyArgumentSerializer implements ArgumentSerializer {

    private final Supplier constructor;

    public EmptyArgumentSerializer(Supplier constructor) {
        this.constructor = constructor;
    }

    @Override
    public void serializeToNetwork(ArgumentType argument, FriendlyByteBuf buffer) {}

    @Override
    public ArgumentType deserializeFromNetwork(FriendlyByteBuf buffer) {
        return (ArgumentType) constructor.get();
    }

    @Override
    public void serializeToJson(ArgumentType argument, JsonObject json) {}
}
