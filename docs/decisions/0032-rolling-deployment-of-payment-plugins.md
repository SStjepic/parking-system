# 0032: Rolling deployment of payment plugins

- **Status:** Superseded by 0033
- **Date:** 2027-01-02
- **Author:** team
- **Affects:** PSP, payment plugins, deployment

## Context

[ADR 0004](./0004-payment-methods-as-plugins.md) requires payment methods to be deployable without taking the PSP offline. Updating a plugin must keep its payment flow available while instances are changed.

## Decision

- Run each payment plugin with at least two instances behind a load balancer or traffic router.
- To update a plugin, drain one instance from traffic, stop and update it, then wait for readiness and verify it before routing traffic to it again. Repeat for the other instance while the updated instance serves traffic.
- When introducing a new plugin service, start and verify its instances before registering or enabling the payment method for merchants.
- Keep in-flight payment state in the plugin's database, not instance-local memory. During a rolling update, database migrations and plugin API changes must remain compatible with both the old and new versions.
- Keep at least one healthy instance serving requests throughout the rollout. If that cannot be guaranteed, do not describe the deployment as zero-downtime.

## Alternatives considered

- Stop and update all instances together: simpler, but interrupts the plugin's payment flow.
- Deploy a new version without draining or readiness checks: risks sending requests to an instance before it is ready.

## Consequences

- The deployment environment must provide traffic draining, health/readiness checks, and capacity for at least two plugin instances.
- Payment plugin updates require backward-compatible API and database changes until all old instances have been replaced.
- The no-downtime guarantee applies to the plugin rollout; it depends on the load balancer, database, and PSP-to-plugin integration also remaining available.
