package com.mi.onextbox.lsp

import android.content.Context
import com.mi.onextbox.lsp.compat.HookConfigSnapshot

internal object ProjectionConsentSettings {
    const val KEY = "allow_projection_consent_auto_grant"

    fun enabled(context: Context): Boolean =
        LspPreferenceStore.prefs(context).getBoolean(KEY, false)

    fun allowAll(context: Context): Boolean =
        LspPreferenceStore.prefs(context).getBoolean(ProjectionConsentRules.ALLOW_ALL_KEY, false)

    fun entries(context: Context): Set<String> =
        LspPreferenceStore.prefs(context)
            .getStringSet(ProjectionConsentRules.WHITELIST_KEY, ProjectionConsentRules.DEFAULT_WHITELIST)
            ?.toSet()
            ?: ProjectionConsentRules.DEFAULT_WHITELIST

    fun set(context: Context, enabled: Boolean) {
        check(LspPreferenceStore.prefs(context).edit().putBoolean(KEY, enabled).commit())
        LspConfig.syncReadableState(context)
    }

    fun setAllowAll(context: Context, enabled: Boolean) {
        check(
            LspPreferenceStore.prefs(context).edit()
                .putBoolean(ProjectionConsentRules.ALLOW_ALL_KEY, enabled)
                .commit(),
        )
        LspConfig.syncReadableState(context)
    }

    fun setEntries(context: Context, entries: Set<String>) {
        check(
            LspPreferenceStore.prefs(context).edit()
                .putStringSet(ProjectionConsentRules.WHITELIST_KEY, entries.toSet())
                .commit(),
        )
        LspConfig.syncReadableState(context)
    }

    /** Adds a package with no activity filter. Returns false for duplicates, invalid input or a full list. */
    fun addEntry(context: Context, packageName: String, activityName: String? = null): Boolean {
        val entry = ProjectionConsentRules.parse(
            ProjectionConsentRules.encode(packageName, activityName),
        ) ?: return false
        val current = entries(context).mapNotNull { raw ->
            ProjectionConsentRules.parse(raw)?.raw
        }.toMutableSet()
        if (entry.raw in current || current.size >= ProjectionConsentRules.MAX_ENTRIES) return false
        current += entry.raw
        setEntries(context, current)
        return true
    }

    fun removeEntry(context: Context, raw: String) {
        val current = entries(context).mapNotNull { value ->
            ProjectionConsentRules.parse(value)?.raw
        }.toMutableSet()
        if (!current.remove(raw)) return
        setEntries(context, current)
    }

    fun reset(context: Context) {
        check(
            LspPreferenceStore.prefs(context).edit()
                .putBoolean(KEY, false)
                .putBoolean(ProjectionConsentRules.ALLOW_ALL_KEY, false)
                .remove(ProjectionConsentRules.WHITELIST_KEY)
                .commit(),
        )
        LspConfig.syncReadableState(context)
    }

    fun enabledXposed(): Boolean = HookConfigSnapshot.boolean(KEY, false) == true

    fun allowAllXposed(): Boolean =
        HookConfigSnapshot.boolean(ProjectionConsentRules.ALLOW_ALL_KEY, false) == true

    fun entriesXposed(): Set<String> =
        HookConfigSnapshot.stringSet(
            ProjectionConsentRules.WHITELIST_KEY,
            ProjectionConsentRules.DEFAULT_WHITELIST,
        )?.toSet() ?: ProjectionConsentRules.DEFAULT_WHITELIST
}
