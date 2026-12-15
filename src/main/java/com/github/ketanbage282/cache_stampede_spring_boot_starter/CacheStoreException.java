package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Thrown when the cache store (Redis) cannot be reached and on-store-failure is FAIL_CLOSED. */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class CacheStoreException extends RuntimeException {

    public CacheStoreException(String message, Throwable cause) {
        super(message, cause);
    }
}