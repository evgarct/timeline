import { getMealPhotoForReport } from "@/data/meal-photo-repository";
import { getNutritionReport } from "@/data/nutrition-report-repository";
import { getObject, isR2Configured } from "@/lib/r2";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export async function GET(
  request: Request,
  { params }: { params: Promise<{ id: string; photoId: string }> }
) {
  if (!isR2Configured) return Response.json({ error: "storage_not_configured" }, { status: 503 });
  const { id, photoId } = await params;
  if (!UUID_PATTERN.test(photoId)) return Response.json({ error: "invalid_id" }, { status: 400 });

  const report = await getNutritionReport(id);
  if (!report || report.expiresAt <= new Date()) {
    return Response.json({ error: "report_unavailable" }, { status: 404 });
  }

  const photo = await getMealPhotoForReport(report.userId, report.reportDate, photoId);
  if (!photo) {
    return Response.json({ error: "photo_not_found" }, { status: 404 });
  }

  const variant = new URL(request.url).searchParams.get("variant");
  const key = variant === "thumb" && photo.thumbnailObjectKey ? photo.thumbnailObjectKey : photo.objectKey;

  try {
    const object = await getObject(key);
    const headers = new Headers({
      "content-type": variant === "thumb" ? "image/jpeg" : photo.mimeType,
      "x-content-type-options": "nosniff",
      "cache-control": "public, max-age=3600"
    });
    if (object.ContentLength) headers.set("content-length", String(object.ContentLength));
    return new Response(object.Body!.transformToWebStream(), { headers });
  } catch {
    return Response.json({ error: "photo_not_found" }, { status: 404 });
  }
}
