package rs.ac.uns.sep.team15.bank.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import rs.ac.uns.sep.team15.bank.payment.model.FailureReason;
import rs.ac.uns.sep.team15.bank.payment.service.FailureReasonView;

class FailureReasonViewTest {

    @Test
    void allCardProblemsLookTheSameToThePsp() {
        for (FailureReason reason : new FailureReason[]{FailureReason.INVALID_CARD, FailureReason.CARD_EXPIRED,
                FailureReason.INVALID_CVV, FailureReason.HOLDER_NAME_MISMATCH}) {
            assertEquals("INVALID_CARD_DATA", FailureReasonView.coarse(reason));
        }
    }

    @Test
    void otherReasonsKeepTheirMeaning() {
        assertEquals("INSUFFICIENT_FUNDS", FailureReasonView.coarse(FailureReason.INSUFFICIENT_FUNDS));
        assertEquals("FORM_EXPIRED", FailureReasonView.coarse(FailureReason.FORM_EXPIRED));
        assertEquals("FORM_ALREADY_USED", FailureReasonView.coarse(FailureReason.FORM_ALREADY_USED));
        assertEquals("RATE_UNAVAILABLE", FailureReasonView.coarse(FailureReason.RATE_UNAVAILABLE));
    }

    @Test
    void everythingElseIsAnInternalError() {
        assertEquals("INTERNAL_ERROR", FailureReasonView.coarse(FailureReason.INTERNAL_ERROR));
        assertEquals("INTERNAL_ERROR", FailureReasonView.coarse(FailureReason.UNSUPPORTED_CURRENCY));
        assertEquals("INTERNAL_ERROR", FailureReasonView.coarse(FailureReason.MERCHANT_INACTIVE));
    }

    @Test
    void noReasonStaysEmpty() {
        assertNull(FailureReasonView.coarse(null));
    }
}