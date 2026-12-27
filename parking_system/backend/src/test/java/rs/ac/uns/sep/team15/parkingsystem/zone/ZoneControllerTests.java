package rs.ac.uns.sep.team15.parkingsystem.zone;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import rs.ac.uns.sep.team15.parkingsystem.common.Money;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ZoneControllerTests {

    static final String RED = "a0000000-0000-4000-8000-000000000001";
    static final String GREEN = "a0000000-0000-4000-8000-000000000003";
    static final String GARAGE = "a0000000-0000-4000-8000-000000000004";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private ParkingZoneRepository zones;

    private final List<ParkingZone> created = new ArrayList<>();
    private TestUser alice;

    @BeforeEach
    void setUp() {
        alice = TestUsers.create(users);
    }

    @AfterEach
    void tearDown() {
        zones.deleteAll(created);
    }

    @Test
    void listsActiveZonesWithTariffs() throws Exception {
        mvc.perform(get("/api/zones").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].name", contains("Crvena zona", "Garaža Centar", "Zelena zona", "Žuta zona")))
                .andExpect(jsonPath("$[2].id").value(GREEN))
                .andExpect(jsonPath("$[2].type").value("ZONE"))
                .andExpect(jsonPath("$[2].address").doesNotExist())
                .andExpect(jsonPath("$[2].minDurationMin").value(60))
                .andExpect(jsonPath("$[2].maxDurationMin").value(180))
                .andExpect(jsonPath("$[2].chargingFrom").value("07:00:00"))
                .andExpect(jsonPath("$[2].chargingTo").value("21:00:00"))
                .andExpect(jsonPath("$[2].chargingDays",
                        contains("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY")))
                .andExpect(jsonPath("$[2].extensionAllowed").value(true))
                .andExpect(jsonPath("$[2].maxExtensions").value(2))
                .andExpect(jsonPath("$[2].tariffs", hasSize(2)))
                .andExpect(jsonPath("$[2].tariffs[*].timeFrom", contains("07:00:00", "18:00:00")))
                .andExpect(jsonPath("$[2].tariffs[0].timeTo").value("18:00:00"))
                .andExpect(jsonPath("$[2].tariffs[0].validFrom").doesNotExist())
                .andExpect(jsonPath("$[2].tariffs[0].pricePerHour.amount").value("100.00"))
                .andExpect(jsonPath("$[2].tariffs[0].pricePerHour.currency").value("RSD"))
                .andExpect(jsonPath("$[2].tariffs[1].pricePerHour.amount").value("70.00"))
                .andExpect(jsonPath("$[1].type").value("LOCATION"))
                .andExpect(jsonPath("$[1].address").value("Bulevar oslobođenja 100, Novi Sad"))
                .andExpect(jsonPath("$[1].chargingDays", hasSize(7)))
                .andExpect(jsonPath("$[1].tariffs[*].daysOfWeek[0]", contains("MONDAY", "SATURDAY")))
                .andExpect(jsonPath("$[0].extensionAllowed").value(false))
                .andExpect(jsonPath("$[0].maxExtensions").value(0))
                // Money amounts are JSON strings at currency scale, never numbers.
                .andExpect(content().string(containsString("\"pricePerHour\":{\"amount\":\"100.00\",\"currency\":\"RSD\"}")));
    }

    @Test
    void getsZoneById() throws Exception {
        mvc.perform(get("/api/zones/{id}", RED).with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Crvena zona"))
                .andExpect(jsonPath("$.tariffs", hasSize(1)))
                .andExpect(jsonPath("$.tariffs[0].pricePerHour.amount").value("150.00"));
    }

    @Test
    void listExcludesInactiveZones() throws Exception {
        inactiveZone();

        mvc.perform(get("/api/zones").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[*].name", not(hasItem("Closed zone"))));
    }

    @Test
    void inactiveZoneIs404() throws Exception {
        ParkingZone closed = inactiveZone();

        mvc.perform(get("/api/zones/{id}", closed.getId()).with(alice.login()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Zone not found"));
    }

    @Test
    void unknownZoneIs404() throws Exception {
        mvc.perform(get("/api/zones/{id}", "a0000000-0000-4000-8000-0000000000ff").with(alice.login()))
                .andExpect(status().isNotFound());
    }

    @Test
    void nonUuidZoneIdIs400() throws Exception {
        mvc.perform(get("/api/zones/{id}", "red").with(alice.login()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void zoneEndpointsRequireLogin() throws Exception {
        mvc.perform(get("/api/zones"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        mvc.perform(get("/api/zones/{id}", RED)).andExpect(status().isUnauthorized());
    }

    private ParkingZone inactiveZone() {
        ParkingZone zone = new ParkingZone("Closed zone", ZoneType.ZONE, null, false, 60, 120,
                LocalTime.of(7, 0), LocalTime.of(21, 0), EnumSet.allOf(DayOfWeek.class), false, 0);
        zone.addTariff(null, null, EnumSet.allOf(DayOfWeek.class), LocalTime.of(7, 0), LocalTime.of(21, 0),
                new Money(new BigDecimal("50.00"), "RSD"));
        ParkingZone saved = zones.save(zone);
        created.add(saved);
        return saved;
    }
}
