package io.github.pyaston.snoteplus.patches

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch

private object OutlinePageMenu : Fingerprint(
    definingClass = "Lcom/samsung/android/support/senl/nt/composer/main/base/view/menu/list/pages/BaseModeTopLayout;",
    name = "showMorePopupMenu",
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
)

@Suppress("unused")
val outlinePatch = bytecodePatch(
    name = "O01 - Custom note outline (experimental)",
    description = "Add local named page anchors to the page list More menu. Does not modify note contents.",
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
        // Exact 4.4.46.22 method: after popup listeners are installed, before p0 is reused.
        OutlinePageMenu.method.addInstructions(
            83,
            "invoke-static/range {p0 .. p0}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->addMenuItem(Ljava/lang/Object;)V",
        )
    }
}
