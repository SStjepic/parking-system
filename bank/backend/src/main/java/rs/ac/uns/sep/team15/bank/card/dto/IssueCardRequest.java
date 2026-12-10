package rs.ac.uns.sep.team15.bank.card.dto;

import jakarta.validation.constraints.NotNull;
import rs.ac.uns.sep.team15.bank.card.model.CardBrand;

public record IssueCardRequest(@NotNull CardBrand brand) {
}