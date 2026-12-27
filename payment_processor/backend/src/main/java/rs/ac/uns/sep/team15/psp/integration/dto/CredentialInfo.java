package rs.ac.uns.sep.team15.psp.integration.dto;


import java.time.Instant;

public record CredentialInfo(boolean generated, String hint, Instant createdAt, Instant lastUsedAt) {}
