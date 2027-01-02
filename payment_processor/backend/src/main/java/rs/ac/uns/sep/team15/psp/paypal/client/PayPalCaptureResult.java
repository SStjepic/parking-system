package rs.ac.uns.sep.team15.psp.paypal.client;

import java.time.Instant;

public record PayPalCaptureResult(String captureId, Instant occurredAt, boolean completed) {}
