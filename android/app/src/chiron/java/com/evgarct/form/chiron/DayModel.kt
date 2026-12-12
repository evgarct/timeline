package com.evgarct.form.chiron

import com.evgarct.form.R
import com.evgarct.form.core.preferences.AppPreferences
import com.evgarct.form.data.models.*
import java.text.NumberFormat
import java.time.*
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal enum class AuraState {
    MORNING,
    LUNCH,
    EVENING,
    CLOSED,
    MISSED,
}

internal enum class Focus {
    MORE,
    OK,
    ENOUGH,
}

internal enum class Tab(val title: Int) {
    Day(R.string.ch_day),
    Food(R.string.ch_food),
    Export(R.string.ch_export),
    Profile(R.string.ch_profile),
}

internal enum class Slot(val meal: MealType, val label: Int, val start: Int, val end: Int) {
    Breakfast(MealType.BREAKFAST, R.string.nutrition_meal_breakfast, 480, 660),
    Early(MealType.SNACK, R.string.ch_snack, 660, 720),
    Lunch(MealType.LUNCH, R.string.nutrition_meal_lunch, 720, 810),
    Late(MealType.SNACK, R.string.ch_snack, 810, 1080),
    Dinner(MealType.DINNER, R.string.nutrition_meal_dinner, 1080, 1320);

    companion object {
        fun now(minutes: Int) = entries.firstOrNull { minutes < it.end } ?: Dinner

        fun resolve(meal: MealType, stamp: String, zone: ZoneId = ZoneId.systemDefault()): Slot {
            if (meal != MealType.SNACK) return entries.first { it.meal == meal }
            val hour = runCatching { Instant.parse(stamp).atZone(zone).hour }.getOrDefault(12)
            return if (hour < 12) Early else Late
        }
    }
}

internal fun focus(value: Double, goal: Int, minute: Int): Focus {
    if (goal <= 0) return Focus.OK
    val pace = ((minute - 420) / 900.0).coerceIn(0.0, 1.0)
    return when {
        value / goal >= .9 -> Focus.ENOUGH
        value / goal < pace - .15 -> Focus.MORE
        else -> Focus.OK
    }
}

internal fun LocalDate.at(minute: Int = 720): Date =
    Date.from(
        atStartOfDay().plusMinutes(minute.toLong()).atZone(ZoneId.systemDefault()).toInstant()
    )

internal fun clock(minutes: Int) =
    String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)

internal fun num(n: Number): String =
    NumberFormat.getIntegerInstance()
        .format(n.toDouble().roundToInt())
        .replace(',', ' ')
        .replace('\u00a0', ' ')

internal val labels =
    listOf(
        R.string.ch_kcal,
        R.string.ch_protein,
        R.string.ch_fat,
        R.string.ch_carbs,
        R.string.ch_fiber,
        R.string.ch_steps,
        R.string.ch_active,
    )
internal val symbols =
    listOf(
        R.drawable.ch_flame,
        R.drawable.ch_meat,
        R.drawable.ch_avocado,
        R.drawable.ch_bread,
        R.drawable.ch_leaf,
        R.drawable.ch_shoe,
        R.drawable.ch_flame,
    )
internal val increments = listOf(50, 5, 5, 5, 1, 500, 50)

internal fun NutritionReportSummary.values() = listOf(calories, protein, fat, carbohydrates, fiber)

internal fun goals(p: AppPreferences, extra: android.content.SharedPreferences): List<Int> {
    val g = p.nutritionGoals
    return listOf(
            g.calories?.toInt() ?: 2300,
            g.protein?.toInt() ?: 160,
            g.fat?.toInt() ?: 75,
            g.carbohydrates?.toInt() ?: 250,
            extra.getInt("fiber", 30),
            p.stepGoal,
            extra.getInt("active", 600),
        )
        .map { it.coerceAtLeast(1) }
}

internal data class Meal(
    val slot: Slot,
    val entries: List<FoodEntry>,
    val batches: List<MealPhotoBatch>,
    val pending: List<LocalPendingPhotoBatch>,
) {
    val photos
        get() =
            pending.flatMap { it.photos.map { p -> p.thumbPath } } +
                batches.flatMap { it.photos.map { p -> p.thumbnailUrl.ifBlank { p.url } } }

    val processing
        get() = pending.any { it.errorMessage == null } || batches.any { it.isPending }

    val empty
        get() = entries.isEmpty() && pending.isEmpty() && batches.isEmpty()
}

internal fun meals(
    entries: List<FoodEntry>,
    batches: List<MealPhotoBatch>,
    pending: List<LocalPendingPhotoBatch>,
) =
    Slot.entries.map { slot ->
        Meal(
            slot,
            entries.filter { Slot.resolve(it.mealType, it.occurredAt) == slot },
            batches.filter { b ->
                Slot.resolve(b.parsedMealType, b.createdAt) == slot &&
                    pending.none { it.remoteBatchId == b.id }
            },
            pending.filter {
                Slot.resolve(
                    it.parsedMealType,
                    Instant.ofEpochMilli(it.createdAtMillis).toString(),
                ) == slot
            },
        )
    }

internal fun freshAdvice(created: String, ttl: Long?, now: Instant, zone: ZoneId): Boolean {
    val sent = runCatching { Instant.parse(created) }.getOrNull() ?: return false
    val time = sent.atZone(zone)
    val minute = time.toLocalTime().toSecondOfDay() / 60
    val cutoff = (Slot.entries.firstOrNull { minute < it.end }?.end ?: 1440)
    val expiry =
        if (ttl != null) sent.plusSeconds(ttl.coerceIn(1, 86400))
        else time.toLocalDate().at(cutoff, zone)
    return !now.isBefore(sent) && now.isBefore(expiry)
}

private fun LocalDate.at(min: Int, zone: ZoneId) =
    atStartOfDay().plusMinutes(min.toLong()).atZone(zone).toInstant()
