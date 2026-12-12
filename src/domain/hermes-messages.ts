import { z } from "zod";
import { MEAL_DATE_PATTERN } from "@/domain/meal-photos";

export const hermesMessageRoles = ["assistant", "user"] as const;
export const hermesMessageRoleSchema = z.enum(hermesMessageRoles);
export type HermesMessageRole = z.infer<typeof hermesMessageRoleSchema>;

export const hermesMessageSources = ["chat", "meal_photo", "digest", "system"] as const;
export const hermesMessageSourceSchema = z.enum(hermesMessageSources);
export type HermesMessageSource = z.infer<typeof hermesMessageSourceSchema>;

export const hermesFactSchema = z.object({
  label: z.string().trim().min(1).max(80),
  value: z.string().trim().min(1).max(160)
});
export type HermesFact = z.infer<typeof hermesFactSchema>;

export const createHermesMessageSchema = z.object({
  role: hermesMessageRoleSchema.nullish().transform((v) => v ?? "assistant"),
  source: hermesMessageSourceSchema.nullish().transform((v) => v ?? "chat"),
  title: z.string().trim().min(1).max(120).nullish().transform((v) => v ?? undefined),
  body: z.string().trim().min(1).max(6000),
  facts: z.array(hermesFactSchema).max(6).nullish().transform((v) => v ?? []),
  relatedBatchId: z.string().uuid().nullish().transform((v) => v ?? undefined),
  relatedDate: z.string().regex(MEAL_DATE_PATTERN).nullish().transform((v) => v ?? undefined),
  markRead: z.boolean().nullish().transform((v) => v ?? false)
});

export const postFormMessageSchema = z.object({
  title: z.string().trim().min(1).max(120).optional().describe("Short eyebrow label, e.g. 'Фото еды · Ужин' or 'Итоги недели'"),
  body: z.string().trim().min(1).max(4000).describe("Plain concise message to show inside Form's Hermes chat (in the user's language, no raw UUIDs)"),
  source: z.enum(["meal_photo", "digest", "system"]).optional().describe("Message source category (default digest)"),
  facts: z.array(hermesFactSchema).max(6).optional().describe("Optional up to 6 key/value metric rows (e.g. calories, macros, duration)"),
  relatedDate: z.string().regex(MEAL_DATE_PATTERN).optional().describe("Optional YYYY-MM-DD date so tapping opens that day in Form"),
  relatedBatchId: z.string().uuid().optional().describe("Optional related meal photo batch UUID")
});

export interface HermesMessageRecord {
  id: string;
  userId: string;
  role: HermesMessageRole;
  source: HermesMessageSource;
  title: string | null;
  body: string;
  facts: HermesFact[];
  relatedBatchId: string | null;
  relatedDate: string | null;
  readAt: Date | null;
  createdAt: Date;
}

export function serializeHermesMessage(msg: HermesMessageRecord) {
  return {
    id: msg.id,
    role: msg.role,
    source: msg.source,
    title: msg.title,
    body: msg.body,
    facts: msg.facts,
    relatedBatchId: msg.relatedBatchId,
    relatedDate: msg.relatedDate,
    readAt: msg.readAt ? msg.readAt.toISOString() : null,
    createdAt: msg.createdAt.toISOString()
  };
}
