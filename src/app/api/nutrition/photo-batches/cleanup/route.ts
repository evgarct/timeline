import { purgeExpiredMealPhotos } from "@/data/meal-photo-repository";
import { getCurrentUserId } from "@/lib/current-user";
import { deleteObjects, isR2Configured } from "@/lib/r2";

export async function POST() {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  const { deletedBatches, objectKeys } = await purgeExpiredMealPhotos();
  if (isR2Configured && objectKeys.length) {
    await deleteObjects(objectKeys);
  }
  return Response.json({ deletedBatches, deletedObjects: objectKeys.length });
}
