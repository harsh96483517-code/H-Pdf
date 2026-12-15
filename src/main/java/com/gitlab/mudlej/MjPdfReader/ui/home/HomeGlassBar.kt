// Written for H PDF. License is GPLv3.
// Liquid glass uses Kyant0's Backdrop library (Apache-2.0): https://github.com/Kyant0/AndroidLiquidGlass

package com.gitlab.mudlej.MjPdfReader.ui.home

import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.color.MaterialColors
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

/**
 * The home screen's liquid glass tab bar and "open PDF" button.
 *
 * The rest of the home screen is made of Views, so the live pager is drawn into the
 * Backdrop layer every frame. The glass then bends and blurs that picture.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeGlassBar(
    pager: ViewPager2,
    titles: List<String>,
    @DrawableRes icons: List<Int>,
    fabDescription: String,
    actions: List<GlassAction>,
    selection: SelectionUi?,
    onSelectionAction: (Int) -> Unit,
    onSelectionClose: () -> Unit,
    onOpenPdfIncognito: () -> Unit,
    onSearch: () -> Unit,
    onMenuToggle: (Boolean) -> Unit,
) {
    val hostView = LocalView.current
    val surface = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorSurface, android.graphics.Color.WHITE))
    val onSurface = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorOnSurface, android.graphics.Color.BLACK))
    val primary = Color(MaterialColors.getColor(hostView, androidx.appcompat.R.attr.colorPrimary, android.graphics.Color.DKGRAY))
    val onPrimary = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorOnPrimary, android.graphics.Color.WHITE))

    var selected by remember { mutableIntStateOf(pager.currentItem) }
    var frame by remember { mutableLongStateOf(0L) }

    DisposableEffect(pager) {
        val callback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                selected = position
            }
        }
        pager.registerOnPageChangeCallback(callback)
        onDispose { pager.unregisterOnPageChangeCallback(callback) }
    }

    // Redraws the captured backdrop every frame so the glass follows scrolling.
    LaunchedEffect(pager) {
        while (true) {
            androidx.compose.runtime.withFrameNanos { frame = it }
        }
    }

    val backdrop = rememberLayerBackdrop {
        drawRect(surface)
        drawContent()
    }

    Box(Modifier.fillMaxSize()) {
        // Invisible: only records the pager's pixels into the backdrop.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 0.01f }
                .layerBackdrop(backdrop)
                .drawBehind {
                    if (frame < 0L) return@drawBehind
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        val mine = IntArray(2)
                        val theirs = IntArray(2)
                        hostView.getLocationInWindow(mine)
                        pager.getLocationInWindow(theirs)
                        native.save()
                        native.translate((theirs[0] - mine[0]).toFloat(), (theirs[1] - mine[1]).toFloat())
                        pager.draw(native)
                        native.restore()
                    }
                }
        )

        var menuOpen by remember { mutableStateOf(false) }

        LaunchedEffect(selection != null) { if (selection != null) menuOpen = false }

        // The bar view grows to the whole screen while the menu is open, so nothing is cut off.
        LaunchedEffect(menuOpen) {
            if (menuOpen) {
                onMenuToggle(true)
            } else {
                kotlinx.coroutines.delay(320) // let the closing animation finish first
                onMenuToggle(false)
            }
        }

        AnimatedVisibility(
            visible = menuOpen,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.30f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { menuOpen = false }
            )
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (selection == null) {
            // Glass menu that grows out of the + button, items drop in one after another.
            AnimatedVisibility(
                visible = menuOpen,
                enter = fadeIn(tween(140)) +
                    scaleIn(
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                        initialScale = 0.25f,
                        transformOrigin = TransformOrigin(1f, 1f),
                    ) +
                    expandVertically(
                        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                        expandFrom = Alignment.Bottom,
                    ),
                exit = fadeOut(tween(120)) +
                    scaleOut(
                        animationSpec = tween(180),
                        targetScale = 0.4f,
                        transformOrigin = TransformOrigin(1f, 1f),
                    ) +
                    shrinkVertically(tween(180), shrinkTowards = Alignment.Bottom),
            ) {
                Column(
                    Modifier
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(28.dp) },
                            effects = {
                                vibrancy()
                                blur(8f.dp.toPx())
                                lens(12f.dp.toPx(), 24f.dp.toPx())
                            },
                            onDrawSurface = { drawRect(surface.copy(alpha = 0.8f)) },
                        )
                        .heightIn(max = 470.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp)
                ) {
                    actions.forEachIndexed { index, action ->
                        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
                        AnimatedVisibility(
                            visibleState = shown,
                            enter = fadeIn(tween(200, delayMillis = 60 + index * 32)) +
                                slideInVertically(
                                    animationSpec = tween(260, delayMillis = 60 + index * 32),
                                    initialOffsetY = { it / 2 },
                                ),
                        ) {
                            GlassMenuItem(action.label, action.icon, onSurface) {
                                menuOpen = false
                                action.onClick()
                            }
                        }
                    }
                }
            }

            // + button, tinted glass.
            val plusTurn by animateFloatAsState(
                targetValue = if (menuOpen) 135f else 0f,
                animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
                label = "plusTurn",
            )
            val plusScale by animateFloatAsState(
                targetValue = if (menuOpen) 0.92f else 1f,
                animationSpec = spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium),
                label = "plusScale",
            )
            Box(
                Modifier
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(4f.dp.toPx())
                            lens(12f.dp.toPx(), 24f.dp.toPx())
                        },
                        onDrawSurface = {
                            drawRect(primary, blendMode = BlendMode.Hue)
                            drawRect(primary.copy(alpha = 0.75f))
                        },
                    )
                    .size(60.dp)
                    .graphicsLayer {
                        scaleX = plusScale
                        scaleY = plusScale
                    }
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { menuOpen = !menuOpen },
                        onLongClick = {
                            menuOpen = false
                            onOpenPdfIncognito()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(
                    res = com.gitlab.mudlej.MjPdfReader.R.drawable.ic_add,
                    tint = onPrimary,
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer { rotationZ = plusTurn },
                )
            }

            } else {
                SelectionBar(backdrop, surface, onSurface, selection, onSelectionAction, onSelectionClose)
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            // Tab bar: tap a tab, or drag the glass lens across tabs.
            Box(
                Modifier
                    .weight(1f)
                    .height(68.dp)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(16f.dp.toPx(), 32f.dp.toPx())
                        },
                        onDrawSurface = { drawRect(surface.copy(alpha = 0.6f)) },
                    )
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
                    val count = titles.size.coerceAtLeast(1)
                    val itemWidth = maxWidth / count
                    val density = LocalDensity.current
                    val itemWidthPx = with(density) { itemWidth.toPx() }
                    val maxOffsetPx = itemWidthPx * (count - 1)

                    var dragOffsetPx by remember { mutableStateOf<Float?>(null) }
                    val settledX by animateDpAsState(
                        targetValue = itemWidth * selected,
                        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                        label = "glassTabIndicator",
                    )
                    val indicatorX = dragOffsetPx?.let { with(density) { it.toDp() } } ?: settledX

                    // Sliding glass lens behind the selected tab.
                    Box(
                        Modifier
                            .offset(x = indicatorX)
                            .width(itemWidth)
                            .fillMaxHeight()
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { CircleShape },
                                effects = {
                                    vibrancy()
                                    lens(6f.dp.toPx(), 12f.dp.toPx())
                                },
                                onDrawSurface = { drawRect(onSurface.copy(alpha = 0.14f)) },
                            )
                    )

                    Row(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(count, itemWidthPx) {
                                detectHorizontalDragGestures(
                                    onDragStart = { dragOffsetPx = selected * itemWidthPx },
                                    onDragEnd = { dragOffsetPx = null },
                                    onDragCancel = { dragOffsetPx = null },
                                    onHorizontalDrag = { change, delta ->
                                        change.consume()
                                        val next = ((dragOffsetPx ?: (selected * itemWidthPx)) + delta)
                                            .coerceIn(0f, maxOffsetPx)
                                        dragOffsetPx = next
                                        val target = (next / itemWidthPx).roundToInt().coerceIn(0, count - 1)
                                        if (target != pager.currentItem) pager.setCurrentItem(target, true)
                                    },
                                )
                            }
                    ) {
                        titles.forEachIndexed { index, title ->
                            val active = index == selected
                            val color = if (active) primary else onSurface.copy(alpha = 0.72f)
                            Column(
                                Modifier
                                    .width(itemWidth)
                                    .fillMaxHeight()
                                    .combinedClickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { pager.setCurrentItem(index, true) },
                                    ),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                DrawableIcon(
                                    res = icons[index],
                                    tint = color,
                                    modifier = Modifier.size(24.dp),
                                )
                                BasicText(
                                    text = title,
                                    modifier = Modifier.padding(top = 3.dp),
                                    maxLines = 1,
                                    style = TextStyle(
                                        color = color,
                                        fontSize = 12.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // Search: a separate round glass button next to the dock.
            Box(
                Modifier
                    .size(68.dp)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(8f.dp.toPx())
                            lens(16f.dp.toPx(), 32f.dp.toPx())
                        },
                        onDrawSurface = { drawRect(surface.copy(alpha = 0.6f)) },
                    )
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onSearch,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(
                    res = com.gitlab.mudlej.MjPdfReader.R.drawable.ic_search,
                    tint = onSurface,
                    modifier = Modifier.size(26.dp),
                )
            }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassMenuItem(label: String, @DrawableRes icon: Int, color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DrawableIcon(res = icon, tint = color, modifier = Modifier.size(24.dp))
        BasicText(
            text = label,
            style = TextStyle(color = color, fontSize = 19.sp, fontWeight = FontWeight.Medium),
        )
    }
}

/** The actions of a multi-selection (set status, hide, delete...) in one glass bar above the dock. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SelectionBar(
    backdrop: com.kyant.backdrop.Backdrop,
    surface: Color,
    onSurface: Color,
    selection: SelectionUi,
    onAction: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(30.dp) },
                effects = {
                    vibrancy()
                    blur(8f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                onDrawSurface = { drawRect(surface.copy(alpha = 0.72f)) },
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
            contentAlignment = Alignment.Center,
        ) {
            DrawableIcon(com.gitlab.mudlej.MjPdfReader.R.drawable.ic_close, onSurface, Modifier.size(24.dp))
        }
        BasicText(
            text = context.getString(com.gitlab.mudlej.MjPdfReader.R.string.home_selected_count, selection.count),
            modifier = Modifier.weight(1f).padding(start = 4.dp),
            maxLines = 1,
            style = TextStyle(color = onSurface, fontSize = 17.sp, fontWeight = FontWeight.Medium),
        )
        selection.actions.forEach { action ->
            val icon = remember(action.icon) { action.icon?.constantState?.newDrawable()?.mutate() ?: action.icon }
            Box(
                Modifier
                    .size(48.dp)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onAction(action.id) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(24.dp)) {
                    val d = icon ?: return@Canvas
                    d.setTint(onSurface.toArgb())
                    d.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                    drawIntoCanvas { d.draw(it.nativeCanvas) }
                }
            }
        }
    }
}

/** One entry of the + menu. */
class GlassAction(val label: String, @DrawableRes val icon: Int, val onClick: () -> Unit)

/** Draws a regular Android drawable (vector or bitmap) tinted with [tint]. */
@Composable
internal fun DrawableIcon(@DrawableRes res: Int, tint: Color, modifier: Modifier) {
    val context = LocalContext.current
    val drawable = remember(res, context) { AppCompatResources.getDrawable(context, res)?.mutate() }
    Canvas(modifier) {
        val icon = drawable ?: return@Canvas
        icon.setTint(tint.toArgb())
        icon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { icon.draw(it.nativeCanvas) }
    }
}

