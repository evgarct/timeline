CREATE TABLE "hermes_messages" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text NOT NULL,
	"role" text NOT NULL,
	"source" text DEFAULT 'chat' NOT NULL,
	"title" text,
	"body" text NOT NULL,
	"facts" jsonb DEFAULT '[]'::jsonb NOT NULL,
	"related_batch_id" uuid,
	"related_date" text,
	"read_at" timestamp with time zone,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE INDEX "hermes_messages_user_created_idx" ON "hermes_messages" USING btree ("user_id","created_at");--> statement-breakpoint
CREATE INDEX "hermes_messages_user_unread_idx" ON "hermes_messages" USING btree ("user_id","read_at");