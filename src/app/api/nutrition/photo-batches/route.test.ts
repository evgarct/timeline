// @vitest-environment node
import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("server-only", () => ({}));

describe("meal photo batches REST, 7-day TTL, report access & MCP tools", () => {
  beforeEach(() => {
    vi.resetModules();
    vi.restoreAllMocks();
    vi.doUnmock("@/data/media-repository");
    vi.doUnmock("@/data/nutrition-report-repository");
    process.env.E2E_DEMO_MODE = "true";
  });

  async function setupMocks() {
    const createUploadUrl = vi.fn(async (key: string) => `https://r2.test/put/${encodeURIComponent(key)}`);
    const createDownloadUrl = vi.fn(async (key: string) => `https://r2.test/get/${encodeURIComponent(key)}`);
    const deleteObjects = vi.fn(async (keys: string[]) => { void keys; });
    const getObject = vi.fn(async () => ({
      ContentLength: 4,
      Body: { transformToWebStream: () => new ReadableStream({ start(c) { c.enqueue(new Uint8Array([0xff, 0xd8, 0xff, 0xd9])); c.close(); } }) }
    }));

    vi.doMock("@/lib/current-user", () => ({
      getCurrentUserId: vi.fn(async () => "user-1")
    }));
    vi.doMock("@/lib/r2", () => ({
      isR2Configured: true,
      createUploadUrl,
      createDownloadUrl,
      deleteObjects,
      getObject
    }));

    const repo = await import("@/data/meal-photo-repository");
    repo.resetMemoryMealPhotos();
    const listRoute = await import("./route");
    const itemRoute = await import("./[id]/route");
    return { repo, listRoute, itemRoute, createUploadUrl, createDownloadUrl, deleteObjects, getObject };
  }

  it("creates, completes, lists, clarifies, and deletes a meal photo batch", async () => {
    const { listRoute, itemRoute, createUploadUrl, deleteObjects } = await setupMocks();

    const createRes = await listRoute.POST(new Request("https://form.test/api/nutrition/photo-batches", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        mealDate: "2026-12-11",
        timezone: "Europe/Prague",
        mealType: "lunch",
        note: "полпачки йогурта",
        photos: [
          { sizeBytes: 120_000, thumbnailSizeBytes: 18_000, width: 1200, height: 1600, mimeType: "image/jpeg" },
          { sizeBytes: 90_000, thumbnailSizeBytes: 14_000, width: 1200, height: 1600, mimeType: "image/jpeg", detectedBarcode: "5901234567890" }
        ]
      })
    }));
    expect(createRes.status).toBe(201);
    const created = await createRes.json();
    expect(created.batch.status).toBe("uploading");
    expect(created.batch.photos).toHaveLength(2);
    expect(created.batch.photos[0].role).toBe("dish");
    expect(created.batch.photos[0].includeInPdf).toBe(true);
    expect(created.batch.photos[1].role).toBe("barcode");
    expect(created.batch.photos[1].includeInPdf).toBe(false);
    expect(created.uploads).toHaveLength(2);
    expect(createUploadUrl).toHaveBeenCalledTimes(4);
    expect(JSON.stringify(created.batch)).not.toContain("objectKey");

    const completeRes = await itemRoute.PATCH(
      new Request(`https://form.test/api/nutrition/photo-batches/${created.batch.id}`, {
        method: "PATCH",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ action: "complete" })
      }),
      { params: Promise.resolve({ id: created.batch.id }) }
    );
    expect(completeRes.status).toBe(200);
    expect((await completeRes.json()).batch.status).toBe("queued");

    const listRes = await listRoute.GET(new Request("https://form.test/api/nutrition/photo-batches?date=2026-12-11"));
    expect(listRes.status).toBe(200);
    const listed = await listRes.json();
    expect(listed.batches).toHaveLength(1);
    expect(listed.batches[0].id).toBe(created.batch.id);

    const delRes = await itemRoute.DELETE(
      new Request(`https://form.test/api/nutrition/photo-batches/${created.batch.id}`, { method: "DELETE" }),
      { params: Promise.resolve({ id: created.batch.id }) }
    );
    expect(delRes.status).toBe(200);
    expect(deleteObjects).toHaveBeenCalledTimes(1);
    expect(deleteObjects.mock.calls[0]?.[0]).toHaveLength(4);
  });

  it("purges meal photos after the 7-day retention window", async () => {
    const { repo } = await setupMocks();
    const eightDaysAgo = new Date(Date.now() - 8 * 24 * 60 * 60 * 1000);
    await repo.createMealPhotoBatch({
      userId: "user-1",
      mealDate: "2026-12-03",
      timezone: "Europe/Prague",
      mealType: "breakfast",
      photos: [{ sizeBytes: 50_000, mimeType: "image/jpeg" }],
      now: eightDaysAgo
    });

    const visible = await repo.listMealPhotoBatches("user-1", { date: "2026-12-03" });
    expect(visible).toHaveLength(0);

    const purged = await repo.purgeExpiredMealPhotos();
    expect(purged.deletedBatches).toBe(1);
    expect(purged.objectKeys).toHaveLength(2);
  });

  it("exposes IDs and signed URLs in MCP content[0].text for Hermes", async () => {
    const { repo } = await setupMocks();
    const batch = await repo.createMealPhotoBatch({
      userId: "user-1",
      mealDate: "2026-12-11",
      timezone: "Europe/Prague",
      mealType: "lunch",
      note: "половина пачки",
      photos: [{ sizeBytes: 80_000, mimeType: "image/jpeg" }]
    });
    await repo.patchMealPhotoBatch("user-1", batch.id, { action: "complete" });

    const { createTimelineMcpServer } = await import("@/mcp/server");
    const server = createTimelineMcpServer("user-1");
    // Access registered tool handlers directly through the McpServer internal registry
    const tools = (server as unknown as { _registeredTools: Record<string, { handler: (args: unknown) => Promise<{ content: Array<{ text: string }> }> }> })._registeredTools;

    const listResult = await tools.list_meal_photo_batches.handler({ status: "queued", limit: 20 });
    expect(listResult.content[0].text).toContain(batch.id);
    expect(listResult.content[0].text).toContain("https://r2.test/get/");

    const claimResult = await tools.claim_meal_photo_batch.handler({ batchId: batch.id });
    expect(claimResult.content[0].text).toContain(batch.id);
    expect(claimResult.content[0].text).toContain("parsing");

    const clarifyResult = await tools.update_meal_photo_batch.handler({
      batchId: batch.id,
      status: "needs_clarification",
      clarificationQuestion: "Сколько йогурта съел?",
      clarificationOptions: ["Половина (90 г)", "Вся пачка (180 г)"]
    });
    expect(clarifyResult.content[0].text).toContain("needs_clarification");
  });

  it("serves scoped report data & photos only for valid report date", async () => {
    const { repo } = await setupMocks();
    const batch = await repo.createMealPhotoBatch({
      userId: "user-1",
      mealDate: "2026-12-11",
      timezone: "Europe/Prague",
      mealType: "lunch",
      photos: [{ sizeBytes: 75_000, mimeType: "image/jpeg" }]
    });
    await repo.patchMealPhotoBatch("user-1", batch.id, { action: "complete" });

    vi.doMock("@/data/nutrition-report-repository", () => ({
      getNutritionReport: vi.fn(async (id: string) => id === "rep-1"
        ? { id: "rep-1", userId: "user-1", reportDate: "2026-12-11", timezone: "Europe/Prague", expiresAt: new Date(Date.now() + 86_400_000) }
        : null)
    }));
    vi.doMock("@/data/nutrition-repository", () => ({
      listFoodEntries: vi.fn(async () => [])
    }));

    const dataRoute = await import("../reports/[id]/data/route");
    const photoRoute = await import("../reports/[id]/photos/[photoId]/route");

    const dataRes = await dataRoute.GET(new Request("https://form.test/api/nutrition/reports/rep-1/data"), {
      params: Promise.resolve({ id: "rep-1" })
    });
    expect(dataRes.status).toBe(200);
    const dataBody = await dataRes.json();
    expect(dataBody.photos).toHaveLength(1);
    expect(dataBody.photos[0].url).toContain(`/api/nutrition/reports/rep-1/photos/${batch.photos[0].id}`);

    const photoRes = await photoRoute.GET(
      new Request(`https://form.test/api/nutrition/reports/rep-1/photos/${batch.photos[0].id}`),
      { params: Promise.resolve({ id: "rep-1", photoId: batch.photos[0].id }) }
    );
    expect(photoRes.status).toBe(200);
    expect(photoRes.headers.get("content-type")).toBe("image/jpeg");
  });

  it("deletes expired >7d meal photo batches in the daily /api/uploads/cleanup cron without touching fresh ones", async () => {
    const { repo, deleteObjects } = await setupMocks();
    process.env.CRON_SECRET = "test-cron-secret";

    const eightDaysAgo = new Date(Date.now() - 8 * 24 * 60 * 60 * 1000);
    const expiredBatch = await repo.createMealPhotoBatch({
      userId: "user-1",
      mealDate: "2026-12-03",
      timezone: "Europe/Prague",
      mealType: "breakfast",
      photos: [{ sizeBytes: 50_000, mimeType: "image/jpeg" }],
      now: eightDaysAgo
    });
    const freshBatch = await repo.createMealPhotoBatch({
      userId: "user-1",
      mealDate: "2026-12-11",
      timezone: "Europe/Prague",
      mealType: "lunch",
      photos: [{ sizeBytes: 60_000, mimeType: "image/jpeg" }]
    });

    vi.doMock("@/data/media-repository", () => ({
      listCleanupMedia: vi.fn(async () => []),
      deleteMediaAssetRows: vi.fn(async () => undefined)
    }));
    vi.doMock("@/data/nutrition-report-repository", () => ({
      listExpiredNutritionReports: vi.fn(async () => []),
      deleteNutritionReportRows: vi.fn(async () => undefined)
    }));

    const cleanupRoute = await import("../../uploads/cleanup/route");
    const res = await cleanupRoute.GET(new Request("https://form.test/api/uploads/cleanup", {
      headers: { authorization: "Bearer test-cron-secret" }
    }));
    expect(res.status).toBe(200);
    const body = await res.json();
    expect(body.mealPhotoBatchesScanned).toBe(1);
    expect(body.mealPhotoBatchesDeleted).toBe(1);
    expect(body.mealPhotoObjectsDeleted).toBe(2);
    expect(deleteObjects).toHaveBeenCalledTimes(1);
    expect(deleteObjects.mock.calls[0]?.[0]?.[0]).toMatch(/^meal-photos\//);

    expect(await repo.getMealPhotoBatch("user-1", expiredBatch.id)).toBeNull();
    expect(await repo.getMealPhotoBatch("user-1", freshBatch.id)).not.toBeNull();
  });

  it("sweeps abandoned >24h uploading batches in the daily cron and enforces storage quota on POST", async () => {
    vi.doMock("@/data/media-repository", () => ({
      listCleanupMedia: vi.fn(async () => []),
      deleteMediaAssetRows: vi.fn(async () => undefined),
      getMediaStorageUsedBytes: vi.fn(async () => 250 * 1024 * 1024 - 10_000)
    }));
    vi.doMock("@/data/nutrition-report-repository", () => ({
      listExpiredNutritionReports: vi.fn(async () => []),
      deleteNutritionReportRows: vi.fn(async () => undefined)
    }));

    const { repo, listRoute, deleteObjects } = await setupMocks();
    process.env.CRON_SECRET = "test-cron-secret";

    const twoDaysAgo = new Date(Date.now() - 48 * 60 * 60 * 1000);
    const abandoned = await repo.createMealPhotoBatch({
      userId: "user-1",
      mealDate: "2026-12-09",
      timezone: "Europe/Prague",
      mealType: "snack",
      photos: [{ sizeBytes: 40_000, mimeType: "image/jpeg" }],
      now: twoDaysAgo
    });
    expect(abandoned.status).toBe("uploading");

    const cleanupRoute = await import("../../uploads/cleanup/route");
    const res = await cleanupRoute.GET(new Request("https://form.test/api/uploads/cleanup", {
      headers: { authorization: "Bearer test-cron-secret" }
    }));
    expect(res.status).toBe(200);
    expect(deleteObjects).toHaveBeenCalledTimes(1);
    expect(await repo.getMealPhotoBatch("user-1", abandoned.id)).toBeNull();

    // Quota check rejects upload exceeding remaining storage
    const overQuotaRes = await listRoute.POST(new Request("https://form.test/api/nutrition/photo-batches", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        mealDate: "2026-12-11",
        timezone: "Europe/Prague",
        mealType: "dinner",
        photos: [{ sizeBytes: 500_000, mimeType: "image/jpeg" }]
      })
    }));
    expect(overQuotaRes.status).toBe(413);
  });

  it("accepts explicit null optional fields emitted by kotlinx.serialization on POST and PATCH", async () => {
    const { listRoute, itemRoute } = await setupMocks();

    const createRes = await listRoute.POST(new Request("https://form.test/api/nutrition/photo-batches", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        mealDate: "2026-12-11",
        timezone: "Europe/Prague",
        mealType: "dinner",
        note: null,
        photos: [
          {
            sizeBytes: 180_000,
            thumbnailSizeBytes: 22_000,
            width: 1200,
            height: 1600,
            mimeType: "image/jpeg",
            detectedBarcode: null
          }
        ]
      })
    }));
    expect(createRes.status).toBe(201);
    const created = await createRes.json();
    expect(created.batch.note).toBeNull();
    expect(created.batch.photos[0].detectedBarcode).toBeNull();

    const patchRes = await itemRoute.PATCH(
      new Request(`https://form.test/api/nutrition/photo-batches/${created.batch.id}`, {
        method: "PATCH",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          mealDate: null,
          mealType: null,
          note: null,
          clarificationAnswer: null,
          action: "complete",
          photoUpdates: null
        })
      }),
      { params: Promise.resolve({ id: created.batch.id }) }
    );
    expect(patchRes.status).toBe(200);
    expect((await patchRes.json()).batch.status).toBe("queued");
  });
});
