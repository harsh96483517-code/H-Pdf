// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.RectF
import android.util.Patterns
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import com.github.barteksc.pdfviewer.PDFView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.AnnotationTestHooks
import com.gitlab.mudlej.MjPdfReader.core.io.browserLinkIntent
import com.gitlab.mudlej.MjPdfReader.core.io.convertDateString
import com.gitlab.mudlej.MjPdfReader.core.io.linkIntent
import com.gitlab.mudlej.MjPdfReader.core.io.localizeDate
import com.gitlab.mudlej.MjPdfReader.core.io.pdfDateNow
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationEdit
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationAppChoice
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationApps
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationSettings
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationUrlBuilder
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.WebSearch
import com.gitlab.mudlej.MjPdfReader.core.ui.confirmDialog
import com.gitlab.mudlej.MjPdfReader.core.ui.copyToClipboard
import com.gitlab.mudlej.MjPdfReader.core.ui.openDocumentLink
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.ui.reader.share.showShareQuoteDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.util.UUID

class InlineAnnotationActionController(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val clearActiveSearchResultHighlight: () -> Unit,
    private val onAnnotationEdit: (AnnotationEdit) -> Unit,
    private val canEditDocument: () -> Boolean,
    private val isEditBlocked: () -> Boolean,
    private val updateSaveUiPosition: () -> Unit,
    private val isDetectExistingHighlightsEnabled: () -> Boolean,
    private val getHighlightColors: () -> List<Int>,
    private val getUnderlineStyle: () -> Boolean,
    private val setUnderlineStyle: (Boolean) -> Unit,
    private val getHighlightAuthor: () -> String,
    private val getDocumentName: () -> String,
    private val getTranslationSettings: () -> TranslationSettings,
    private val onAlwaysUseTranslationApp: (String) -> Unit,
    private val onDefineWord: (String, () -> Unit) -> Boolean,
    private val onOpenSettings: () -> Unit,
    private val noteController: NoteController,
    private val toggleReaderChrome: () -> Unit,
) {
    private var activeHighlightAnnotation: PDFView.HighlightAnnotation? = null
    private var activeNote: PDFView.PageNote? = null
    private val card = SelectionCard(activity, binding, updateSaveUiPosition)
    private val whitespaceRegex = Regex("\\s+")

    fun configure(onSaveClicked: () -> Unit) {
        binding.textSelectionCopyButton.setOnClickListener {
            val note = activeNote
            if (note != null) {
                copyToClipboard(activity, activity.getString(R.string.note), note.text)
            } else if (copySelectedText()) {
                dismissCard()
            }
        }
        binding.textSelectionSearchWebButton.setOnClickListener {
            val link = linkInSelection()
            val handled = if (link != null) openLink(link) else searchWebForSelectedText()
            if (handled) {
                dismissCard()
            }
        }
        binding.textSelectionShareButton.setOnClickListener { shareSelectedQuote() }
        binding.textSelectionNoteButton.setOnClickListener {
            val note = activeNote
            if (note == null) {
                handleNoteClicked()
            } else {
                openNote(note)
            }
        }
        binding.textSelectionTranslateButton.setOnClickListener {
            if (translateSelectedText()) {
                dismissCard()
            }
        }
        binding.textSelectionReadAloudButton.setOnClickListener {
            toast(activity, R.string.read_aloud_coming, Toast.LENGTH_SHORT)
        }
        binding.textSelectionDiscardButton.setOnClickListener { dismissCard() }
        rebuildHighlightSwatches()
        binding.textSelectionStyleButton.setOnClickListener { toggleStyle() }
        binding.textSelectionDeleteHighlightButton.setOnClickListener {
            val note = activeNote
            if (note != null) {
                confirmDeleteNote(note)
            } else {
                deleteActiveHighlightAnnotation()
            }
        }
        binding.saveAnnotationsFab.setOnClickListener { onSaveClicked() }
    }

    fun rebuildHighlightSwatches() {
        card.rebuildSwatches(getHighlightColors(), ::applyHighlightColor)
    }

    private fun toggleStyle() {
        val annotation = activeHighlightAnnotation
        if (annotation != null) {
            convertActiveAnnotationStyle(annotation, !annotation.underline)
            return
        }
        val underline = !getUnderlineStyle()
        setUnderlineStyle(underline)
        card.render(card.state.copy(underline = underline))
    }

    private fun convertActiveAnnotationStyle(annotation: PDFView.HighlightAnnotation, underline: Boolean) {
        if (!canEditDocument()) {
            return
        }
        if (!binding.pdfView.setHighlightAnnotationStyle(annotation, underline)) {
            AppSnackbar.make(binding.root, R.string.highlight_update_failed, Snackbar.LENGTH_SHORT).show()
            return
        }
        onAnnotationEdit(AnnotationEdit.SetStyle(annotation.pageIndex, annotation.groupKey, underline))
        val converted = PDFView.HighlightAnnotation(
            annotation.pageIndex,
            annotation.annotationIndex,
            annotation.groupKey,
            annotation.viewBounds,
            annotation.pdfBounds,
            annotation.quote,
            annotation.note,
            underline,
        )
        activeHighlightAnnotation = converted
        binding.pdfView.setSelectedHighlightAnnotation(converted)
        card.render(card.state.copy(underline = underline))
    }

    fun handleImmediatePdfTap(event: MotionEvent): Boolean {
        val annotation = binding.pdfView.findHighlightAnnotationAt(event.x, event.y)
        val note = binding.pdfView.findNoteAt(event.x, event.y)?.takeIf { it.editable }
        if (note != null && (annotation == null || note.viewBounds?.contains(event.x, event.y) == true)) {
            return selectNote(note)
        }
        annotation ?: return false
        showHighlightCard(annotation)
        return true
    }

    fun handleNoteTap(event: MotionEvent, editableOnly: Boolean): Boolean {
        val note = binding.pdfView.findNoteAt(event.x, event.y) ?: return false
        if (editableOnly && !note.editable) {
            return false
        }
        return selectNote(note)
    }

    private fun selectNote(note: PDFView.PageNote): Boolean {
        if (activeNote?.sameAnnotation(note) == true) {
            return true
        }
        showNoteCard(note)
        return true
    }

    fun handleEmptyTap() {
        if (activeHighlightAnnotation != null || activeNote != null) {
            hideActions()
        }
        toggleReaderChrome()
    }

    fun startAddNote() {
        noteController.startAddNote(::showNoteCard)
    }

    fun onNoteFrameChanged(note: PDFView.PageNote, rect: RectF): Boolean {
        if (!noteController.move(note, rect)) {
            return false
        }
        if (activeNote?.sameAnnotation(note) == true) {
            activeNote = note.withBounds(rect)
        }
        return true
    }

    fun showNoteCard(note: PDFView.PageNote) {
        clearActiveSearchResultHighlight()
        binding.pdfView.clearTextSelection()
        activeHighlightAnnotation = null
        binding.pdfView.clearSelectedHighlightAnnotation()
        activeNote = note
        binding.pdfView.selectNote(note)
        card.render(noteState(note))
    }

    private fun noteState(note: PDFView.PageNote): SelectionCardState {
        val hasText = note.text.isNotBlank()
        return SelectionCardState(
            visible = true,
            atTop = isNearBottom(note.viewBounds),
            actions = setOfNotNull(
                CardAction.COPY.takeIf { hasText },
                CardAction.NOTE.takeIf { hasText || note.editable },
                CardAction.DELETE.takeIf { note.editable },
                CardAction.SWATCHES.takeIf { note.editable },
            ),
            underline = card.state.underline,
            hasNote = hasText,
            hasLink = false,
            activeColor = note.color,
        )
    }

    private fun noteMeta(note: PDFView.PageNote): String {
        val date = convertDateString(note.date)?.let { localizeDate(it, activity.resources.configuration) }
        return listOfNotNull(note.author.trim().ifBlank { null }, date).joinToString(" · ")
    }

    private fun openNote(note: PDFView.PageNote) {
        val blocked = note.editable && isEditBlocked()
        showNoteDialog(
            activity,
            NoteDialogRequest(
                titleRes = R.string.note,
                text = note.text,
                details = noteMeta(note),
                onSave = if (note.editable && !blocked) { text -> saveNoteText(note, text) } else null,
                onEdit = if (blocked) { { if (canEditDocument()) openNote(note) } } else null,
                onDelete = if (note.editable) { { confirmDeleteNote(note) } } else null,
            ),
        )
    }

    private fun saveNoteText(note: PDFView.PageNote, text: String) {
        val updated = noteController.setText(note, text) ?: return
        if (activeNote?.sameAnnotation(note) == true) {
            activeNote = updated
            card.render(noteState(updated).copy(atTop = card.state.atTop))
        }
    }

    private fun confirmDeleteNote(note: PDFView.PageNote) {
        if (!canEditDocument()) {
            return
        }
        confirmDialog(
            activity,
            R.string.delete_note_title,
            activity.getString(R.string.delete_page_note_message),
            R.string.delete,
            destructive = true,
        ) {
            if (noteController.delete(note)) {
                hideActions()
            }
        }
    }

    fun showSelectionActions(viewBounds: RectF?) {
        val shown = card.state
        val settling = !binding.pdfView.isDraggingSelectionHandle()
        if (settling) {
            val matchingAnnotation = findAnnotationMatchingSelection()
            if (matchingAnnotation != null) {
                binding.pdfView.clearTextSelection()
                showHighlightAnnotationActions(matchingAnnotation)
                return
            }
        }

        activeHighlightAnnotation = null
        binding.pdfView.clearSelectedHighlightAnnotation()
        clearActiveNote()
        card.render(
            SelectionCardState(
                visible = true,
                atTop = isNearBottom(viewBounds),
                underline = getUnderlineStyle(),
                hasLink = if (settling || !shown.showsSelection) linkInSelection() != null else shown.hasLink,
            )
        )
    }

    private fun isNearBottom(viewBounds: RectF?): Boolean =
        viewBounds != null && viewBounds.centerY() > binding.pdfView.height * 0.65f

    private fun findAnnotationMatchingSelection(): PDFView.HighlightAnnotation? {
        if (!isDetectExistingHighlightsEnabled()) {
            return null
        }
        val request = binding.pdfView.getHighlightRequest() ?: return null
        return binding.pdfView.findHighlightAnnotationMatching(request)
    }

    private fun clearActiveNote() {
        if (activeNote != null) {
            activeNote = null
            binding.pdfView.clearSelectedNote()
        }
    }

    fun hideActions() {
        activeHighlightAnnotation = null
        binding.pdfView.clearSelectedHighlightAnnotation()
        clearActiveNote()
        card.render(card.state.copy(visible = false, actions = card.state.actions + CardAction.SWATCHES))
    }

    fun isCardAtBottom(): Boolean = card.state.visible && !card.state.atTop

    fun showHighlightCard(annotation: PDFView.HighlightAnnotation) {
        clearActiveSearchResultHighlight()
        binding.pdfView.clearTextSelection()
        showHighlightAnnotationActions(annotation)
    }

    private fun showHighlightAnnotationActions(annotation: PDFView.HighlightAnnotation) {
        clearActiveNote()
        activeHighlightAnnotation = annotation
        binding.pdfView.setSelectedHighlightAnnotation(annotation)
        val hasQuote = annotation.quote.isNotBlank()
        card.render(
            SelectionCardState(
                visible = true,
                atTop = isNearBottom(annotation.viewBounds),
                actions = setOfNotNull(
                    CardAction.NOTE,
                    CardAction.DELETE,
                    CardAction.SWATCHES,
                    CardAction.STYLE.takeIf { annotation.groupKey.isNotEmpty() },
                ) + if (hasQuote) QUOTE_ACTIONS else emptySet(),
                underline = annotation.underline,
                hasNote = annotation.note.isNotBlank(),
                hasLink = linkInSelection() != null,
                activeColor = binding.pdfView.getHighlightAnnotationColor(annotation),
            )
        )
    }

    private fun linkInSelection(): String? {
        val text = selectedText()
        if (text.isBlank()) {
            return null
        }
        val matcher = Patterns.WEB_URL.matcher(text)
        if (!matcher.find()) {
            return null
        }
        val match = matcher.group()
        return if (match.contains("://")) match else "https://$match"
    }

    private fun openLink(url: String): Boolean {
        return openDocumentLink(binding.root, url)
    }

    private fun dismissCard() {
        if (activeHighlightAnnotation != null || activeNote != null) {
            hideActions()
        } else {
            binding.pdfView.clearTextSelection()
        }
    }

    private fun applyHighlightColor(color: Int) {
        val note = activeNote
        if (note != null) {
            noteController.recolor(note, color)?.let {
                activeNote = it
                card.render(card.state.copy(activeColor = it.color))
            }
            return
        }
        val annotation = activeHighlightAnnotation
        if (annotation != null) {
            updateActiveHighlightAnnotationColor(annotation, color)
        } else {
            addInlineHighlight(color)
        }
    }

    private fun addInlineHighlight(color: Int) {
        val request = binding.pdfView.getHighlightRequest()
        val groupKey = UUID.randomUUID().toString()
        val createdDate = pdfDateNow()
        val underline = getUnderlineStyle()
        val author = getHighlightAuthor()
        if (!canEditDocument()) {
            return
        }
        if (request == null || AnnotationTestHooks.consumeHighlightWriteFailure() ||
            !binding.pdfView.addHighlight(request, color, groupKey, createdDate, author, underline)
        ) {
            AppSnackbar.make(
                binding.root,
                if (underline) R.string.underline_failed else R.string.highlight_failed,
                Snackbar.LENGTH_SHORT,
            ).show()
            return
        }

        binding.pdfView.clearTextSelection()
        onAnnotationEdit(
            AnnotationEdit.Add(
                request.pageIndex, groupKey, request.pdfRects, color, request.selectedText, createdDate, author, underline,
            )
        )
    }

    private fun handleNoteClicked() {
        val annotation = activeHighlightAnnotation
        if (annotation == null) {
            if (!canEditDocument()) {
                return
            }
            showNoteDialog(
                activity,
                NoteDialogRequest(R.string.note, "", onSave = { note ->
                    if (note.isNotBlank()) {
                        addNoteToSelection(note)
                    }
                }),
            )
            return
        }
        if (annotation.note.isBlank() && !canEditDocument()) {
            return
        }
        val blocked = isEditBlocked()
        showNoteDialog(
            activity,
            NoteDialogRequest(
                titleRes = R.string.note,
                text = annotation.note,
                onSave = if (blocked) null else { note ->
                    if (note != annotation.note) {
                        applyNoteToAnnotation(annotation, note)
                    }
                },
                onEdit = if (blocked) { { if (canEditDocument()) handleNoteClicked() } } else null,
                onDelete = if (annotation.note.isBlank()) null else { { confirmDeleteHighlightNote(annotation) } },
            ),
        )
    }

    private fun confirmDeleteHighlightNote(annotation: PDFView.HighlightAnnotation) {
        if (!canEditDocument()) {
            return
        }
        confirmDialog(
            activity,
            R.string.delete_note_title,
            activity.getString(R.string.delete_note_message),
            R.string.delete,
            destructive = true,
        ) {
            applyNoteToAnnotation(annotation, "")
        }
    }

    private fun applyNoteToAnnotation(annotation: PDFView.HighlightAnnotation, note: String) {
        if (note.isBlank() && annotation.note.isBlank()) {
            return
        }
        if (!canEditDocument()) {
            return
        }
        val date = pdfDateNow()
        val updated = binding.pdfView.setHighlightAnnotationNote(annotation, note, date)
        if (!updated) {
            AppSnackbar.make(binding.root, R.string.note_failed, Snackbar.LENGTH_SHORT).show()
            return
        }
        hideActions()
        onAnnotationEdit(
            AnnotationEdit.SetNote(annotation.pageIndex, annotation.groupKey, note, date, annotation.journalIndex())
        )
    }

    private fun addNoteToSelection(note: String) {
        val request = binding.pdfView.getHighlightRequest()
        val groupKey = UUID.randomUUID().toString()
        val createdDate = pdfDateNow()
        val author = getHighlightAuthor()
        val color = HighlightPalette.noteHighlight.colorValue
        val underline = getUnderlineStyle()
        if (!canEditDocument()) {
            return
        }
        if (request == null || AnnotationTestHooks.consumeHighlightWriteFailure() ||
            !binding.pdfView.addHighlight(request, color, groupKey, createdDate, author, underline)
        ) {
            AppSnackbar.make(
                binding.root,
                if (underline) R.string.underline_failed else R.string.highlight_failed,
                Snackbar.LENGTH_SHORT,
            ).show()
            return
        }
        onAnnotationEdit(
            AnnotationEdit.Add(
                request.pageIndex, groupKey, request.pdfRects, color, request.selectedText, createdDate, author, underline,
            )
        )

        val reference = PDFView.HighlightAnnotation(request.pageIndex, -1, groupKey, null, "")
        if (binding.pdfView.setHighlightAnnotationNote(reference, note, createdDate)) {
            onAnnotationEdit(AnnotationEdit.SetNote(request.pageIndex, groupKey, note, createdDate))
        } else {
            AppSnackbar.make(binding.root, R.string.note_failed, Snackbar.LENGTH_SHORT).show()
        }
        binding.pdfView.clearTextSelection()
    }

    private fun updateActiveHighlightAnnotationColor(annotation: PDFView.HighlightAnnotation, color: Int) {
        if (!canEditDocument()) {
            return
        }
        val updated = binding.pdfView.setHighlightAnnotationColor(annotation, color)
        if (!updated) {
            AppSnackbar.make(binding.root, R.string.highlight_update_failed, Snackbar.LENGTH_SHORT).show()
            return
        }

        hideActions()
        onAnnotationEdit(
            AnnotationEdit.Recolor(annotation.pageIndex, annotation.groupKey, color, annotation.journalIndex())
        )
    }

    private fun deleteActiveHighlightAnnotation() {
        val annotation = activeHighlightAnnotation ?: return
        if (!canEditDocument()) {
            return
        }
        val removed = binding.pdfView.removeHighlightAnnotation(annotation)
        if (!removed) {
            AppSnackbar.make(binding.root, R.string.highlight_update_failed, Snackbar.LENGTH_SHORT).show()
            return
        }

        hideActions()
        onAnnotationEdit(
            AnnotationEdit.Delete(annotation.pageIndex, annotation.groupKey, annotation.journalIndex())
        )
    }

    private fun copySelectedText(): Boolean {
        val text = selectedText()
        if (text.isBlank()) {
            return false
        }
        copyToClipboard(activity, activity.getString(R.string.selected_text), text)
        return true
    }

    private fun searchWebForSelectedText(): Boolean {
        val text = selectedText()
        if (text.isBlank()) {
            return false
        }
        if (!WebSearch.open(activity, text)) {
            AppSnackbar.make(binding.root, activity.getString(R.string.no_app_to_open_link), Snackbar.LENGTH_LONG).show()
            return false
        }
        return true
    }

    private fun selectedText(): String {
        return activeHighlightAnnotation?.quote ?: binding.pdfView.getSelectedText()
    }

    private fun shareSelectedQuote() {
        val text = selectedText()
        if (text.isBlank()) {
            return
        }
        val meta = binding.pdfView.documentMeta
        val bookName = meta?.title?.takeIf { it.isNotBlank() } ?: getDocumentName()
        showShareQuoteDialog(activity, text, bookName, meta?.author.orEmpty())
    }

    private fun translateSelectedText(): Boolean {
        val text = selectedText().replace(whitespaceRegex, " ").trim()
        if (text.isBlank()) {
            return false
        }
        val settings = getTranslationSettings()
        val word = dictionaryCandidate(text)
        if (word != null && onDefineWord(word) { launchTranslator(text, settings) }) {
            return true
        }
        return launchTranslator(text, settings)
    }

    private fun launchTranslator(text: String, settings: TranslationSettings): Boolean {
        if (settings.mode == Preferences.translationModeApps) {
            return launchProcessTextTranslator(text, settings.app)
        }
        val url = TranslationUrlBuilder.build(settings, text)
        if (url == null) {
            AppSnackbar.make(binding.root, R.string.translation_custom_url_invalid, Snackbar.LENGTH_LONG).show()
            return false
        }
        if (settings.engine.forceBrowser) {
            try {
                activity.startActivity(browserLinkIntent(url))
                return true
            } catch (e: ActivityNotFoundException) {
            }
        }
        return try {
            activity.startActivity(linkIntent(url))
            true
        } catch (e: ActivityNotFoundException) {
            AppSnackbar.make(binding.root, activity.getString(R.string.no_app_to_open_link), Snackbar.LENGTH_LONG).show()
            false
        }
    }

    private fun launchProcessTextTranslator(text: String, storedApp: String): Boolean {
        val apps = TranslationApps.installed(activity)
        return when (val choice = TranslationApps.choose(storedApp, apps.map { it.component })) {
            TranslationAppChoice.NoApp -> {
                showNoTranslationAppDialog()
                false
            }
            is TranslationAppChoice.Launch -> startTranslationApp(text, choice.component)
            TranslationAppChoice.Ask -> {
                showTranslationAppPicker(activity, apps) { app, always ->
                    if (always) {
                        onAlwaysUseTranslationApp(app.component)
                    }
                    startTranslationApp(text, app.component)
                }
                true
            }
        }
    }

    private fun startTranslationApp(text: String, component: String): Boolean {
        val name = ComponentName.unflattenFromString(component)
        val intent = TranslationApps.processTextIntent()
            .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            .setComponent(name)
        return try {
            activity.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            AppSnackbar.make(binding.root, R.string.no_translate_app_found, Snackbar.LENGTH_LONG).show()
            false
        }
    }

    private fun showNoTranslationAppDialog() {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.no_translate_app_found)
            .setMessage(R.string.no_translate_app_message)
            .setPositiveButton(R.string.settings) { _, _ -> onOpenSettings() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

}

private val QUOTE_ACTIONS =
    setOf(CardAction.COPY, CardAction.SHARE, CardAction.SEARCH_WEB, CardAction.TRANSLATE, CardAction.READ_ALOUD)

internal fun dictionaryCandidate(text: String): String? {
    val word = text.trim { !it.isLetterOrDigit() }
    if (word.isBlank() || word.length > 48) {
        return null
    }
    if (word.any { it.isWhitespace() } || word.none { it.isLetter() }) {
        return null
    }
    return word
}

internal fun PDFView.HighlightAnnotation.journalIndex(): Int =
    if (groupKey.isEmpty()) annotationIndex else AnnotationEdit.NO_INDEX
