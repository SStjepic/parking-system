package rs.ac.uns.sep.team15.parkingsystem.session.service;

import java.util.UUID;

public record RefundJob(UUID requestId, UUID merchantOrderId) {
}