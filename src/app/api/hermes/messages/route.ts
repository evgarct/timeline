import {
  clearHermesChatMessages,
  createHermesMessage,
  listHermesMessages,
  markAllHermesMessagesRead
} from "@/data/hermes-message-repository";
import {
  createHermesMessageSchema,
  serializeHermesMessage
} from "@/domain/hermes-messages";
import { getCurrentUserId } from "@/lib/current-user";

export async function GET(request: Request) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  const { searchParams } = new URL(request.url);
  const limitParam = Number(searchParams.get("limit") ?? "60");
  const limit = Number.isFinite(limitParam) ? Math.min(Math.max(Math.trunc(limitParam), 1), 150) : 60;

  const { messages, unreadCount } = await listHermesMessages(userId, limit);
  return Response.json({
    messages: messages.map(serializeHermesMessage),
    unreadCount
  });
}

export async function POST(request: Request) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return Response.json({ error: "invalid_json" }, { status: 400 });
  }

  const parsed = createHermesMessageSchema.safeParse(body);
  if (!parsed.success) {
    return Response.json(
      { error: "invalid_request", details: parsed.error.flatten() },
      { status: 400 }
    );
  }

  const created = await createHermesMessage(userId, parsed.data);
  return Response.json({ message: serializeHermesMessage(created) }, { status: 201 });
}

export async function PATCH(request: Request) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  let body: unknown = {};
  try {
    body = await request.json();
  } catch {
    body = {};
  }

  const action =
    body && typeof body === "object" && "action" in body
      ? String((body as { action?: unknown }).action ?? "mark_read")
      : "mark_read";

  if (action !== "mark_read") {
    return Response.json({ error: "invalid_action" }, { status: 400 });
  }

  const markedCount = await markAllHermesMessagesRead(userId);
  return Response.json({ markedCount });
}

export async function DELETE(request: Request) {
  const userId = await getCurrentUserId();
  if (!userId) return Response.json({ error: "unauthorized" }, { status: 401 });

  const { searchParams } = new URL(request.url);
  const scope = searchParams.get("scope") === "all" ? "all" : "chat";
  const deletedCount = await clearHermesChatMessages(userId, scope);
  return Response.json({ deletedCount });
}
