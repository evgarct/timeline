import {
  deleteMealPhotoBatch,
  getMealPhotoBatch,
  patchMealPhotoBatch
} from "@/data/meal-photo-repository";
import { patchMealPhotoBatchSchema } from "@/domain/meal-photos";
import { getCurrentUserId } from "@/lib/current-user";
import { deleteObjects, isR2Configured } from "@/lib/r2";
import { serializeMealPhotoBatch } from "../route";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export async function GET(_: Request, { params }: { params: Promise<{ id: string }> }) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });
  const { id } = await params;
  if (!UUID_PATTERN.test(id)) return Response.json({ error: "invalid_id" }, { status: 400 });

  const batch = await getMealPhotoBatch(userId, id);
  if (!batch || batch.expiresAt <= new Date()) {
    return Response.json({ error: "not_found" }, { status: 404 });
  }
  return Response.json({ batch: serializeMealPhotoBatch(batch) });
}

export async function PATCH(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });
  const { id } = await params;
  if (!UUID_PATTERN.test(id)) return Response.json({ error: "invalid_id" }, { status: 400 });

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return Response.json({ error: "invalid_json" }, { status: 400 });
  }

  const parsed = patchMealPhotoBatchSchema.safeParse(body);
  if (!parsed.success) {
    return Response.json({ error: "invalid_request", details: parsed.error.flatten() }, { status: 400 });
  }

  const updated = await patchMealPhotoBatch(userId, id, parsed.data);
  if (!updated) return Response.json({ error: "not_found" }, { status: 404 });
  return Response.json({ batch: serializeMealPhotoBatch(updated) });
}

export async function DELETE(_: Request, { params }: { params: Promise<{ id: string }> }) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });
  const { id } = await params;
  if (!UUID_PATTERN.test(id)) return Response.json({ error: "invalid_id" }, { status: 400 });

  const result = await deleteMealPhotoBatch(userId, id);
  if (!result.deleted) return Response.json({ error: "not_found" }, { status: 404 });

  if (isR2Configured && result.objectKeys.length) {
    try {
      await deleteObjects(result.objectKeys);
    } catch {
      // R2 lifecycle rule on meal-photos/ still guarantees cleanup if transient delete fails.
    }
  }
  return Response.json({ deleted: true, id });
}
