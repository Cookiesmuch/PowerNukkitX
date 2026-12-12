# Plugin hot reload (PNX beta)

Unified plugin hot reload for PowerNukkitX beta. Edit a plugin, run `/hotreload`, and the server reloads it without a restart. A file watcher and the `/hotreload` command are included, along with an `onHotReload` state hook so plugins can carry state across reloads.

Covered by the series on top of beta `57042d4be`:
- unload plugins fully and make `reloadPlugin` load new classes
- watcher, `/hotreload` command and `onHotReload` state hook
- rebind edited custom entities and respawn live ones
- apply edits to items and blocks, resync clients
- transfer players to this server for block palette changes
- `hotreload all` skips internal and jarless plugins

Status: unit and integration suite passes (1587 tests, 0 failures, see TEST-RESULT.md). Parked, not submitted upstream.

## Not yet tested live

These paths pass the automated suite but have not been run against a live server with real clients:
- items
- blocks
- resync
- player transfer

Treat them as unverified until someone plays through them on a running server.
