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

private object OutlineThumbnailMenu : Fingerprint(
    definingClass = "Lcom/samsung/android/support/senl/nt/composer/main/base/presenter/menu/list/pages/MoreMenuListPopup;",
    name = "show",
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Ljava/lang/String;", "I", "Ljava/util/List;", "Lcom/samsung/android/support/senl/nt/composer/main/base/presenter/menu/list/pages/PageListContract\$IView;"),
)

private object OutlineThumbnailClick : Fingerprint(
    definingClass = "Lcom/samsung/android/support/senl/nt/composer/main/base/presenter/menu/list/pages/MoreMenuListPopup\$4;",
    name = "onItemClick",
    returnType = "V",
    parameters = listOf("Landroid/widget/AdapterView;", "Landroid/view/View;", "I", "J"),
)

private const val COMPOSER = "Lcom/samsung/android/support/senl/nt/composer/main/base/presenter/composer/ComposerViewPresenter;"
private object OutlineComposerInit : Fingerprint(definingClass = COMPOSER, name = "initView", returnType = "V", parameters = emptyList())
private object OutlineComposerResume : Fingerprint(definingClass = COMPOSER, name = "onResume", returnType = "V", parameters = emptyList())
private object OutlineComposerRelease : Fingerprint(definingClass = COMPOSER, name = "releaseView", returnType = "V", parameters = listOf("Z", "Z"))

private const val COMPOSER_FRAGMENT = "Lcom/samsung/android/support/senl/nt/composer/main/base/view/BaseComposerFragment;"
private object OutlineNativeMenuCreate : Fingerprint(
    definingClass = COMPOSER_FRAGMENT, name = "onCreateFragmentOptionMenu", returnType = "V",
    parameters = listOf("Landroid/view/Menu;", "Lcom/samsung/android/support/senl/nt/base/winset/view/toolbar/IMenuInflater;"),
)
private object OutlineNativeMenuPrepare : Fingerprint(
    definingClass = COMPOSER_FRAGMENT, name = "onPrepareFragmentOptionMenu", returnType = "V",
    parameters = listOf("Landroid/view/Menu;"),
)

private object OutlineNativeMenuItemSelected : Fingerprint(
    definingClass = COMPOSER_FRAGMENT, name = "onFragmentOptionsItemSelected", returnType = "Z",
    parameters = listOf("Landroid/view/MenuItem;"),
)

private object OutlinePageChanged : Fingerprint(
    definingClass = "Lcom/samsung/android/support/senl/nt/composer/main/base/presenter/composer/AbsComposerViewPresenter;",
    name = "onPageIndexChanged", returnType = "V", parameters = listOf("I"),
)

private object OutlineFileResult : Fingerprint(
    definingClass = COMPOSER_FRAGMENT, name = "onActivityResult", returnType = "V",
    parameters = listOf("I", "I", "Landroid/content/Intent;"),
)

@Suppress("unused")
val outlinePatch = bytecodePatch(
    name = "O01 - Custom note outline (experimental)",
    description = "O07: portable JSON backup and restore, Markdown export, page-aware import preview and undo, plus the O04 floating outline features.",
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
        // BaseComposerFragment.onActivityResult has three local registers in 4.4.46.22.
        // Consume only our SAF request codes, before the ordinary composer result pipeline.
        OutlineFileResult.method.addInstructions(0, """
            invoke-static/range {p0 .. p3}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->onOutlineFileResult(Ljava/lang/Object;IILandroid/content/Intent;)Z
            move-result v0
            if-eqz v0, :outline_file_original
            return-void
            :outline_file_original
            nop
            """)
        val menu = "invoke-static/range {p0 .. p1}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->onNativeMenu(Ljava/lang/Object;Landroid/view/Menu;)V"
        val o18Probe = "invoke-static/range {p0 .. p1}, Lio/github/pyaston/snoteplus/extension/HandwritingLinkProbe;->onNativeMenu(Ljava/lang/Object;Landroid/view/Menu;)V"
        OutlineNativeMenuCreate.method.addInstructions(0, menu + "\n" + o18Probe)
        OutlineNativeMenuPrepare.method.addInstructions(0, menu + "\n" + o18Probe)
        // Verified in 4.4.46.22 classes11.dex: onFragmentOptionsItemSelected(MenuItem)Z.
        // It has three local registers and delegates to mOptionMenu.onOptionsItemSelected.
        // Consume only the O18 item before the original dispatch.
        OutlineNativeMenuItemSelected.method.addInstructions(0, """
            invoke-static/range {p0 .. p1}, Lio/github/pyaston/snoteplus/extension/HandwritingLinkProbe;->onNativeMenuItem(Ljava/lang/Object;Landroid/view/MenuItem;)Z
            move-result v0
            if-eqz v0, :o18_native_original
            const/4 v0, 0x1
            return v0
            :o18_native_original
            nop
            """)
        OutlinePageChanged.method.addInstructions(0,
            "invoke-static/range {p0 .. p1}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->onPageChanged(Ljava/lang/Object;I)V")
        val ready = "invoke-static/range {p0 .. p0}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->onComposerReady(Ljava/lang/Object;)V"
        OutlineComposerInit.method.addInstructions(0, ready)
        OutlineComposerResume.method.addInstructions(0, ready)
        OutlineComposerRelease.method.addInstructions(0,
            "invoke-static/range {p0 .. p0}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->onComposerReleased(Ljava/lang/Object;)V")
        // MoreMenuListPopup.show: map initialized, before allocating the labels array.
        OutlineThumbnailMenu.method.addInstructions(
            13,
            """
            invoke-static {p0, p4}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->appendThumbnailMenu(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
            move-result-object p4
            """,
        )
        // The original listener uses p4 as a scratch register from its first instruction;
        // its incoming long ID is unused. Preserve p0-p3 for normal menu dispatch.
        OutlineThumbnailClick.method.addInstructions(
            0,
            """
            invoke-static/range {p0 .. p3}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->onThumbnailMenuClick(Ljava/lang/Object;Landroid/widget/AdapterView;Landroid/view/View;I)Z
            move-result p4
            if-eqz p4, :original
            return-void
            :original
            nop
            """,
        )
        // Exact 4.4.46.22 method: after popup listeners are installed, before p0 is reused.
        OutlinePageMenu.method.addInstructions(
            83,
            "invoke-static/range {p0 .. p0}, Lio/github/pyaston/snoteplus/extension/NoteOutline;->addMenuItem(Ljava/lang/Object;)V",
        )
    }
}

