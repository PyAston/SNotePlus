package io.github.pyaston.snoteplus.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch

private object CoverPreviewInit : Fingerprint(
    definingClass = "Lcom/samsung/android/support/senl/nt/composer/main/base/view/menu/notestyle/cover/view/CoverPreviewLayout;",
    name = "initCoverPreview",
    returnType = "V",
    parameters = listOf(),
)

@Suppress("unused")
val coverExportPatch = bytecodePatch(
    name = "C01 - Export saved cover (experimental)",
    description = "Long-press the cover picture in the note style editor to export the saved cover as PNG.",
    default = false,
) {
    compatibleWith(Compatibility(
        name = "Samsung Notes",
        packageName = "com.samsung.android.app.notes",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xF5A623,
        targets = listOf(AppTarget(version = "4.4.46.22")),
    ))
    extendWith("extensions/snoteplus.mpe")
    execute {
        CoverPreviewInit.method.addInstructions(
            0,
            "invoke-static/range {p0 .. p0}, Lio/github/pyaston/snoteplus/extension/CoverExport;->install(Landroid/view/View;)V",
        )
    }
}
