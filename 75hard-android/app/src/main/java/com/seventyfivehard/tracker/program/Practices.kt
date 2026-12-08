package com.seventyfivehard.tracker.program

/*
 * Guided pelvic floor and breathing practices, as timed phases. The daily pelvic
 * floor set follows PelvicDose; the extra practices are paraphrased from
 * "The Multi-Orgasmic Man" (Mantak Chia and Douglas Abrams). Edit wording here.
 */

/** What the body does during a phase. Drives the colour, the circle and the vibration. */
enum class Cue(val word: String) {
    READY("Get ready"),
    SQUEEZE("Squeeze"),
    RELAX("Relax"),
    LET_GO("Let go"),
    INHALE("Breathe in"),
    EXHALE("Breathe out"),
    DRAW("Draw up"),
}

data class GuidedPhase(
    val cue: Cue,
    val seconds: Int,
    /** Block name shown above the timer, e.g. "Slow holds". */
    val section: String,
    /** The instruction under the timer: what to do right now. */
    val hint: String,
    val rep: Int = 0,
    val reps: Int = 0,
)

data class Practice(
    val id: String,
    val title: String,
    val summary: String,
    val dose: String,
    /** Numbered how-to, shown before starting. */
    val steps: List<String>,
    /** Things to avoid. */
    val avoid: List<String> = emptyList(),
    /** Timed phases; empty for practices you do without the timer. */
    val phases: (week: Int) -> List<GuidedPhase> = { emptyList() },
)

object Practices {

    // ---------------------------------------------------------------- daily pelvic floor set

    val pelvicHowTo = listOf(
        "Find the muscle: squeeze as if holding in wind and stopping your pee at the same time. " +
            "You should feel a lift behind the scrotum and around the back passage, and the base of the penis twitch slightly.",
        "Squeeze = lift up and in at about 70% effort, then hold it steady. Breathe normally the whole time.",
        "Relax = let go completely, for as long as you held. The let-go matters as much as the squeeze.",
        "Reverse kegel = the opposite: breathe into your belly and let the pelvic floor drop and widen, like the moment you start to pee. Gentle, never pushing.",
        "Rest a hand on your belly: it should stay soft. Buttocks and thighs stay relaxed too.",
    )

    val pelvicAvoid = listOf(
        "Holding your breath or bearing down.",
        "Squeezing your buttocks, thighs or belly instead.",
        "Practising by stopping your pee mid-stream more than once to find the muscle: it can stop the bladder emptying fully.",
    )

    fun pelvicSet(d: PelvicDose): List<GuidedPhase> = buildList {
        add(GuidedPhase(Cue.READY, 5, "Get comfortable", "${d.position}. Rest a hand on your belly and breathe normally."))
        for (i in 1..d.slowHolds) {
            add(GuidedPhase(Cue.SQUEEZE, d.holdSec, "Slow holds", "Lift up and in, hold it steady. Keep breathing.", i, d.slowHolds))
            add(GuidedPhase(Cue.RELAX, d.holdRestSec, "Slow holds", "Let go completely and feel it drop back down.", i, d.slowHolds))
        }
        for (i in 1..d.longHolds) {
            add(GuidedPhase(Cue.SQUEEZE, d.longHoldSec, "Long holds", "Lift and hold. Ease off a little if it starts to shake.", i, d.longHolds))
            add(GuidedPhase(Cue.RELAX, d.longHoldSec, "Long holds", "Let go completely.", i, d.longHolds))
        }
        if (d.quickFlicks > 0) {
            add(GuidedPhase(Cue.READY, 3, "Quick flicks next", "Fast, strong squeezes: one per second, letting go fully each time."))
        }
        for (i in 1..d.quickFlicks) {
            add(GuidedPhase(Cue.SQUEEZE, 1, "Quick flicks", "Squeeze hard and fast.", i, d.quickFlicks))
            add(GuidedPhase(Cue.RELAX, 1, "Quick flicks", "Release fully.", i, d.quickFlicks))
        }
        if (d.reverseKegels > 0) {
            add(GuidedPhase(Cue.READY, 3, "Reverse kegels next", "Now the opposite: lengthen the muscle instead of squeezing it."))
        }
        for (i in 1..d.reverseKegels) {
            add(GuidedPhase(Cue.LET_GO, d.reverseSec, "Reverse kegels",
                "Breathe into your belly and let the pelvic floor drop and widen. Don't push.", i, d.reverseKegels))
            add(GuidedPhase(Cue.RELAX, 5, "Reverse kegels", "Back to neutral. Breathe normally.", i, d.reverseKegels))
        }
    }

    // ---------------------------------------------------------------- from The Multi-Orgasmic Man

    const val SOURCE = "The Multi-Orgasmic Man (Mantak Chia & Douglas Abrams)"

    private fun repeatPhases(n: Int, section: String, vararg pattern: Triple<Cue, Int, String>): List<GuidedPhase> = buildList {
        add(GuidedPhase(Cue.READY, 5, section, "Sit upright on the edge of a chair, feet flat, shoulders relaxed."))
        for (i in 1..n) pattern.forEach { (cue, sec, hint) -> add(GuidedPhase(cue, sec, section, hint, i, n)) }
    }

    /** PC pull-ups grow 9 → 18 → 36 over the 12 weeks, as the book suggests building up in nines. */
    fun pcReps(week: Int): Int = when {
        week <= 3 -> 9
        week <= 7 -> 18
        else -> 36
    }

    val book: List<Practice> = listOf(
        Practice(
            id = "belly_breathing",
            title = "Belly breathing",
            summary = "The base of every other practice: slow, deep breaths into the belly.",
            dose = "9 slow breaths",
            steps = listOf(
                "Sit upright, or lie on your back. One hand on your chest, one on your belly.",
                "Breathe in through the nose and let the belly expand. The chest hand barely moves.",
                "Breathe out slowly and let the belly draw back in.",
                "Keep the shoulders and jaw relaxed. Slow and smooth, never forced.",
            ),
            phases = {
                repeatPhases(9, "Belly breathing",
                    Triple(Cue.INHALE, 4, "In through the nose. Belly expands, chest stays still."),
                    Triple(Cue.EXHALE, 6, "Out slowly. Belly draws back in."))
            },
        ),
        Practice(
            id = "testicle_breathing",
            title = "Testicle breathing",
            summary = "Light lifts timed with the breath, to feel the area and learn to move energy upward.",
            dose = "9 breaths",
            steps = listOf(
                "Sit on the edge of a chair, feet flat, scrotum hanging freely. Loose clothing.",
                "Breathe in slowly and gently draw the testicles up, a soft pelvic floor lift. Imagine breathing into them.",
                "Breathe out and let them drop, fully relaxed.",
                "Keep it light: this is about attention, not strength.",
            ),
            phases = {
                repeatPhases(9, "Testicle breathing",
                    Triple(Cue.INHALE, 4, "Breathe in and gently draw the testicles up."),
                    Triple(Cue.EXHALE, 4, "Breathe out and let them drop. Fully relaxed."))
            },
        ),
        Practice(
            id = "pc_pullups",
            title = "PC pull-ups",
            summary = "The book's core strength drill: squeeze on the out-breath, release on the in-breath.",
            dose = "9, building to 18 and then 36",
            steps = listOf(
                "Find the PC muscle: the one that stops the flow of urine. Once you know it, don't practise on the toilet.",
                "Breathe out and squeeze the PC muscle, and the muscles around the anus, up and in.",
                "Breathe in and let go completely.",
                "Start with 9. The timer moves you to 18 in week 4 and 36 in week 8.",
            ),
            avoid = listOf("Tensing the belly or buttocks.", "Holding your breath."),
            phases = { week ->
                val n = pcReps(week)
                repeatPhases(n, "PC pull-ups",
                    Triple(Cue.SQUEEZE, 2, "Breathe out. Squeeze the PC and anus up and in."),
                    Triple(Cue.RELAX, 2, "Breathe in. Let go completely."))
            },
        ),
        Practice(
            id = "cool_draw",
            title = "The Cool Draw",
            summary = "Practise drawing sexual energy up the spine without arousal, so it works when it counts.",
            dose = "9 rounds",
            steps = listOf(
                "Sit upright. Rest the tip of your tongue on the roof of your mouth, behind the teeth.",
                "Breathe in and squeeze the PC muscle and the anus. Imagine drawing energy from the perineum up the spine to the crown of the head.",
                "Breathe out and relax everything, keeping the tongue up. Let the feeling settle at the top of the head, then down to the navel.",
                "The book treats this as training for the Big Draw: master it here, calmly, before using it during arousal.",
            ),
            phases = {
                repeatPhases(9, "The Cool Draw",
                    Triple(Cue.DRAW, 6, "Breathe in. Tongue up, squeeze the PC and anus, draw energy up the spine."),
                    Triple(Cue.RELAX, 6, "Breathe out. Relax everything; keep the tongue on the palate."))
            },
        ),
        Practice(
            id = "control_practice",
            title = "Stop-start control practice",
            summary = "Solo practice for learning ejaculation control. No timer; go by the arousal scale.",
            dose = "15-20 minutes, 2-3 times a week",
            steps = listOf(
                "Use an arousal scale from 1 to 10. Around 9.5 is the point of no return; 10 is ejaculation.",
                "Self-stimulate slowly, breathing into the belly. Stop at about 7-8.",
                "While stopped: slow belly breaths and 3-9 firm PC squeezes (the Big Draw) until arousal drops to about 5.",
                "Start again. Repeat 3-6 cycles, coming a little closer to 9 each time as control improves.",
                "If you go too far, the book's finger lock: press the point just in front of the anus firmly with the three middle fingers. The book calls this a training aid, not the goal.",
                "Finish by massaging the abdomen and drawing the energy up as in the Cool Draw.",
            ),
            avoid = listOf(
                "Going past 9: stop earlier, the margin grows with practice.",
                "Rushing. Slow, mindful stimulation is the point.",
            ),
        ),
    )

    fun byId(id: String): Practice? = book.firstOrNull { it.id == id }
}
