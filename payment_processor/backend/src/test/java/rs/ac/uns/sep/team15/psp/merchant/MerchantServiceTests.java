package rs.ac.uns.sep.team15.psp.merchant;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.mockito.ArgumentCaptor;

import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.AuditService;
import rs.ac.uns.sep.team15.psp.email.MerchantEmailOutbox;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantServiceTests {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void createsMerchantAndEnqueuesTemporaryCredentials() {
        MerchantRepository merchants = mock(MerchantRepository.class);
        PspUserRepository users = mock(PspUserRepository.class);
        MerchantEmailOutbox emailOutbox = mock(MerchantEmailOutbox.class);
        TempPasswordGenerator passwordGenerator = mock(TempPasswordGenerator.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AuditService audit = mock(AuditService.class);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        UUID adminId = UUID.randomUUID();
        UUID merchantId = UUID.randomUUID();
        String normalizedEmail = "merchant@example.com";
        String temporaryPassword = "Temporary123456";
        Merchant savedMerchant = mock(Merchant.class);
        when(merchants.existsByContactEmail(normalizedEmail)).thenReturn(false);
        when(users.existsByEmail(normalizedEmail)).thenReturn(false);
        when(merchants.save(any(Merchant.class))).thenReturn(savedMerchant);
        when(savedMerchant.getId()).thenReturn(merchantId);
        when(savedMerchant.getName()).thenReturn("Example Merchant");
        when(savedMerchant.getContactEmail()).thenReturn(normalizedEmail);
        when(savedMerchant.getStatus()).thenReturn(MerchantStatus.ACTIVE);
        when(savedMerchant.getCreatedAt()).thenReturn(NOW);
        when(passwordGenerator.generate()).thenReturn(temporaryPassword);
        when(passwordEncoder.encode(temporaryPassword)).thenReturn("encoded-temporary-password");

        MerchantService service = new MerchantService(merchants, users, emailOutbox, passwordGenerator,
                passwordEncoder, audit, clock);
        MerchantResponse response = service.createMerchant(" Example Merchant ", " Merchant@Example.com ",
                adminId, "admin@example.com", "192.0.2.10", "123456789");

        assertThat(response.id()).isEqualTo(merchantId);
        assertThat(response.contactEmail()).isEqualTo(normalizedEmail);
        assertThat(response.createdAt()).isEqualTo(NOW);
        ArgumentCaptor<Merchant> merchantCaptor = ArgumentCaptor.forClass(Merchant.class);
        verify(merchants).save(merchantCaptor.capture());
        assertThat(merchantCaptor.getValue().getName()).isEqualTo("Example Merchant");
        assertThat(merchantCaptor.getValue().getContactEmail()).isEqualTo(normalizedEmail);
        assertThat(merchantCaptor.getValue().getTaxId()).isEqualTo("123456789");

        ArgumentCaptor<PspUser> userCaptor = ArgumentCaptor.forClass(PspUser.class);
        verify(users).save(userCaptor.capture());
        PspUser savedUser = userCaptor.getValue();
        assertThat(savedUser.getEmail()).isEqualTo(normalizedEmail);
        assertThat(savedUser.getPasswordHash()).isEqualTo("encoded-temporary-password");
        assertThat(savedUser.isMustChangePassword()).isTrue();
        assertThat(savedUser.getTempPasswordExpiresAt()).isEqualTo(NOW.plus(MerchantService.TEMP_PASSWORD_VALIDITY));
        verify(emailOutbox).enqueueAccountCreated(savedMerchant, temporaryPassword,
                NOW.plus(MerchantService.TEMP_PASSWORD_VALIDITY), NOW);
        verify(audit).record(AuditAction.MERCHANT_CREATED, adminId, "admin@example.com", "192.0.2.10", merchantId);
    }

    @Test
    void rejectsEmailAlreadyOwnedByMerchantWithoutCreatingRecords() {
        MerchantRepository merchants = mock(MerchantRepository.class);
        PspUserRepository users = mock(PspUserRepository.class);
        when(merchants.existsByContactEmail("merchant@example.com")).thenReturn(true);
        MerchantService service = service(merchants, users);

        assertThatThrownBy(() -> service.createMerchant("Merchant", "Merchant@example.com", UUID.randomUUID(),
                "admin@example.com", "192.0.2.10", "123456789"))
                .isInstanceOf(MerchantAlreadyExistsException.class);

        verify(users, never()).existsByEmail(any());
        verify(merchants, never()).save(any());
        verify(users, never()).save(any());
    }

    @Test
    void rejectsEmailAlreadyUsedByAnotherUser() {
        MerchantRepository merchants = mock(MerchantRepository.class);
        PspUserRepository users = mock(PspUserRepository.class);
        when(merchants.existsByContactEmail("merchant@example.com")).thenReturn(false);
        when(users.existsByEmail("merchant@example.com")).thenReturn(true);
        MerchantService service = service(merchants, users);

        assertThatThrownBy(() -> service.createMerchant("Merchant", "merchant@example.com", UUID.randomUUID(),
                "admin@example.com", "192.0.2.10", "123456789"))
                .isInstanceOf(MerchantAlreadyExistsException.class);

        verify(merchants, never()).save(any());
        verify(users, never()).save(any());
    }

    private MerchantService service(MerchantRepository merchants, PspUserRepository users) {
        return new MerchantService(merchants, users, mock(MerchantEmailOutbox.class),
                mock(TempPasswordGenerator.class), mock(PasswordEncoder.class), mock(AuditService.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }
}