package rs.ac.uns.sep.team15.psp.payment;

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
import rs.ac.uns.sep.team15.psp.payment.dto.PaymentMethodResponse;
import rs.ac.uns.sep.team15.psp.payment.exception.PaymentMethodException;
import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentMethodPlugin;
import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentPluginRegistry;
import rs.ac.uns.sep.team15.psp.user.PspUser;
import rs.ac.uns.sep.team15.psp.user.PspUserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentMethodActivationTests {

    private static final Instant NOW = Instant.parse("2026-05-01T10:00:00Z");
    private static final String EMAIL = "merchant@example.com";

    @Test
    void preventsDeactivatingTheOnlyActivePaymentMethod() {
        Fixture fixture = new Fixture(true);
        when(fixture.merchantMethods.countByMerchantIdAndStatus(fixture.merchantId, MerchantMethodStatus.ACTIVE))
                .thenReturn(1L);

        assertThatThrownBy(() -> fixture.service.setActive(EMAIL, PaymentMethodCode.CARD, false, "192.0.2.10"))
                .isInstanceOfSatisfying(PaymentMethodException.class,
                        error -> assertThat(error.getErrorCode()).isEqualTo("LAST_ACTIVE_METHOD"));

        assertThat(fixture.row.isActive()).isTrue();
        verify(fixture.audit, never()).record(AuditAction.PAYMENT_METHOD_DEACTIVATED,
                fixture.userId, EMAIL, "192.0.2.10", fixture.methodId);
    }

    @Test
    void deactivatesMethodWhenAnotherActiveMethodRemains() {
        Fixture fixture = new Fixture(true);
        when(fixture.merchantMethods.countByMerchantIdAndStatus(fixture.merchantId, MerchantMethodStatus.ACTIVE))
                .thenReturn(2L, 1L);

        PaymentMethodResponse response = fixture.service.setActive(EMAIL, PaymentMethodCode.CARD,
                false, "192.0.2.10");

        assertThat(fixture.row.isActive()).isFalse();
        assertThat(response.state()).isEqualTo(PaymentMethodState.INACTIVE);
        assertThat(response.canDeactivate()).isFalse();
        verify(fixture.audit).record(AuditAction.PAYMENT_METHOD_DEACTIVATED,
                fixture.userId, EMAIL, "192.0.2.10", fixture.methodId);
    }

    @Test
    void revalidatesConfigurationBeforeReactivatingMethod() {
        Fixture fixture = new Fixture(false);
        when(fixture.merchantMethods.countByMerchantIdAndStatus(fixture.merchantId, MerchantMethodStatus.ACTIVE))
                .thenReturn(2L);

        PaymentMethodResponse response = fixture.service.setActive(EMAIL, PaymentMethodCode.CARD,
                true, "192.0.2.10");

        assertThat(fixture.row.isActive()).isTrue();
        assertThat(response.state()).isEqualTo(PaymentMethodState.ACTIVE);
        assertThat(response.canDeactivate()).isTrue();
        verify(fixture.plugin).validateAndNormalize(fixture.config);
        verify(fixture.audit).record(AuditAction.PAYMENT_METHOD_ACTIVATED,
                fixture.userId, EMAIL, "192.0.2.10", fixture.methodId);
    }

    private static final class Fixture {
        private final UUID merchantId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();
        private final UUID methodId = UUID.randomUUID();
        private final Map<String, String> config = Map.of("accountNumber", "160-0000000012345-12");
        private final MerchantPaymentMethodRepository merchantMethods = mock(MerchantPaymentMethodRepository.class);
        private final MerchantRepository merchants = mock(MerchantRepository.class);
        private final PspUserRepository users = mock(PspUserRepository.class);
        private final PaymentMethodRepository methods = mock(PaymentMethodRepository.class);
        private final PaymentPluginRegistry plugins = mock(PaymentPluginRegistry.class);
        private final PaymentMethodSecretCipher secretCipher = mock(PaymentMethodSecretCipher.class);
        private final AuditService audit = mock(AuditService.class);
        private final PaymentMethod method = mock(PaymentMethod.class);
        private final PaymentMethodPlugin plugin = mock(PaymentMethodPlugin.class);
        private final MerchantPaymentMethod row = new MerchantPaymentMethod(merchantId, methodId, config, userId, NOW);
        private final PaymentMethodService service;

        private Fixture(boolean initiallyActive) {
            if (initiallyActive) {
                row.activate(userId, NOW);
            }
            PspUser user = mock(PspUser.class);
            Merchant merchant = mock(Merchant.class);
            when(user.getId()).thenReturn(userId);
            when(user.getEmail()).thenReturn(EMAIL);
            when(user.getMerchantId()).thenReturn(merchantId);
            when(merchant.getId()).thenReturn(merchantId);
            when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
            when(merchants.findByIdForUpdate(merchantId)).thenReturn(Optional.of(merchant));
            when(methods.findByCode(PaymentMethodCode.CARD)).thenReturn(Optional.of(method));
            when(method.getId()).thenReturn(methodId);
            when(method.getCode()).thenReturn(PaymentMethodCode.CARD);
            when(method.getName()).thenReturn("Card");
            when(method.isEnabledGlobally()).thenReturn(true);
            when(merchantMethods.findByMerchantIdAndMethodId(merchantId, methodId)).thenReturn(Optional.of(row));
            when(plugins.get(PaymentMethodCode.CARD)).thenReturn(plugin);
            when(plugin.fields()).thenReturn(List.of());
            when(plugin.validateAndNormalize(config)).thenReturn(config);
            when(secretCipher.decrypt(null)).thenReturn(Map.of());
            service = new PaymentMethodService(methods, merchantMethods, merchants, users, plugins,
                    secretCipher, java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC), audit);
        }
    }
}