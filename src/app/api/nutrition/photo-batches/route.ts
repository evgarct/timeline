import {
  createMealPhotoBatch,
  deleteMealPhotoBatchRows,
  listExpiredMealPhotoBatches,
  listMealPhotoBatches,
  type MealPhotoBatchWithPhotos
} from "@/data/meal-photo-repository";
import { getStorageQuota } from "@/data/storage-repository";
import {
  MEAL_DATE_PATTERN,
  createMealPhotoBatchSchema,
  mealPhotoBatchStatusSchema,
  type MealPhotoBatchStatus
} from "@/domain/meal-photos";
import { canReserveStorage } from "@/domain/storage";
import { getCurrentUserId } from "@/lib/current-user";
import { createUploadUrl, deleteObjects, isR2Configured } from "@/lib/r2";

export function serializeMealPhotoBatch(batch: MealPhotoBatchWithPhotos) {
  return {
    id: batch.id,
    mealDate: batch.mealDate,
    timezone: batch.timezone,
    mealType: batch.mealType,
    note: batch.note,
    status: batch.status,
    clarificationQuestion: batch.clarificationQuestion,
    clarificationOptions: batch.clarificationOptions ?? [],
    clarificationAnswer: batch.clarificationAnswer,
    errorMessage: batch.errorMessage,
    linkedEntryIds: batch.linkedEntryIds ?? [],
    expiresAt: batch.expiresAt.toISOString(),
    createdAt: batch.createdAt.toISOString(),
    updatedAt: batch.updatedAt.toISOString(),
    photos: batch.photos.map((photo) => ({
      id: photo.id,
      sortOrder: photo.sortOrder,
      role: photo.role,
      includeInPdf: photo.includeInPdf,
      detectedBarcode: photo.detectedBarcode,
      mimeType: photo.mimeType,
      width: photo.width,
      height: photo.height,
      sizeBytes: photo.sizeBytes,
      url: `/api/nutrition/photo-batches/photos/${photo.id}`,
      thumbnailUrl: photo.thumbnailObjectKey
        ? `/api/nutrition/photo-batches/photos/${photo.id}?variant=thumb`
        : `/api/nutrition/photo-batches/photos/${photo.id}`,
      expiresAt: photo.expiresAt.toISOString(),
      createdAt: photo.createdAt.toISOString()
    }))
  };
}

export async function GET(request: Request) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  const { searchParams } = new URL(request.url);
  const dateParam = searchParams.get("date");
  if (dateParam && !MEAL_DATE_PATTERN.test(dateParam)) {
    return Response.json({ error: "invalid_date" }, { status: 400 });
  }

  const statusParam = searchParams.get("status");
  let status: MealPhotoBatchStatus[] | undefined;
  if (statusParam) {
    const raw = statusParam.split(",").map((s) => s.trim()).filter(Boolean);
    const parsedStatuses: MealPhotoBatchStatus[] = [];
    for (const s of raw) {
      const parsed = mealPhotoBatchStatusSchema.safeParse(s);
      if (!parsed.success) return Response.json({ error: "invalid_status" }, { status: 400 });
      parsedStatuses.push(parsed.data);
    }
    status = parsedStatuses;
  }

  const limitParam = Number(searchParams.get("limit") ?? "50");
  const limit = Number.isFinite(limitParam) ? Math.min(Math.max(Math.trunc(limitParam), 1), 100) : 50;

  const batches = await listMealPhotoBatches(userId, {
    date: dateParam ?? undefined,
    status,
    limit
  });

  return Response.json({
    batches: batches.map(serializeMealPhotoBatch)
  });
}

export async function POST(request: Request) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });
  if (!isR2Configured) return Response.json({ error: "storage_not_configured" }, { status: 503 });

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return Response.json({ error: "invalid_json" }, { status: 400 });
  }

  const parsed = createMealPhotoBatchSchema.safeParse(body);
  if (!parsed.success) {
    return Response.json({ error: "invalid_request", details: parsed.error.flatten() }, { status: 400 });
  }

  const proposedBytes = parsed.data.photos.reduce(
    (sum, p) => sum + p.sizeBytes + (p.thumbnailSizeBytes ?? 0),
    0
  );

  // Enforce backend storage quota. If over limit, first sweep any already-expired (>7d) or abandoned
  // batches for this user so expired meal photos immediately free up quota before rejecting.
  let quota = await getStorageQuota(userId);
  if (!canReserveStorage(quota, proposedBytes)) {
    const expired = await listExpiredMealPhotoBatches(new Date(), 50, userId);
    for (const oldBatch of expired) {
      const keys = oldBatch.photos.flatMap((p) =>
        p.thumbnailObjectKey ? [p.objectKey, p.thumbnailObjectKey] : [p.objectKey]
      );
      try {
        if (keys.length) await deleteObjects(keys);
        await deleteMealPhotoBatchRows([oldBatch.id]);
      } catch {
        // Daily cron will retry.
      }
    }
    quota = await getStorageQuota(userId);
    if (!canReserveStorage(quota, proposedBytes)) {
      return Response.json({ error: "storage_quota_exceeded" }, { status: 413 });
    }
  }

  const batch = await createMealPhotoBatch({
    userId,
    mealDate: parsed.data.mealDate,
    timezone: parsed.data.timezone,
    mealType: parsed.data.mealType,
    note: parsed.data.note,
    photos: parsed.data.photos
  });

  const uploads = await Promise.all(batch.photos.map(async (photo) => ({
    photoId: photo.id,
    contentType: photo.mimeType,
    uploadUrl: await createUploadUrl(photo.objectKey, photo.mimeType),
    thumbnailUploadUrl: photo.thumbnailObjectKey
      ? await createUploadUrl(photo.thumbnailObjectKey, "image/jpeg")
      : null
  })));

  return Response.json({
    batch: serializeMealPhotoBatch(batch),
    uploads
  }, { status: 201 });
}
