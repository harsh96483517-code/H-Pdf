// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.gitlab.mudlej.MjPdfReader.R
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The search core: every typed word has to match the PDF's name or its folder. */
object HomeSearchEngine {

    private val marks = Regex("\\p{Mn}+")
    private val separators = Regex("[\\s_\\-.]+")

    fun search(library: List<HomeItem>, query: String, limit: Int = 300): List<HomeItem> {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val hits = ArrayList<Pair<HomeItem, Int>>()
        for (item in library) {
            if (item.availability == Availability.MISSING) continue
            val title = normalize(item.title)
            val folder = normalize(folderOf(item))
            var score = 0
            var matchesAll = true
            for (word in words) {
                val at = title.indexOf(word)
                score += when {
                    at == 0 -> 100
                    at > 0 && title[at - 1] == ' ' -> 70
                    at > 0 -> 40
                    folder.contains(word) -> 10
                    else -> {
                        matchesAll = false
                        0
                    }
                }
                if (!matchesAll) break
            }
            if (matchesAll) hits.add(item to score)
        }
        return hits
            .sortedWith(compareByDescending<Pair<HomeItem, Int>> { it.second }.thenByDescending { it.first.lastOpened })
            .take(limit)
            .map { it.first }
    }

    private fun folderOf(item: HomeItem): String =
        item.uri.path?.substringBeforeLast('/', "")?.substringAfterLast('/').orEmpty()

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase(Locale.ROOT)
            .replace(separators, " ")
            .trim()
}

/**
 * Search panel. It rises from the bottom, sits above the keyboard, and shows results as you type.
 * Tap a result to open it, tap outside to close.
 */
class HomeSearchDialog(
    private val activity: AppCompatActivity,
    private val library: List<HomeItem>,
    private val surface: Int,
    private val onSurface: Int,
    private val accent: Int,
    private val rim: Int,
    private val onOpen: (HomeItem) -> Unit,
) : ComponentDialog(activity, android.R.style.Theme_Translucent_NoTitleBar) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            w.setGravity(Gravity.BOTTOM)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.32f)
            w.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            )
            WindowCompat.setDecorFitsSystemWindows(w, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) w.setBackgroundBlurRadius(60)
        }
        setContentView(ComposeView(activity).apply { setContent { SearchContent() } })
    }

    @Composable
    private fun SearchContent() {
        val surfaceColor = Color(surface)
        val onColor = Color(onSurface)
        val accentColor = Color(accent)
        val rimColor = Color(rim)
        val context = LocalContext.current
        val screenHeight = LocalConfiguration.current.screenHeightDp

        var query by remember { mutableStateOf("") }
        var results by remember { mutableStateOf<List<HomeItem>>(emptyList()) }
        var shown by remember { mutableStateOf(false) }
        val focus = remember { FocusRequester() }
        val recent = remember {
            library
                .filter { it.hasBeenOpened && it.availability != Availability.MISSING }
                .sortedByDescending { it.lastOpened }
                .take(8)
        }

        LaunchedEffect(Unit) {
            shown = true
            runCatching { focus.requestFocus() }
        }
        LaunchedEffect(query) {
            if (query.isBlank()) {
                results = emptyList()
            } else {
                delay(120)
                results = withContext(Dispatchers.Default) { HomeSearchEngine.search(library, query) }
            }
        }

        val noRipple = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .clickable(interactionSource = noRipple, indication = null) { dismiss() }
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
        ) {
            AnimatedVisibility(
                visible = shown,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn() + slideInVertically(
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { it / 2 },
                ),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val list = if (query.isBlank()) recent else results
                    if (list.isNotEmpty() || query.isNotBlank()) {
                        val shape = RoundedCornerShape(28.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(surfaceColor.copy(alpha = 0.88f))
                                .border(1.dp, rimColor, shape)
                                .padding(vertical = 8.dp)
                        ) {
                            val header = when {
                                query.isBlank() -> "Recent"
                                list.isEmpty() -> "No PDFs found"
                                else -> "${list.size} found"
                            }
                            BasicText(
                                text = header,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                style = TextStyle(color = onColor.copy(alpha = 0.6f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            )
                            LazyColumn(Modifier.heightIn(max = (screenHeight * 0.5f).dp)) {
                                items(list, key = { it.stableKey }) { item ->
                                    ResultRow(item, onColor) {
                                        dismiss()
                                        onOpen(item)
                                    }
                                }
                            }
                        }
                    }

                    // The search field.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .clip(CircleShape)
                            .background(surfaceColor.copy(alpha = 0.92f))
                            .border(1.dp, rimColor, CircleShape)
                            .padding(start = 18.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DrawableIcon(R.drawable.ic_search, onColor.copy(alpha = 0.7f), Modifier.size(24.dp))
                        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            if (query.isEmpty()) {
                                BasicText(
                                    text = context.getString(R.string.home_search_hint),
                                    style = TextStyle(color = onColor.copy(alpha = 0.5f), fontSize = 17.sp),
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = onColor, fontSize = 17.sp),
                                cursorBrush = SolidColor(accentColor),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                        }
                        Box(
                            Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    if (query.isNotEmpty()) query = "" else dismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            DrawableIcon(R.drawable.ic_close, onColor, Modifier.size(22.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ResultRow(item: HomeItem, onColor: Color, onClick: () -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DrawableIcon(R.drawable.ic_book_bookmark, onColor.copy(alpha = 0.8f), Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                BasicText(
                    text = item.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = onColor, fontSize = 16.sp, fontWeight = FontWeight.Medium),
                )
                val detail = when {
                    item.readingStarted -> "${item.progressPercent}%  •  ${item.pageNumber + 1}/${item.length}"
                    item.length > 0 -> "${item.length} pages"
                    else -> ""
                }
                if (detail.isNotEmpty()) {
                    BasicText(
                        text = detail,
                        style = TextStyle(color = onColor.copy(alpha = 0.6f), fontSize = 13.sp),
                    )
                }
            }
        }
    }
}
