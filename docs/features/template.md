# Feature name

- **Owner:** name (student N)
- **Systems:** which systems/components change
- **Status:** Planned | In progress | Done
- **Spec:** section(s) of the specification this implements

## Scope

What is in, and what is explicitly out.

## Flow

Steps or a link to the sequence diagram. Note where this deviates from the diagram.

## Rules and validation

Business rules, limits, state transitions. Reference ADRs instead of repeating them.

## Edge cases and special cases

What happens on failure, timeout, duplicate request, concurrent request or a peer being down. List which of special cases 1–8 apply and how each is handled.

## Security

Data handled, who may do what, what is logged and audited, and which PCI DSS controls apply.

## Configuration

Env vars, secrets and external accounts (sandbox, testnet) needed, and how to get them.

## How to try it locally

Commands and steps to run and see it working.

## Tests

Which test classes cover what. Known gaps.
