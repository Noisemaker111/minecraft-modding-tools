package mmt.standin.net.minecraft.client;

import net.minecraft.client.Options;

/** 1.18.2's setting callback: 1.19 OptionInstance has a value callback, without the old Options and Option parameters. */
@FunctionalInterface
public interface CycleOption$OptionSetter<T> {

    void accept(Options options, Option option, T value);
}
