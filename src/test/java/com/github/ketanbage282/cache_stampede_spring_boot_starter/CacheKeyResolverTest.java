package com.github.ketanbage282.cache_stampede_spring_boot_starter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;

class CacheKeyResolverTest {

    private final CacheKeyResolver resolver = new CacheKeyResolver();

    static class Show {
        private final String id;

        Show(String id) {
            this.id = id;
        }

        public String getId() {
            return id;
        }
    }

    static class Target {
        public void byName(String eventId, String city) { }

        public void byIndex(String first) { }

        public void byProperty(Show show) { }
    }

    private static Method method(String name, Class<?>... types) throws Exception {
        return Target.class.getMethod(name, types);
    }

    @Test
    void resolvesAParameterByName() throws Exception {
        String key = resolver.resolve("#eventId + ':' + #city",
                method("byName", String.class, String.class), new Object[] {"e1", "blr"}, new Target());

        assertThat(key).isEqualTo("e1:blr");
    }

    @Test
    void resolvesAParameterByIndex() throws Exception {
        String key = resolver.resolve("'p:' + #p0",
                method("byIndex", String.class), new Object[] {"x"}, new Target());

        assertThat(key).isEqualTo("p:x");
    }

    @Test
    void resolvesAPropertyOfAParameter() throws Exception {
        String key = resolver.resolve("'show:' + #show.id",
                method("byProperty", Show.class), new Object[] {new Show("s-9")}, new Target());

        assertThat(key).isEqualTo("show:s-9");
    }

    @Test
    void emptyKeyIsRejected() throws Exception {
        assertThatThrownBy(() -> resolver.resolve("''",
                method("byIndex", String.class), new Object[] {"x"}, new Target()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}