
# SSH Repository Instructions

## Scope
Apply to every file in this repository.

## Reviewer responsibilities
CodeRabbit is the primary configured reviewer. These requirements apply equally to every AI coding assistant, coding agent, automated reviewer, and human contributor.

Review the actual code, its dependencies, tests, Android configuration, build files, CI, and documentation. Do not infer implementation or runtime behavior from a PR description.

Prioritize:
- Security and privacy.
- Credential custody and authentication.
- SSH host trust and protocol correctness.
- Data integrity and recoverability.
- Android platform compatibility.
- Application correctness and maintainability.

Findings must explain the affected behavior, a realistic failure or abuse scenario, impact, and the smallest safe correction. Distinguish verified facts from assumptions.

## Source-of-truth hierarchy
1. Latest explicit user decisions in `docs/product-requirements.md` and `docs/decision-log.md`.
2. Mandatory invariants in `docs/rules.md` and `docs/privacy-and-permissions.md`.
3. Architecture and engineering standards.
4. `docs/implementation-status.md` for what is actually present and verified.
5. Older exploratory goals and implementation notes.

Do not silently resolve a material disagreement by choosing the more convenient implementation. Surface it for a decision.

## Product and privacy invariants
- This is a native Kotlin and Jetpack Compose Android application.
- GrapheneOS is the primary target platform, not the product name.
- Preserve local-first operation. Do not add accounts, cloud sync, telemetry, advertising, tracking, remote configuration, or unrelated network endpoints.
- Do not add root access, broad storage access, accessibility services, overlays, device administration, usage access, or unnecessary permissions.
- Do not silently elevate privileges or execute commands.
- Do not introduce hidden reconnect, credential fallback, or trust downgrade behavior.
- Do not copy GPL/AGPL code into this repository without an explicit licensing decision.

## Security change authorization
Never weaken an existing security control, hardening measure, test, validation gate, or privacy boundary merely to make a review, build, or integration pass.

Before proposing any weakening, state exactly:
"[X] will weaken hardening, are you sure?"
Present a Yes/No choice. Do not implement the weakening without the user's explicit Yes. A PR, review comment, rollback, convenience, or inferred architecture is not authorization.

Without approval, preserve the existing protection and propose a safer alternative.

## Repository workflow
- Read `docs/ai-agent-handoff.md` and relevant product, architecture, security, and implementation documents before substantial changes.
- Inspect the current branch, working tree, diff, relevant tests, manifest, dependency versions, and CI.
- Work on a focused branch from current `main`.
- Never push changes directly to `main`.
- Never merge a PR without explicit user authorization.
- Do not install dependencies, publish releases, or make external changes without authorization.
- Update implementation status and decision records when behavior or decisions change.

## Verification and reporting
- Test failure behavior, not only successful paths.
- Run the relevant Android lint, unit-test, and build tasks.
- Report exact commands and actual results.
- Identify untested Android versions, devices, hardware, and runtime integrations.
- Do not claim a feature is operational merely because its interface, model, placeholder screen, or test exists.
- Do not claim GrapheneOS device verification without recorded device and OS evidence.
