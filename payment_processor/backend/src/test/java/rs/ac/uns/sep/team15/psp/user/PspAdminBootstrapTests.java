package rs.ac.uns.sep.team15.psp.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "psp.bootstrap.admin.email=bootstrap@example.rs",
        "psp.bootstrap.admin.password=BootstrapPassword1234"
})
class PspAdminBootstrapTests {

    @Autowired
    private PspUserRepository users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PspAdminBootstrap bootstrap;

    @Test
    void createsInitialAdminOnceWithHashedPassword() {
        PspUser admin = users.findByEmail("bootstrap@example.rs").orElseThrow();

        assertThat(admin.getRole()).isEqualTo(PspRole.SUPER_ADMIN);
        assertThat(passwordEncoder.matches("BootstrapPassword1234", admin.getPasswordHash())).isTrue();
        assertThat(admin.getPasswordHash()).doesNotContain("BootstrapPassword1234");
        String originalHash = admin.getPasswordHash();

        bootstrap.run(new DefaultApplicationArguments(new String[0]));

        assertThat(users.findByEmail("bootstrap@example.rs").orElseThrow().getPasswordHash())
                .isEqualTo(originalHash);
    }
}
