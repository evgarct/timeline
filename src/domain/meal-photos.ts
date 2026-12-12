import { z } from "zod";
import { mealTypeSchema } from "@/domain/nutrition";

export const MEAL_PHOTO_RETENTION_DAYS = 7;
export const MEAL_PHOTO_LIFETIME_MS = MEAL_PHOTO_RETENTION_DAYS * 24 * 60 * 60 * 1000;
export const ABANDONED_UPLOAD_MS = 24 * 60 * 60 * 1000;
export const MAX_MEAL_PHOTOS_PER_BATCH = 10;
export const MAX_MEAL_PHOTO_BYTES = 4 * 1024 * 1024;
export const MEAL_DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

export const mealPhotoBatchStatuses = [
  "uploading",
  "queued",
  "parsing",
  "needs_clarification",
  "done",
  "failed"
] as const;

export const mealPhotoBatchStatusSchema = z.enum(mealPhotoBatchStatuses);
export type MealPhotoBatchStatus = z.infer<typeof mealPhotoBatchStatusSchema>;

export const mealPhotoRoles = ["dish", "package", "label", "barcode", "other"] as const;
export const mealPhotoRoleSchema = z.enum(mealPhotoRoles);
export type MealPhotoRole = z.infer<typeof mealPhotoRoleSchema>;

export const createMealPhotoItemSchema = z.object({
  sizeBytes: z.number().int().positive().max(MAX_MEAL_PHOTO_BYTES),
  thumbnailSizeBytes: z.number().int().positive().max(MAX_MEAL_PHOTO_BYTES).nullish().transform((v) => v ?? undefined),
  width: z.number().int().positive().max(12_000).nullish().transform((v) => v ?? undefined),
  height: z.number().int().positive().max(12_000).nullish().transform((v) => v ?? undefined),
  mimeType: z.enum(["image/jpeg", "image/png", "image/webp"]).nullish().transform((v) => v ?? "image/jpeg"),
  detectedBarcode: z.string().trim().min(4).max(64).nullish().transform((v) => v ?? undefined)
});

export const createMealPhotoBatchSchema = z.object({
  mealDate: z.string().regex(MEAL_DATE_PATTERN, "Expected YYYY-MM-DD"),
  timezone: z.string().min(1).max(100),
  mealType: mealTypeSchema,
  note: z.string().trim().max(1000).nullish().transform((v) => v || undefined),
  photos: z.array(createMealPhotoItemSchema).min(1).max(MAX_MEAL_PHOTOS_PER_BATCH)
});

// Omitted or null fields must keep their stored values (no .default() on PATCH inputs).
export const patchMealPhotoBatchSchema = z.object({
  mealDate: z.string().regex(MEAL_DATE_PATTERN).nullish().transform((v) => v ?? undefined),
  mealType: mealTypeSchema.nullish().transform((v) => v ?? undefined),
  note: z.string().trim().max(1000).nullable().optional(),
  clarificationAnswer: z.string().trim().min(1).max(1000).nullish().transform((v) => v ?? undefined),
  action: z.enum(["retry", "complete"]).nullish().transform((v) => v ?? undefined),
  photoUpdates: z.array(z.object({
    photoId: z.string().uuid(),
    role: mealPhotoRoleSchema.nullish().transform((v) => v ?? undefined),
    includeInPdf: z.boolean().nullish().transform((v) => v ?? undefined)
  })).max(MAX_MEAL_PHOTOS_PER_BATCH).nullish().transform((v) => v ?? undefined)
});

export const agentUpdateMealPhotoBatchSchema = z.object({
  batchId: z.string().uuid(),
  status: z.enum(["parsing", "needs_clarification", "done", "failed"]),
  clarificationQuestion: z.string().trim().min(1).max(500).nullable().optional(),
  clarificationOptions: z.array(z.string().trim().min(1).max(80)).max(6).nullable().optional(),
  errorMessage: z.string().trim().min(1).max(500).nullable().optional(),
  linkedEntryIds: z.array(z.string().uuid()).max(50).optional(),
  photoUpdates: z.array(z.object({
    photoId: z.string().uuid(),
    role: mealPhotoRoleSchema.optional(),
    includeInPdf: z.boolean().optional()
  })).max(MAX_MEAL_PHOTOS_PER_BATCH).optional(),
  agentSummary: z.string().trim().min(1).max(2000).nullish().transform((v) => v ?? undefined),
  agentFacts: z.array(z.object({
    label: z.string().trim().min(1).max(80),
    value: z.string().trim().min(1).max(160)
  })).max(6).nullish().transform((v) => v ?? undefined)
});

export function defaultIncludeInPdfForRole(role: MealPhotoRole): boolean {
  return role === "dish" || role === "package";
}
