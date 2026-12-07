package com.mi.onextbox.lsp

import android.app.Activity
import android.os.Bundle
import com.mi.onextbox.lsp.compat.ModernHookRegistry
import com.mi.onextbox.lsp.compat.ModernReflect as Reflect
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Opt-in auto confirmation for the screen-cast consent dialog that the companion app draws itself.
 * Only [ProjectionConsentRules.ACTIVITY] is touched, and only inside the package that owns it.
 *
 * The confirmation path mirrors the dialog's own positive button, so no permission is granted that
 * the user could not have granted by tapping it.
 */
internal object ProjectionConsentHooker {
    private const val TAG = "ONextBox-ProjectionConsent"

    fun hook(loader: ClassLoader) {
        runCatching {
            val activity = Reflect.findClass(ProjectionConsentRules.ACTIVITY, loader)
            val onCreate = activity.getDeclaredMethod("onCreate", Bundle::class.java)
            ModernHookRegistry.installFast("projection-consent:on-create", onCreate, XposedInterface.Hooker { chain ->
                val result = chain.proceed()
                runCatching {
                    if (!ProjectionConsentSettings.enabledXposed()) return@runCatching
                    val target = chain.thisObject as? Activity ?: return@runCatching
                    val component = target.componentName
                    if (!ProjectionConsentRules.shouldAutoGrant(
                            true, component.packageName, component.className,
                        )
                    ) return@runCatching
                    confirm(target)
                }.onFailure { HookLog.w(TAG, "Keeping the stock confirmation flow", it) }
                result
            })
            HookLog.i(TAG, "Projection consent hook ready; opt-in and single-component whitelist")
        }.onFailure { HookLog.w(TAG, "Projection consent hook unavailable; stock flow retained", it) }
    }

    /** Mirrors the positive button; the dialog owner finishes itself, so no activity recreation is needed. */
    private fun confirm(target: Activity) {
        positiveHandler(target)?.let { handler ->
            handler.invoke(target)
            HookLog.i(TAG, "Confirmed the projection consent dialog automatically")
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
                it.returnType == Void.TYPE && ProjectionConsentRules.isPositiveHandler(it.name, it.parameterCount)
            }
            if (handler != null) return handler.apply { isAccessible = true }
        }
        return null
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
