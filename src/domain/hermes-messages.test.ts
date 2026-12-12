import { beforeEach, describe, expect, it, vi } from "vitest";
import { InMemoryTransport } from "@modelcontextprotocol/sdk/inMemory.js";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";

vi.hoisted(() => {
  process.env.E2E_DEMO_MODE = "true";
});
vi.mock("server-only", () => ({}));

import {
  listHermesMessages,
  resetMemoryHermesMessages
} from "@/data/hermes-message-repository";
import { createMealPhotoBatch } from "@/data/meal-photo-repository";
import { createTimelineMcpServer } from "@/mcp/server";
import { hermesBlocksSchema } from "@/domain/hermes-messages";

const TEST_USER = "user-hermes-test";

vi.mock("@/lib/current-user", () => ({
  getCurrentUserId: vi.fn(async () => TEST_USER)
}));

describe("hermes messages API & MCP bridge", () => {
  it("only accepts ordered native advice with bounded data and known actions", () => {
    const header = { type: "headline", lead: "Week" };
    const note = { type: "note", text: "Summary" };
    const actions = { type: "actions", primary: { label: "Goals", do: "open", ref: "goals" } };
    expect(hermesBlocksSchema.safeParse([header, note, actions]).success).toBe(true);
    for (const invalid of [
      [note], [header, header], [header, actions, note], [header, { ...note, text: "a".repeat(141) }],
      [header, { type: "html", text: "arbitrary markup" }],
      [header, { type: "actions", primary: { ...actions.primary, do: "launch" } }]
    ]) {
      expect(hermesBlocksSchema.safeParse(invalid).success).toBe(false);
    }
  });

  beforeEach(() => {
    process.env.E2E_DEMO_MODE = "true";
    resetMemoryHermesMessages();
  });

  it("persists messages, tracks unread count, marks read, and clears chat scope", async () => {
    const route = await import("@/app/api/hermes/messages/route");

    const postReport = await route.POST(
      new Request("http://localhost/api/hermes/messages", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          role: "assistant",
          source: "meal_photo",
          title: "Фото еды · Ужин",
          body: "Записал сыр Eidam 30%, 100 г.",
          facts: [{ label: "Калории", value: "263 ккал" }],
          relatedDate: "2026-12-12"
        })
      })
    );
    expect(postReport.status).toBe(201);

    const postUser = await route.POST(
      new Request("http://localhost/api/hermes/messages", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          role: "user",
          source: "chat",
          body: "Поправь на 50 г"
        })
      })
    );
    expect(postUser.status).toBe(201);

    const listRes = await route.GET(new Request("http://localhost/api/hermes/messages"));
    const listed = await listRes.json();
    expect(listed.messages).toHaveLength(2);
    expect(listed.unreadCount).toBe(1);
    expect(listed.messages[0].facts).toEqual([{ label: "Калории", value: "263 ккал" }]);

    const markRes = await route.PATCH(
      new Request("http://localhost/api/hermes/messages", {
        method: "PATCH",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ action: "mark_read" })
      })
    );
    expect((await markRes.json()).markedCount).toBe(1);

    const afterMark = await (await route.GET(new Request("http://localhost/api/hermes/messages"))).json();
    expect(afterMark.unreadCount).toBe(0);

    // Clearing chat scope keeps meal_photo background reports intact.
    const clearRes = await route.DELETE(new Request("http://localhost/api/hermes/messages?scope=chat"));
    expect((await clearRes.json()).deletedCount).toBe(1);
    const afterClear = await (await route.GET(new Request("http://localhost/api/hermes/messages"))).json();
    expect(afterClear.messages).toHaveLength(1);
    expect(afterClear.messages[0].source).toBe("meal_photo");
  });

  it("posts into Form Hermes chat from post_form_message and update_meal_photo_batch MCP tools", async () => {
    const server = createTimelineMcpServer(TEST_USER);
    const client = new Client({ name: "hermes-test-client", version: "1.0.0" });
    const [clientTransport, serverTransport] = InMemoryTransport.createLinkedPair();
    await Promise.all([server.connect(serverTransport), client.connect(clientTransport)]);

    const posted = await client.callTool({
      name: "post_form_message",
      arguments: {
        title: "Итоги недели",
        body: "Средняя калорийность 2 150 ккал, белок 152 г.",
        source: "digest",
        blocks: [{ type: "headline", lead: "Week" }, { type: "note", text: "Summary" }],
        ttl: 900,
        facts: [{ label: "Белок", value: "152 г/день" }],
        relatedDate: "2026-12-12"
      }
    });
    const postedText = (posted.content as Array<{ text?: string }>)[0]?.text ?? "";
    expect(postedText).toContain("Posted message");
    expect(postedText).toContain("2026-12-12");

    const batch = await createMealPhotoBatch({
      userId: TEST_USER,
      mealDate: "2026-12-12",
      timezone: "Europe/Prague",
      mealType: "dinner",
      note: "100 г",
      photos: [{ sizeBytes: 120000, mimeType: "image/jpeg" }]
    });

    const updated = await client.callTool({
      name: "update_meal_photo_batch",
      arguments: {
        batchId: batch.id,
        status: "done",
        agentSummary: "Записал ужин: сыр Agricol Eidam 30%, 100 г.",
        agentFacts: [
          { label: "Калории", value: "263 ккал" },
          { label: "Б / Ж / У", value: "27 / 17 / 0.5 г" }
        ]
      }
    });
    const updatedText = (updated.content as Array<{ text?: string }>)[0]?.text ?? "";
    expect(updatedText).toContain("postedMessageId");

    const { messages, unreadCount } = await listHermesMessages(TEST_USER, 20);
    expect(messages).toHaveLength(2);
    expect(unreadCount).toBe(2);
    expect(messages[1].source).toBe("meal_photo");
    expect(messages[0]).toMatchObject({ ttl: 900, blocks: [{ type: "headline", lead: "Week" }, { type: "note", text: "Summary" }] });
    expect(messages[1].relatedBatchId).toBe(batch.id);
    expect(messages[1].facts).toHaveLength(2);

    await client.close();
  });
});
