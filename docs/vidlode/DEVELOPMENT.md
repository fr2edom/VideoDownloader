# VidLode 2.0.0 — development baseline
Date: 2026-12-26. Status: stage 00, preparation. This is a working specification, not a released APK.

## Baseline and constraints
- Base: VideoDownloader tag v1.0.0. Preserve the stable tag and main branch.
- User acceptance of original v1.0.0 reported; independent reproduction not established.
- Development branch: vidlode/develop (temporary separation; dedicated repository may be established separately).
- Android 10+ (API 29), arm64-v8a, applicationId ru.home.video, baseline versionCode 23.
- Preserve existing application data, original icon geometry, Nothing OS styling and stable downloader behaviors.
- Upgrade requires original signing certificate and versionCode >23. Same applicationId cannot coexist as two installed apps. Do not silently change applicationId or signing key.
- Device-local operation; no mandatory home server or VPS.
- Baseline build: JDK 17, Gradle 8.9, AGP 8.7.3, SDK 35, Chaquopy 17.2.0, Python 3.12, yt-dlp 2026.12.12. Dependencies should not be changed before baseline verification.
- GPL-3.0 and third-party notices/source obligations retained.

## Recovered roadmap (partial)
| Milestone | Scope |
|---|---|
| 1.0.x | VidLode foundation and regression protection |
| 1.1 | Download manager |
| 1.2–1.2.1 | Media library and widgets |
| 1.3 | Additional supported sources |
| 1.4 | Automation |
| 1.5 | yt-dlp improvements |
| 1.6 | HTTP/HLS/DASH |
| 1.7–1.7.1 | Browser and ad blocking |
| 1.8 | Video discovery |
| 1.8.1–1.8.9 | 1.8.1 player; 1.8.2 site players; 1.8.3 viewing history; 1.8.4 movie library; 1.8.5 viewing widgets; 1.8.6 torrents; 1.8.7 torrent streaming; 1.8.8 cache; 1.8.9 torrent history (recovered from prior conversation) |
| 1.8.10 | Requirement 023: stream to VLC on the same Wi-Fi network; local HTTP, access control, Range for files |
| 1.8.11 | Requirement 024: DLNA/UPnP AV for compatible Smart TVs incl. Samsung Tizen and LG webOS |
| 1.8.12 | Requirement 024: Google Cast on compatible receivers |
| 1.8.13 | Format compatibility and transcoding |
| 1.9 | Integration and optimization |
| 2.0.0 | Stable release |

Dynamic icon: preserve bird geometry; white idle, blue downloading, yellow paused, green completed, red error, purple playback; five backgrounds (transparent, black, white, gray, system), manual color, disable dynamic mode, settings persistence, no interruption of active downloads. Android launcher support must be validated; exact behavior may be launcher-dependent.

Prior plan reportedly had 24 requirements. This document does not invent the missing original identifiers/text. Reconcile against the original plan before marking any requirement complete. Downloading and playback must respect source access rights; universal site/TV support cannot be guaranteed.

## Stage 00 exit criteria
- [x] Verify baseline configuration and repository access.
- [x] Isolate development branch from stable tag.
- [ ] Recover exact requirement register and unresolved roadmap details.
- [ ] Audit original source, data store, signing and existing tests.
- [ ] Run baseline build and test commands; record CI run and artifacts.
- [ ] Confirm migration strategy and regression acceptance checklist.

## Stage 01 proposed first build: 1.0.1-alpha01
- Rename visible application and project branding; preserve package identity and existing data.
- Keep download engine versions and functionality unchanged initially.
- Add automated regression tests with failing test before behavior changes; enable CI for the isolated development branch.
- Choose a monotonic versionCode after confirming signing/upgrade path.
- Verify on Samsung S26 Ultra and realme C53: installation over existing APK (same signer), existing downloads/settings, queue, pause/resume, cancel/restart, interrupted network, screen-off downloading, Share intent, single-task behavior, file access and notifications.
- Publish no stable release until CI and device acceptance pass. Keep changelog, source snapshot, hashes and license notices.

## Stage 00 source review (2026-12-26)
- Actual baseline uses Java + Python, not Kotlin. Do not introduce a Kotlin migration during baseline verification.
- MainActivity.java: share intake, queue, settings and UI; DownloadService.java: foreground download worker, partial files, publishing and audio/video merge; downloader.py: source validation, extraction, formats, resume and retry.
- QueueStore: SharedPreferences queue/jobs, persisted taskId/recordId/videoId, folder, pause and hold flags. HistoryStore: SharedPreferences history/items and content URIs. FolderAccess: SAF access and write probe. Partial files reside under filesDir/partial. Default destination Download/VideoDownloader. Preserve these in regression checks.
- Current Python and Java validation restrict sources to VK/VK Video/OK/Rutube. Expansion belongs to later milestones.
- Independent app was previously requested: a separate applicationId enables coexistence but cannot automatically read the old app's private preferences or partial files. Use an explicit export/import design if coexistence is selected. Preserve the old app and data. Do not decide identity solely to simplify upgrades.
- Existing build workflow only watches main and develop-v0.18; add isolated debug CI for vidlode/develop. Release workflow is not changed. Debug APK is not a migration test or stable release.
- Exact original requirements 001–022 remain unverified. Recovered roadmap is not a substitute for that register.

## Stage 00 verification record
- Baseline debug compilation: success, GitHub Actions run 51985263446, commit 2bf4d5be7cc1f18e43bf5b755daa65f0da37d72c, artifact 17926691484 (VideoDownloader-debug, 17,955,888 bytes). Artifact archive SHA-256: 91519ffc1dfe3c9e93bc789dff8a9a6e3aa64b5dda93ee528f4e2ed2c9038c73. This is not a signed upgrade test.
- Eleven offline downloader regression tests added at tests/test_downloader_baseline.py; CI uses pinned yt-dlp and runs tests before compiling. Run 51985389488 was in progress at the time of this record; results not yet verified.
- Initial source audit covers main UI, service, preferences stores, file access and Python engine. Deeper Android lifecycle, migration, signing and security review remains open.
- Proposed independent-app identity for subsequent alpha: applicationId ru.home.vidlode, retain Java namespace initially; old VideoDownloader remains installed and untouched. This is a proposal, not an implemented change. Cross-app data transfer requires an explicit user-controlled import/export mechanism and new SAF folder permission, not private-data access. Existing unfinished downloads remain in the old application unless a dedicated verified transfer feature is implemented.
- For alpha acceptance: install both applications simultaneously, verify launch and independent settings, queue and completed-file history, background operation, network interruption/resume, share routing, storage access, and preservation of old application files. Do not silently migrate or delete private data.

## Stage 01 — 1.0.1-alpha01
- Baseline CI run 51985389488 completed successfully, including all 11 offline regression checks.
- Independent identity implemented: applicationId ru.home.vidlode; versionCode 24; versionName 1.0.1-alpha01; label VidLode. Java namespace remains ru.home.video. Manifest component names explicitly identify original Java classes, and shortcuts target the new package and actions.
- Default public output folder Download/VidLode. Existing VideoDownloader app and private data remain separate. No import/export migration yet.
- Signed alpha workflow uses existing repository release signing configuration; no signing material is committed or exported. Verifies package, version, launcher activity, label, APK signature and generates SHA256SUMS.txt and APK-INFO.txt.
- CI commit f5ef07c7cbcb3609a6457177e35bdf63cf52efb4; run 51986438817 queued when recorded. Artifact name VidLode-1.0.1-alpha01. No claim of successful alpha build or runtime acceptance until verified.
- Dynamic icon, new features and exact original requirements register remain open.

## VL-001 — alpha01-fix1
User reported Android 17, Rutube HLS TLS handshake timeout at river-m9-mts-381.rtbcdn.ru while processing selected format. Initial alpha installation/launch, APK hash and package metadata confirmed by screenshots. Functional acceptance remains open.
Added 5 offline regression tests in tests/test_download_retry.py (test-only commit a270f96b1f9b00b12322fbc38f3fc6e1d9e6bd0b, CI 51989516146). Added bounded three-attempt retry around selected-format download, with 2/5 second cancel-aware backoff; same format, info and output path; no alternate CDN substitution or TLS certificate bypass. Permanent errors not retried. Version 1.0.1-alpha01-fix1, code 25, same app ID and signing config. CI commit e7cd1815d2ca77bc6c3bfcd3a497fd72c67f293c, run 51989597715, artifact VidLode-1.0.1-alpha01-fix1. Both CI outcomes and real-device retest pending at record time. Persistent CDN/network failure can still prevent download; retry handling does not prove external cause fixed.

## 1.0.1-alpha01-fix1 verification
CI 51989597715 stopped at tests due to Mock lacking __enter__; corrected test infrastructure to MagicMock, commit e4ead7b3c6a407fae576c129ed50bb90c2e32d15. CI 51995092386 completed successfully: 16 regression tests, signed APK identity checks and upload. Artifact 17930397831. User reports VL-001 no longer occurs. Full device acceptance of other scenarios is not confirmed.

## 1.1.0-alpha01 — download manager, priority first slice
VersionCode 26; same package ru.home.vidlode and signing configuration. Persist LOW/NORMAL/HIGH per job; old jobs lacking the priority field default to NORMAL. QueuePriority chooses highest eligible priority, skips held jobs, and uses existing order as tie-breaker. Active job is not preempted; priority editing disabled for it. Manual reorder still controls ties; explicit resume unholds the selected job and the scheduler selects highest eligible priority. New menu “Изменить приоритет”; current priority displayed for each item. No changes to Python downloader, history schema or file deletion. Added 9 Java policy checks; local Java 17-compatible compilation and execution passed. CI must also run existing 16 Python tests and Java checks before signed build. Remaining 1.1 statistics and other manager features not yet implemented. Device checks: upgrade preserves data, priority selection persists through restart, held high-priority item skipped, equal-priority order preserved, active download not interrupted, old error fix regression. Termux logs use .txt.

## 1.1.0-alpha01-fix1 — VL-002 / VL-003
User acceptance of 1.1.0-alpha01: 11/12; high-priority-before-normal not confirmed. User separately reports stalled preparation after raising priority, pause not responding, high-priority job selected after restart. CI 51996294320 success. Root cause of device stall not proven. Source inspection identified pause UI disabled while cancellation pending and cancellation-unaware retry waits. Hotfix: central global pause request persists pause and prevents auto-advance, pending stop state remains visible; publishing is not interrupted by global pause. Cooperative retry cancellation checks, 120s no-progress watchdog requests pause (does not kill worker), completion removes by taskId, guarded transition recovery, queue event log rotated locally and exported through SAF as queue_diagnostics.txt. No URL/title in event log. Added 5 Python and 15 Java policy checks (45 total expected); test files committed before implementation, RED execution not independently verified. Signed build versionCode 27, same app ID and signing config. CI commit dd3a29dc602fa0702bb63d02f5b42ab92a10fdeb, run 52107648090, artifact VidLode-1.1.0-alpha01-fix1. Build/test results pending at record time; runtime acceptance and actual stalled network operation cancellation remain unverified. A socket already blocked may not exit until its timeout or return; no forced thread termination. Further development only on explicit user command.

## 1.1.0-alpha01-fix1 acceptance
CI 52107648090 completed successfully (45 checks, signed build and metadata verification). User acceptance 17/17; VL-001/002/003 closed for tested cases. Supplied queue_diagnostics.txt contains seven cooperative cancellations, all under 250 ms from request to worker end; high-priority selection and global pause suppression confirmed. No watchdog trip or successful download completion recorded in that file. No independent long-duration load test.

## 1.1.0-alpha02 — download metrics
VersionCode 28, same applicationId and signer configuration. Added DownloadMetrics (per-task monotonic active time; stream bytes/size; speed and peak; observed positive byte deltas after first callback per stream attempt; estimated effective average; retry event count; bounded last 60 speed observations). MetricsStore checkpoints on progress no more frequently than 5 seconds and on stream/config/retry/stop events; abrupt process death can lose recent observations. Queue estimatedBytes is optional and old jobs default to unknown; completed history stores encoded snapshot and final file size separately, old entries remain readable. Aggregate queue progress covers current queued tasks only, unknown if any size unavailable. Stream total and ETA may be estimates; retry events do not equal TCP connection count; graph samples are not a uniform time series. UI displays queue summary, active and paused metrics, history summary and completed detail graph. No new dependencies; priority/pause policy preserved. Added 22 Java metrics assertions and 5 Python tests, total 72 expected checks (26 Python + 46 Java). Tests authored; independent RED execution not established. CI commit 3c6b470a0e23596d312d8c95b41f46e0800ad7d6, run 52110031393, artifact VidLode-1.1.0-alpha02. Build/test/device results pending at record time. Termux logs use .txt.

## 1.1.0-alpha02 acceptance
User acceptance 22/22; CI 52110031393 success; 72 automated checks. User diagnostic log subsequently contained 5 successful worker completions and 2 cooperative interruptions, no unexpected exceptions in the additional records. No independent validation of numerical statistics or sustained load from this log.

## 1.1.0-alpha03 — queue control slice
VersionCode 29, same applicationId and signer configuration. Implemented global and per-task media rate ceilings (0–102400 KiB/s; effective min of nonzero limits), inner HTTP/fragment retries (0–20, default 10), applied at next task start. Extraction and outer retries remain unchanged. Batch input up to 20 unique whitespace-separated links, serial extraction, first compatible MP4, cancellation discards uncommitted batch; existing search gate retained. Group priority/hold/unhold by task identity, active task excluded, deletion of selected jobs requires no active download or search and confirmation. View filters and sorting are presentation-only. Duplicate check includes same source video ID and same format, or exact URL and format; old entries without video ID fall back to URL. Free-space check enforces 64 MiB internal reserve and estimates remaining data, checks default destination before publishing, arbitrary SAF provider capacity unknown; merge overhead is not fully predicted. Parallel downloads and dedicated network-recovery policy deferred to separate implementation; existing cooperative retry/resume behavior retained. Added 21 Java assertions and 3 Python test cases, 96 expected checks total. Tests authored before implementation; independent RED execution not established. CI commit b041de817603fc4a5a23515413e6efa5dc00a6b0, run 52115876840, artifact VidLode-1.1.0-alpha03. Build, automated and device acceptance results pending at record time. Logs in .txt.

## 1.1.0-alpha03 acceptance
CI 52115876840 completed successfully, including all 96 expected checks, signed build and package verification. User acceptance 30/30. VL-004 additionally reported: active task rate menu disabled and rate settings captured at worker start; original static behavior accepted for pre-start settings only. No parallel downloads or dedicated network recovery in this version.

## 1.1.0-alpha03-fix1 — VL-004 live rate changes
VersionCode 30, same app ID and signing config. Verified pinned yt-dlp 2026.12.12 source: FileDownloader.slow_down(start_time, now, byte_counter) called by HttpFD per block, fragment downloader uses HttpQuietDownloader and defaults to one worker. Added thread-scoped native hook, restores original in finally, limits each newly transferred block using monotonic clock and current effective rate, checks cancellation and rate changes at up to 100 ms sleep intervals, signals heartbeat during intentional waits. Native HTTP and native HLS/DASH use this path; fixed 64 KiB buffer and explicit one fragment worker. Initial static limit retained as fallback for non-native downloaders, which do not guarantee live change. UI permits active task editing; QueueStore persists before publishing volatile settings, updates by task identity. No task restart, queue reorder, or partial-file deletion requested by rate change. Retry settings remain next-start only. 11 added Python tests (10 deterministic/scope checks and one local HTTP integration); 107 total expected checks. Tests authored before implementation, independent RED run not verified. CI commit 1a08ddfca76d01887de01bafb79cea7251f0b192, run 52133094243, artifact VidLode-1.1.0-alpha03-fix1. Build and device acceptance pending at time of record. Speed is averaged at block granularity, not exact instantaneous throughput; pending socket reads cannot be interrupted immediately. Logs .txt.

## 1.1.0-alpha03-fix1 acceptance
CI 52133094243 succeeded (107 automated checks, signed APK identity checks and upload); user acceptance 20/20. VL-004 closed for tested native sources. User diagnostic log confirms in-worker rate updates and one 120s watchdog event followed by cooperative worker termination in approximately 7.34 seconds. Root cause of that stall not established; no independent numerical rate measurements in log.

## 1.1.0-alpha04 — parallel scheduler
VersionCode 31, same applicationId/signing configuration. Default one slot, configurable 1–5. Main-looper admission with stable priority selection, task-ID and canonical partial-directory ownership; each Worker has separate cancellation, metrics, rate, progress, error, and activity timestamp. Registry release validates owner identity. Reduced slot count does not preempt running work. Active rows use worker identity; waiting task/group operations exclude active workers; individual pause and removal drain only target. Global pause prevents new admission; publishing not forcibly interrupted. Existing search gate drains active transfers during metadata inspection and resumes after search when allowed. Native rate dispatcher registers per-thread limiter instead of holding a global lock through network I/O; equal shares of total ceiling across registered workers, capped by individual limits; unused capped share is not redistributed, external downloader fallback not guaranteed to honor dynamic changes. Added per-worker watchdog with phase, cooperative cancellation and hold/error persistence; ordinary task failures isolate task; inaccessible destination folder blocks new admissions until recovery. Serial cancellable merge/publication lock, known remaining-size reservations and 64 MiB free-space floor, memory admission based on system lowMemory and 32 MiB Java heap headroom for additional workers; no guarantee against native memory pressure or unknown sizes. Existing queue/history schemas additive; preserve existing partial paths; completed-task lookup avoids repeat publication when history already persisted. Crash between external file creation and history commit remains non-atomic. Automatic network-triggered recovery deferred to alpha05. RED run 52153921198 failed at test_scopes_overlap_and_dispatch_by_thread, 42 Python tests; old native rate scope serialized workers. Added 22 Java policy assertions, 13 Java registry assertions and 3 Python parallel rate tests including five overlapping local HTTP downloads. 145 expected total checks (43 Python, 102 Java assertions). CI commit c5b73ed386e8a94b09fd5189c554f918ee85157f, run 52154861443, artifact VidLode-1.1.0-alpha04. Build/device verification pending when recorded. Termux logs .txt.

## 1.1.0-alpha04 acceptance
CI 52154861443 succeeded (145 automated checks; signed APK verification and upload). User acceptance 35/35. Exported journal: 431 lines, 213 alpha04 events; 44 worker starts, 15 successes, 24 cooperative cancellations, five worker starts in a service session without matching terminal events before a new process/session. Cause unknown; no new watchdog and no uncancelled worker exceptions visible. Journal is not proof of no crashes.

## 1.1.0-alpha05 — network recovery and diagnostic sessions
VersionCode 32, same applicationId and release signing. Add ACCESS_NETWORK_STATE and foreground-service-scoped default-network callback. Network capability INTERNET is used as a route signal (not proof of reachability; VALIDATED is deliberately not required so blocked Android validation probes do not prevent downloading). When the default route is lost, cancel only workers in networking phases; retain task, partial files, priority and metrics, and wait without consuming scheduler retries. Do not interrupt local merge/verify/publication solely due to network loss. Worker ownership is released only after cooperative exit. On new route, fill eligible slots; manual/global holds, folder block and search gate still win. Terminal transient downloader errors and watchdog stalls get at most min(3, configured mediaRetries) whole-task replacements at 5/10/20 s, independent of yt-dlp's existing internal retries; unknown and permanent errors are held. Scheduling attempts/deadlines persisted additively. Explicit resume can reset scheduler budget. AutoResume on app launch now respects manual global/individual pauses. Retry deadline is wall-clock based for persistence; implausibly future timestamps are treated as due after clock adjustment. No retry timer or held WakeLock during pure offline waiting; one delayed callback for eligible backoff, watchdog only while workers exist. Android may defer Handler timers during deep sleep; dataSync foreground-service timeout and force stop are honored, not bypassed. A process killed by the OS is not silently restarted; app launch uses existing autoResume preference. Real network/device verification remains necessary; no change to publication crash atomics or non-native rate-limit fallback.
Log entries include random process/session identity, worker stop reason/category, retry scheduling and service close reason; prior unclosed session marker means abrupt end is possible, not established crash cause. No URL/title included in queue journal. Add 14 Python exception classification tests and 36 pure Java recovery policy checks; full CI/device acceptance pending.

CI 52457948581 completed successfully for commit 446e6c317573a1e84c0b59d10d6fcb1b344ea63d: 57 Python tests, 138 Java assertions (195 total), release build successful, package ru.home.vidlode versionCode 32/versionName 1.1.0-alpha05, APK v2 signature verified. The signing certificate SHA-256 matches alpha04 (0421a5bef7fa2153240054ef6ca4a540a4650601aa13e5e3324b09e0d94779fa). Artifact VidLode-1.1.0-alpha05 ID 18116904669 uploaded; device acceptance pending.

## 1.1.0-alpha05 acceptance and requested follow-up (2026-12-29)
User reports all 35 acceptance checks passed. Fresh diagnostic journal not yet reviewed.
Requested change: lowering the parallel-download setting must also affect tasks already downloading. Excess active tasks should return automatically to the waiting queue, not be manually held. Proposed implementation: retain up to the new slot limit by priority, then existing queue order; cooperatively stop excess network transfers, release slot ownership only after each worker exits, preserve partial bytes, metrics, priority, retry budget and settings; no error or retry charge for this intentional stop. Respect global/individual pauses, network and search gates. Do not interrupt non-cancellable final publication; allow safe draining and converge to new limit. Increasing slots or completing a retained task automatically admits eligible waiting jobs. Test 5→3→1→5, selection/ties, progress preservation, repeated changes while draining, network interruption, manual holds and final publication. Pending implementation; do not modify executable code until explicit user approval.
