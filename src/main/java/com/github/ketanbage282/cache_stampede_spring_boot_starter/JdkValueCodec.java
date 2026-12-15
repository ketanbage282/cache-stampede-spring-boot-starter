package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.io.Serializable;

/** Default codec: plain JDK serialization. Cached values must implement Serializable. */
public class JdkValueCodec implements ValueCodec {

    @Override
    public byte[] encode(Object value) {
        if (!(value instanceof Serializable)) {
            throw new IllegalArgumentException("Cannot cache " + value.getClass().getName()
                    + ": cached values must implement java.io.Serializable (or provide your own ValueCodec bean)");
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             ObjectOutputStream stream = new ObjectOutputStream(out)) {
            stream.writeObject(value);
            stream.flush();
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot serialize " + value.getClass().getName()
                    + ": all fields of a cached value must be Serializable", e);
        }
    }

    @Override
    public Object decode(byte[] bytes) {
        try (ObjectInputStream stream = new ContextClassLoaderObjectInputStream(new ByteArrayInputStream(bytes))) {
            return stream.readObject();
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Cannot deserialize the cached value", e);
        }
    }

    /** Resolves classes with the application's class loader, which matters with devtools and fat jars. */
    private static final class ContextClassLoaderObjectInputStream extends ObjectInputStream {

        ContextClassLoaderObjectInputStream(InputStream in) throws IOException {
            super(in);
        }

        @Override
        protected Class<?> resolveClass(ObjectStreamClass desc) throws IOException, ClassNotFoundException {
            ClassLoader loader = Thread.currentThread().getContextClassLoader();
            if (loader != null) {
                try {
                    return Class.forName(desc.getName(), false, loader);
                } catch (ClassNotFoundException ignored) {
                    // fall back to the default resolution below
                }
            }
            return super.resolveClass(desc);
        }
    }
}