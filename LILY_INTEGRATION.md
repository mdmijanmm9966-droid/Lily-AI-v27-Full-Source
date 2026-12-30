# Lily AI Integration Contract — build-site

## What this package provides
This package provides the skill's instructions and metadata. It does not itself
grant Lily the ability to create files, run npm, or open a browser.

## Required Lily-side components

### 1. Skill Registry
Store the skill ID, version, category, entrypoint and enabled state from
`config.json`. Prevent duplicate registration of the same ID/version.

### 2. Skill Loader
When `build-site` is selected, load the complete `SKILL.md` content and pass it
to the agent as task-specific instructions. Validate file size and encoding.

### 3. Skill Router
Match website-building requests against the trigger list and semantic intent.
Do not route native Android UI or unrelated coding questions here.

### 4. Tool Adapter
Implement these host-neutral operations using Lily's actual, permission-gated
tools:

- `filesystem.read(path)`
- `filesystem.write(path, content)`
- `terminal.run(command, cwd, timeout)`
- `browser.open(url)`

The adapter must return structured results including success, output, error,
exit code, and actual URL where applicable. Never silently convert a failed
operation into success.

### 5. Permission Manager
Ask for approval before overwriting/deleting an existing project, publishing,
deploying, spending money, or connecting an external account. Creating a new
project in an agreed workspace can follow the app's normal file-write policy.

### 6. Task Engine
Track the skill workflow as discrete steps. A step can be marked complete only
after its tool result confirms success. Preserve logs without storing secrets.

### 7. Validator
At minimum, check the `npm run build` exit code. If browser inspection is
available, also check navigation, responsive layout, image loading, and
interactive controls. Report any checks that could not be run.

## Suggested tool result schema

```json
{
  "ok": true,
  "stdout": "",
  "stderr": "",
  "exit_code": 0,
  "url": null
}
```

## Android/Lily implementation note
If Lily runs on Android, npm/Vite build execution may need a remote build
environment or a separately provisioned terminal environment. Android
AccessibilityService is not a substitute for a secure project filesystem and
build runner. Do not claim this skill is fully operational until the required
tools are actually connected and tested.
