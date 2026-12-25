# Nutrition

## Product database

The catalog is private and owner-scoped. A product stores one or more nutrient bases and every readable label row, including unknown manufacturer nutrients. Each value retains its original label, unit, qualifier, optional daily-value percentage, and `stated`, `calculated`, or `estimated` provenance. Salt and sodium and individual fat/sugar types remain separate.

ChatGPT analyzes attached packaging or produce photos. The MCP server receives structured data only and does not store those images. Exact barcodes reuse a product. Without a barcode, only one exact normalized name/brand match may be reused.

Connection and verification steps are documented in [MCP.md](../MCP.md).

## Journal

Breakfast, lunch, dinner, and snack entries are Timeline events. Entries accept grams, milliliters, or a product-specific piece size. Their full scaled nutrient snapshot is durable history. The native app can search the complete catalog, add food, and edit or delete journal entries on past, current, or future days.

The daily surface shows calories and protein/fat/carbohydrates, with an optional percentage-of-goal row under any macro whose target is set. Full macro- and micronutrient details are disclosed on demand and mark calculated or estimated data.

## Daily PDF report

An export button on the nutrition screen renders the selected day (macros, fiber, fat/carb composition proxies, full per-meal table, weekly trend vs. optional goals, and activity) into a two-page landscape PDF plus a Telegram-preview (OG) image, on-device via `NutritionReportRenderer`/`NutritionReportView`. Both are uploaded and a public `/r/<id>` link is returned, valid for 10 days; real visitors are redirected straight to the PDF, while link-preview crawlers (identified by user-agent) see the OG-tagged landing page instead so chat apps can build a rich preview card.

The cover page's activity half additionally requests read access to `HKObjectType.workoutType()` and `.activeEnergyBurned` (alongside the existing step/distance types) and queries `HKSampleQuery` for workouts on the report's day. Each is mapped to a `WorkoutKind` (running, walking, cycling, swimming, hiking, yoga, strength training, HIIT, core, elliptical, rowing, or a generic fallback for any other `HKWorkoutActivityType`) with its own icon and name, shown beside the day's step figure with duration and — when HealthKit has it — calories burned. As with steps/distance, a denied or unavailable workout query never blocks the rest of the report: it just renders with no workout shown. The cover page is a fixed-size canvas, so at most 3 workouts are shown individually; any beyond that are summarized as a plain "+N" rather than pushing the chart off the page.

When non-expired meal photos marked `includeInPdf` exist for the report's day, the Android renderer appends a third page (**Meal Photos**) grouped by meal section. The public `/r/<id>` report link also exposes a machine-readable JSON manifest at `/api/nutrition/reports/<id>/data` (also reachable via `/r/<id>?format=json` or `Accept: application/json`, and advertised in the PDF response's `Link` header) with scoped photo URLs at `/api/nutrition/reports/<id>/photos/<photoId>` valid only for that report's date and lifetime.

## Food photo capture & async AI inbox (Android + Hermes)

Android exposes a camera-first food capture mode launched from the launcher App Shortcut (`com.evgarct.form.ACTION_FOOD_CAPTURE`), Android Share (`ACTION_SEND` / `ACTION_SEND_MULTIPLE` for `image/*`), or the camera button in the Nutrition header:

- Continuous multi-shot capture (up to 10 photos per batch: dish, packaging, nutrition table, barcode) with a fixed 3:4 CameraX viewfinder, ML Kit live barcode indicator, gallery multi-pick, and tap-to-inspect preview with undo.
- 1-tap direct Send right from the camera dock using the top `Date · Meal` pill defaults, plus an optional `FormModalSheet` to change date/meal or add a text/voice portion note.
- Background durability via `MealPhotoQueueStore` + expedited `MealPhotoUploadWorker` (`WorkManager`), so the user can lock the phone immediately after tapping Send.
- Photos are stored in private R2 under `meal-photos/<uid>/<batchId>/` with a **7-day TTL** (`meal_photo_batches` + `meal_photos`), automatically hidden after expiry and deleted every night (R2 objects first, then DB rows) by the Vercel daily cron at `/api/uploads/cleanup` (with `POST /api/nutrition/photo-batches/cleanup` available on demand, and Android sweeping local draft/orphan files automatically).
- The phone wakes Hermes when a batch enters the queue (upload finished, retry, clarification answered): `HermesWakeWorker` calls `POST /api/jobs/<id>/run` on the Hermes gateway over Tailscale with the chat key, and retries while the gateway is unreachable. An hourly Hermes run is only the safety net. Do not bring back short-interval polling of the queue: an 8-second watcher kept Neon awake around the clock and made about 36,000 Vercel function calls a day (December 2026).
- Background agents (Hermes) resolve batches through MCP tools `list_meal_photo_batches`, `claim_meal_photo_batch`, and `update_meal_photo_batch`, tagging per-photo `role` (`dish` / `package` included in PDF; `label` / `barcode` excluded by default) or requesting inline 1-tap portion clarification (`needs_clarification`).

