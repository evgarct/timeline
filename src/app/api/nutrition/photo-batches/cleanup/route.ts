import { deleteMealPhotoBatchRows, listExpiredMealPhotoBatches } from "@/data/meal-photo-repository";
import { getCurrentUserId } from "@/lib/current-user";
import { deleteObjects, isR2Configured } from "@/lib/r2";

export async function POST() {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  const expired = await listExpiredMealPhotoBatches(new Date());
  let deletedBatches = 0;
  let deletedObjects = 0;
  for (const batch of expired) {
    const keys = batch.photos.flatMap((p) =>
      p.thumbnailObjectKey ? [p.objectKey, p.thumbnailObjectKey] : [p.objectKey]
    );
    try {
      if (isR2Configured && keys.length) await deleteObjects(keys);
      await deleteMealPhotoBatchRows([batch.id]);
      deletedBatches += 1;
      deletedObjects += keys.length;
    } catch {
      // Keep row so the next cleanup run retries R2 deletion.
    }
  }
  return Response.json({ deletedBatches, deletedObjects });
}
