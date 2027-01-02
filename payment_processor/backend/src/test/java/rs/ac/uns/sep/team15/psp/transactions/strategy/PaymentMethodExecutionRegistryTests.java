package rs.ac.uns.sep.team15.psp.transactions.strategy;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.transactions.dto.SelectMethodResponse;
import rs.ac.uns.sep.team15.psp.transactions.exception.TransactionException;
import rs.ac.uns.sep.team15.psp.transactions.model.TransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentMethodExecutionRegistryTests {

    @Test
    void indexesAllCodesSupportedByAProviderStrategy() {
        PaymentMethodExecutionStrategy bank = new StubStrategy(
                Set.of(PaymentMethodCode.CARD, PaymentMethodCode.QR));

        PaymentMethodExecutionRegistry registry = new PaymentMethodExecutionRegistry(List.of(bank));

        assertThat(registry.get(PaymentMethodCode.CARD)).isSameAs(bank);
        assertThat(registry.get(PaymentMethodCode.QR)).isSameAs(bank);
    }

    @Test
    void rejectsDuplicateAndMissingStrategyRegistrations() {
        PaymentMethodExecutionStrategy card = new StubStrategy(Set.of(PaymentMethodCode.CARD));
        PaymentMethodExecutionStrategy duplicateCard = new StubStrategy(Set.of(PaymentMethodCode.CARD));

        assertThatThrownBy(() -> new PaymentMethodExecutionRegistry(List.of(card, duplicateCard)))
                .isInstanceOf(IllegalStateException.class);

        PaymentMethodExecutionRegistry registry = new PaymentMethodExecutionRegistry(List.of(card));
        assertThatThrownBy(() -> registry.get(PaymentMethodCode.of("CRYPTO")))
                .isInstanceOf(TransactionException.class);
    }

    private record StubStrategy(Set<PaymentMethodCode> supportedMethods)
            implements PaymentMethodExecutionStrategy {

        @Override
        public SelectMethodResponse begin(String token, PaymentMethodCode method) {
            return new SelectMethodResponse(TransactionStatus.PENDING, method, null);
        }
    }
}
