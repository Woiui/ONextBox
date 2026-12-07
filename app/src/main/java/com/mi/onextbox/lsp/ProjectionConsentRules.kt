package com.mi.onextbox.lsp

/** Only the listed consent component is auto-confirmed; every other app keeps its own confirmation flow. */
internal object ProjectionConsentRules {
    const val PACKAGE = "com.microsoft.deviceintegrationservice"
    const val ACTIVITY = "com.microsoft.deviceExperiences.permission.MediaProjectionPermissionActivity"

    fun shouldAutoGrant(enabled: Boolean, packageName: String?, className: String?): Boolean =
        enabled && packageName == PACKAGE && className == ACTIVITY

    /** The dialog owner exposes the confirm action as a public no-argument method. */
    fun isPositiveHandler(name: String, parameterCount: Int): Boolean =
        parameterCount == 0 && name.endsWith("onPositiveButtonClick")

    /** Fallback only: the manager behind the dialog accepts the grant result directly. */
    fun isGrantMethod(name: String, parameterCount: Int, parameterType: Class<*>?): Boolean =
        parameterCount == 1 && name == "onPermissionResult" && parameterType == Boolean::class.javaPrimitiveType
}
