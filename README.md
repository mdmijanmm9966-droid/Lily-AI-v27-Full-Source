# Assistant Plus Auto Mode — Lily AI Skill

This package adds a host-neutral skill specification for task planning and safe
execution in Lily AI. It is not a standalone automation engine. Lily must
provide real task, browser, filesystem, download, voice, permission, and
provider adapters before the skill can perform those actions.

## Files
- `SKILL.md` — complete agent behaviour and safety contract.
- `config.json` — registry metadata and triggers.
- `INTEGRATION.md` — Android/backend implementation contract.

## Audio preservation
The eight existing audio files listed in `config.json` are immutable. Integrate
through wrapper/adapter files only. Verify their SHA-256 hashes before and after
every source integration.

## Activation
Register the skill, keep it disabled until the required adapters are connected,
then run the acceptance tests. A skill file alone does not create Android
features or background/cloud infrastructure.
