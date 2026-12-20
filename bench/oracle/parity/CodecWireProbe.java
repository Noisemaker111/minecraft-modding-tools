import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.NbtAccounterException;
import net.minecraft.nbt.ReportedNbtException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.io.EOFException;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;

public final class CodecWireProbe {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        check("fromCodec", ByteBufCodecs.fromCodec(Codec.STRING), Function.identity());
        check("fromCodecTrusted", ByteBufCodecs.fromCodecTrusted(Codec.STRING), Function.identity());
        check("fromCodecWithRegistries", ByteBufCodecs.fromCodecWithRegistries(Codec.STRING), CodecWireProbe::withRegistries);
        check("fromCodecWithRegistriesTrusted", ByteBufCodecs.fromCodecWithRegistriesTrusted(Codec.STRING), CodecWireProbe::withRegistries);
        checkLimit();
    }

    private static RegistryFriendlyByteBuf withRegistries(ByteBuf buffer) {
        return new RegistryFriendlyByteBuf(buffer, RegistryAccess.EMPTY);
    }

    private static <B extends ByteBuf> void check(
            String name, StreamCodec<B, String> codec, Function<ByteBuf, B> wrap) {
        B buffer = wrap.apply(Unpooled.buffer());
        B malformed = wrap.apply(Unpooled.wrappedBuffer(new byte[] {8, 0, 3, 'a'}));
        B wrongType = wrap.apply(Unpooled.wrappedBuffer(new byte[] {3, 0, 0, 0, 1, 42}));
        try {
            codec.encode(buffer, "abc");
            byte[] payload = new byte[buffer.writerIndex()];
            buffer.getBytes(0, payload);
            buffer.writeByte(42);
            if (!codec.decode(buffer).equals("abc")) throw new AssertionError(name);
            int consumed = buffer.readerIndex();
            if (consumed != payload.length || buffer.readUnsignedByte() != 42) throw new AssertionError(name);
            String hex = HexFormat.of().formatHex(payload);
            if (!hex.equals("080003616263")) throw new AssertionError(name + ": " + hex);
            System.out.println(name + " " + hex + " consumed=" + consumed);
            try {
                codec.decode(malformed);
                throw new AssertionError(name + " accepted a truncated tag");
            } catch (ReportedNbtException expected) {
                if (!(expected.getCause() instanceof EOFException) || malformed.readerIndex() != 3) {
                    throw new AssertionError(name, expected);
                }
                System.out.println(name + " malformed " + expected.getClass().getName()
                        + " cause=" + expected.getCause().getClass().getName() + " reader=3");
            }
            try {
                codec.decode(wrongType);
                throw new AssertionError(name + " accepted an int tag as a string");
            } catch (DecoderException expected) {
                if (wrongType.readerIndex() != 5 || wrongType.readUnsignedByte() != 42) {
                    throw new AssertionError(name, expected);
                }
                System.out.println(name + " wrong-type " + expected.getClass().getName() + " reader=5");
            }
        } finally {
            wrongType.release();
            malformed.release();
            buffer.release();
        }
    }

    private static void checkLimit() {
        Codec<List<String>> codec = Codec.STRING.listOf();
        var trusted = ByteBufCodecs.fromCodecTrusted(codec);
        var limited = ByteBufCodecs.fromCodec(codec);
        List<String> value = Collections.nCopies(40, "a".repeat(60_000));
        ByteBuf buffer = Unpooled.buffer();
        try {
            trusted.encode(buffer, value);
            int size = buffer.writerIndex();
            if (!trusted.decode(buffer).equals(value) || buffer.readerIndex() != size) {
                throw new AssertionError("trusted list did not round trip");
            }
            buffer.readerIndex(0);
            try {
                limited.decode(buffer);
                throw new AssertionError("limited codec accepted an oversized tag");
            } catch (NbtAccounterException expected) {
                if (buffer.readerIndex() != 1_080_042 || size != 2_400_086) {
                    throw new AssertionError(expected);
                }
                System.out.println("limit " + expected.getClass().getName()
                        + " reader=" + buffer.readerIndex() + " trusted=" + size);
            }
        } finally {
            buffer.release();
        }
    }
}
