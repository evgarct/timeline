import { deleteMediaAssetRows, listCleanupMedia } from "@/data/media-repository";
import { deleteMealPhotoBatchRows, listExpiredMealPhotoBatches } from "@/data/meal-photo-repository";
import { deleteNutritionReportRows, listExpiredNutritionReports } from "@/data/nutrition-report-repository";
import { deleteObjects, isR2Configured } from "@/lib/r2";

export async function POST(request: Request) {
  const secret = process.env.CRON_SECRET;
  if (!secret || request.headers.get("authorization") !== `Bearer ${secret}`) {
    return Response.json({ error: "unauthorized" }, { status: 401 });
  }
  if (!isR2Configured) return Response.json({ error: "storage_not_configured" }, { status: 503 });

  const assets = await listCleanupMedia(new Date(Date.now() - 24 * 60 * 60 * 1000));
  let deleted = 0;
  for (const asset of assets) {
    try {
      await deleteObjects([
        asset.objectKey,
        ...(asset.thumbnailObjectKey ? [asset.thumbnailObjectKey] : [])
      ]);
      await deleteMediaAssetRows([asset.id]);
      deleted += 1;
    } catch {
      // Retry on the next cleanup run.
    }
  }

  // Nutrition reports use an absolute 10-day expiry rather than the 24h orphan-sweep cutoff above,
  // so they're queried separately even though both run off this same daily cron.
  const expiredReports = await listExpiredNutritionReports(new Date());
  let deletedReports = 0;
  for (const report of expiredReports) {
    try {
      await deleteObjects([report.pdfObjectKey, report.ogImageObjectKey]);
      await deleteNutritionReportRows([report.id]);
      deletedReports += 1;
    } catch {
      // Retry on the next cleanup run.
    }
  }

  // Meal photo batches use an absolute 7-day retention window: remove R2 objects first so any
  // transient storage failure keeps the DB row for retry on the next daily cron run.
  const expiredMealBatches = await listExpiredMealPhotoBatches(new Date());
  let deletedMealBatches = 0;
  let deletedMealObjects = 0;
  for (const batch of expiredMealBatches) {
    const keys = batch.photos.flatMap((photo) =>
      photo.thumbnailObjectKey ? [photo.objectKey, photo.thumbnailObjectKey] : [photo.objectKey]
    );
    try {
      if (keys.length) await deleteObjects(keys);
      await deleteMealPhotoBatchRows([batch.id]);
      deletedMealBatches += 1;
      deletedMealObjects += keys.length;
    } catch {
      // Retry on the next cleanup run.
    }
  }

  return Response.json({
    scanned: assets.length,
    deleted,
    reportsScanned: expiredReports.length,
    reportsDeleted: deletedReports,
    mealPhotoBatchesScanned: expiredMealBatches.length,
    mealPhotoBatchesDeleted: deletedMealBatches,
    mealPhotoObjectsDeleted: deletedMealObjects
  });
}

export const GET = POST;
