package rs.ac.uns.sep.team15.psp.bank.model;

public enum CallbackOutcome {
    APPLIED,    // the PSP transaction changed
    IGNORED,    // valid event with nothing to change (already final, reversal, ...)
    MISMATCH    // data differs from what the PSP stored; nothing was applied, alert raised
}