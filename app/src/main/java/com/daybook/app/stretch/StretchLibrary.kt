package com.daybook.app.stretch

import java.util.Locale

/**
 * Built-in exercise catalog for the stretch library (names only, no video links). Every entry is
 * created only when the library has no stretch with the same normalized name, and its bundled
 * images (assets/stretches/<asset>.webp) are attached only when not already present (hash check in
 * StretchImageStore). Ids are deterministic and timestamps fixed so two devices seeding never
 * differ. Bump [VERSION] when entries or images are added; seeding runs once per version.
 */
object StretchLibrary {
    const val VERSION = 1
    const val ASSET_DIR = "stretches"

    class Entry(
        val id: String,
        val name: String,
        val durationSeconds: Int,
        val notes: String? = null,
        /** Asset basenames (no extension), in display order. */
        val images: List<String> = emptyList(),
    )

    val entries: List<Entry> = listOf(
        // Core routine for lower back pain
        Entry("lib-single-leg-bridge", "Single Leg Bridge", 45, "Do both sides."),
        Entry("lib-side-plank-hip-lift", "Side Plank Hip Lift", 55, "Do both sides."),
        Entry("lib-bird-dog", "Bird Dog", 57, images = listOf("bird-dog-1")),
        Entry("lib-plank", "Plank", 57),
        Entry("lib-reverse-crunch", "Reverse Crunch", 57, images = listOf("reverse-crunch-1")),
        Entry("lib-table-top-toe-tap", "Table Top Toe Tap", 57, images = listOf("table-top-toe-tap-1")),
        Entry("lib-swimmer", "Swimmer", 55, images = listOf("swimmer-1")),
        // Back release yoga
        Entry("lib-childs-pose", "Child's Pose", 40),
        Entry("lib-cat-cow", "Cat-Cow", 40),
        Entry("lib-thread-the-needle", "Thread the Needle", 40, "Do both sides."),
        Entry("lib-sphinx-pose", "Sphinx Pose", 40),
        Entry("lib-standing-forward-fold", "Standing Forward Fold", 40, "Keep the knees bent."),
        Entry("lib-yogi-squat", "Yogi Squat (Malasana)", 40),
        Entry("lib-seated-twist", "Seated Twist", 40, "Do both sides."),
        Entry("lib-knee-hug", "Knee Hug", 40),
        Entry("lib-dynamic-shoulder-bridge", "Dynamic Shoulder Bridge", 40),
        Entry("lib-reclining-pigeon-pose", "Reclining Pigeon Pose", 40, "Do both sides."),
        Entry("lib-full-body-stretch", "Full Body Stretch", 25),
        Entry("lib-lying-twist", "Lying Twist", 40, "Do both sides."),
        Entry("lib-deep-relaxation", "Deep Relaxation (Savasana)", 50),
        // Scapular winging / serratus anterior
        Entry("lib-serratus-pushes", "Serratus Pushes", 30, "Standing warm-up: learn to protract the shoulder blades.",
            listOf("serratus-pushes-1", "serratus-pushes-2")),
        Entry("lib-push-up-plus", "Push-up Plus Progression", 45,
            "Phase 1 on all fours, phase 2 full push-up position, phase 3 finish with an overhead reach.",
            listOf("push-up-plus-1", "push-up-plus-2", "push-up-plus-3")),
        Entry("lib-serratus-punches", "Serratus Punches", 30, "Resistance band: protract and slightly elevate the shoulder.",
            listOf("serratus-punches-1")),
        Entry("lib-band-pull-aparts", "Band Pull-aparts", 30, "Keep the shoulder blades protracted while pulling the band apart.",
            listOf("band-pull-aparts-1")),
        Entry("lib-banded-y-raises", "Banded Y-Raises", 30, "Overhead raise with a band: serratus with middle and lower trapezius.",
            listOf("banded-y-raises-1", "banded-y-raises-2")),
        // Core workout
        Entry("lib-bridges", "Bridges", 57, "Squeeze glutes and lower back to lift the pelvis. Advanced: march."),
    )

    /** Lowercase letters and digits only, so "Cat-Cow" == "cat cow" == "CatCow". */
    fun normalize(name: String): String =
        name.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}
