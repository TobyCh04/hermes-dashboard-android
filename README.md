# Hermes Dashboard Android

Native Android access client for the Hermes Dashboard control plane.

This repository currently contains the frozen T11.1 scope and shared API route contract only. The Gradle/Compose application shell begins in T11.2; no UI, app binary, local database, or independent backend is introduced by this task.

## Repository boundary

The sibling `hermes-dashboard` repository remains the sole owner of FastAPI, the React/Vite desktop app, `control-plane.db`, project and plan projections, worker protocol, artifact storage, Cron integration, and Syncthing integration.

This Android repository is an API client. It must never:

- open, copy, sync, or modify `control-plane.db`, Hermes state/session/profile files, or any coordinator SQLite file;
- read project-plan Markdown, repositories, worktrees, artifact-store files, or Syncthing configuration from a filesystem path;
- run a second FastAPI service or create another mutable source for project/task state;
- register or impersonate a worker, claim leases, or persist a worker lease token;
- embed a Tailnet IP/hostname, Syncthing key, Hermes credential, webhook URL, username/password, OAuth secret, or application token.

Server-returned fields such as `repository`, `worktree`, plan `path`, and Syncthing folder `path` are opaque coordinator metadata. They are not Android-local paths and must not be passed to device filesystem APIs.

A later Room cache may store age-labelled read snapshots for offline display. It remains disposable and non-authoritative, and unsafe mutations stay disabled while offline.

## Access model

The app uses the same FastAPI origin as the laptop web SPA. Configure it at runtime with the coordinator's protected MagicDNS/HTTPS origin:

`https://<coordinator-host>.<tailnet-name>.ts.net`

Do not commit the expanded hostname or a personal IP address. Tailscale membership, Tailnet ACLs, and the coordinator host firewall are the single-user access boundary. There is intentionally no application login, OAuth flow, user database, or embedded API credential.

The coordinator continues to listen on the protected host boundary at `0.0.0.0:8099`. A Tailnet HTTPS proxy may forward to that same service; it must not use Funnel or public exposure. The direct protected origin is `http://<coordinator-host>.<tailnet-name>.ts.net:8099` when HTTPS proxying is not enabled.

Any device allowed by the Tailnet ACL can perform supported human actions. Android must retain explicit confirmation for high-impact writes, server-side state/verification gates, idempotency keys, conflict rendering, and audit visibility.

## Shared contract

The authoritative server contract is:

- sibling checkout: `../hermes-dashboard/MOBILE_API_CONTRACT.md`;
- executable tests: `../hermes-dashboard/tests/test_mobile_api_contract.py`;
- route constants in this repository: `app/src/main/java/com/hermes/dashboard/network/ApiContract.kt`.

Initial Workspace loading uses four independent existing reads: projects, missions, tasks, and workers. A selected plan, task detail, project overview, or artifact is loaded on demand. Cron and Syncthing each load independently. T11.1 therefore adds no `/api/mobile/*` aggregate and no second projection store.

Existing route families:

- `/api/projects` and `/api/projects/{project_id}/plan`;
- `/api/control-plane/missions`;
- `/api/control-plane/tasks`, task detail, activity, project overview, and dependency actions (`PATCH`/`PUT .../dependencies`);
- `/api/control-plane/workers`;
- task artifact download, evidence projection, human clarification answer, retry, pause, and decision routes;
- `/api/cron`;
- `/api/syncthing`.

Worker registration/heartbeat/claim/lease, artifact submission, verification submission, worker clarification request, completion, and failure routes are not Android user operations. Android can read their resulting state and evidence but must not acquire worker credentials or lease tokens.

Human mutations must render `409` stale/lifecycle conflicts and refetch current state. Clarification answer, retry, and decision requests use a stable idempotency key; only the exact same request may be replayed with that key. Project-plan writes use the latest `_source_sha256` and must not overwrite a `409` source conflict.

## Deliberate T11.1 non-goals

- No Gradle project, Compose UI, navigation, endpoint store, Room schema, notification service, or APK yet; those belong to T11.2 and later tasks.
- No system telemetry, process list, model/provider overview, session browser, Hindsight Explorer, general Hermes settings, or remote shell.
- No Android-specific backend endpoint without measured evidence that existing routes are unsuitable.
- No change to worker/lease semantics or the desktop React/Vite application.

## Verification handoff

From the laptop Tailnet peer, run this before and after restarting the canonical dashboard supervisor:

`python ../hermes-dashboard/scripts/smoke_mobile_access.py --base-url https://<coordinator-host>.<tailnet-name>.ts.net`

It performs read-only checks for the SPA, projects, Cron, Syncthing, task list, and one task detail when available. Physical-LAN/public denial must be verified separately at the host firewall boundary.
