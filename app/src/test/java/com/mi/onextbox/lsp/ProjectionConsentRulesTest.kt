package com.mi.onextbox.lsp

import org.junit.Assert.*
import org.junit.Test

class ProjectionConsentRulesTest {
    private val defaultEntry = ProjectionConsentRules.encode(
        ProjectionConsentRules.PACKAGE,
        ProjectionConsentRules.ACTIVITY,
    )

    @Test
    fun confirmsOnlyTheListedDefaultComponent() {
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, setOf(defaultEntry),
                ProjectionConsentRules.PACKAGE, ProjectionConsentRules.ACTIVITY,
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                false, false, setOf(defaultEntry),
                ProjectionConsentRules.PACKAGE, ProjectionConsentRules.ACTIVITY,
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, setOf(defaultEntry), "com.example.other",
                ProjectionConsentRules.ACTIVITY,
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, setOf(defaultEntry), ProjectionConsentRules.PACKAGE,
                "com.example.OtherActivity",
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, emptySet(),
                ProjectionConsentRules.PACKAGE, ProjectionConsentRules.ACTIVITY,
            )
        )
    }

    @Test
    fun wildcardEntryOnlyConfirmsConsentLookingActivities() {
        val wildcard = setOf(ProjectionConsentRules.encode("com.example.cast", null))
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, wildcard, "com.example.cast",
                "com.example.cast.MediaProjectionPermissionActivity",
            )
        )
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, wildcard, "com.example.cast",
                "com.example.cast.ScreenCastConsentActivity",
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, wildcard, "com.example.cast", "com.example.cast.MainActivity",
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, wildcard, "com.example.other",
                "com.example.other.ScreenCastConsentActivity",
            )
        )
    }

    @Test
    fun explicitEntryMatchesAnExactActivityWithoutKeywords() {
        val explicit = setOf(
            ProjectionConsentRules.encode("com.example.cast", "com.example.cast.CustomPrompt"),
        )
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, explicit, "com.example.cast", "com.example.cast.CustomPrompt",
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, explicit, "com.example.cast", "com.example.cast.OtherPrompt",
            )
        )
    }

    @Test
    fun allowAllOnlyConfirmsConsentLookingActivities() {
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, true, emptySet(), "com.example.any",
                "com.example.any.MediaProjectionPermissionActivity",
            )
        )
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, true, emptySet(), "com.android.systemui",
                "com.android.systemui.mediaprojection.permission.MediaProjectionPermissionActivity",
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, true, emptySet(), "com.example.any", "com.example.any.MainActivity",
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                false, true, emptySet(), "com.example.any",
                "com.example.any.MediaProjectionPermissionActivity",
            )
        )
    }

    @Test
    fun malformedEntriesAreIgnored() {
        val entries = setOf(
            "",
            "not a package|",
            "com.example|not a class",
            ProjectionConsentRules.encode("com.example", "com.example.ValidPrompt"),
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, entries, "not a package", "not a package.ConsentActivity",
            )
        )
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, false, entries, "com.example", "com.example.ValidPrompt",
            )
        )
    }

    @Test
    fun entryRoundTripAndDefaultEntry() {
        val entry = ProjectionConsentRules.parse(
            ProjectionConsentRules.encode("com.example.app", "com.example.app.ConsentActivity"),
        )!!
        assertEquals("com.example.app", entry.packageName)
        assertEquals("com.example.app.ConsentActivity", entry.activityName)
        assertNull(
            ProjectionConsentRules.parse(ProjectionConsentRules.encode("com.example.app", null))!!
                .activityName,
        )
        assertTrue(ProjectionConsentRules.DEFAULT_WHITELIST.contains(defaultEntry))
        val default = ProjectionConsentRules.parse(defaultEntry)!!
        assertTrue(ProjectionConsentRules.isDefault(default))
        assertFalse(ProjectionConsentRules.isDefault(entry))
    }

    @Test
    fun consentNameHeuristicStaysConservative() {
        assertTrue(
            ProjectionConsentRules.isConsentActivity(
                "com.microsoft.deviceExperiences.permission.MediaProjectionPermissionActivity",
            )
        )
        assertTrue(ProjectionConsentRules.isConsentActivity("com.example.ScreenRecordRequestActivity"))
        assertFalse(ProjectionConsentRules.isConsentActivity("com.example.MainActivity"))
        assertFalse(ProjectionConsentRules.isConsentActivity("com.example.ScreenActivity"))
    }

    @Test
    fun matchesTheHandlersByShape() {
        assertTrue(ProjectionConsentRules.isPositiveHandler("onPositiveButtonClick", 0))
        assertFalse(ProjectionConsentRules.isPositiveHandler("onPositiveButtonClick", 1))
        assertFalse(ProjectionConsentRules.isPositiveHandler("onNegativeButtonClick", 0))
        assertTrue(
            ProjectionConsentRules.isGrantMethod(
                "onPermissionResult", 1, Boolean::class.javaPrimitiveType,
            )
        )
        assertFalse(ProjectionConsentRules.isGrantMethod("onPermissionResult", 1, String::class.java))
    }
}
