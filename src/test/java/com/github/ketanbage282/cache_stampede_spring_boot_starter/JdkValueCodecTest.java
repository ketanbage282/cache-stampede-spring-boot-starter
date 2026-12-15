package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.Serializable;

import org.junit.jupiter.api.Test;

class JdkValueCodecTest {

    record Event(String id, int seats) implements Serializable {
    }

    private final JdkValueCodec codec = new JdkValueCodec();

    @Test
    void roundTripsAString() {
        assertThat(codec.decode(codec.encode("hello"))).isEqualTo("hello");
    }

    @Test
    void roundTripsARecord() {
        Event event = new Event("e-1", 120);

        assertThat(codec.decode(codec.encode(event))).isEqualTo(event);
    }

    @Test
    void rejectsAValueThatIsNotSerializable() {
        assertThatThrownBy(() -> codec.encode(new Object()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Serializable");
    }

    @Test
    void garbageBytesFailToDecode() {
        assertThatThrownBy(() -> codec.decode(new byte[] {1, 2, 3}))
                .isInstanceOf(IllegalStateException.class);
    }
}