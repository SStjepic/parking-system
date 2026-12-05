package rs.ac.uns.sep.team15.parkingsystem.support;

import java.time.Instant;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the application Clock. Tests set it in {@code @BeforeEach}, because the context is shared. */
@TestConfiguration
public class TestClockConfig {

    @Bean
    @Primary
    MutableClock testClock() {
        return new MutableClock(Instant.parse("2027-01-15T10:00:00Z"));
    }
}
