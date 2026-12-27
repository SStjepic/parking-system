package rs.ac.uns.sep.team15.psp.payment;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.audit.AuditAction;
import rs.ac.uns.sep.team15.psp.audit.AuditService;
import rs.ac.uns.sep.team15.psp.merchant.Merchant;
import rs.ac.uns.sep.team15.psp.merchant.MerchantRepository;
import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentMethodPlugin;
import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentPluginRegistry;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentMethodServiceTests {

    @Test
    void configureRecordsAuditEventsWithoutRecordingConfigurationValues() {
        PaymentMethodRepository methodRepository = mock(PaymentMethodRepository.class);
        MerchantPaymentMethodRepository merchantMethodRepository = mock(MerchantPaymentMethodRepository.class);
        MerchantRepository merchantRepository = mock(MerchantRepository.class);
        PspUserRepository userRepository = mock(PspUserRepository.class);
        PaymentPluginRegistry plugins = mock(PaymentPluginRegistry.class);
        Clock clock = mock(Clock.class);
        AuditService audit = mock(AuditService.class);

        String email = "merchant@example.com";
        String ipAddress = "192.0.2.10";
        UUID userId = UUID.randomUUID();
        UUID merchantId = UUID.randomUUID();
        UUID methodId = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        Map<String, String> config = Map.of("accountNumber", "160-0000000012345-12");

        PspUser user = mock(PspUser.class);
        when(user.getId()).thenReturn(userId);
        when(user.getEmail()).thenReturn(email);
        when(user.getMerchantId()).thenReturn(merchantId);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(user));

        Merchant merchant = mock(Merchant.class);
        when(merchant.getId()).thenReturn(merchantId);
        when(merchantRepository.findByIdForUpdate(merchantId)).thenReturn(Optional.of(merchant));

        PaymentMethod method = mock(PaymentMethod.class);
        when(method.getId()).thenReturn(methodId);
        when(method.getCode()).thenReturn(PaymentMethodCode.CARD);
        when(method.getName()).thenReturn("Card");
        when(method.isEnabledGlobally()).thenReturn(true);
        when(methodRepository.findByCode(PaymentMethodCode.CARD)).thenReturn(Optional.of(method));

        PaymentMethodPlugin plugin = mock(PaymentMethodPlugin.class);
        when(plugin.validateAndNormalize(config)).thenReturn(config);
        when(plugin.fields()).thenReturn(List.of());
        when(plugins.get(PaymentMethodCode.CARD)).thenReturn(plugin);
        when(clock.instant()).thenReturn(now);
        when(merchantMethodRepository.findByMerchantIdAndMethodId(merchantId, methodId))
                .thenReturn(Optional.empty());
        when(merchantMethodRepository.countByMerchantIdAndStatus(merchantId, MerchantMethodStatus.ACTIVE))
                .thenReturn(1L);

        PaymentMethodService service = new PaymentMethodService(methodRepository, merchantMethodRepository,
                merchantRepository, userRepository, plugins, clock, audit);
        service.configure(email, PaymentMethodCode.CARD, config, true, ipAddress);

        verify(audit).record(AuditAction.PAYMENT_METHOD_CONFIGURED, userId, email, ipAddress, methodId);
        verify(audit).record(AuditAction.PAYMENT_METHOD_ACTIVATED, userId, email, ipAddress, methodId);
    }
}