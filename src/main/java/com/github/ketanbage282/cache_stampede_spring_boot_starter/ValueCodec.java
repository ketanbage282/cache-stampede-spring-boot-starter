package com.github.ketanbage282.cache_stampede_spring_boot_starter;

/** Turns cached values into bytes and back. Replace it with your own bean to avoid JDK serialization. */
public interface ValueCodec {

    byte[] encode(Object value);

    Object decode(byte[] bytes);
}