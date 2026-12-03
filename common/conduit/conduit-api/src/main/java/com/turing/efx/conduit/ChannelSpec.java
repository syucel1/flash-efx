package com.turing.efx.conduit;

import java.util.Objects;

/**
 * A named channel and the codec of the one message type it carries.
 * Names follow the catalogue in design doc 04, e.g. {@code price.spot-ladder}.
 */
public record ChannelSpec<T>(String name, Codec<T> codec) {

    public ChannelSpec {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(codec, "codec");
        if (!name.matches("[a-z0-9][a-z0-9.\\-]*")) {
            throw new IllegalArgumentException("bad channel name: " + name);
        }
    }

    public static <T> ChannelSpec<T> of(String name, Codec<T> codec) {
        return new ChannelSpec<>(name, codec);
    }
}
