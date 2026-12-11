import { getMealPhotoById } from "@/data/meal-photo-repository";
import { getCurrentUserId } from "@/lib/current-user";
import { getObject, isR2Configured } from "@/lib/r2";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export async function GET(request: Request, { params }: { params: Promise<{ photoId: string }> }) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });
  if (!isR2Configured) return Response.json({ error: "storage_not_configured" }, { status: 503 });

  const { photoId } = await params;
  if (!UUID_PATTERN.test(photoId)) return Response.json({ error: "invalid_id" }, { status: 400 });

  const photo = await getMealPhotoById(userId, photoId);
  if (!photo) return Response.json({ error: "not_found" }, { status: 404 });

  const variant = new URL(request.url).searchParams.get("variant");
  const key = variant === "thumb" && photo.thumbnailObjectKey ? photo.thumbnailObjectKey : photo.objectKey;

  try {
    const object = await getObject(key);
    const headers = new Headers({
      "content-type": variant === "thumb" ? "image/jpeg" : photo.mimeType,
      "x-content-type-options": "nosniff",
      "cache-control": "private, max-age=3600"
    });
    if (object.ContentLength) headers.set("content-length", String(object.ContentLength));
    return new Response(object.Body!.transformToWebStream(), { headers });
  } catch {
    return Response.json({ error: "not_found" }, { status: 404 });
  }
}
