package com.mi.onextbox.lsp

import org.junit.Assert.*
import org.junit.Test

class ProjectionConsentRulesTest {
    @Test fun confirmsOnlyTheListedComponent() {
        assertTrue(
            ProjectionConsentRules.shouldAutoGrant(
                true, ProjectionConsentRules.PACKAGE, ProjectionConsentRules.ACTIVITY,
            )
        )
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                false, ProjectionConsentRules.PACKAGE, ProjectionConsentRules.ACTIVITY,
            )
        )
    }
    @Test fun leavesEveryOtherComponentAlone() {
        assertFalse(ProjectionConsentRules.shouldAutoGrant(true, "com.example.other", ProjectionConsentRules.ACTIVITY))
        assertFalse(
            ProjectionConsentRules.shouldAutoGrant(
                true, ProjectionConsentRules.PACKAGE, "com.example.OtherActivity",
            )
        )
        assertFalse(ProjectionConsentRules.shouldAutoGrant(true, null, null))
    }
    @Test fun matchesTheHandlersByShape() {
        assertTrue(ProjectionConsentRules.isPositiveHandler("onPositiveButtonClick", 0))
        assertFalse(ProjectionConsentRules.isPositiveHandler("onPositiveButtonClick", 1))
        assertFalse(ProjectionConsentRules.isPositiveHandler("onNegativeButtonClick", 0))
        assertTrue(ProjectionConsentRules.isGrantMethod("onPermissionResult", 1, Boolean::class.javaPrimitiveType))
        assertFalse(ProjectionConsentRules.isGrantMethod("onPermissionResult", 1, String::class.java))
    }
}
