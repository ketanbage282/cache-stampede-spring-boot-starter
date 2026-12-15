package com.github.ketanbage282.cache_stampede_spring_boot_starter;

public enum WaitTimeoutMode {
    /** If waiting for another caller's load times out, load the value in this caller. */
    LOAD,
    /** If waiting for another caller's load times out, throw an exception. */
    FAIL
}