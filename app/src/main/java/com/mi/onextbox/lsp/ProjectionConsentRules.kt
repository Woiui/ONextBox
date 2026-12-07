package com.mi.onextbox.lsp

/**
 * Opt-in auto confirmation rules for screen-cast consent pages.
 *
 * A whitelist entry is encoded as `package|activity`. An empty activity means "any consent page
 * in this package"; the activity name heuristic below keeps wildcard entries from clicking
 * unrelated screens. Explicit activity entries are trusted as written.
 */
internal object ProjectionConsentRules {
    const val PACKAGE = "com.microsoft.deviceintegrationservice"
    const val ACTIVITY = "com.microsoft.deviceExperiences.permission.MediaProjectionPermissionActivity"

    const val ALLOW_ALL_KEY = "projection_consent_allow_all"
    const val WHITELIST_KEY = "projection_consent_whitelist"
    const val MAX_ENTRIES = 64

    data class Entry(val packageName: String, val activityName: String?) {
        val raw: String get() = encode(packageName, activityName)
    }

    val DEFAULT_WHITELIST: Set<String> = setOf(encode(PACKAGE, ACTIVITY))

    private val packagePattern =
        Regex("^[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+$")
    private val classPattern =
        Regex("^[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+$")

    fun encode(packageName: String, activityName: String?): String =
        "$packageName|${activityName.orEmpty()}"

    fun parse(raw: String): Entry? {
        if (raw.isBlank()) return null
        val separator = raw.indexOf('|')
        val packageName = (if (separator >= 0) raw.substring(0, separator) else raw).trim()
        val activityName = if (separator >= 0) {
            raw.substring(separator + 1).trim().takeIf { it.isNotEmpty() }
        } else null
        if (!packagePattern.matches(packageName)) return null
        if (activityName != null && !classPattern.matches(activityName)) return null
        return Entry(packageName, activityName)
    }

    fun matchesPackage(raw: String, packageName: String): Boolean =
        parse(raw)?.packageName == packageName

    fun isDefault(entry: Entry): Boolean =
        entry.packageName == PACKAGE && entry.activityName == ACTIVITY

    fun shouldAutoGrant(
        enabled: Boolean,
        allowAll: Boolean,
        whitelist: Set<String>,
        packageName: String?,
        className: String?,
    ): Boolean {
        if (!enabled || packageName.isNullOrBlank() || className.isNullOrBlank()) return false
        if (allowAll) return isConsentActivity(className)
        return whitelist.asSequence().mapNotNull { parse(it) }.any { entry ->
            entry.packageName == packageName &&
                if (entry.activityName != null) entry.activityName == className
                else isConsentActivity(className)
        }
    }

    /**
     * Conservative name filter for wildcard/all-app modes. A page must look like a
     * screen-cast permission screen before any button is clicked.
     */
    fun isConsentActivity(className: String): Boolean {
        val name = className.lowercase()
        val source = listOf(
            "mediaprojection", "screenprojection", "screencast", "screenrecord",
            "screen_capture", "screencapture", "projection", "cast", "screen",
        ).any(name::contains)
        val consent = listOf(
            "permission", "consent", "request", "dialog", "authorize", "allow",
        ).any(name::contains)
        return source && consent
    }

    /** The dialog owner exposes the confirm action as a public no-argument method. */
    fun isPositiveHandler(name: String, parameterCount: Int): Boolean =
        parameterCount == 0 && name.endsWith("onPositiveButtonClick")

    /** Fallback only: the manager behind the dialog accepts the grant result directly. */
    fun isGrantMethod(name: String, parameterCount: Int, parameterType: Class<*>?): Boolean =
        parameterCount == 1 && name == "onPermissionResult" && parameterType == Boolean::class.javaPrimitiveType
}
