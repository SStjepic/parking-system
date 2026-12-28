package rs.ac.uns.sep.team15.parkingsystem.notification.service;

import java.time.Instant;
import java.util.UUID;

public record ReminderJob(UUID reminderId, UUID sessionId, Instant endTime, String recipient,
                          String zoneName, String licensePlate) {
}