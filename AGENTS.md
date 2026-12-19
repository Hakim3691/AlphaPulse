# AGENTS.md

Operating contract for AlphaPulse. Read before editing; consult [`FINALIZED_CONTRACTS.md`](FINALIZED_CONTRACTS.md) before altering decided behavior.

## Workflow (in order)
1. **Read & reuse first:** Inspect affected code and existing abstractions before adding anything new. Reuse repo patterns; never skip reading to save effort.
2. **BDD scenario first:** For behavioral changes or bug fixes, add or extend a failing `*BddSpec.kt` under `app/src/test/java/dev/daemonlogic/alphapulse/` (*given / when / then*) before implementing. Low-level helpers may use `*Test.kt`; skip a new spec only for pure docs, renames, or config changes with zero behavior shift.
3. **Minimal change:** Implement only what the scenario justifies—no drive-by refactors, extra abstractions, or unrequested UI/schema changes (deliberate contract-reversal commits below are the only exception). Keep validation, error handling, security, and data-loss protections intact.
4. **Verify locally** (read real output):
   - `./gradlew :app:testDebugUnitTest`
   - `python3 scripts/check_integrity.py`
   - `./gradlew :app:assembleDebug`
   - `./gradlew :app:verifyPackagedWeights` (when touching `app/build.gradle*`, `proguard*`, `assets/`, model weights, or packaging scripts—when in doubt, run it)
5. **Ship via CI:** Push to `main` only with passing local gates; never bypass, weaken, or skip a gate to turn a red run green (see [`docs/ci-incidents.md`](docs/ci-incidents.md)). Before pushing a `v*` tag, ensure Keep a Changelog notes for that version are already written in [`CHANGELOG.md`](./CHANGELOG.md) and present in the GitHub Release body (or ask before tagging if missing).

## Contract & Test Rules
- **Finalized contracts:** Never reverse a pinned decision without explicit user direction. When authorized, ship a single atomic commit that updates the guard spec, updates the matching row and pinned values in `FINALIZED_CONTRACTS.md`, and explains **why** in the commit body. Never delete rows/specs or weaken assertions.
- **Tests:** No upper cap on `*BddSpec.kt` or `*Test.kt`. Every test must assert real observable behavior—no empty or marker tests. Never drop below the floor enforced by `scripts/check_integrity.py` / CI; if removing obsolete or marker tests would lower the count below the floor, replace them with real behavioral assertions in the same commit rather than weakening the gate.
- **PRs:** Follow `.github/pull_request_template.md` without restating process prose.

## Non-Negotiables
- **Routing:** On-device Cactus Needle 3 + deterministic fallback only (no Microsoft-Decision-1, routing endpoints, API keys, or remote banners).
- **Model packaging:** Compiled-in Cactus engine; bundled, pinned Needle 3 checkpoint mounted from APK and verified before use (exact digest/size live in `FINALIZED_CONTRACTS.md` and build config).
- **Artifacts:** `arm64-v8a` only; separate debug/release APKs plus an arm64-only fused universal APK via `bundletool` for sideloading.
- **Updates:** Persistent cache-backed keystore and monotonically increasing `versionCode` to preserve user data and models.
- **Ledger:** Exactly one ledger row per evaluation (verdict, calibrated confidence, answering router, horizon), read by the UI history flow.
- **Ambiguity & handoff:** Ask instead of guessing when behavior is ambiguous. End summaries with what was skipped, unchecked, or risky.
---
