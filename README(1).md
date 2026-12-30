# build-site — Cinematic Landing Page Builder

This package contains the skill instructions and metadata for a premium React
landing-page builder.

## Contents
- `SKILL.md`: full skill behaviour, design system, build workflow and checks.
- `config.json`: machine-readable metadata and runtime requirements.
- `LILY_INTEGRATION.md`: how to connect the skill to Lily AI.

## Important
This is a portable skill package, not a standalone website builder executable.
It becomes operational only when the host agent (Lily) supplies the filesystem,
terminal and browser capabilities described in the skill. Claude-specific tool
names from the original prompt are intentionally replaced with a host-neutral
tool contract.

## Install concept
1. Import this folder/ZIP into Lily's Skill Library.
2. Register `config.json` in the Skill Registry.
3. Make the Skill Router load `SKILL.md` when a matching user request is found.
4. Bind the abstract filesystem/terminal/browser operations to real, permission-
   checked Lily tools.
5. Run the acceptance checks on a test project before enabling it for normal use.
