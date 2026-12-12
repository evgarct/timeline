import "server-only";
import crypto from "node:crypto";
import { and, desc, eq, isNull, sql } from "drizzle-orm";
import { database } from "@/db/client";
import { hermesMessages } from "@/db/schema";
import type {
  HermesFact,
  HermesMessageRecord,
  HermesMessageRole,
  HermesMessageSource
} from "@/domain/hermes-messages";

const memoryMessages = new Map<string, HermesMessageRecord[]>();

function isMemoryMode(): boolean {
  return process.env.E2E_DEMO_MODE === "true" || !database;
}

function mapRow(row: typeof hermesMessages.$inferSelect): HermesMessageRecord {
  return {
    id: row.id,
    userId: row.userId,
    role: (row.role === "user" ? "user" : "assistant") as HermesMessageRole,
    source: (["chat", "meal_photo", "digest", "system"].includes(row.source)
      ? row.source
      : "chat") as HermesMessageSource,
    title: row.title ?? null,
    body: row.body,
    // Older rows hold a flat facts array. Only rich advice uses the JSONB envelope.
    ...(Array.isArray(row.facts)
      ? { facts: row.facts }
      : { facts: row.facts.facts, blocks: row.facts.blocks, ttl: row.facts.ttl }),
    relatedBatchId: row.relatedBatchId ?? null,
    relatedDate: row.relatedDate ?? null,
    readAt: row.readAt ?? null,
    createdAt: row.createdAt
  };
}

export async function listHermesMessages(
  userId: string,
  limit = 60
): Promise<{ messages: HermesMessageRecord[]; unreadCount: number }> {
  const safeLimit = Math.min(Math.max(Math.trunc(limit), 1), 150);

  if (isMemoryMode() || !database) {
    const all = memoryMessages.get(userId) ?? [];
    const unreadCount = all.filter((m) => m.role === "assistant" && m.readAt === null).length;
    const sliced = all.slice(-safeLimit);
    return { messages: sliced, unreadCount };
  }

  const db = database;
  const rows = await db
    .select()
    .from(hermesMessages)
    .where(eq(hermesMessages.userId, userId))
    .orderBy(desc(hermesMessages.createdAt))
    .limit(safeLimit);

  const [unreadRow] = await db
    .select({ count: sql<number>`count(*)::int` })
    .from(hermesMessages)
    .where(
      and(
        eq(hermesMessages.userId, userId),
        eq(hermesMessages.role, "assistant"),
        isNull(hermesMessages.readAt)
      )
    );

  // Return oldest-first for chronological chat rendering
  const messages = rows.reverse().map(mapRow);
  return { messages, unreadCount: unreadRow?.count ?? 0 };
}

export interface CreateHermesMessageInput {
  role: HermesMessageRole;
  source: HermesMessageSource;
  title?: string;
  body: string;
  facts?: HermesFact[];
  blocks?: HermesMessageRecord["blocks"];
  ttl?: number;
  relatedBatchId?: string;
  relatedDate?: string;
  markRead?: boolean;
}

export async function createHermesMessage(
  userId: string,
  input: CreateHermesMessageInput
): Promise<HermesMessageRecord> {
  const now = new Date();
  const readAt = input.role === "user" || input.markRead ? now : null;
  const facts = (input.facts ?? []).slice(0, 6);

  if (isMemoryMode() || !database) {
    const record: HermesMessageRecord = {
      id: crypto.randomUUID(),
      userId,
      role: input.role,
      source: input.source,
      title: input.title ?? null,
      body: input.body,
      facts,
      blocks: input.blocks,
      ttl: input.ttl,
      relatedBatchId: input.relatedBatchId ?? null,
      relatedDate: input.relatedDate ?? null,
      readAt,
      createdAt: now
    };
    const existing = memoryMessages.get(userId) ?? [];
    existing.push(record);
    memoryMessages.set(userId, existing);
    return record;
  }

  const db = database;
  const [inserted] = await db
    .insert(hermesMessages)
    .values({
      userId,
      role: input.role,
      source: input.source,
      title: input.title ?? null,
      body: input.body,
      facts: input.blocks ? { facts, blocks: input.blocks, ttl: input.ttl } : facts,
      relatedBatchId: input.relatedBatchId ?? null,
      relatedDate: input.relatedDate ?? null,
      readAt
    })
    .returning();

  return mapRow(inserted);
}

export async function markAllHermesMessagesRead(userId: string): Promise<number> {
  const now = new Date();
  if (isMemoryMode() || !database) {
    const existing = memoryMessages.get(userId) ?? [];
    let count = 0;
    for (const msg of existing) {
      if (msg.role === "assistant" && msg.readAt === null) {
        msg.readAt = now;
        count += 1;
      }
    }
    return count;
  }

  const db = database;
  const updated = await db
    .update(hermesMessages)
    .set({ readAt: now })
    .where(
      and(
        eq(hermesMessages.userId, userId),
        eq(hermesMessages.role, "assistant"),
        isNull(hermesMessages.readAt)
      )
    )
    .returning({ id: hermesMessages.id });

  return updated.length;
}

export async function clearHermesChatMessages(
  userId: string,
  scope: "chat" | "all" = "chat"
): Promise<number> {
  if (isMemoryMode() || !database) {
    const existing = memoryMessages.get(userId) ?? [];
    if (scope === "all") {
      memoryMessages.set(userId, []);
      return existing.length;
    }
    const kept = existing.filter((m) => m.source !== "chat");
    memoryMessages.set(userId, kept);
    return existing.length - kept.length;
  }

  const db = database;
  const condition =
    scope === "all"
      ? eq(hermesMessages.userId, userId)
      : and(eq(hermesMessages.userId, userId), eq(hermesMessages.source, "chat"));

  const deleted = await db
    .delete(hermesMessages)
    .where(condition)
    .returning({ id: hermesMessages.id });

  return deleted.length;
}

export function resetMemoryHermesMessages() {
  memoryMessages.clear();
}
