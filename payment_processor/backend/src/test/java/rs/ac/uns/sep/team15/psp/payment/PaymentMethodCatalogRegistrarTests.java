package rs.ac.uns.sep.team15.psp.payment;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

import rs.ac.uns.sep.team15.psp.payment.plugin.PaymentMethodPlugin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentMethodCatalogRegistrarTests {

    @Test
    void registersNewMethodsWithoutReplacingExistingCatalogSettings() {
        PaymentMethodRepository repository = mock(PaymentMethodRepository.class);
        PaymentMethodPlugin plugin = mock(PaymentMethodPlugin.class);
        PaymentMethodCode code = PaymentMethodCode.of("CRYPTO");
        when(plugin.code()).thenReturn(code);
        when(plugin.displayName()).thenReturn("Crypto");
        when(repository.findByCode(code)).thenReturn(Optional.empty());
        when(repository.save(any(PaymentMethod.class))).thenAnswer(invocation -> invocation.getArgument(0));

        new PaymentMethodCatalogRegistrar(List.of(plugin), repository).run(mock(ApplicationArguments.class));

        var saved = org.mockito.ArgumentCaptor.forClass(PaymentMethod.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getCode()).isEqualTo(code);
        assertThat(saved.getValue().getName()).isEqualTo("Crypto");
        assertThat(saved.getValue().isEnabledGlobally()).isTrue();
    }

    @Test
    void leavesExistingCatalogRowsAlone() {
        PaymentMethodRepository repository = mock(PaymentMethodRepository.class);
        PaymentMethodPlugin plugin = mock(PaymentMethodPlugin.class);
        PaymentMethodCode code = PaymentMethodCode.of("CRYPTO");
        when(plugin.code()).thenReturn(code);
        when(repository.findByCode(code)).thenReturn(Optional.of(PaymentMethod.register(code, "Crypto")));

        new PaymentMethodCatalogRegistrar(List.of(plugin), repository).run(mock(ApplicationArguments.class));

        verify(repository, never()).save(any(PaymentMethod.class));
    }
}
