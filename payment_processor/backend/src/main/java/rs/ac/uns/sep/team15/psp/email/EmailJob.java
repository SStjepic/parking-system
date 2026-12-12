package rs.ac.uns.sep.team15.psp.email;

import java.time.Instant;
import java.util.UUID;

public record EmailJob(UUID id, String recipient, String merchantName,
                       String tempPassword, Instant tempPasswordExpiresAt) {
}