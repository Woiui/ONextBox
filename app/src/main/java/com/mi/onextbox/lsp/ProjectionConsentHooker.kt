package com.mi.onextbox.lsp

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.os.Bundle
import android.view.View
import com.mi.onextbox.lsp.compat.ModernHookRegistry
import com.mi.onextbox.lsp.compat.ModernReflect as Reflect
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Opt-in auto confirmation for screen-cast consent pages.
 *
 * The hook is installed once per scoped process on [Activity.onCreate], then every callback
 * re-reads the current configuration. Toggles therefore take effect without restarting the
 * module; newly scoped apps still need their process restarted so LSPosed can load the module.
 *
 * The confirmation path mirrors the dialog's own positive button, so no permission is granted
 * that the user could not have granted by tapping it.
 */
internal object ProjectionConsentHooker {
    private const val TAG = "ONextBox-ProjectionConsent"
    private const val HOOK_KEY = "projection-consent:activity-on-create"

    fun hook(loader: ClassLoader) {
        runCatching {
            val activity = Reflect.findClass("android.app.Activity", loader)
            val onCreate = activity.getDeclaredMethod("onCreate", Bundle::class.java)
            ModernHookRegistry.installFast(HOOK_KEY, onCreate, XposedInterface.Hooker { chain ->
                val result = chain.proceed()
                runCatching {
                    if (!ProjectionConsentSettings.enabledXposed()) return@runCatching
                    val target = chain.thisObject as? Activity ?: return@runCatching
                    val component = target.componentName ?: return@runCatching
                    if (!ProjectionConsentRules.shouldAutoGrant(
                            true,
                            ProjectionConsentSettings.allowAllXposed(),
                            ProjectionConsentSettings.entriesXposed(),
                            component.packageName,
                            component.className,
                        )
                    ) return@runCatching
                    confirm(target)
                }.onFailure { HookLog.w(TAG, "Keeping the stock confirmation flow", it) }
                result
            })
            HookLog.i(TAG, "Projection consent hook ready; whitelist and allow-all modes")
        }.onFailure {
            HookLog.w(TAG, "Projection consent hook unavailable; stock flow retained", it)
        }
    }

    /** Mirrors the positive button; the dialog owner finishes itself, so no recreation is needed. */
    private fun confirm(target: Activity) {
        positiveHandler(target)?.let { handler ->
            handler.invoke(target)
            HookLog.i(TAG, "Confirmed the projection consent through its positive handler")
            return
        }
        if (alertDialogPositive(target)) {
            HookLog.i(TAG, "Confirmed the projection consent through its dialog button")
            return
        }
        val manager = managerGrant(target)
        checkNotNull(manager) { "No consent handler in ${target.javaClass.name}" }
        manager.second.invoke(manager.first, true)
        target.finish()
        HookLog.i(TAG, "Confirmed the projection consent through the manager fallback")
    }

    /** The runtime activity may be a derived or rewritten class, so walk the hierarchy. */
    private fun positiveHandler(target: Activity): Method? {
        for (type in hierarchy(target.javaClass)) {
            val handler = type.declaredMethods.firstOrNull {
                it.returnType == Void.TYPE &&
                    ProjectionConsentRules.isPositiveHandler(it.name, it.parameterCount)
            }
            if (handler != null) return handler.apply { isAccessible = true }
        }
        return null
    }

    /** Some consent pages keep an AlertDialog and have no named handler. */
    private fun alertDialogPositive(target: Activity): Boolean {
        for (type in hierarchy(target.javaClass)) {
            for (field in type.declaredFields) {
                if (Modifier.isStatic(field.modifiers)) continue
                val value = fieldValue(field, target) ?: continue
                val dialog = value as? Dialog ?: continue
                val direct = (value as? AlertDialog)
                    ?.let { runCatching { it.getButton(AlertDialog.BUTTON_POSITIVE) }.getOrNull() }
                val button = direct
                    ?: runCatching { dialog.findViewById<View>(android.R.id.button1) }.getOrNull()
                if (button != null && button.isEnabled && button.performClick()) {
                    return true
                }
            }
        }
        return false
    }

    private fun managerGrant(target: Activity): Pair<Any?, Method>? {
        for (type in hierarchy(target.javaClass)) {
            for (field in type.declaredFields) {
                if (field.type.isPrimitive) continue
                val grant = grantMethod(field) ?: continue
                return fieldValue(field, target) to grant
            }
        }
        return null
    }

    private fun grantMethod(field: Field): Method? = runCatching {
        field.type.declaredMethods.firstOrNull {
            ProjectionConsentRules.isGrantMethod(it.name, it.parameterCount, it.parameterTypes.firstOrNull())
        }
    }.getOrNull()?.apply { isAccessible = true }

    private fun fieldValue(field: Field, target: Any): Any? = runCatching {
        field.isAccessible = true
        field.get(target)
    }.getOrNull()

    private fun hierarchy(type: Class<*>): Sequence<Class<*>> =
        generateSequence(type) { it.superclass }.takeWhile { it != Any::class.java }
}
