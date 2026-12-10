package mmt.standin.net.minecraft.commands.synchronization;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import net.fabricmc.fabric.api.command.v2.ArgumentTypeRegistry;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.Registry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.18.2's ArgumentTypes.register on 1.19 Fabric.
 *
 * The old method put a serializer in lookup tables keyed by argument class and id. In 1.19 Fabric's
 * ArgumentTypeRegistry registers the new ArgumentTypeInfo by class and id. Its template holds the argument the
 * legacy serializer already unpacked or decoded, and writes it through the same legacy serializer.
 */
public final class ArgumentTypes {

    private ArgumentTypes() {}

    public static void register(String name, Class argumentClass, ArgumentSerializer serializer) {
        ResourceLocation id = new ResourceLocation(name);
        if (ArgumentTypeInfos.isClassRecognized(argumentClass) || Registry.COMMAND_ARGUMENT_TYPE.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate command argument type " + name + " (" + argumentClass.getName() + ")");
        }
        ArgumentTypeRegistry.registerArgumentType(id, argumentClass, new LegacyInfo(serializer));
    }

    private static final class LegacyInfo implements ArgumentTypeInfo {

        private final ArgumentSerializer serializer;

        LegacyInfo(ArgumentSerializer serializer) {
            this.serializer = serializer;
        }

        @Override
        public void serializeToNetwork(ArgumentTypeInfo.Template template, FriendlyByteBuf buffer) {
            serializer.serializeToNetwork(((LegacyTemplate) template).argument(), buffer);
        }

        @Override
        public ArgumentTypeInfo.Template deserializeFromNetwork(FriendlyByteBuf buffer) {
            return new LegacyTemplate(this, serializer.deserializeFromNetwork(buffer));
        }

        @Override
        public void serializeToJson(ArgumentTypeInfo.Template template, JsonObject json) {
            serializer.serializeToJson(((LegacyTemplate) template).argument(), json);
        }

        @Override
        public ArgumentTypeInfo.Template unpack(ArgumentType argument) {
            return new LegacyTemplate(this, argument);
        }
    }

    private record LegacyTemplate(ArgumentTypeInfo type, ArgumentType argument) implements ArgumentTypeInfo.Template {

        @Override
        public ArgumentType instantiate(CommandBuildContext context) {
            return argument;
        }
    }
}
