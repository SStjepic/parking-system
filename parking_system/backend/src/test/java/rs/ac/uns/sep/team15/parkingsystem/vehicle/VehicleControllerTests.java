package rs.ac.uns.sep.team15.parkingsystem.vehicle;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import rs.ac.uns.sep.team15.parkingsystem.support.MutableClock;
import rs.ac.uns.sep.team15.parkingsystem.support.TestClockConfig;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers;
import rs.ac.uns.sep.team15.parkingsystem.support.TestUsers.TestUser;
import rs.ac.uns.sep.team15.parkingsystem.user.UserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestClockConfig.class)
class VehicleControllerTests {

    private static final Instant NOW = Instant.parse("2027-01-15T10:00:00Z");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private UserRepository users;

    @Autowired
    private VehicleRepository vehicles;

    private TestUser alice;
    private TestUser bob;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        alice = TestUsers.create(users);
        bob = TestUsers.create(users);
    }

    @Test
    void createsVehicleForCaller() throws Exception {
        String id = idOf(add(alice, "ns 123-ab", "  Car ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.licensePlate").value("NS123AB"))
                .andExpect(jsonPath("$.name").value("Car"))
                .andExpect(jsonPath("$.createdAt").value(NOW.toString())));

        Vehicle vehicle = vehicles.findById(UUID.fromString(id)).orElseThrow();
        assertThat(vehicle.getUserId()).isEqualTo(alice.id());
        assertThat(vehicle.getLicensePlate()).isEqualTo("NS123AB");
        assertThat(vehicle.getCreatedAt()).isEqualTo(NOW);
        assertThat(vehicle.isDeleted()).isFalse();
    }

    @Test
    void rejectsInvalidPlate() throws Exception {
        for (String plate : new String[] {"x", "", " - ", "ABCDEFGHIJKLM"}) {
            add(alice, plate, null)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.licensePlate").exists());
        }
        postJson(alice, "{\"name\":\"Car\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.licensePlate").exists());
        assertThat(vehicles.findByUserIdAndDeletedFalseOrderByLicensePlate(alice.id())).isEmpty();
    }

    @Test
    void rejectsLongName() throws Exception {
        add(alice, "NS1", "n".repeat(50)).andExpect(status().isCreated());
        add(alice, "NS2", "n".repeat(51))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());
        add(alice, "NS3", "  " + "n".repeat(50) + "  ").andExpect(status().isCreated());
    }

    @Test
    void blankNameIsStoredAsNull() throws Exception {
        String id = idOf(add(alice, "NS1", "   ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").doesNotExist()));
        assertThat(vehicles.findById(UUID.fromString(id)).orElseThrow().getName()).isNull();
    }

    @Test
    void rejectsDuplicatePlateAfterNormalization() throws Exception {
        add(alice, "ns123ab", null).andExpect(status().isCreated());
        add(alice, "NS-123-AB", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409));
        assertThat(vehicles.findByUserIdAndDeletedFalseOrderByLicensePlate(alice.id())).hasSize(1);
    }

    @Test
    void differentUsersMayHoldSamePlate() throws Exception {
        add(alice, "NS123AB", null).andExpect(status().isCreated());
        add(bob, "NS123AB", null).andExpect(status().isCreated());
    }

    @Test
    void listsOnlyCallersActiveVehiclesSortedByPlate() throws Exception {
        add(alice, "NS2", "second").andExpect(status().isCreated());
        add(alice, "BG1", "first").andExpect(status().isCreated());
        String deleted = idOf(add(alice, "AA1", null));
        deleteVehicle(alice, deleted).andExpect(status().isNoContent());
        add(bob, "AA2", null).andExpect(status().isCreated());

        mvc.perform(get("/api/vehicles").with(alice.login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].licensePlate", contains("BG1", "NS2")))
                .andExpect(jsonPath("$[*].name", contains("first", "second")));
    }

    @Test
    void softDeletesOwnVehicle() throws Exception {
        String id = idOf(add(alice, "NS123AB", null));

        deleteVehicle(alice, id).andExpect(status().isNoContent());

        assertThat(vehicles.findById(UUID.fromString(id))).hasValueSatisfying(v -> assertThat(v.isDeleted()).isTrue());
        mvc.perform(get("/api/vehicles").with(alice.login()))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void deleteOfOtherUsersVehicleIs404AndChangesNothing() throws Exception {
        String id = idOf(add(alice, "NS123AB", null));

        deleteVehicle(bob, id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));

        assertThat(vehicles.findById(UUID.fromString(id))).hasValueSatisfying(v -> assertThat(v.isDeleted()).isFalse());
        mvc.perform(get("/api/vehicles").with(bob.login())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void deleteOfUnknownOrAlreadyDeletedVehicleIs404() throws Exception {
        deleteVehicle(alice, UUID.randomUUID().toString()).andExpect(status().isNotFound());

        String id = idOf(add(alice, "NS123AB", null));
        deleteVehicle(alice, id).andExpect(status().isNoContent());
        deleteVehicle(alice, id).andExpect(status().isNotFound());
    }

    @Test
    void deleteWithNonUuidIdIs400() throws Exception {
        deleteVehicle(alice, "not-a-uuid")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
    }

    @Test
    void reAddingDeletedPlateRestoresSameRow() throws Exception {
        String id = idOf(add(alice, "NS123AB", "Old"));
        deleteVehicle(alice, id).andExpect(status().isNoContent());
        clock.advance(Duration.ofDays(1));

        add(alice, "ns-123 ab", "New")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.name").value("New"))
                .andExpect(jsonPath("$.createdAt").value(NOW.toString()));

        Vehicle vehicle = vehicles.findById(UUID.fromString(id)).orElseThrow();
        assertThat(vehicle.isDeleted()).isFalse();
        assertThat(vehicle.getName()).isEqualTo("New");
        assertThat(vehicle.getCreatedAt()).isEqualTo(NOW);
        assertThat(vehicles.findAll()).filteredOn(v -> v.getUserId().equals(alice.id())).hasSize(1);
        add(alice, "NS123AB", null).andExpect(status().isConflict());
    }

    @Test
    void vehicleEndpointsRequireLogin() throws Exception {
        String body = json("NS123AB", null);
        mvc.perform(get("/api/vehicles"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mvc.perform(post("/api/vehicles").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/vehicles/" + UUID.randomUUID()).with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void writesRequireCsrf() throws Exception {
        String id = idOf(add(alice, "NS123AB", null));

        mvc.perform(post("/api/vehicles").with(alice.login())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("NS1", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
        mvc.perform(delete("/api/vehicles/" + id).with(alice.login()))
                .andExpect(status().isForbidden());

        assertThat(vehicles.findByUserIdAndDeletedFalseOrderByLicensePlate(alice.id()))
                .extracting(Vehicle::getLicensePlate).containsExactly("NS123AB");
    }

    private ResultActions add(TestUser user, String plate, String name) throws Exception {
        return postJson(user, json(plate, name));
    }

    private ResultActions postJson(TestUser user, String json) throws Exception {
        return mvc.perform(post("/api/vehicles")
                .with(user.login()).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions deleteVehicle(TestUser user, String id) throws Exception {
        return mvc.perform(delete("/api/vehicles/" + id)
                .with(user.login()).with(csrf()));
    }

    private static String json(String licensePlate, String name) {
        return JsonPath.parse("{}").put("$", "licensePlate", licensePlate).put("$", "name", name).jsonString();
    }

    private static String idOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
