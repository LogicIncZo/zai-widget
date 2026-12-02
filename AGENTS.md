# zai-widget — project notes

Android home-screen widget showing GLM Coding Plan runway/usage as a clock-style dial.
Repo: `LogicIncZo/zai-widget`. Companion of `Projects/zai-usage` (same endpoints, Kotlin port of its runway math).

## Facts

- Package `in.cashlessconsumer.zaiwidget`; minSdk 26, target/compile 35, AGP 8.7.3, Gradle 8.10, JDK 17, buildTools 34.0.0 (same pins as zo-voice).
- **Zero dependencies**: plain Views + RemoteViews (no Compose/AndroidX), `HttpURLConnection` for API calls. Only test dep is JUnit 4.
- Endpoints (GET, `Authorization: Bearer <GLM key>`): `/api/monitor/usage/quota/limit` and `/api/biz/customer-package-reset/list?targetType=PERSONAL`. Response gate: `success:true` OR `code:200`; else error string.
- Two payload generations, both parsed by `ZaiApi.parseSnapshot` (v0.5.0+): legacy `TOKENS_LIMIT` rows and Z.ai V3 `CREDIT_LIMIT` rows (live since 2026-07-24). `data` may be an object with `limits[]` or a bare array (`open.bigmodel.cn` shape).
- Window identity is `(type, unit, number)`: unit 3 = hours (number 5 → 5-hour, windowHours 5), unit 6 = week (number 1 → weekly, windowHours 168), unit 5 = month (tools/search, TIME_LIMIT). Never infer windows from array order.
- Absolute fields: `usage`/`total` = allowance, `currentValue`/`used` = consumed, `remaining` = allowance − consumed. `percentage` may be absent → derive used/total*100 (and total = used + remaining when usage is absent). Clamp 0–100. `nextResetTime` epoch-ms = end of window. `data.level` (lite/pro/max) or `planName` is the plan tier.
- `data:{}` means no active window yet (fresh account) — must render "no quota window", not crash.
- Runway math is window-generic (`Runway.hoursInto(resetAt, now, windowHours)`); weekly ETA uses a 168-hour window. ETA = `rate = pct/hoursInto; (100-pct)/rate`, capped at window remainder; ∞ before any usage; 0 when ≥100% or <15 min left.
- `Runway.View` holds `five`, `week`, `toolsPct`, `packsNote`, `planLevel`; `primary` falls back to weekly when the 5-hour row is absent (`primaryLabel` = "5h"/"wk").
- Dial is a Canvas-drawn bitmap set into an `ImageView` via RemoteViews (512px, regenerated every refresh). The clock face carries only the primary window: ring = % used, needle = fraction of the window elapsed, color thresholds 50/80%, ticks outside the ring. The weekly window is a horizontal bar (`Bar.draw`, rounded track + colour-coded fill), not a second ring.
- Widget lines: `big` = `<5h|wk> N% · countdown`; `sub` = runway ETA + offline/stale marker; `weekly_row` = `wk` label + bar + `N%` (colour-matched to the fill) + reset countdown, shown only when the weekly window is secondary; `row3` = credits `used/total cr`, tools %, reset packs, plan tier, update badge. `weekly_row`/`row3` are hidden by the stats toggle.
- Cache stores nested `five`/`week` objects with pct/resetAt/used/total/hours/credits and migrates the pre-0.5 flat keys (`fivePct`, `weekPct`).
- Updates: `updatePeriodMillis` 30 min (Android's legal minimum — 30 min IS the max auto-refresh rate) + visible ⟳ button and whole-widget tap, both firing the `in.cashlessconsumer.zaiwidget.REFRESH` broadcast. Painted views must re-attach click intents every render (RemoteViews are rebuilt fresh). Key in `EncryptedSharedPreferences` via androidx security-crypto (only dependency).
- Config activity doubles as the `APPWIDGET_CONFIGURE` target — launcher opens it on widget add; saving triggers an immediate refresh.
- v0.4.0 adds configuration toggles for the wall-clock row and quota-statistics row; preferences remain separate from encrypted API-key storage.
- v0.5.1 (2026-12-02) moves the weekly cap off the dial into a horizontal, colour-coded progress bar in its own row; the clock face now shows the 5-hour window alone.
- v0.5.0 (2026-12-02) adds the weekly cap as a first-class window (inner ring, weekly row with credits + countdown) and parses Z.ai's V3 `CREDIT_LIMIT` payload generation alongside legacy `TOKENS_LIMIT`.

## Gotchas (first build)

- K2 rejects `in` in package paths — backtick-escape: ``package `in`.cashlessconsumer.zaiwidget`` (same as zo-voice).
- JUnit `assertEquals(0.0, etaHours(...), 1e-9)` fails to resolve when the fn returns `Double?` — unbox with `!!`.
- `etaHours(50, 1h, 5h)` = 1.0 (rate 50%/h → 1h left), NOT (100-pct) hours — the burn rate matters; test it that way.
- packsNote reads "1 reset pack" (singular/plural handled).

## Verify

`make verify` = `testDebugUnitTest` + `lintDebug` + `assembleDebug`. Local SDK at `/opt/android-sdk` (`local.properties`, gitignored).
CI (`.github/workflows/android.yml`): tests + lint + debug APK artifact on every push to main.
