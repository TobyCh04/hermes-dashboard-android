# Hermes Dashboard Android

Native Android access client for the Hermes Dashboard control plane.

T11.2 adds the first native shell: a Kotlin/Jetpack Compose app, Navigation Compose container, manual dependency container, Room-backed endpoint settings, and Retrofit/OkHttp connectivity check. T11.3 adds the first read-only Workspace flows, T11.4 adds guarded human task actions, and T11.5 adds compact Cron and Syncthing monitors. T11.6 adds protected snapshot caching, connectivity state, deep links, data-only FCM event handling, runtime notification permission handling, and server-side device enrollment. T11.8 reconciles the executable route/field matrix, degraded project responses, revision conflicts, idempotency replay, human artifact upload, and verification-gate failure fields. The app remains a client of the existing dashboard service and does not introduce an independent backend or state authority.

## Repository boundary

The sibling `hermes-dashboard` repository remains the sole owner of FastAPI, the React/Vite desktop app, `control-plane.db`, project and plan projections, worker protocol, artifact storage, Cron integration, and Syncthing integration.

This Android repository is an API client. It must never:

- open, copy, sync, or modify `control-plane.db`, Hermes state/session/profile files, or any coordinator SQLite file;
- read project-plan Markdown, repositories, worktrees, artifact-store files, or Syncthing configuration from a filesystem path;
- run a second FastAPI service or create another mutable source for project/task state;
- register or impersonate a worker, claim leases, or persist a worker lease token;
- embed a Tailnet IP/hostname, Syncthing key, Hermes credential, webhook URL, username/password, OAuth secret, or application token.

Server-returned fields such as `repository`, `worktree`, plan `path`, and Syncthing folder `path` are opaque coordinator metadata. They are not Android-local paths and must not be passed to device filesystem APIs.

Room stores the user-entered dashboard origin plus disposable, age-labelled read snapshots encrypted with Android Keystore. The cache remains non-authoritative, unsafe mutations stay disabled without a usable network, and Android backup is disabled because these snapshots contain private coordinator state.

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

Initial Workspace loading uses four independent existing reads: projects, missions, tasks, and workers. A selected plan, task detail, project overview, or artifact is loaded on demand. Cron and Syncthing each load independently. T11.8 therefore adds no `/api/mobile/*` aggregate and no second projection store.

Existing route families:

- `/api/projects` and `/api/projects/{project_id}/plan`;
- `/api/control-plane/missions`;
- `/api/control-plane/tasks`, task detail, activity, project overview, task creation/deletion, and dependency actions (`PATCH`/`PUT .../dependencies`);
- `/api/control-plane/workers`;
- task artifact download, evidence projection, human clarification answer, retry, pause, decision, and multipart human-upload routes;
- `/api/cron` plus the current `POST /api/cron/{job_id}/pause`, `POST /api/cron/{job_id}/resume`, `POST /api/cron/{job_id}/trigger`, and `DELETE /api/cron/{job_id}` mutations;
- `/api/syncthing`.

Worker registration/heartbeat/claim/lease, artifact submission, verification submission, worker clarification request, completion, and failure routes are not Android user operations. Android can read their resulting state and evidence but must not acquire worker credentials or lease tokens.

Human mutations must render `409` stale/lifecycle conflicts and refetch current state. A task detail's opaque `revision` is sent back as `expected_revision` on pause, dependency, clarification-answer, retry, decision, delete, and human-artifact-upload writes. Project-plan writes use the latest `_source_sha256` and must not overwrite a `409` source conflict. Task creation, plan writes, task writes, and human uploads replay only the exact same payload with the same idempotency key; a changed payload returns structured `idempotency_key_reused`. Cron has no idempotency receipt or revision precondition, so Android disables duplicate in-flight requests and refreshes after success, conflict, or timeout.

### T11.8 route and field matrix

The backend prose and executable contract in the sibling repository are the
authority; these are the Retrofit paths and DTO fields the Android client
must match:

| Operation | HTTP route | Request precondition/receipt | Android response or conflict fields |
|---|---|---|---|
| Projects read | `GET /api/projects` | none | `projects`, optional `schema_version`, `updated_at`; nonblank top-level `error` is degraded data, never a healthy empty list |
| Plan read/write | `GET`/`PUT /api/projects/{project_id}/plan` | `_source_sha256`, `_idempotency_key` on write | `project`, `markdown`, `relative_path`, `sync`; stale `409` has `stale_project_revision`, `expected_sha256`, `current_sha256`, `current_project` |
| Task create | `POST /api/control-plane/tasks` | `idempotency_key` | task with `revision`; exact replay has `idempotent_replay: true`; changed payload is `idempotency_key_reused` |
| Task pause/dependencies | `PATCH /api/control-plane/tasks/{task_id}/pause`, `PATCH` or `PUT /api/control-plane/tasks/{task_id}/dependencies` | `expected_revision`, `idempotency_key` | current task; stale `409` has `stale_task_revision`, expected/current revisions, `current_task` |
| Clarification/retry/decision | `POST /api/control-plane/tasks/{task_id}/clarification/answer`, `/retry`, `/decision` | `expected_revision`, `idempotency_key` | current task; decision remains blocked by server verification gates |
| Task delete | `DELETE /api/control-plane/tasks/{task_id}` | `expected_revision`, `idempotency_key` when using the Android response form | `{deleted, task, idempotent_replay}` or lifecycle conflict |
| Human evidence | multipart `POST /api/control-plane/tasks/{task_id}/artifacts/human-upload` | `kind`, lowercase `sha256`, `expected_revision`, `idempotency_key`, `metadata`, safe `file` | `{artifact, task, idempotent_replay}`; upload changes `task.revision` but never approves |
| Cron mutations | `POST /api/cron/{job_id}/pause`, `/resume`, `/trigger`; `DELETE /api/cron/{job_id}` | no revision or replay receipt | helper result; refresh `/api/cron` after every result, `409`, or uncertain timeout |

Task `verification_summary` uses the exact fields `passed`, `required`,
`missing`, `failing`, `pending`, and `results`. `failing` is a list of names,
not `failed`; Android keeps a non-empty list and renders it in conflicts. A
verification-gate `409` has `detail.code="verification_gate_failed"` plus the
same summary fields. FastAPI `detail` can be a string, object, or validation
array; the mutation parser extracts `message`, `detail`, `error`, or `msg`
without rejecting unknown fields.

`GET /api/projects` is special: a `200` body such as
`{"projects": [], "error": "Status file schema is unsupported"}` means the
coordinator is reachable but its project data is degraded or incompatible.
`RetrofitWorkspaceRepository` raises a compatibility-readable degraded-data
error, so Workspace does not silently show an empty project grid.

## Native shell scope

- The launch destination is the endpoint settings screen.
- A bare MagicDNS hostname is normalized to HTTPS; a complete protected HTTP or HTTPS origin can also be entered.
- A valid origin is saved locally before `/api/projects` is checked. Transport and non-2xx failures remain saved and render as `Unavailable`, so the user can correct or retry them.
- There is no authentication screen. Tailscale membership, Tailnet ACLs, and the coordinator firewall remain the access boundary.
- Workspace is opened explicitly after an origin has been saved. There is still no system telemetry, process list, session browser, general Hermes settings, remote shell, or Android-specific backend.

## Workspace and monitoring scope (T11.3–T11.5)

- The Workspace project grid links to a mission board with project health, workers, execution activity, task filters, and task cards.
- The project board defaults to unfinished projects; finished projects remain available through the explicit board filter dropdown. Long project, task, approval, activity, artifact, evidence, Cron, Syncthing, dependency, mission-filter, and task-creation selection lists show a bounded preview with an accessible `Show all (N)`/`Show less` toggle. Loading, error, and empty states are never hidden behind list collapse.
- Task detail provides read-only overview, verification/evidence, artifact download availability, and activity views. Coordinator filesystem paths remain opaque; only reduced repository labels are shown and URI-only artifacts are not treated as device files.
- Tasks requiring a review or clarification appear in a full-screen approval inbox. Guarded human actions remain server-authoritative; the Cron and Syncthing monitors add no service-control or remote-shell actions.
- Cron shows schedule, enabled state, next/last run, and the latest result or error summary. Syncthing shows daemon availability, device connectivity, folder state/progress, last sync, and folder/service errors.
- Cron and Syncthing use separate repositories and ViewModels created from the same saved Tailnet origin. A failure in either monitor does not replace the other monitor or a valid Workspace snapshot.
- The visible Cron screen polls every 30 seconds and Syncthing every 15 seconds. Navigation and app lifecycle events stop their polling when the screen is hidden or the app is backgrounded.
- Projects, missions, tasks, and workers load independently. Successful snapshots stay visible with age and stale/error labels when a refresh fails; disposable protected Room snapshots provide the same fallback across process restarts.
- Compact widths use bottom navigation and card/list layouts. Wider K Pad-class widths use a navigation rail while retaining the same mobile information architecture rather than rendering desktop tables.
- Monitor repositories are GET-only. Supported human Workspace mutations use the frozen control-plane contract; Android still never calls worker registration, lease, verification-submission, or arbitrary service-control routes.
- Notification channels, data-only FCM parsing, local deduplication, safe event copy, same-app deep links, and Android 13+ permission handling are wired. The coordinator remains responsible for server-side FCM credentials, device registration, and delivery; the Android package never contains a service-account credential.

## Visual system

The Android client uses the same **Coral Workbench** design direction as the sibling web dashboard. The canonical palette and interaction intent live in `../hermes-dashboard/design.md`; `AppTheme.kt` translates that system into native Material 3 roles rather than copying desktop geometry.

- Warm paper surfaces, signal-coral actions/focus, and softly contained 12 dp operational cards carry the shared soft-utilitarian tone.
- Coral remains the interaction accent. Success, warning, and error retain distinct green, amber, and red semantics and never rely on colour alone.
- The app keeps the Android system sans family, Dynamic Type scaling, native phone bottom navigation, K Pad navigation rail, sheets, dialogs, and touch behavior.
- Light and dark schemes stay in the same warm hue family; no dynamic system palette overrides the product identity.
- Semantic soft containers intentionally adapt the web status hues to Material 3 roles so native text/container contrast remains reliable.

## Build and test

Use JDK 17 and an Android SDK with API 35 installed:

```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
./gradlew connectedDebugAndroidTest
```

For a private sideloaded build, `local.properties` may provide a default
endpoint without putting a personal Tailnet hostname or IP address in Git:

```properties
hermes.default.origin=https://<coordinator-host>.<tailnet-name>.ts.net
```

The value is embedded in that local APK as the initial endpoint-field value.
The endpoint remains editable in the app, and a previously saved endpoint
takes precedence. `local.properties` is ignored by this repository.

### Firebase project configuration

Firebase is optional and disabled by default. The normal Android build does not
need a Firebase project, does not request an FCM token, does not enroll a device,
and does not request Android notification permission. Discord/WeChat remain the
default attention channels, while the app refreshes coordinator state when it is
opened. The Firebase Messaging dependency remains available to compile the
optional messaging service in the same APK; runtime behavior is gated by
`BuildConfig.FIREBASE_CONFIGURED`.

Firebase project identity is intentionally local-only. The normal build path is
to download the Android app's `google-services.json` from the Firebase console
to `app/google-services.json`; that file is ignored and the Google Services
Gradle plugin is applied only when it exists. Do not commit it.

For a build that cannot use the JSON file, the same values may be supplied in
ignored `local.properties`:

```properties
hermes.firebase.app_id=1:<project-number>:android:<app-id>
hermes.firebase.project_id=<firebase-project-id>
hermes.firebase.sender_id=<numeric-sender-id>
hermes.firebase.api_key=<android-api-key>
```

All four values are required for the fallback resource path. The Android app
uses Firebase only to obtain/rotate an FCM registration token; it does not use
that token as API authentication. The backend's Firebase Admin service-account
credential belongs on the coordinator host and is configured separately with
`HERMES_FCM_ENABLED=true`, `HERMES_FCM_PROJECT_ID`, and either
`HERMES_FCM_CREDENTIALS` or `GOOGLE_APPLICATION_CREDENTIALS`.

The instrumented suite verifies launch navigation, Room persistence, phone Workspace navigation, monitor content/error rendering, lifecycle-aware polling activation, independent error rendering, and the adaptive K Pad navigation rail. Its optional live check receives the origin at runtime, so no personal Tailnet address enters source control:

```bash
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.endpointOrigin=https://<coordinator-host>.<tailnet-name>.ts.net
```

The emulator or physical device must itself be able to resolve and route to that Tailnet origin. In normal use, install Tailscale on the Android device and join the permitted Tailnet before opening the app.

## Server verification handoff

From the laptop Tailnet peer, run this before and after restarting the canonical dashboard supervisor:

`python ../hermes-dashboard/scripts/smoke_mobile_access.py --base-url https://<coordinator-host>.<tailnet-name>.ts.net`

It performs read-only checks for the SPA, projects, Cron, Syncthing, task list, and one task detail when available. Physical-LAN/public denial must be verified separately at the host firewall boundary.
