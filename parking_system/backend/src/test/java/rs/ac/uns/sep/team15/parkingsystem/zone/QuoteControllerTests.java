package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class QuoteControllerTests {

    // Monday 17:30 in Belgrade (UTC+1).
    private static final Instant MON_17_30 = Instant.parse("2027-01-18T16:30:00Z");
    private static final String GREEN_DAY_TARIFF = "b0000000-0000-4000-8000-000000000003";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private UserRepository users;

    @Autowired
    private ParkingZoneRepository zones;

    @Autowired
    private PricingService pricing;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<ParkingZone> created = new ArrayList<>();
    private TestUser alice;

    @BeforeEach
    void setUp() {
        clock.set(MON_17_30);
        alice = TestUsers.create(users);
    }

    @AfterEach
    void tearDown() {
        zones.deleteAll(created);
    }

    @Test
    void quoteMatchesPricingServiceForClockNow() throws Exception {
        quote(ZoneControllerTests.GREEN, 120)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zoneId").value(ZoneControllerTests.GREEN))
                .andExpect(jsonPath("$.durationMin").value(120))
                .andExpect(jsonPath("$.price.amount").value("200.00"))
                .andExpect(jsonPath("$.price.currency").value("RSD"))
                .andExpect(jsonPath("$.tariffId").value(GREEN_DAY_TARIFF))
                .andExpect(jsonPath("$.startsAt").value(MON_17_30.toString()));

        ParkingZone green = zones.findByIdAndActiveTrue(UUID.fromString(ZoneControllerTests.GREEN)).orElseThrow();
        assertThat(pricing.price(green, MON_17_30, 120).price()).isEqualTo(new Money(new BigDecimal("200.00"), "RSD"));
    }

    @Test
    void quoteFollowsTheClockAcrossTariffBoundary() throws Exception {
        clock.set(Instant.parse("2027-01-18T17:00:00Z"));

        quote(ZoneControllerTests.GREEN, 120)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price.amount").value("140.00"));
    }

    @Test
    void quoteSavesNothing() throws Exception {
        List<Long> before = rowCounts();

        quote(ZoneControllerTests.GREEN, 60).andExpect(status().isOk());

        assertThat(rowCounts()).isEqualTo(before);
    }

    @Test
    void rejectsDurationOutsideZoneRange() throws Exception {
        quote(ZoneControllerTests.GREEN, 240)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Duration must be between 1 and 3 hours in this zone"));
        quote(ZoneControllerTests.RED, 120)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Duration must be 1 hour in this zone"));
    }

    @Test
    void rejectsDurationThatIsNotWholeHours() throws Exception {
        quote(ZoneControllerTests.GREEN, 90)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PricingService.WHOLE_HOURS));
    }

    @Test
    void rejectsStartOutsideChargingHours() throws Exception {
        clock.set(Instant.parse("2027-01-18T20:00:00Z")); // Monday 21:00

        quote(ZoneControllerTests.GREEN, 60)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PricingService.FREE));
    }

    @Test
    void rejectsMissingOrInvalidFields() throws Exception {
        postJson("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.zoneId").exists())
                .andExpect(jsonPath("$.errors.durationMin").exists());
        quote(ZoneControllerTests.GREEN, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.durationMin").exists());
        postJson("{\"zoneId\":\"green\",\"durationMin\":60}").andExpect(status().isBadRequest());
    }

    @Test
    void inactiveZoneIs404() throws Exception {
        ParkingZone closed = zone("Closed zone", false, LocalTime.of(21, 0));

        quote(closed.getId().toString(), 60)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Zone not found"));
    }

    @Test
    void unknownZoneIs404() throws Exception {
        quote(UUID.randomUUID().toString(), 60).andExpect(status().isNotFound());
    }

    @Test
    void misconfiguredZoneReturnsGeneric500() throws Exception {
        // Charges until 21:00, but the only tariff ends at 18:00.
        ParkingZone broken = zone("Broken zone", true, LocalTime.of(18, 0));
        clock.set(Instant.parse("2027-01-18T18:00:00Z")); // Monday 19:00

        quote(broken.getId().toString(), 60)
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal server error"))
                .andExpect(jsonPath("$.errors").isEmpty());
    }

    @Test
    void quoteRequiresLogin() throws Exception {
        mvc.perform(post("/api/quotes").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(ZoneControllerTests.GREEN, 60)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void quoteRequiresCsrf() throws Exception {
        mvc.perform(post("/api/quotes").with(alice.login()).contentType(MediaType.APPLICATION_JSON)
                        .content(body(ZoneControllerTests.GREEN, 60)))
                .andExpect(status().isForbidden());
    }

    private ResultActions quote(String zoneId, int durationMin) throws Exception {
        return postJson(body(zoneId, durationMin));
    }

    private ResultActions postJson(String json) throws Exception {
        return mvc.perform(post("/api/quotes").with(alice.login()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String zoneId, int durationMin) {
        return "{\"zoneId\":\"" + zoneId + "\",\"durationMin\":" + durationMin + "}";
    }

    private ParkingZone zone(String name, boolean active, LocalTime tariffTo) {
        ParkingZone zone = new ParkingZone(name, ZoneType.ZONE, null, active, 60, 120,
                LocalTime.of(7, 0), LocalTime.of(21, 0), EnumSet.allOf(DayOfWeek.class), false, 0);
        zone.addTariff(null, null, EnumSet.allOf(DayOfWeek.class), LocalTime.of(7, 0), tariffTo,
                new Money(new BigDecimal("50.00"), "RSD"));
        ParkingZone saved = zones.save(zone);
        created.add(saved);
        return saved;
    }

    private List<Long> rowCounts() {
        return List.of("parking_zones", "tariffs", "users", "vehicles", "audit_event").stream()
                .map(table -> jdbc.queryForObject("select count(*) from " + table, Long.class))
                .toList();
    }
}
