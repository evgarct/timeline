CREATE TABLE "meal_photo_batches" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text NOT NULL,
	"meal_date" text NOT NULL,
	"timezone" text NOT NULL,
	"meal_type" text NOT NULL,
	"note" text,
	"status" text DEFAULT 'uploading' NOT NULL,
	"clarification_question" text,
	"clarification_options" jsonb,
	"clarification_answer" text,
	"error_message" text,
	"linked_entry_ids" jsonb DEFAULT '[]'::jsonb NOT NULL,
	"expires_at" timestamp with time zone NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL
);
--> statement-breakpoint
CREATE TABLE "meal_photos" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" text NOT NULL,
	"batch_id" uuid NOT NULL,
	"object_key" text NOT NULL,
	"thumbnail_object_key" text,
	"mime_type" text DEFAULT 'image/jpeg' NOT NULL,
	"size_bytes" integer NOT NULL,
	"thumbnail_size_bytes" integer,
	"width" integer,
	"height" integer,
	"sort_order" integer DEFAULT 0 NOT NULL,
	"role" text DEFAULT 'dish' NOT NULL,
	"include_in_pdf" boolean DEFAULT true NOT NULL,
	"detected_barcode" text,
	"expires_at" timestamp with time zone NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	CONSTRAINT "meal_photos_object_key_unique" UNIQUE("object_key"),
	CONSTRAINT "meal_photos_thumbnail_object_key_unique" UNIQUE("thumbnail_object_key")
);
--> statement-breakpoint
ALTER TABLE "meal_photos" ADD CONSTRAINT "meal_photos_batch_id_meal_photo_batches_id_fk" FOREIGN KEY ("batch_id") REFERENCES "public"."meal_photo_batches"("id") ON DELETE cascade ON UPDATE no action;--> statement-breakpoint
CREATE UNIQUE INDEX "meal_photo_batches_user_id_id_idx" ON "meal_photo_batches" USING btree ("user_id","id");--> statement-breakpoint
CREATE INDEX "meal_photo_batches_user_date_idx" ON "meal_photo_batches" USING btree ("user_id","meal_date");--> statement-breakpoint
CREATE INDEX "meal_photo_batches_user_status_created_idx" ON "meal_photo_batches" USING btree ("user_id","status","created_at");--> statement-breakpoint
CREATE UNIQUE INDEX "meal_photos_user_id_id_idx" ON "meal_photos" USING btree ("user_id","id");--> statement-breakpoint
CREATE INDEX "meal_photos_batch_sort_idx" ON "meal_photos" USING btree ("batch_id","sort_order");