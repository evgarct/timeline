import { listMealPhotosForReport } from "@/data/meal-photo-repository";
import { getNutritionReport } from "@/data/nutrition-report-repository";
import { listFoodEntries } from "@/data/nutrition-repository";
import { summarizeMacros } from "@/domain/nutrition";
import { siteOrigin } from "@/lib/site-url";

export async function GET(_: Request, { params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const report = await getNutritionReport(id);
  if (!report || report.expiresAt <= new Date()) {
    return Response.json({ error: "report_unavailable" }, { status: 404 });
  }

  const origin = siteOrigin();
  const entries = await listFoodEntries(report.userId, report.reportDate, report.timezone);

  const photos = await listMealPhotosForReport(report.userId, report.reportDate);
  const totals = summarizeMacros(entries.flatMap((entry) => entry.productSnapshot.nutrients));

  return Response.json({
    reportId: report.id,
    reportDate: report.reportDate,
    timezone: report.timezone,
    expiresAt: report.expiresAt.toISOString(),
    pdfUrl: `${origin}/api/nutrition/reports/${report.id}/pdf`,
    summary: totals,
    entries: entries.map((entry) => ({
      id: entry.id,
      mealType: entry.mealType,
      occurredAt: entry.occurredAt,
      productName: entry.productSnapshot.name,
      quantity: entry.quantity,
      macros: summarizeMacros(entry.productSnapshot.nutrients)
    })),
    photos: photos.map(({ photo, batch }) => ({
      id: photo.id,
      batchId: batch.id,
      mealType: batch.mealType,
      role: photo.role,
      includeInPdf: photo.includeInPdf,
      detectedBarcode: photo.detectedBarcode,
      note: batch.note,
      capturedAt: batch.createdAt.toISOString(),
      expiresAt: photo.expiresAt.toISOString(),
      url: `${origin}/api/nutrition/reports/${report.id}/photos/${photo.id}`,
      thumbnailUrl: `${origin}/api/nutrition/reports/${report.id}/photos/${photo.id}?variant=thumb`
    }))
  }, {
    headers: {
      "cache-control": "public, max-age=300"
    }
  });
}
