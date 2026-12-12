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

const short = z.string().trim().min(1).max(80);
const detail = z.string().trim().min(1).max(140);
const action = z.object({
  label: short,
  do: z.enum(["add_food", "open", "reply"]),
  ref: detail
});
const block = z.discriminatedUnion("type", [
  z.object({ type: z.literal("headline"), lead: short, accent: short.optional() }),
  z.object({ type: z.literal("note"), text: detail }),
  z.object({ type: z.literal("stat"), value: short, unit: short.optional(), delta: short.optional(),
    trend: z.enum(["good", "neutral", "bad"]).optional(), caption: detail.optional() }),
  z.object({ type: z.literal("table"), title: short, col: short.optional(),
    rows: z.array(z.array(short).min(2).max(3)).min(2).max(4) }),
  z.object({ type: z.literal("progress"), metric: z.enum(["water","protein","steps","fiber"]),
    value: z.number().nonnegative(), goal: z.number().positive(), pace: z.number().min(0).max(1).optional(), caption: detail.optional() }),
  z.object({ type: z.literal("suggest"), productId: z.string().uuid(), grams: z.number().positive().max(10000), gain: detail.optional() }),
  z.object({ type: z.literal("checklist"), items: z.array(z.object({ id: short, text: detail, done: z.boolean() })).min(2).max(4) }),
  z.object({ type: z.literal("warn"), title: short, text: detail }),
  z.object({ type: z.literal("ask"), text: detail, options: z.array(short).min(1).max(3) }),
  z.object({ type: z.literal("actions"), primary: action, secondary: action.optional() })
]);
export const hermesBlocksSchema = z.array(block).min(1).max(12).refine(
  blocks => blocks.every((b, i) => (b.type === "headline") === (i === 0)
    && (b.type !== "actions" || i === blocks.length - 1)),
  "Start with one headline. Put actions last."
);
export type HermesBlocks = z.infer<typeof hermesBlocksSchema>;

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
  blocks: hermesBlocksSchema.optional().describe("Day advice: 1–4 native blocks. Start with headline. End with optional actions (open camera/nutrition/goals, reply, or add_food for a suggested product). Always include a plain body fallback."),
  ttl: z.number().int().min(1).max(86400).optional().describe("Advice lifetime in seconds. Defaults to end of meal window."),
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
  blocks?: HermesBlocks;
  ttl?: number;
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
    blocks: msg.blocks,
    ttl: msg.ttl,
    relatedBatchId: msg.relatedBatchId,
    relatedDate: msg.relatedDate,
    readAt: msg.readAt ? msg.readAt.toISOString() : null,
    createdAt: msg.createdAt.toISOString()
  };
}
