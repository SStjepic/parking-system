package rs.ac.uns.sep.team15.psp.payment.dto;

import rs.ac.uns.sep.team15.psp.payment.PaymentMethodCode;
import rs.ac.uns.sep.team15.psp.payment.PaymentMethodState;
import rs.ac.uns.sep.team15.psp.payment.plugin.ConfigField;

import java.util.List;
import java.util.Map;

public record PaymentMethodResponse(
        PaymentMethodCode code,
        String name,
        PaymentMethodState state,
        boolean enabledGlobally,
        Map<String, String> config,
        List<ConfigField> fields,
        boolean canDeactivate) {}
