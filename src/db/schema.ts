import { boolean, index, integer, jsonb, numeric, pgEnum, pgTable, smallint, text, timestamp, uniqueIndex, uuid } from "drizzle-orm/pg-core";

export const eventType = pgEnum("event_type", ["progress_photo", "workout", "measurements", "inbody", "nutrition_entry"]);
export const mediaKind = pgEnum("media_kind", ["progress_photo", "inbody"]);
export const mediaStatus = pgEnum("media_status", ["pending", "ready", "deleting"]);

export const events = pgTable("events", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  type: eventType("type").notNull(),
  occurredAt: timestamp("occurred_at", { withTimezone: true }).notNull(),
  timezone: text("timezone").notNull(),
  note: text("note"),
  idempotencyKey: text("idempotency_key"),
  payload: jsonb("payload").notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("events_user_id_id_idx").on(table.userId, table.id),
  uniqueIndex("events_user_id_idempotency_key_idx").on(table.userId, table.idempotencyKey)
]);

export const products = pgTable("products", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  name: text("name").notNull(),
  normalizedName: text("normalized_name").notNull(),
  brand: text("brand"),
  normalizedBrand: text("normalized_brand"),
  barcode: text("barcode"),
  baseUnit: text("base_unit").notNull(),
  nutrientBases: jsonb("nutrient_bases").notNull(),
  pieceSizes: jsonb("piece_sizes").notNull(),
  servingSizes: jsonb("serving_sizes").notNull().default([]),
  searchAliases: jsonb("search_aliases").notNull().default([]),
  normalizedSearchAliases: text("normalized_search_aliases"),
  typeEn: text("type_en"),
  typeRu: text("type_ru"),
  typeCs: text("type_cs"),
  genericNameEn: text("generic_name_en"),
  genericNameRu: text("generic_name_ru"),
  genericNameCs: text("generic_name_cs"),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("products_user_id_id_idx").on(table.userId, table.id),
  uniqueIndex("products_user_id_barcode_idx").on(table.userId, table.barcode)
]);

export const exercises = pgTable("exercises", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  name: text("name").notNull(),
  normalizedName: text("normalized_name").notNull(),
  muscleGroups: jsonb("muscle_groups").$type<string[]>(),
  primaryMuscles: jsonb("primary_muscles").$type<string[]>(),
  secondaryMuscles: jsonb("secondary_muscles").$type<string[]>(),
  movementPattern: text("movement_pattern"),
  equipment: text("equipment"),
  // Absolute https image URLs (e.g. the two frames of a public-domain exercise photo), shown in the app.
  images: jsonb("images").$type<string[]>(),
  // Technique steps, in order, shown in the exercise sheet of the workout screen.
  instructions: jsonb("instructions").$type<string[]>(),
  videoUrl: text("video_url"),
  isArchived: boolean("is_archived").default(false).notNull(),
  searchAliases: jsonb("search_aliases").notNull().default([]),
  normalizedSearchAliases: text("normalized_search_aliases"),
  externalSource: text("external_source"),
  externalId: text("external_id"),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("exercises_user_id_id_idx").on(table.userId, table.id),
  uniqueIndex("exercises_user_external_idx").on(table.userId, table.externalSource, table.externalId)
]);

export const workoutSets = pgTable("workout_sets", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  eventId: uuid("event_id").notNull().references(() => events.id, { onDelete: "cascade" }),
  exerciseId: uuid("exercise_id").notNull(),
  setIndex: integer("set_index").notNull(),
  reps: integer("reps"),
  weightKg: numeric("weight_kg"),
  completed: boolean("completed").default(true).notNull(),
  rir: smallint("rir"),
  setType: text("set_type").default("working").notNull(),
  groupId: text("group_id"),
  note: text("note"),
  performedAt: timestamp("performed_at", { withTimezone: true }),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  index("workout_sets_user_exercise_idx").on(table.userId, table.exerciseId, table.createdAt),
  index("workout_sets_user_event_idx").on(table.userId, table.eventId)
]);

// A reusable plan: one jsonb document of prescribed exercises (sets, rep range, target RIR,
// superset group, progression rule), so an agent can read and write a whole routine in one call.
export const workoutTemplates = pgTable("workout_templates", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  name: text("name").notNull(),
  normalizedName: text("normalized_name").notNull(),
  note: text("note"),
  exercises: jsonb("exercises").notNull(),
  // When the template is meant to be trained (see templateScheduleSchema); null = unscheduled.
  schedule: jsonb("schedule").$type<{ weekdays: number[]; startDate?: string; endDate?: string }>(),
  isArchived: boolean("is_archived").default(false).notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("workout_templates_user_id_id_idx").on(table.userId, table.id),
  uniqueIndex("workout_templates_user_name_idx").on(table.userId, table.normalizedName)
]);

export const taskSchedules = pgTable("task_schedules", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  eventType: eventType("event_type").notNull(),
  weekdays: jsonb("weekdays").$type<number[]>().notNull(),
  intervalWeeks: integer("interval_weeks").default(1).notNull(),
  enabled: boolean("enabled").default(true).notNull(),
  anchorDate: timestamp("anchor_date", { withTimezone: true }).notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("task_schedules_user_type_idx").on(table.userId, table.eventType)
]);

export const mcpTokens = pgTable("mcp_tokens", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  tokenHash: text("token_hash").notNull().unique(),
  label: text("label").notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  lastUsedAt: timestamp("last_used_at", { withTimezone: true }),
  revokedAt: timestamp("revoked_at", { withTimezone: true })
});

export const mcpOauthClients = pgTable("mcp_oauth_clients", {
  id: uuid("id").primaryKey().defaultRandom(),
  clientId: text("client_id").notNull().unique(),
  clientName: text("client_name"),
  redirectUris: jsonb("redirect_uris").$type<string[]>().notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull()
});

export const mediaAssets = pgTable("media_assets", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  eventId: uuid("event_id"),
  kind: mediaKind("kind").notNull(),
  objectKey: text("object_key").notNull().unique(),
  thumbnailObjectKey: text("thumbnail_object_key").unique(),
  mimeType: text("mime_type").notNull(),
  originalFileName: text("original_file_name").notNull(),
  width: integer("width"),
  height: integer("height"),
  sizeBytes: integer("size_bytes").notNull(),
  thumbnailSizeBytes: integer("thumbnail_size_bytes"),
  status: mediaStatus("status").default("pending").notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("media_assets_user_id_id_idx").on(table.userId, table.id)
]);

export const nutritionReports = pgTable("nutrition_reports", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  reportDate: text("report_date").notNull(),
  timezone: text("timezone").notNull(),
  pdfObjectKey: text("pdf_object_key").notNull().unique(),
  ogImageObjectKey: text("og_image_object_key").notNull().unique(),
  pdfSizeBytes: integer("pdf_size_bytes").notNull(),
  ogImageSizeBytes: integer("og_image_size_bytes").notNull(),
  expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("nutrition_reports_user_id_id_idx").on(table.userId, table.id)
]);

// Feedback agents leave about the tools they use (see src/domain/feedback.ts). Plain text columns with zod-checked
// vocabularies keep the vocabulary editable without a migration.
export const agentFeedback = pgTable("agent_feedback", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  category: text("category").notNull(),
  severity: text("severity"),
  tool: text("tool"),
  summary: text("summary").notNull(),
  details: text("details"),
  expected: text("expected"),
  suggestion: text("suggestion"),
  toolCalls: jsonb("tool_calls").$type<Array<{ tool: string; outcome: "ok" | "error" | "confusing"; note?: string }>>(),
  source: text("source").notNull(),
  client: text("client"),
  page: text("page"),
  // normalized summary | tool | UTC day: the unique index below makes "the same point twice a day" impossible even under concurrent retries.
  dedupeKey: text("dedupe_key").notNull(),
  status: text("status").default("new").notNull(),
  resolution: text("resolution"),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("agent_feedback_user_id_id_idx").on(table.userId, table.id),
  uniqueIndex("agent_feedback_user_dedupe_idx").on(table.userId, table.dedupeKey),
  index("agent_feedback_user_status_created_idx").on(table.userId, table.status, table.createdAt)
]);

export const dailyActivity = pgTable("daily_activity", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  activityDate: text("activity_date").notNull(),
  timezone: text("timezone").notNull(),
  steps: integer("steps").notNull(),
  goalSteps: integer("goal_steps").notNull(),
  distanceMeters: integer("distance_meters"),
  weeklyAverage: integer("weekly_average"),
  workoutCount: integer("workout_count").default(0).notNull(),
  workoutSummary: jsonb("workout_summary"),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("daily_activity_user_id_date_idx").on(table.userId, table.activityDate)
]);

export const storagePolicies = pgTable("storage_policies", {
  userId: text("user_id").primaryKey(),
  limitBytes: integer("limit_bytes"),
  plan: text("plan").default("default").notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
});

// Ephemeral (7-day TTL) food capture batches submitted from mobile camera/gallery for async AI parsing
// (Hermes) and inclusion in the daily trainer PDF report & agent report data.
export const mealPhotoBatches = pgTable("meal_photo_batches", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  mealDate: text("meal_date").notNull(),
  timezone: text("timezone").notNull(),
  mealType: text("meal_type").notNull(),
  note: text("note"),
  status: text("status").default("uploading").notNull(),
  clarificationQuestion: text("clarification_question"),
  clarificationOptions: jsonb("clarification_options").$type<string[]>(),
  clarificationAnswer: text("clarification_answer"),
  errorMessage: text("error_message"),
  linkedEntryIds: jsonb("linked_entry_ids").$type<string[]>().default([]).notNull(),
  expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("meal_photo_batches_user_id_id_idx").on(table.userId, table.id),
  index("meal_photo_batches_user_date_idx").on(table.userId, table.mealDate),
  index("meal_photo_batches_user_status_created_idx").on(table.userId, table.status, table.createdAt)
]);

export const mealPhotos = pgTable("meal_photos", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  batchId: uuid("batch_id").notNull().references(() => mealPhotoBatches.id, { onDelete: "cascade" }),
  objectKey: text("object_key").notNull().unique(),
  thumbnailObjectKey: text("thumbnail_object_key").unique(),
  mimeType: text("mime_type").default("image/jpeg").notNull(),
  sizeBytes: integer("size_bytes").notNull(),
  thumbnailSizeBytes: integer("thumbnail_size_bytes"),
  width: integer("width"),
  height: integer("height"),
  sortOrder: integer("sort_order").default(0).notNull(),
  role: text("role").default("dish").notNull(),
  includeInPdf: boolean("include_in_pdf").default(true).notNull(),
  detectedBarcode: text("detected_barcode"),
  expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  uniqueIndex("meal_photos_user_id_id_idx").on(table.userId, table.id),
  index("meal_photos_batch_sort_idx").on(table.batchId, table.sortOrder)
]);

// Unified in-app Hermes communication log for Form: background agent reports
// (meal photo parsing, digests, clarifications) and synced chat turns.
export const hermesMessages = pgTable("hermes_messages", {
  id: uuid("id").primaryKey().defaultRandom(),
  userId: text("user_id").notNull(),
  role: text("role").notNull(),
  source: text("source").default("chat").notNull(),
  title: text("title"),
  body: text("body").notNull(),
  facts: jsonb("facts").$type<Array<{ label: string; value: string }> | {
    facts: Array<{ label: string; value: string }>;
    blocks: import("@/domain/hermes-messages").HermesBlocks;
    ttl?: number;
  }>().default([]).notNull(),
  relatedBatchId: uuid("related_batch_id"),
  relatedDate: text("related_date"),
  readAt: timestamp("read_at", { withTimezone: true }),
  createdAt: timestamp("created_at", { withTimezone: true }).defaultNow().notNull()
}, (table) => [
  index("hermes_messages_user_created_idx").on(table.userId, table.createdAt),
  index("hermes_messages_user_unread_idx").on(table.userId, table.readAt)
]);



