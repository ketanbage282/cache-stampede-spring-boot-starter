package com.github.ketanbage282.cache_stampede_spring_boot_starter;

/** Produces the value on a cache miss. May throw anything. */
@FunctionalInterface
public interface Loader<T> {

    T load() throws Throwable;
}