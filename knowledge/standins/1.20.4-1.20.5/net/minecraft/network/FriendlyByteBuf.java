package mmt.standin.net.minecraft.network;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.item.ItemStack;

/**
 * 1.20.4's FriendlyByteBuf item and component methods on 1.20.5.
 *
 * Read from both releases: 1.20.4's writeComponent wrote the component as NBT through ComponentSerialization.CODEC with
 * NbtOps (writeWithCodec), and readComponent read it back the same way with a 2 MiB NBT quota
 * (readWithCodec(NbtOps.INSTANCE, CODEC, NbtAccounter.create(2097152))). 1.20.5 moved components to stream codecs that
 * need a RegistryFriendlyByteBuf (ComponentSerialization.STREAM_CODEC, NBT through the registries' ops), and dropped the
 * two methods; FriendlyByteBuf keeps readWithCodec and writeWithCodec, and ComponentSerialization.CODEC is still the
 * component codec. So the old methods write and read the same bytes as before, which a mod's own packets need on both
 * ends.
 *
 * readItem/writeItem included empty stacks and serialized the stack's extra data. Use OPTIONAL_STREAM_CODEC on both
 * ends of the ported connection so the item and all its data components travel together. A registry-friendly buffer
 * already has the connection registries. Other buffers get the built-in registries, which the old item methods used.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "readComponent, readComponentTrusted, writeComponent -> ComponentSerialization#STREAM_CODEC, TRUSTED_STREAM_CODEC".
 */
public final class FriendlyByteBuf {

    private FriendlyByteBuf() {}

    public static Component readComponent(net.minecraft.network.FriendlyByteBuf self) {
        return (Component) self.readWithCodec(NbtOps.INSTANCE, ComponentSerialization.CODEC, NbtAccounter.create(2097152L));
    }

    public static net.minecraft.network.FriendlyByteBuf writeComponent(net.minecraft.network.FriendlyByteBuf self, Component component) {
        return self.writeWithCodec(NbtOps.INSTANCE, ComponentSerialization.CODEC, component);
    }

    public static ItemStack readItem(net.minecraft.network.FriendlyByteBuf self) {
        return (ItemStack) ItemStack.OPTIONAL_STREAM_CODEC.decode(withRegistries(self));
    }

    public static net.minecraft.network.FriendlyByteBuf writeItem(net.minecraft.network.FriendlyByteBuf self, ItemStack stack) {
        ItemStack.OPTIONAL_STREAM_CODEC.encode(withRegistries(self), stack);
        return self;
    }

    private static RegistryFriendlyByteBuf withRegistries(net.minecraft.network.FriendlyByteBuf self) {
        if (self instanceof RegistryFriendlyByteBuf registries) {
            return registries;
        }
        return new RegistryFriendlyByteBuf(self, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }
}
