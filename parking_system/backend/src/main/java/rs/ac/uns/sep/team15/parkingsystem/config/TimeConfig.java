package rs.ac.uns.sep.team15.parkingsystem.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    // Tariffs and charging hours follow the street signs in Serbia (ADR 0012).
    @Bean
    ZoneId zoneId() {
        return ZoneId.of("Europe/Belgrade");
    }
}
