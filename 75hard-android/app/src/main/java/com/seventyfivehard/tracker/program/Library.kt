package com.seventyfivehard.tracker.program

import com.seventyfivehard.tracker.data.CustomExercise

/** One exercise you can put in a routine. */
data class LibraryEntry(
    val id: String,
    val name: String,
    /** barbell, dumbbell, cable, machine, body only, kettlebells, bands, ... */
    val equipment: String,
    /** strength, stretching, plyometrics, cardio, ... */
    val category: String,
    val primary: List<Muscle>,
    val secondary: List<Muscle> = emptyList(),
    val lift: Lift,
    val unit: RepUnit = RepUnit.REPS,
    val barbell: Boolean = false,
    /** Hand-picked BaxMax exercise (as opposed to the big bundled library or your own). */
    val curated: Boolean = false,
    val custom: Boolean = false,
)

/**
 * Every exercise BaxMax knows: the hand-picked BaxMax ones, the bundled free-exercise-db library
 * (installed at start-up from the app's assets) and your own. Ids never change once used.
 */
object Library {
    /** free-exercise-db muscle names to the body map's groups. */
    fun muscleOf(name: String): Muscle? = when (name.lowercase()) {
        "chest" -> Muscle.CHEST
        "shoulders" -> Muscle.SHOULDERS
        "biceps" -> Muscle.BICEPS
        "triceps" -> Muscle.TRICEPS
        "forearms" -> Muscle.FOREARMS
        "abdominals" -> Muscle.ABS
        "quadriceps", "adductors" -> Muscle.QUADS
        "hamstrings" -> Muscle.HAMSTRINGS
        "glutes", "abductors" -> Muscle.GLUTES
        "calves" -> Muscle.CALVES
        "lats" -> Muscle.LATS
        "middle back", "traps", "neck" -> Muscle.UPPER_BACK
        "lower back" -> Muscle.LOWER_BACK
        else -> null
    }

    /** How much weight to add when progressing, and whether it's loaded at all. */
    fun liftFor(equipment: String, primary: List<Muscle>, name: String): Lift = when {
        equipment in setOf("body only", "bands", "foam roll", "exercise ball", "medicine ball", "other") -> Lift.BODYWEIGHT
        equipment == "barbell" && (Muscle.QUADS in primary || Muscle.HAMSTRINGS in primary || Muscle.GLUTES in primary ||
            name.contains("deadlift", ignoreCase = true) || name.contains("squat", ignoreCase = true)) -> Lift.HEAVY_LOWER
        Muscle.QUADS in primary || Muscle.HAMSTRINGS in primary || Muscle.GLUTES in primary || Muscle.CALVES in primary -> Lift.LOWER
        else -> Lift.UPPER
    }

    private val curated: Map<String, LibraryEntry> by lazy {
        Program.allExercises.associate { ex ->
            val work = Muscles.byExercise[ex.id]
            ex.id to LibraryEntry(
                id = ex.id,
                name = ex.name,
                equipment = when {
                    ex.name.contains("cable", true) || ex.name.contains("pushdown", true) || ex.name.contains("pulldown", true) ||
                        ex.name.contains("face pull", true) || ex.name.contains("pallof", true) -> "cable"
                    ex.name.contains("machine", true) || ex.name.contains("leg press", true) || ex.name.contains("leg curl", true) ||
                        ex.name.contains("leg extension", true) || ex.name.contains("calf raise", true) || ex.name.contains("hack", true) ||
                        ex.name.contains("reverse fly", true) -> "machine"
                    ex.barbell || ex.name.contains("barbell", true) -> "barbell"
                    ex.name.contains("DB", false) || ex.name.contains("dumbbell", true) || ex.name.contains("goblet", true) ||
                        ex.name.contains("curl", true) -> "dumbbell"
                    ex.lift == Lift.BODYWEIGHT -> "body only"
                    else -> "other"
                },
                category = "strength",
                primary = work?.primary.orEmpty(),
                secondary = work?.secondary.orEmpty(),
                lift = ex.lift,
                unit = ex.unit,
                barbell = ex.barbell,
                curated = true,
            )
        }
    }

    @Volatile private var dataset: Map<String, LibraryEntry> = emptyMap()

    private val timed = Regex("\\b(plank|planks|hold|wall sit|dead hang|isometric|l-sit)\\b", RegexOption.IGNORE_CASE)

    /** A bundled library exercise from its catalogue fields. */
    fun datasetEntry(id: String, name: String, category: String?, equipment: String?, primary: List<String>, secondary: List<String>): LibraryEntry {
        val p = primary.mapNotNull(::muscleOf).distinct()
        val eq = equipment ?: "other"
        val cat = category ?: "strength"
        return LibraryEntry(
            id = id, name = name, equipment = eq, category = cat, primary = p,
            secondary = secondary.mapNotNull(::muscleOf).distinct() - p.toSet(),
            lift = liftFor(eq, p, name),
            unit = if (cat == "stretching" || timed.containsMatchIn(name)) RepUnit.SECONDS else RepUnit.REPS,
            barbell = eq == "barbell",
        )
    }

    /** Called once at start-up with the bundled library (assets/exercises/exercises.json). */
    fun install(entries: List<LibraryEntry>) {
        dataset = entries.associateBy { it.id }
    }

    val installed: Boolean get() = dataset.isNotEmpty()

    fun custom(c: CustomExercise): LibraryEntry {
        val primary = c.primary.mapNotNull { n -> Muscle.entries.firstOrNull { it.name == n } }
        return LibraryEntry(
            id = c.id, name = c.name, equipment = c.equipment, category = "strength", primary = primary,
            lift = if (c.bodyweight) Lift.BODYWEIGHT else liftFor(c.equipment, primary, c.name),
            unit = if (c.seconds) RepUnit.SECONDS else RepUnit.REPS, barbell = c.equipment == "barbell", custom = true,
        )
    }

    fun entry(id: String, customs: List<CustomExercise> = emptyList()): LibraryEntry? =
        curated[id] ?: customs.firstOrNull { it.id == id }?.let(::custom) ?: dataset[id]

    /** Everything, BaxMax picks first. */
    fun all(customs: List<CustomExercise> = emptyList()): List<LibraryEntry> =
        customs.map(::custom) + curated.values.sortedBy { it.name } + dataset.values.sortedBy { it.name }

    /** Muscles worked, for the body map and recovery. */
    fun work(id: String, customs: List<CustomExercise> = emptyList()): MuscleWork? =
        Muscles.byExercise[id] ?: entry(id, customs)?.let { MuscleWork(it.primary, it.secondary) }

    /** Picture for an exercise: BaxMax ones are mapped by hand; library ones use their own frames. */
    fun media(id: String): Media? = mediaMap[id] ?: if (dataset.containsKey(id)) Media.Dataset(id) else null

    /** Plain search: every word must start a word of the name. Strength moves first. */
    fun search(query: String, muscle: Muscle?, equipment: String?, customs: List<CustomExercise> = emptyList(), limit: Int = 80): List<LibraryEntry> {
        val words = query.lowercase().split(Regex("[\\s,()/-]+")).filter { it.isNotBlank() }
        return all(customs).asSequence()
            .filter { muscle == null || muscle in it.primary }
            .filter { equipment == null || it.equipment == equipment }
            .filter { e ->
                val nameWords = e.name.lowercase().split(Regex("[\\s,()/-]+"))
                words.all { w -> nameWords.any { it.startsWith(w) } }
            }
            .sortedWith(compareBy({ !it.custom }, { !it.curated }, { it.category != "strength" }, { it.name.length }))
            .distinctBy { it.id }
            .take(limit)
            .toList()
    }
}
