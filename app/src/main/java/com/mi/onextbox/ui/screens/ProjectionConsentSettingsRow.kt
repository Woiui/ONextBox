package com.mi.onextbox.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mi.onextbox.R
import com.mi.onextbox.lsp.LspFrameworkService
import com.mi.onextbox.lsp.ProjectionConsentRules
import com.mi.onextbox.lsp.ProjectionConsentSettings
import com.mi.onextbox.ui.common.CouiConfirmDialog
import com.mi.onextbox.ui.settings.SettingsCardRow
import com.mi.onextbox.ui.settings.SettingsDivider
import com.mi.onextbox.ui.settings.SettingsToggleRow
import com.mi.onextbox.ui.settings.SettingsWindowDropdownPreference
import io.github.suqi8.coui.kmp.basic.DropdownEntry
import io.github.suqi8.coui.kmp.basic.DropdownItem
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

@Composable
internal fun ProjectionConsentSettingsRow() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(ProjectionConsentSettings.enabled(context)) }
    var allowAll by remember { mutableStateOf(ProjectionConsentSettings.allowAll(context)) }
    var entries by remember { mutableStateOf(ProjectionConsentSettings.entries(context)) }
    var saving by remember { mutableStateOf(false) }
    var showManager by remember { mutableStateOf(false) }
    var showAllowAllConfirm by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        enabled = ProjectionConsentSettings.enabled(context)
        allowAll = ProjectionConsentSettings.allowAll(context)
        entries = ProjectionConsentSettings.entries(context)
    }

    DisposableEffect(context, owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    fun persist(write: () -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { write() }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(context, R.string.feature_projection_consent_save_failed, Toast.LENGTH_LONG).show()
            } finally {
                refresh()
                saving = false
            }
        }
    }

    SettingsToggleRow(
        title = stringResource(R.string.feature_projection_consent_title),
        summary = stringResource(
            if (allowAll) R.string.feature_projection_consent_summary_all
            else R.string.feature_projection_consent_summary,
        ),
        checked = enabled,
        interactionEnabled = !saving,
        onCheckedChange = { checked ->
            if (!saving) {
                enabled = checked
                persist { ProjectionConsentSettings.set(context, checked) }
            }
        },
    )
    if (enabled) {
        SettingsDivider()
        SettingsCardRow(
            title = stringResource(R.string.feature_projection_consent_manage_row),
            summary = when {
                allowAll -> stringResource(R.string.feature_projection_consent_manage_row_all)
                entries.isEmpty() -> stringResource(R.string.feature_projection_consent_empty_title)
                else -> stringResource(R.string.feature_projection_consent_manage_row_count, entries.size)
            },
            enabled = !saving,
            showArrow = true,
            onClick = { if (!saving) showManager = true },
        )
    }

    ProjectionConsentManagerDialog(
        show = showManager,
        allowAll = allowAll,
        entries = entries,
        saving = saving,
        onDismiss = { showManager = false },
        onAllowAllChange = { checked ->
            if (checked) showAllowAllConfirm = true
            else persist { ProjectionConsentSettings.setAllowAll(context, false) }
        },
        onAdd = { packageName ->
            persist {
                check(ProjectionConsentSettings.addEntry(context, packageName)) {
                    "Projection consent whitelist is full or duplicated"
                }
            }
            LspFrameworkService.requestScopes(setOf(packageName))
        },
        onRemove = { raw -> persist { ProjectionConsentSettings.removeEntry(context, raw) } },
    )

    CouiConfirmDialog(
        show = showAllowAllConfirm,
        title = stringResource(R.string.feature_projection_consent_allow_all_confirm_title),
        summary = stringResource(R.string.feature_projection_consent_allow_all_confirm_summary),
        negativeText = stringResource(android.R.string.cancel),
        positiveText = stringResource(R.string.feature_projection_consent_allow_all_title),
        onDismissRequest = { showAllowAllConfirm = false },
        onPositive = {
            showAllowAllConfirm = false
            persist { ProjectionConsentSettings.setAllowAll(context, true) }
        },
    )

    val removal = pendingRemoval
    CouiConfirmDialog(
        show = removal != null,
        title = stringResource(R.string.feature_projection_consent_remove_title),
        summary = stringResource(R.string.feature_projection_consent_remove_summary),
        negativeText = stringResource(android.R.string.cancel),
        positiveText = stringResource(R.string.feature_projection_consent_remove),
        onDismissRequest = { pendingRemoval = null },
        onPositive = {
            if (removal != null) {
                pendingRemoval = null
                persist { ProjectionConsentSettings.removeEntry(context, removal) }
            }
        },
    )
}

@Composable
private fun ProjectionConsentManagerDialog(
    show: Boolean,
    allowAll: Boolean,
    entries: Set<String>,
    saving: Boolean,
    onDismiss: () -> Unit,
    onAllowAllChange: (Boolean) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    var apps by remember { mutableStateOf<List<ManageableApp>>(emptyList()) }
    LaunchedEffect(show) {
        if (show) {
            apps = withContext(Dispatchers.IO) {
                runCatching { ManageableAppCatalog.load(context, locale) }.getOrDefault(emptyList())
            }
        }
    }

    val entryViews = remember(entries) {
        entries.mapNotNull { raw -> ProjectionConsentRules.parse(raw)?.let { raw to it } }
            .sortedWith(
                compareBy<Pair<String, ProjectionConsentRules.Entry>>(
                    { it.second.packageName },
                    { it.second.activityName.orEmpty() },
                ),
            )
    }
    val labels = remember(entryViews, context) {
        entryViews.associate { (_, entry) ->
            entry.packageName to runCatching {
                val info = context.packageManager.getApplicationInfo(entry.packageName, 0)
                context.packageManager.getApplicationLabel(info).toString()
            }.getOrDefault(entry.packageName)
        }
    }
    val existingPackages = remember(entryViews) { entryViews.map { it.second.packageName }.toSet() }
    val collator = remember(locale) { Collator.getInstance(locale) }
    val available = remember(apps, existingPackages, collator) {
        val duplicates = apps.groupingBy { it.label }.eachCount().filterValues { it > 1 }.keys
        apps.asSequence()
            .filter { it.packageName !in existingPackages && it.packageName != context.packageName }
            .sortedWith { a, b ->
                collator.compare(a.label, b.label).takeIf { it != 0 }
                    ?: a.packageName.compareTo(b.packageName)
            }
            .map { app ->
                app to if (app.label in duplicates) "${app.label} (${app.packageName})" else app.label
            }
            .toList()
    }
    val anyActivity = stringResource(R.string.feature_projection_consent_any_activity)
    val dropdown = DropdownEntry(
        items = available.map { (app, display) ->
            DropdownItem(
                text = display,
                summary = app.packageName,
                onClick = { onAdd(app.packageName) },
            )
        },
    )

    CouiConfirmDialog(
        show = show,
        title = stringResource(R.string.feature_projection_consent_manage_title),
        summary = stringResource(R.string.feature_projection_consent_manage_summary),
        negativeText = stringResource(R.string.feature_projection_consent_close),
        positiveText = stringResource(R.string.feature_projection_consent_done),
        onDismissRequest = onDismiss,
        onNegative = onDismiss,
        onPositive = onDismiss,
        content = {
            Column {
                SettingsToggleRow(
                    title = stringResource(R.string.feature_projection_consent_allow_all_title),
                    summary = stringResource(R.string.feature_projection_consent_allow_all_summary),
                    checked = allowAll,
                    interactionEnabled = !saving,
                    onCheckedChange = onAllowAllChange,
                )
                SettingsDivider()
                if (allowAll) {
                    SettingsCardRow(
                        title = stringResource(R.string.feature_projection_consent_manage_row_all),
                        summary = stringResource(R.string.feature_projection_consent_allow_all_warning),
                    )
                } else {
                    if (entryViews.isEmpty()) {
                        SettingsCardRow(
                            title = stringResource(R.string.feature_projection_consent_empty_title),
                            summary = stringResource(R.string.feature_projection_consent_empty_summary),
                        )
                    } else {
                        entryViews.forEachIndexed { index, (raw, entry) ->
                            if (index > 0) SettingsDivider()
                            val isDefault = ProjectionConsentRules.isDefault(entry)
                            SettingsCardRow(
                                title = labels[entry.packageName] ?: entry.packageName,
                                summary = "${entry.packageName}\n${entry.activityName ?: anyActivity}",
                                trailing = stringResource(
                                    if (isDefault) R.string.feature_projection_consent_default
                                    else R.string.feature_projection_consent_remove,
                                ),
                                enabled = !saving,
                                onClick = if (isDefault) null else ({ onRemove(raw) }),
                            )
                        }
                    }
                    if (available.isNotEmpty()) {
                        SettingsDivider()
                        SettingsWindowDropdownPreference(
                            entry = dropdown,
                            title = stringResource(R.string.feature_projection_consent_add_app),
                            summary = stringResource(R.string.feature_projection_consent_add_app_summary),
                            showValue = false,
                            maxHeight = 360.dp,
                            interactionEnabled = !saving,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.feature_projection_consent_scope_hint),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
                    style = COUITheme.textStyles.body2,
                    color = COUITheme.colorScheme.onSurfaceSecondary,
                )
            }
        },
    )
}
