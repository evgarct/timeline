import "server-only";
import { randomUUID } from "node:crypto";
import { and, asc, desc, eq, gt, inArray, lt, lte, or, sql } from "drizzle-orm";
import { database } from "@/db/client";
import { mealPhotoBatches, mealPhotos } from "@/db/schema";
import {
  ABANDONED_UPLOAD_MS,
  MEAL_PHOTO_LIFETIME_MS,
  defaultIncludeInPdfForRole,
  type MealPhotoBatchStatus,
  type MealPhotoRole
} from "@/domain/meal-photos";
import { mealPhotoObjectKeys } from "@/domain/media";

export type MealPhotoBatchRow = typeof mealPhotoBatches.$inferSelect;
export type MealPhotoRow = typeof mealPhotos.$inferSelect;

export interface MealPhotoBatchWithPhotos extends MealPhotoBatchRow {
  photos: MealPhotoRow[];
}

const useMemory = process.env.E2E_DEMO_MODE === "true";
const memoryBatches: MealPhotoBatchRow[] = [];
const memoryPhotos: MealPhotoRow[] = [];

export function resetMemoryMealPhotos() {
  memoryBatches.length = 0;
  memoryPhotos.length = 0;
}

function requireDatabase() {
  if (!database) throw new Error("Database is not configured");
  return database;
}

function attachPhotos(batches: MealPhotoBatchRow[], photos: MealPhotoRow[]): MealPhotoBatchWithPhotos[] {
  const byBatch = new Map<string, MealPhotoRow[]>();
  for (const photo of photos) {
    const list = byBatch.get(photo.batchId) ?? [];
    list.push(photo);
    byBatch.set(photo.batchId, list);
  }
  return batches.map((batch) => ({
    ...batch,
    photos: (byBatch.get(batch.id) ?? []).sort((a, b) => a.sortOrder - b.sortOrder)
  }));
}

export async function createMealPhotoBatch(input: {
  userId: string;
  mealDate: string;
  timezone: string;
  mealType: string;
  note?: string;
  photos: Array<{
    sizeBytes: number;
    thumbnailSizeBytes?: number;
    width?: number;
    height?: number;
    mimeType: string;
    detectedBarcode?: string;
  }>;
  now?: Date;
}): Promise<MealPhotoBatchWithPhotos> {
  const now = input.now ?? new Date();
  const expiresAt = new Date(now.getTime() + MEAL_PHOTO_LIFETIME_MS);
  const batchId = randomUUID();

  const photoValues: MealPhotoRow[] = input.photos.map((photo, index) => {
    const photoId = randomUUID();
    const { objectKey, thumbnailObjectKey } = mealPhotoObjectKeys(input.userId, batchId, photoId);
    return {
      id: photoId,
      userId: input.userId,
      batchId,
      objectKey,
      thumbnailObjectKey,
      mimeType: photo.mimeType,
      sizeBytes: photo.sizeBytes,
      thumbnailSizeBytes: photo.thumbnailSizeBytes ?? null,
      width: photo.width ?? null,
      height: photo.height ?? null,
      sortOrder: index,
      role: photo.detectedBarcode ? "barcode" : "dish",
      includeInPdf: !photo.detectedBarcode,
      detectedBarcode: photo.detectedBarcode ?? null,
      expiresAt,
      createdAt: now
    };
  });

  if (useMemory) {
    const batch: MealPhotoBatchRow = {
      id: batchId,
      userId: input.userId,
      mealDate: input.mealDate,
      timezone: input.timezone,
      mealType: input.mealType,
      note: input.note ?? null,
      status: "uploading",
      clarificationQuestion: null,
      clarificationOptions: null,
      clarificationAnswer: null,
      errorMessage: null,
      linkedEntryIds: [],
      expiresAt,
      createdAt: now,
      updatedAt: now
    };
    memoryBatches.push(batch);
    memoryPhotos.push(...photoValues);
    return { ...batch, photos: photoValues };
  }

  const db = requireDatabase();
  const [batch] = await db.insert(mealPhotoBatches).values({
    id: batchId,
    userId: input.userId,
    mealDate: input.mealDate,
    timezone: input.timezone,
    mealType: input.mealType,
    note: input.note ?? null,
    status: "uploading",
    linkedEntryIds: [],
    expiresAt,
    createdAt: now,
    updatedAt: now
  }).returning();

  const insertedPhotos = await db.insert(mealPhotos).values(photoValues).returning();
  return {
    ...batch,
    photos: insertedPhotos.sort((a, b) => a.sortOrder - b.sortOrder)
  };
}

export async function listMealPhotoBatches(
  userId: string,
  filters: {
    date?: string;
    status?: MealPhotoBatchStatus | MealPhotoBatchStatus[];
    includeExpired?: boolean;
    limit?: number;
    now?: Date;
  } = {}
): Promise<MealPhotoBatchWithPhotos[]> {
  const now = filters.now ?? new Date();
  const statuses = filters.status ? (Array.isArray(filters.status) ? filters.status : [filters.status]) : null;
  const limit = filters.limit ?? 50;

  if (useMemory) {
    const filtered = memoryBatches
      .filter((b) => b.userId === userId)
      .filter((b) => (filters.includeExpired ? true : b.expiresAt > now))
      .filter((b) => (filters.date ? b.mealDate === filters.date : true))
      .filter((b) => (statuses ? statuses.includes(b.status as MealPhotoBatchStatus) : true))
      .sort((a, b) => b.createdAt.getTime() - a.createdAt.getTime())
      .slice(0, limit);
    const ids = new Set(filtered.map((b) => b.id));
    const photos = memoryPhotos.filter((p) => ids.has(p.batchId) && (filters.includeExpired ? true : p.expiresAt > now));
    return attachPhotos(filtered, photos);
  }

  if (!database) return [];
  const db = database;
  const conditions = [eq(mealPhotoBatches.userId, userId)];
  if (!filters.includeExpired) conditions.push(gt(mealPhotoBatches.expiresAt, now));
  if (filters.date) conditions.push(eq(mealPhotoBatches.mealDate, filters.date));
  if (statuses?.length) conditions.push(inArray(mealPhotoBatches.status, statuses));

  const batches = await db.select().from(mealPhotoBatches)
    .where(and(...conditions))
    .orderBy(desc(mealPhotoBatches.createdAt))
    .limit(limit);

  if (!batches.length) return [];
  const batchIds = batches.map((b) => b.id);
  const photoConditions = [inArray(mealPhotos.batchId, batchIds)];
  if (!filters.includeExpired) photoConditions.push(gt(mealPhotos.expiresAt, now));
  const photos = await db.select().from(mealPhotos)
    .where(and(...photoConditions))
    .orderBy(asc(mealPhotos.sortOrder));

  return attachPhotos(batches, photos);
}

export async function getMealPhotoBatch(userId: string, batchId: string): Promise<MealPhotoBatchWithPhotos | null> {
  if (useMemory) {
    const batch = memoryBatches.find((b) => b.userId === userId && b.id === batchId);
    if (!batch) return null;
    const photos = memoryPhotos.filter((p) => p.batchId === batchId).sort((a, b) => a.sortOrder - b.sortOrder);
    return { ...batch, photos };
  }
  if (!database) return null;
  const db = database;
  const [batch] = await db.select().from(mealPhotoBatches)
    .where(and(eq(mealPhotoBatches.userId, userId), eq(mealPhotoBatches.id, batchId)))
    .limit(1);
  if (!batch) return null;
  const photos = await db.select().from(mealPhotos)
    .where(eq(mealPhotos.batchId, batchId))
    .orderBy(asc(mealPhotos.sortOrder));
  return { ...batch, photos };
}

export async function getMealPhotoById(userId: string, photoId: string, now = new Date()): Promise<MealPhotoRow | null> {
  if (useMemory) {
    return memoryPhotos.find((p) => p.userId === userId && p.id === photoId && p.expiresAt > now) ?? null;
  }
  if (!database) return null;
  const [photo] = await database.select().from(mealPhotos)
    .where(and(eq(mealPhotos.userId, userId), eq(mealPhotos.id, photoId), gt(mealPhotos.expiresAt, now)))
    .limit(1);
  return photo ?? null;
}

export async function listMealPhotosForReport(userId: string, reportDate: string, now = new Date()): Promise<Array<{
  photo: MealPhotoRow;
  batch: MealPhotoBatchRow;
}>> {
  const batches = await listMealPhotoBatches(userId, { date: reportDate, now });
  const results: Array<{ photo: MealPhotoRow; batch: MealPhotoBatchRow }> = [];
  for (const batch of batches) {
    if (batch.status === "uploading") continue;
    for (const photo of batch.photos) {
      results.push({ photo, batch });
    }
  }
  return results;
}

export async function getMealPhotoForReport(
  userId: string,
  reportDate: string,
  photoId: string,
  now = new Date()
): Promise<MealPhotoRow | null> {
  if (useMemory) {
    const photo = memoryPhotos.find((p) => p.userId === userId && p.id === photoId && p.expiresAt > now);
    if (!photo) return null;
    const batch = memoryBatches.find((b) => b.id === photo.batchId && b.mealDate === reportDate && b.expiresAt > now);
    return batch ? photo : null;
  }
  if (!database) return null;
  const db = database;
  const rows = await db
    .select({ photo: mealPhotos, batch: mealPhotoBatches })
    .from(mealPhotos)
    .innerJoin(mealPhotoBatches, eq(mealPhotos.batchId, mealPhotoBatches.id))
    .where(and(
      eq(mealPhotos.userId, userId),
      eq(mealPhotos.id, photoId),
      eq(mealPhotoBatches.mealDate, reportDate),
      gt(mealPhotos.expiresAt, now),
      gt(mealPhotoBatches.expiresAt, now)
    ))
    .limit(1);
  return rows[0]?.photo ?? null;
}

export async function claimMealPhotoBatch(userId: string, batchId: string): Promise<MealPhotoBatchWithPhotos | null> {
  const now = new Date();
  if (useMemory) {
    const batch = memoryBatches.find((b) => b.userId === userId && b.id === batchId && b.status === "queued" && b.expiresAt > now);
    if (!batch) return null;
    batch.status = "parsing";
    batch.updatedAt = now;
    return getMealPhotoBatch(userId, batchId);
  }
  const db = requireDatabase();
  const [updated] = await db.update(mealPhotoBatches)
    .set({ status: "parsing", updatedAt: now })
    .where(and(
      eq(mealPhotoBatches.userId, userId),
      eq(mealPhotoBatches.id, batchId),
      eq(mealPhotoBatches.status, "queued"),
      gt(mealPhotoBatches.expiresAt, now)
    ))
    .returning();
  if (!updated) return null;
  return getMealPhotoBatch(userId, batchId);
}

export async function patchMealPhotoBatch(
  userId: string,
  batchId: string,
  patch: {
    mealDate?: string;
    mealType?: string;
    note?: string | null;
    clarificationAnswer?: string;
    action?: "retry" | "complete";
    photoUpdates?: Array<{ photoId: string; role?: MealPhotoRole; includeInPdf?: boolean }>;
  }
): Promise<MealPhotoBatchWithPhotos | null> {
  const existing = await getMealPhotoBatch(userId, batchId);
  if (!existing) return null;
  const now = new Date();

  const nextStatus = (() => {
    if (patch.action === "complete" && existing.status === "uploading") return "queued";
    if (patch.action === "retry") return "queued";
    if (patch.clarificationAnswer !== undefined) return "queued";
    return existing.status;
  })();

  const nextValues: Partial<MealPhotoBatchRow> = {
    updatedAt: now,
    status: nextStatus
  };
  if (patch.mealDate !== undefined) nextValues.mealDate = patch.mealDate;
  if (patch.mealType !== undefined) nextValues.mealType = patch.mealType;
  if (patch.note !== undefined) nextValues.note = patch.note;
  if (patch.clarificationAnswer !== undefined) {
    nextValues.clarificationAnswer = patch.clarificationAnswer;
    nextValues.errorMessage = null;
  }
  if (patch.action === "retry") {
    nextValues.errorMessage = null;
  }

  if (useMemory) {
    const batch = memoryBatches.find((b) => b.userId === userId && b.id === batchId);
    if (!batch) return null;
    Object.assign(batch, nextValues);
    if (patch.photoUpdates?.length) {
      for (const upd of patch.photoUpdates) {
        const photo = memoryPhotos.find((p) => p.batchId === batchId && p.id === upd.photoId);
        if (!photo) continue;
        if (upd.role !== undefined) photo.role = upd.role;
        if (upd.includeInPdf !== undefined) photo.includeInPdf = upd.includeInPdf;
        else if (upd.role !== undefined) photo.includeInPdf = defaultIncludeInPdfForRole(upd.role);
      }
    }
    return getMealPhotoBatch(userId, batchId);
  }

  const db = requireDatabase();
  await db.update(mealPhotoBatches)
    .set(nextValues)
    .where(and(eq(mealPhotoBatches.userId, userId), eq(mealPhotoBatches.id, batchId)));

  if (patch.photoUpdates?.length) {
    for (const upd of patch.photoUpdates) {
      const photoSet: Partial<MealPhotoRow> = {};
      if (upd.role !== undefined) photoSet.role = upd.role;
      if (upd.includeInPdf !== undefined) photoSet.includeInPdf = upd.includeInPdf;
      else if (upd.role !== undefined) photoSet.includeInPdf = defaultIncludeInPdfForRole(upd.role);
      if (Object.keys(photoSet).length) {
        await db.update(mealPhotos)
          .set(photoSet)
          .where(and(eq(mealPhotos.userId, userId), eq(mealPhotos.batchId, batchId), eq(mealPhotos.id, upd.photoId)));
      }
    }
  }

  return getMealPhotoBatch(userId, batchId);
}

export async function agentUpdateMealPhotoBatch(
  userId: string,
  input: {
    batchId: string;
    status: "parsing" | "needs_clarification" | "done" | "failed";
    clarificationQuestion?: string | null;
    clarificationOptions?: string[] | null;
    errorMessage?: string | null;
    linkedEntryIds?: string[];
    photoUpdates?: Array<{ photoId: string; role?: MealPhotoRole; includeInPdf?: boolean }>;
  }
): Promise<MealPhotoBatchWithPhotos | null> {
  const existing = await getMealPhotoBatch(userId, input.batchId);
  if (!existing) return null;
  const now = new Date();

  const nextValues: Partial<MealPhotoBatchRow> = {
    status: input.status,
    updatedAt: now
  };
  if (input.clarificationQuestion !== undefined) nextValues.clarificationQuestion = input.clarificationQuestion;
  if (input.clarificationOptions !== undefined) nextValues.clarificationOptions = input.clarificationOptions;
  if (input.errorMessage !== undefined) nextValues.errorMessage = input.errorMessage;
  if (input.linkedEntryIds !== undefined) nextValues.linkedEntryIds = input.linkedEntryIds;
  if (input.status === "done") {
    nextValues.clarificationQuestion = null;
    nextValues.clarificationOptions = null;
    nextValues.errorMessage = null;
  }

  if (useMemory) {
    const batch = memoryBatches.find((b) => b.userId === userId && b.id === input.batchId);
    if (!batch) return null;
    Object.assign(batch, nextValues);
    if (input.photoUpdates?.length) {
      for (const upd of input.photoUpdates) {
        const photo = memoryPhotos.find((p) => p.batchId === input.batchId && p.id === upd.photoId);
        if (!photo) continue;
        if (upd.role !== undefined) photo.role = upd.role;
        if (upd.includeInPdf !== undefined) photo.includeInPdf = upd.includeInPdf;
        else if (upd.role !== undefined) photo.includeInPdf = defaultIncludeInPdfForRole(upd.role);
      }
    }
    return getMealPhotoBatch(userId, input.batchId);
  }

  const db = requireDatabase();
  await db.update(mealPhotoBatches)
    .set(nextValues)
    .where(and(eq(mealPhotoBatches.userId, userId), eq(mealPhotoBatches.id, input.batchId)));

  if (input.photoUpdates?.length) {
    for (const upd of input.photoUpdates) {
      const photoSet: Partial<MealPhotoRow> = {};
      if (upd.role !== undefined) photoSet.role = upd.role;
      if (upd.includeInPdf !== undefined) photoSet.includeInPdf = upd.includeInPdf;
      else if (upd.role !== undefined) photoSet.includeInPdf = defaultIncludeInPdfForRole(upd.role);
      if (Object.keys(photoSet).length) {
        await db.update(mealPhotos)
          .set(photoSet)
          .where(and(eq(mealPhotos.userId, userId), eq(mealPhotos.batchId, input.batchId), eq(mealPhotos.id, upd.photoId)));
      }
    }
  }

  return getMealPhotoBatch(userId, input.batchId);
}

export async function deleteMealPhotoBatch(userId: string, batchId: string): Promise<{ deleted: boolean; objectKeys: string[] }> {
  const existing = await getMealPhotoBatch(userId, batchId);
  if (!existing) return { deleted: false, objectKeys: [] };

  const objectKeys = existing.photos.flatMap((p) =>
    p.thumbnailObjectKey ? [p.objectKey, p.thumbnailObjectKey] : [p.objectKey]
  );

  if (useMemory) {
    const idx = memoryBatches.findIndex((b) => b.userId === userId && b.id === batchId);
    if (idx >= 0) memoryBatches.splice(idx, 1);
    for (let i = memoryPhotos.length - 1; i >= 0; i--) {
      if (memoryPhotos[i].batchId === batchId) memoryPhotos.splice(i, 1);
    }
    return { deleted: true, objectKeys };
  }

  const db = requireDatabase();
  await db.delete(mealPhotoBatches)
    .where(and(eq(mealPhotoBatches.userId, userId), eq(mealPhotoBatches.id, batchId)));
  return { deleted: true, objectKeys };
}

export async function getMealPhotoStorageUsedBytes(userId: string, now = new Date()): Promise<number> {
  if (useMemory) {
    return memoryPhotos
      .filter((p) => p.userId === userId && p.expiresAt > now)
      .reduce((sum, p) => sum + p.sizeBytes + (p.thumbnailSizeBytes ?? 0), 0);
  }
  if (!database) return 0;
  const [row] = await database
    .select({
      total: sql<number>`coalesce(sum(${mealPhotos.sizeBytes} + coalesce(${mealPhotos.thumbnailSizeBytes}, 0)), 0)`
    })
    .from(mealPhotos)
    .where(and(eq(mealPhotos.userId, userId), gt(mealPhotos.expiresAt, now)));
  return Number(row?.total ?? 0);
}

export async function listExpiredMealPhotoBatches(
  now = new Date(),
  limit = 100,
  userId?: string
): Promise<MealPhotoBatchWithPhotos[]> {
  const abandonedBefore = new Date(now.getTime() - ABANDONED_UPLOAD_MS);
  if (useMemory) {
    const expired = memoryBatches
      .filter((b) => (userId ? b.userId === userId : true))
      .filter((b) => b.expiresAt <= now || (b.status === "uploading" && b.createdAt <= abandonedBefore))
      .slice(0, limit);
    const ids = new Set(expired.map((b) => b.id));
    const photos = memoryPhotos.filter((p) => ids.has(p.batchId));
    return attachPhotos(expired, photos);
  }
  if (!database) return [];
  const db = database;
  const expiryCondition = or(
    lte(mealPhotoBatches.expiresAt, now),
    and(eq(mealPhotoBatches.status, "uploading"), lte(mealPhotoBatches.createdAt, abandonedBefore))
  );
  const whereClause = userId
    ? and(eq(mealPhotoBatches.userId, userId), expiryCondition)
    : expiryCondition;
  const expired = await db.select().from(mealPhotoBatches)
    .where(whereClause)
    .limit(limit);
  if (!expired.length) return [];
  const batchIds = expired.map((b) => b.id);
  const photos = await db.select().from(mealPhotos)
    .where(inArray(mealPhotos.batchId, batchIds))
    .orderBy(asc(mealPhotos.sortOrder));
  return attachPhotos(expired, photos);
}

export async function deleteMealPhotoBatchRows(batchIds: string[]): Promise<number> {
  if (!batchIds.length) return 0;
  if (useMemory) {
    const idSet = new Set(batchIds);
    for (let i = memoryPhotos.length - 1; i >= 0; i--) {
      if (idSet.has(memoryPhotos[i].batchId)) memoryPhotos.splice(i, 1);
    }
    let removed = 0;
    for (let i = memoryBatches.length - 1; i >= 0; i--) {
      if (idSet.has(memoryBatches[i].id)) {
        memoryBatches.splice(i, 1);
        removed += 1;
      }
    }
    return removed;
  }
  const db = requireDatabase();
  const deleted = await db.delete(mealPhotoBatches)
    .where(inArray(mealPhotoBatches.id, batchIds))
    .returning({ id: mealPhotoBatches.id });
  return deleted.length;
}

export async function purgeExpiredMealPhotos(now = new Date()): Promise<{ deletedBatches: number; objectKeys: string[] }> {
  if (useMemory) {
    const expiredIds = new Set(memoryBatches.filter((b) => b.expiresAt <= now).map((b) => b.id));
    const objectKeys: string[] = [];
    for (let i = memoryPhotos.length - 1; i >= 0; i--) {
      if (expiredIds.has(memoryPhotos[i].batchId) || memoryPhotos[i].expiresAt <= now) {
        objectKeys.push(memoryPhotos[i].objectKey);
        if (memoryPhotos[i].thumbnailObjectKey) objectKeys.push(memoryPhotos[i].thumbnailObjectKey!);
        memoryPhotos.splice(i, 1);
      }
    }
    let deletedBatches = 0;
    for (let i = memoryBatches.length - 1; i >= 0; i--) {
      if (memoryBatches[i].expiresAt <= now) {
        memoryBatches.splice(i, 1);
        deletedBatches++;
      }
    }
    return { deletedBatches, objectKeys };
  }

  if (!database) return { deletedBatches: 0, objectKeys: [] };
  const db = database;
  const expiredPhotos = await db.select().from(mealPhotos).where(lte(mealPhotos.expiresAt, now));
  const objectKeys = expiredPhotos.flatMap((p) =>
    p.thumbnailObjectKey ? [p.objectKey, p.thumbnailObjectKey] : [p.objectKey]
  );
  const deleted = await db.delete(mealPhotoBatches)
    .where(lte(mealPhotoBatches.expiresAt, now))
    .returning({ id: mealPhotoBatches.id });
  await db.delete(mealPhotos).where(lt(mealPhotos.expiresAt, now));
  return { deletedBatches: deleted.length, objectKeys };
}
