package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Thrown when waiting for another caller to load a value takes too long (on-wait-timeout: FAIL). */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class CacheLoadTimeoutException extends RuntimeException {

    public CacheLoadTimeoutException(String key) {
        super("Timed out waiting for the value of '" + key + "' to be loaded");
    }
}