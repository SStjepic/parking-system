# 0033: In-process payment strategies

- **Status:** Accepted
- **Date:** 2027-01-02
- **Author:** team
- **Affects:** PSP, payment methods, deployment

## Context

The PSP currently supports payment methods through provider-specific flows, while a registry is needed to add methods without adding provider branches to the buyer-facing core. The initial implementation will keep provider strategies in the PSP deployment.

## Decision

- Represent payment method codes as validated string value objects, not a closed Java enum.
- Keep payment method metadata in the PSP catalog. Register metadata from Spring-discovered method plugins at startup; preserve existing global enablement when a row already exists.
- Use a payment execution strategy registry keyed by method code. The buyer-facing payment page dispatches through this registry, not provider-specific conditionals.
- Keep provider orchestration and state in provider-specific strategies/services. Shared transaction state transitions and merchant notifications remain in the PSP core.
- Deploy the PSP with at least two instances behind a load balancer. Roll out a new build by draining and updating one instance at a time, verifying readiness before proceeding to the next.
- Keep database changes backward-compatible across old and new PSP instances during a rollout.

## Alternatives considered

- Separately deployed plugin services: independent deployments, but require a uniform remote contract and plugin-service discovery that are not currently implemented.
- Provider branches in the payment-page service: less setup initially, but every new method changes core dispatch logic.

## Consequences

- Adding a method requires new strategy/plugin implementation and a PSP deployment, but does not require changes to the payment-page dispatcher or a migration merely to whitelist/register its code.
- Provider-specific tables still require migrations. The PSP payment-method catalog is populated idempotently at startup.
- Rolling deployment keeps the PSP available only when the load balancer, shared database, and remaining instance are healthy and able to handle traffic.
