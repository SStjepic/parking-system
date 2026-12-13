package rs.ac.uns.sep.team15.parkingsystem;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

// A missing PSP_API_KEY must not stop parking from starting.
@SpringBootTest(properties = "psp.api-key=")
@ActiveProfiles("test")
class ParkingsystemApplicationTests {

	@Test
	void contextLoads() {
	}

}
