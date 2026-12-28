package io.github.pyaston.snoteplus.patches

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch

@Suppress("unused")
val diagnosticBaselinePatch = bytecodePatch(
    name = "D00 - Diagnostic baseline (no-op)",
    description = "Control experiment: no intentional bytecode changes, extensions or authentication modifications. Repackaging and signing may still change the APK.",
    default = false,
) {
    compatibleWith(Compatibility(
        name = "Samsung Notes",
        packageName = "com.samsung.android.app.notes",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xF5A623,
        targets = listOf(AppTarget(version = "4.4.46.22")),
    ))
    execute {
        // Intentionally empty.
    }
}
