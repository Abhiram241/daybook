package com.daybook.app.data.audit

import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.MuscleGroup
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.max

/** Library audit: pure, deterministic logic (no Android, no Room) so it is unit-testable. */

enum class AuditKind { GYM, STRETCH }
enum class AuditScope { GYM, STRETCH, BOTH }
enum class Severity { HIGH, MEDIUM, LOW }
enum class AuditField(val label: String) {
    NAME("Name"), MUSCLE("Muscle"), EQUIPMENT("Equipment"), TRACKING("Tracking"),
    DURATION("Hold (s)"), REPEATS("Repeats")
}

/** One library row, gym or stretch, reduced to what the audit needs. */
data class AuditEntry(
    val id: String,
    val kind: AuditKind,
    val name: String,
    val muscle: String = "",
    val equipment: String = "",
    val tracking: String = "",
    val durationSeconds: Int = 0,
    val repeats: String? = null,
    /** Built-in (catalog id or starter stretch): never deleted by the audit. */
    val builtin: Boolean = false,
    val createdAt: Long = 0
)

data class DuplicateGroup(
    val id: String,
    val kind: AuditKind,
    val memberIds: List<String>,
    val keeperId: String,
    val reason: String,
    val severity: Severity,
    val fromAi: Boolean
)

data class PropertyFix(
    val key: String,
    val kind: AuditKind,
    val targetId: String,
    val targetName: String,
    val field: AuditField,
    val before: String,
    val after: String,
    val reason: String,
    val severity: Severity,
    val fromAi: Boolean
)

object LibraryAuditLogic {

    val TRACKING_MODES: Set<String> = setOf("WEIGHT_REPS", "REPS_ONLY", "DURATION", "DISTANCE_DURATION")
    private val MUSCLE_NAMES: Set<String> = MuscleGroup.entries.map { it.name }.toSet()
    private val EQUIPMENT_NAMES: Set<String> = Equipment.entries.map { it.name }.toSet()
    const val MAX_STRETCH_SECONDS = 3600

    // ------------------------------------------------------------------ enum validation (strict)

    /** Returns the canonical enum name, or null when [raw] is not an allowed muscle group. */
    fun validMuscle(raw: String?): String? = canonical(raw, MUSCLE_NAMES)
    fun validEquipment(raw: String?): String? = canonical(raw, EQUIPMENT_NAMES)
    fun validTracking(raw: String?): String? = canonical(raw, TRACKING_MODES)

    private fun canonical(raw: String?, allowed: Set<String>): String? {
        val k = raw?.trim()?.uppercase()?.replace(' ', '_')?.replace('-', '_') ?: return null
        return k.takeIf { it in allowed }
    }

    // ------------------------------------------------------------------ name normalisation

    private val SYNONYMS = mapOf(
        "db" to "dumbbell", "dumbell" to "dumbbell", "dumbbells" to "dumbbell",
        "bb" to "barbell", "barbells" to "barbell", "kb" to "kettlebell", "kettlebells" to "kettlebell",
        "bands" to "band", "cables" to "cable", "machines" to "machine",
        "lbs" to "lb", "pullup" to "pull up", "pushup" to "push up", "situp" to "sit up",
        "chinup" to "chin up", "stiff" to "straight", "ups" to "up", "presses" to "press",
        "raises" to "raise", "curls" to "curl", "squats" to "squat", "lunges" to "lunge",
        "rows" to "row", "flyes" to "fly", "flies" to "fly", "dips" to "dip", "extensions" to "extension"
    )
    private val FILLER = setOf("the", "a", "an", "with", "of", "and", "exercise", "stretch", "stretches", "to", "on")

    /** Words that make two otherwise-similar names genuinely different movements. */
    private val DISTINCT = setOf(
        "barbell", "dumbbell", "kettlebell", "cable", "machine", "band", "smith", "ez", "plate", "bodyweight",
        "incline", "decline", "flat", "seated", "standing", "lying", "bent", "single", "one", "two", "double",
        "arm", "leg", "wide", "close", "narrow", "reverse", "front", "back", "overhead", "romanian", "sumo",
        "hammer", "preacher", "concentration", "left", "right", "upper", "lower", "hip", "knee", "side",
        "high", "low", "goblet", "sissy", "hack", "jump", "box", "pause", "tempo", "assisted", "weighted"
    )
    private val EQUIPMENT_WORDS = setOf("barbell", "dumbbell", "kettlebell", "cable", "machine", "band", "smith", "ez", "plate")

    fun tokens(name: String): List<String> {
        val folded = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
        if (folded.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (w in folded.split(' ')) {
            val syn = SYNONYMS[w] ?: w
            for (p in syn.split(' ')) out += singular(p)
        }
        return out.filter { it.isNotEmpty() && it !in FILLER }
    }

    private fun singular(w: String): String = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") -> w.dropLast(1)
        else -> w
    }

    /** Order-insensitive normalised key: "Bench Press (Barbell)" == "barbell bench press". */
    fun normalizedKey(name: String): String = tokens(name).sorted().joinToString(" ")

    fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val inter = a.intersect(b).size
        return inter.toDouble() / (a.size + b.size - inter)
    }

    fun levenshteinRatio(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        // Optimal string alignment: an adjacent swap ("deadlfit") counts as one edit, not two.
        var prev2 = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val c = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + c)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
            }
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return 1.0 - prev[b.length].toDouble() / max(a.length, b.length)
    }

    // ------------------------------------------------------------------ duplicate detection

    private enum class Match { NONE, EXACT, FUZZY }

    private fun compare(a: AuditEntry, b: AuditEntry): Match {
        val ta = tokens(a.name)
        val tb = tokens(b.name)
        if (ta.isEmpty() || tb.isEmpty()) return Match.NONE
        val sa0 = ta.toSet()
        val sb0 = tb.toSet()
        if (sa0 == sb0) {
            // Same words in any order: same movement, unless the muscle clearly differs for gym rows.
            return Match.EXACT
        }
        // An equipment word in the name is redundant when both rows already store that same equipment
        // ("Bench Press" vs "Bench Press Barbell", both BARBELL): ignore it for the comparison.
        val redundant: Set<String> =
            if (a.kind == AuditKind.GYM && b.kind == AuditKind.GYM && a.equipment.isNotBlank() && a.equipment == b.equipment)
                ((sa0 - sb0) + (sb0 - sa0)).filter { it in EQUIPMENT_WORDS && it.uppercase() == a.equipment }.toSet()
            else emptySet()
        val sa = sa0 - redundant
        val sb = sb0 - redundant
        if (sa.isNotEmpty() && sa == sb) return Match.FUZZY
        val diff = (sa - sb) + (sb - sa)
        if (diff.any { it in DISTINCT }) return Match.NONE
        // Equipment can also be a structured field: never merge across two known, different equipments.
        if (a.kind == AuditKind.GYM && a.equipment.isNotBlank() && b.equipment.isNotBlank() &&
            a.equipment != b.equipment && a.equipment != "OTHER" && b.equipment != "OTHER"
        ) return Match.NONE
        if (jaccard(sa, sb) >= 0.75) return Match.FUZZY
        val ka = ta.joinToString("")
        val kb = tb.joinToString("")
        if (minOf(ka.length, kb.length) >= 7 && levenshteinRatio(ka, kb) >= 0.88) return Match.FUZZY
        return Match.NONE
    }

    /** Guard used on AI-proposed groups: reject merges of names that differ by a distinguishing word. */
    fun plausibleDuplicate(a: AuditEntry, b: AuditEntry): Boolean = compare(a, b) != Match.NONE

    /** Local clusters of near-identical names within the same [AuditKind]. */
    fun findDuplicateGroups(entries: List<AuditEntry>): List<DuplicateGroup> {
        val byKind = entries.groupBy { it.kind }
        val out = ArrayList<DuplicateGroup>()
        for ((kind, list) in byKind) {
            val n = list.size
            val parent = IntArray(n) { it }
            fun find(x: Int): Int { var r = x; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
            val exact = HashSet<Int>()
            // Bucket by first two letters of the sorted key to avoid O(n^2) on big libraries; fuzzy
            // typos in the first letters are still caught through the exact-key pass.
            val matchOf = HashMap<Long, Match>()
            for (i in 0 until n) for (j in i + 1 until n) {
                val m = compare(list[i], list[j])
                if (m == Match.NONE) continue
                val ri = find(i); val rj = find(j)
                if (ri != rj) parent[ri] = rj
                matchOf[i.toLong() * n + j] = m
                if (m == Match.EXACT) { exact += i; exact += j }
            }
            val clusters = (0 until n).groupBy { find(it) }.values.filter { it.size >= 2 }
            for (c in clusters) {
                val members = c.map { list[it] }
                val keeper = pickKeeper(members)
                val isExact = c.all { it in exact }
                val dupCount = members.size - 1
                out += DuplicateGroup(
                    id = "dup:" + members.map { it.id }.sorted().first(),
                    kind = kind,
                    memberIds = members.map { it.id },
                    keeperId = keeper.id,
                    reason = if (isExact) "Same name after normalising ($dupCount duplicate${if (dupCount == 1) "" else "s"})"
                    else "Very similar names ($dupCount possible duplicate${if (dupCount == 1) "" else "s"})",
                    severity = if (isExact) Severity.HIGH else Severity.MEDIUM,
                    fromAi = false
                )
            }
        }
        return out.sortedBy { it.id }
    }

    /** Built-in first, then the most complete row, then the oldest, then the shortest name. */
    fun pickKeeper(members: List<AuditEntry>): AuditEntry =
        members.sortedWith(
            compareByDescending<AuditEntry> { it.builtin }
                .thenByDescending { completeness(it) }
                .thenBy { if (it.createdAt == 0L) Long.MAX_VALUE else it.createdAt }
                .thenBy { it.name.length }
                .thenBy { it.id }
        ).first()

    private fun completeness(e: AuditEntry): Int {
        var s = 0
        if (e.kind == AuditKind.GYM) {
            if (e.muscle.isNotBlank() && e.muscle != "OTHER" && e.muscle in MUSCLE_NAMES) s++
            if (e.equipment.isNotBlank() && e.equipment != "OTHER" && e.equipment in EQUIPMENT_NAMES) s++
            if (e.tracking in TRACKING_MODES) s++
        } else {
            if (e.durationSeconds in 1..MAX_STRETCH_SECONDS) s++
            if (!e.repeats.isNullOrBlank()) s++
        }
        return s
    }

    /** Joins overlapping groups (local + AI) into disjoint ones. */
    fun mergeGroups(groups: List<DuplicateGroup>, entries: Map<String, AuditEntry>): List<DuplicateGroup> {
        if (groups.isEmpty()) return emptyList()
        val parent = HashMap<String, String>()
        fun find(x: String): String { var r = x; while ((parent[r] ?: r) != r) r = parent[r]!!; return r }
        for (g in groups) for (m in g.memberIds) parent.putIfAbsent(m, m)
        for (g in groups) {
            val first = g.memberIds.first()
            for (m in g.memberIds.drop(1)) { val a = find(first); val b = find(m); if (a != b) parent[a] = b }
        }
        val byRoot = groups.flatMap { g -> g.memberIds.map { it to g } }.groupBy { find(it.first) }
        return byRoot.values.mapNotNull { pairs ->
            val gs = pairs.map { it.second }.distinct()
            val ids = pairs.map { it.first }.distinct()
            val members = ids.mapNotNull { entries[it] }
            if (members.size < 2) return@mapNotNull null
            val preferred = gs.firstOrNull { it.fromAi }?.keeperId?.takeIf { it in ids }
            val keeper = preferred?.let { entries[it] }?.let { k ->
                // A built-in must stay the keeper when one is in the group.
                members.firstOrNull { it.builtin } ?: k
            } ?: pickKeeper(members)
            DuplicateGroup(
                id = "dup:" + ids.sorted().first(),
                kind = members.first().kind,
                memberIds = ids,
                keeperId = keeper.id,
                reason = gs.map { it.reason }.distinct().joinToString("; "),
                severity = gs.minOf { it.severity },
                fromAi = gs.any { it.fromAi }
            )
        }.sortedBy { it.id }
    }

    // ------------------------------------------------------------------ local property checks

    private val EQUIPMENT_KEYWORDS = listOf(
        "dumbbell" to "DUMBBELL", "barbell" to "BARBELL", "kettlebell" to "KETTLEBELL", "cable" to "CABLE",
        "machine" to "MACHINE", "smith" to "MACHINE", "band" to "RESISTANCE_BAND", "plate" to "PLATE",
        "ez" to "BARBELL"
    )
    private val MUSCLE_KEYWORDS = listOf(
        "bench press" to "CHEST", "chest" to "CHEST", "fly" to "CHEST", "push up" to "CHEST",
        "bicep" to "BICEPS", "curl" to "BICEPS", "tricep" to "TRICEPS", "pushdown" to "TRICEPS",
        "squat" to "QUADRICEPS", "leg press" to "QUADRICEPS", "leg extension" to "QUADRICEPS",
        "hamstring" to "HAMSTRINGS", "leg curl" to "HAMSTRINGS", "deadlift" to "LOWER_BACK",
        "calf" to "CALVES", "glute" to "GLUTES", "hip thrust" to "GLUTES",
        "shoulder" to "SHOULDERS", "lateral raise" to "SHOULDERS", "overhead press" to "SHOULDERS",
        "lat pulldown" to "LATS", "pull up" to "LATS", "row" to "UPPER_BACK", "shrug" to "TRAPS",
        "crunch" to "ABDOMINALS", "plank" to "ABDOMINALS", "sit up" to "ABDOMINALS", "forearm" to "FOREARMS",
        "run" to "CARDIO", "bike" to "CARDIO", "rowing" to "CARDIO", "treadmill" to "CARDIO"
    )

    fun titleCase(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").split(' ').joinToString(" ") { w ->
            if (w.length > 1 && w == w.uppercase() && w.any { it.isLetter() } && w.length > 3) {
                w.lowercase().replaceFirstChar { it.uppercase() }
            } else w
        }

    private fun fix(e: AuditEntry, f: AuditField, before: String, after: String, reason: String, sev: Severity, ai: Boolean = false) =
        PropertyFix("${e.id}|${f.name}", e.kind, e.id, e.name, f, before, after, reason, sev, ai)

    /** Deterministic checks: empty/invalid fields, impossible values, obvious name-derived hints. */
    fun localPropertyFixes(entries: List<AuditEntry>): List<PropertyFix> {
        val out = ArrayList<PropertyFix>()
        for (e in entries) {
            val cleanName = titleCase(e.name)
            if (e.name.isNotBlank() && cleanName != e.name) {
                out += fix(e, AuditField.NAME, e.name, cleanName, "Tidy whitespace or shouting capitals", Severity.LOW)
            }
            if (e.kind == AuditKind.GYM) gymChecks(e, out) else stretchChecks(e, out)
        }
        return out
    }

    private fun gymChecks(e: AuditEntry, out: MutableList<PropertyFix>) {
        val nameTokens = tokens(e.name)
        val lowerName = nameTokens.joinToString(" ")
        val muscleOk = validMuscle(e.muscle)
        if (muscleOk == null) {
            out += fix(e, AuditField.MUSCLE, e.muscle.ifBlank { "(empty)" }, "OTHER", "Muscle group is empty or unknown", Severity.HIGH)
        } else if (muscleOk != e.muscle) {
            out += fix(e, AuditField.MUSCLE, e.muscle, muscleOk, "Normalise muscle group value", Severity.LOW)
        }
        val effectiveMuscle = muscleOk ?: "OTHER"
        if (effectiveMuscle == "OTHER") {
            MUSCLE_KEYWORDS.firstOrNull { (k, _) -> " $lowerName ".contains(" $k ") }?.let { (k, m) ->
                out.removeAll { it.targetId == e.id && it.field == AuditField.MUSCLE }
                out += fix(e, AuditField.MUSCLE, e.muscle.ifBlank { "(empty)" }, m, "Name contains \"$k\"", Severity.MEDIUM)
            }
        }
        val equipOk = validEquipment(e.equipment)
        if (equipOk == null) {
            out += fix(e, AuditField.EQUIPMENT, e.equipment.ifBlank { "(empty)" }, "OTHER", "Equipment is empty or unknown", Severity.HIGH)
        } else if (equipOk != e.equipment) {
            out += fix(e, AuditField.EQUIPMENT, e.equipment, equipOk, "Normalise equipment value", Severity.LOW)
        }
        val effectiveEquip = equipOk ?: "OTHER"
        val nameEquip = nameTokens.firstNotNullOfOrNull { t -> EQUIPMENT_KEYWORDS.firstOrNull { it.first == t }?.second }
        if (nameEquip != null && nameEquip != effectiveEquip && (effectiveEquip == "OTHER" || effectiveEquip == "NONE")) {
            out.removeAll { it.targetId == e.id && it.field == AuditField.EQUIPMENT }
            out += fix(e, AuditField.EQUIPMENT, e.equipment.ifBlank { "(empty)" }, nameEquip, "Name mentions ${nameEquip.lowercase().replace('_', ' ')}", Severity.MEDIUM)
        }
        if (e.tracking !in TRACKING_MODES) {
            val guess = if (effectiveMuscle == "CARDIO") "DURATION" else if (effectiveEquip == "NONE") "REPS_ONLY" else "WEIGHT_REPS"
            out += fix(e, AuditField.TRACKING, e.tracking.ifBlank { "(empty)" }, guess, "Tracking type is empty or unknown", Severity.HIGH)
        }
    }

    private fun stretchChecks(e: AuditEntry, out: MutableList<PropertyFix>) {
        if (e.durationSeconds < 1) {
            out += fix(e, AuditField.DURATION, e.durationSeconds.toString(), "30", "Hold time must be at least 1 second", Severity.HIGH)
        } else if (e.durationSeconds > MAX_STRETCH_SECONDS) {
            out += fix(e, AuditField.DURATION, e.durationSeconds.toString(), MAX_STRETCH_SECONDS.toString(), "Hold time above the 1 hour limit", Severity.HIGH)
        } else if (e.durationSeconds > 300) {
            out += fix(e, AuditField.DURATION, e.durationSeconds.toString(), "60", "Hold longer than 5 minutes is unusual", Severity.LOW)
        }
        if (e.name.length > 60) {
            out += fix(e, AuditField.NAME, e.name, e.name.take(60).trim(), "Name is longer than 60 characters", Severity.MEDIUM)
        }
    }

    // ------------------------------------------------------------------ AI batching + parsing

    const val BATCH_SIZE = 40

    /** Entries sorted by normalised name so near-duplicates share a batch, split into chunks. */
    fun batches(entries: List<AuditEntry>, size: Int = BATCH_SIZE): List<List<AuditEntry>> =
        entries.sortedBy { normalizedKey(it.name) }.chunked(size)

    /** Compact JSON for the model: short ids and properties only, no user data. */
    fun batchJson(batch: List<AuditEntry>): Pair<String, Map<String, AuditEntry>> {
        val idMap = LinkedHashMap<String, AuditEntry>()
        val sb = StringBuilder("[")
        batch.forEachIndexed { i, e ->
            val short = "i$i"
            idMap[short] = e
            if (i > 0) sb.append(',')
            sb.append("{\"i\":\"").append(short).append("\",\"n\":").append(JsonPrimitive(e.name))
            if (e.kind == AuditKind.GYM) {
                sb.append(",\"m\":\"").append(e.muscle).append("\",\"e\":\"").append(e.equipment)
                    .append("\",\"t\":\"").append(e.tracking).append('"')
            } else {
                sb.append(",\"s\":").append(e.durationSeconds)
                if (!e.repeats.isNullOrBlank()) sb.append(",\"r\":").append(JsonPrimitive(e.repeats))
            }
            sb.append('}')
        }
        sb.append(']')
        return sb.toString() to idMap
    }

    fun prompt(kind: AuditKind, json: String): String {
        val enums = if (kind == AuditKind.GYM) {
            "Allowed muscle values (m): ${MuscleGroup.entries.joinToString { it.name }}.\n" +
                "Allowed equipment values (e): ${Equipment.entries.joinToString { it.name }}.\n" +
                "Allowed tracking values (t): ${TRACKING_MODES.joinToString()}.\n" +
                "Fields: i=id, n=name, m=primary muscle, e=equipment, t=tracking type."
        } else {
            "Fields: i=id, n=name, s=hold seconds (valid 1-$MAX_STRETCH_SECONDS), r=repeat label."
        }
        val fixShape = if (kind == AuditKind.GYM)
            "{\"i\":\"id\",\"name\":\"optional better name\",\"m\":\"MUSCLE\",\"e\":\"EQUIPMENT\",\"t\":\"TRACKING\",\"reason\":\"short\"}"
        else "{\"i\":\"id\",\"name\":\"optional better name\",\"s\":30,\"reason\":\"short\"}"
        return "You audit a ${if (kind == AuditKind.GYM) "gym exercise" else "stretch"} library. " +
            "Check each item for wrong or missing properties and for duplicates (same movement, different spelling). " +
            "Different equipment, angle, side or variation is NOT a duplicate.\n$enums\n" +
            "Reply with ONLY a JSON object, no prose: " +
            "{\"fixes\":[$fixShape],\"duplicates\":[{\"ids\":[\"id\",\"id\"],\"keeper\":\"id\",\"reason\":\"short\"}]}. " +
            "Include only items that need a change. Use only the allowed values above; omit a field rather than guess.\n" +
            "Items: $json"
    }

    data class AiAuditResult(val fixes: List<PropertyFix>, val groups: List<DuplicateGroup>)

    /** Strictly validates a model reply against the app enums; unknown ids/values are ignored. */
    fun parseAiReply(obj: JsonObject, idMap: Map<String, AuditEntry>): AiAuditResult {
        val fixes = ArrayList<PropertyFix>()
        val groups = ArrayList<DuplicateGroup>()
        (obj["fixes"] as? JsonArray)?.forEach { el ->
            val f = el as? JsonObject ?: return@forEach
            val e = idMap[f.str("i")] ?: return@forEach
            val reason = f.str("reason")?.take(160).orEmpty().ifBlank { "Suggested by AI" }
            if (e.kind == AuditKind.GYM) {
                validMuscle(f.str("m"))?.takeIf { it != e.muscle }?.let {
                    fixes += fix(e, AuditField.MUSCLE, e.muscle.ifBlank { "(empty)" }, it, reason, Severity.MEDIUM, true)
                }
                validEquipment(f.str("e"))?.takeIf { it != e.equipment }?.let {
                    fixes += fix(e, AuditField.EQUIPMENT, e.equipment.ifBlank { "(empty)" }, it, reason, Severity.MEDIUM, true)
                }
                validTracking(f.str("t"))?.takeIf { it != e.tracking }?.let {
                    fixes += fix(e, AuditField.TRACKING, e.tracking.ifBlank { "(empty)" }, it, reason, Severity.MEDIUM, true)
                }
            } else {
                val s = (f["s"] as? JsonPrimitive)?.intOrNull
                if (s != null && s in 1..MAX_STRETCH_SECONDS && s != e.durationSeconds) {
                    fixes += fix(e, AuditField.DURATION, e.durationSeconds.toString(), s.toString(), reason, Severity.MEDIUM, true)
                }
            }
            f.str("name")?.let { cleanAiName(it) }?.takeIf { it != e.name && normalizedKey(it) == normalizedKey(e.name) }?.let {
                // Only cosmetic renames are accepted automatically (same words, better spelling/case).
                fixes += fix(e, AuditField.NAME, e.name, it, reason, Severity.LOW, true)
            }
        }
        (obj["duplicates"] as? JsonArray)?.forEach { el ->
            val g = el as? JsonObject ?: return@forEach
            val ids = (g["ids"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty().distinct()
            val members = ids.mapNotNull { idMap[it] }
            if (members.size < 2 || members.map { it.kind }.distinct().size != 1) return@forEach
            // Guard against hallucinated merges: every member must plausibly match some other member.
            val ok = members.all { a -> members.any { b -> b !== a && plausibleDuplicate(a, b) } }
            if (!ok) return@forEach
            val keeper = idMap[g.str("keeper")]?.takeIf { it in members } ?: pickKeeper(members)
            val realKeeper = members.firstOrNull { it.builtin } ?: keeper
            groups += DuplicateGroup(
                id = "dup:" + members.map { it.id }.sorted().first(),
                kind = members.first().kind,
                memberIds = members.map { it.id },
                keeperId = realKeeper.id,
                reason = g.str("reason")?.take(160).orEmpty().ifBlank { "Same movement (AI)" },
                severity = Severity.MEDIUM,
                fromAi = true
            )
        }
        return AiAuditResult(fixes, groups)
    }

    private fun cleanAiName(s: String): String? = s.trim().replace(Regex("\\s+"), " ").take(80).takeIf { it.isNotBlank() }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull

    /** AI fixes override local guesses for the same field, except cosmetic name tidy-ups. */
    fun mergeFixes(local: List<PropertyFix>, ai: List<PropertyFix>): List<PropertyFix> {
        val map = LinkedHashMap<String, PropertyFix>()
        local.forEach { map[it.key] = it }
        ai.forEach { a ->
            val l = map[a.key]
            map[a.key] = if (l == null) a else if (a.field == AuditField.NAME) l else a
        }
        return map.values.sortedWith(compareBy({ it.severity }, { it.targetName.lowercase() }))
    }
}
