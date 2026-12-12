// Written for H PDF. License is GPLv3.
// Liquid glass uses Kyant0's Backdrop library (Apache-2.0): https://github.com/Kyant0/AndroidLiquidGlass

package com.gitlab.mudlej.MjPdfReader.ui.home

import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.TransformOrigin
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
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassMotion
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassPrefs
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassStyle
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
    state: GlassBarState,
    pager: ViewPager2,
    titles: List<String>,
    @DrawableRes icons: List<Int>,
    fabDescription: String,
    actions: List<GlassAction>,
    onOpenPdfIncognito: () -> Unit,
    onSearch: () -> Unit,
    onMenuToggle: (Boolean) -> Unit,
) {
    val hostView = LocalView.current
    val surface = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorSurface, android.graphics.Color.WHITE))
    val onSurface = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorOnSurface, android.graphics.Color.BLACK))
    val primary = Color(MaterialColors.getColor(hostView, androidx.appcompat.R.attr.colorPrimary, android.graphics.Color.DKGRAY))
    val onPrimary = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorOnPrimary, android.graphics.Color.WHITE))

    // Liquid Glass settings (Settings > Liquid Glass). They are re-read whenever one of them changes.
    val context = LocalContext.current
    var glass by remember { mutableStateOf(GlassPrefs.get(context)) }
    DisposableEffect(Unit) {
        val listener: () -> Unit = { glass = GlassPrefs.get(context) }
        GlassPrefs.addListener(listener)
        onDispose { GlassPrefs.removeListener(listener) }
    }
    val fill = remember(glass) { GlassStyle.fillAlphaFraction(context) }
    val blurScale = if (glass.enabled) glass.blur / 60f else 0f
    val rim = remember(glass) { GlassStyle.rimAlpha(context) / 255f }
    val rimColor = onSurface.copy(alpha = 0.16f * rim * 2f).compositeOver(Color.White.copy(alpha = 0.35f * rim))
    val animationsOn = remember(glass) { GlassMotion.enabled(context) }
    val speed = glass.speedPercent / 100f
    val ms: (Int) -> Int = { base -> if (animationsOn) (base / speed).toInt().coerceAtLeast(40) else 0 }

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

        val menuOpen = state.menuOpen
        val menuProgress by animateFloatAsState(
            targetValue = if (menuOpen) 1f else 0f,
            animationSpec = tween(durationMillis = ms(if (menuOpen) 260 else 170), easing = FastOutSlowInEasing),
            label = "plusMenu",
        )
        // The layer stays until the closing animation has finished, so the exit is never cut off.
        val menuVisible = menuOpen || menuProgress > 0.01f

        // The bar view grows to the whole screen while the menu is on screen, so nothing is cut off.
        LaunchedEffect(menuVisible) { onMenuToggle(menuVisible) }

        if (menuVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f * menuProgress))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { state.menuOpen = false }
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
            // Glass menu that grows out of the + button: open, images to PDF and all PDF tools.
            if (menuVisible) {
                Column(
                    Modifier
                        .graphicsLayer {
                            alpha = menuProgress
                            val grow = 0.88f + 0.12f * menuProgress
                            scaleX = grow
                            scaleY = grow
                            translationY = (1f - menuProgress) * 18.dp.toPx()
                            transformOrigin = TransformOrigin(1f, 1f)
                        }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(28.dp) },
                            effects = {
                                if (glass.enabled) {
                                    vibrancy()
                                    if (blurScale > 0.01f) blur(8f.dp.toPx() * blurScale)
                                    lens(12f.dp.toPx(), 24f.dp.toPx())
                                }
                            },
                            onDrawSurface = { drawRect(surface.copy(alpha = (fill + 0.1f).coerceAtMost(1f))) },
                        )
                        .border(1.dp, rimColor, RoundedCornerShape(28.dp))
                        .heightIn(max = 470.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp)
                ) {
                    actions.forEachIndexed { index, action ->
                        GlassMenuItem(index, menuOpen, action.label, action.icon, onSurface, ms) {
                            state.menuOpen = false
                            action.onClick()
                        }
                    }
                }
            }

            // + button, tinted glass.
            val plusTurn by animateFloatAsState(
                targetValue = if (menuOpen) 45f else 0f,
                animationSpec = tween(durationMillis = ms(260), easing = FastOutSlowInEasing),
                label = "plusTurn",
            )
            val plusInteraction = remember { MutableInteractionSource() }
            val plusPressed by plusInteraction.collectIsPressedAsState()
            val plusScale by animateFloatAsState(if (plusPressed) 0.86f else 1f, tween(ms(120)), label = "plusPress")
            Box(
                Modifier
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            if (glass.enabled) {
                                vibrancy()
                                if (blurScale > 0.01f) blur(4f.dp.toPx() * blurScale)
                                lens(12f.dp.toPx(), 24f.dp.toPx())
                            }
                        },
                        onDrawSurface = {
                            if (glass.enabled) drawRect(primary, blendMode = BlendMode.Hue)
                            drawRect(primary.copy(alpha = if (glass.enabled) 0.75f else 1f))
                        },
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.35f * rim), CircleShape)
                    .size(60.dp)
                    .combinedClickable(
                        interactionSource = plusInteraction,
                        indication = null,
                        onClick = { state.menuOpen = !state.menuOpen },
                        onLongClick = {
                            state.menuOpen = false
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
                        .graphicsLayer {
                            rotationZ = plusTurn
                            scaleX = plusScale
                            scaleY = plusScale
                        },
                )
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
                            if (glass.enabled) {
                                vibrancy()
                                if (blurScale > 0.01f) blur(8f.dp.toPx() * blurScale)
                                lens(16f.dp.toPx(), 32f.dp.toPx())
                            }
                        },
                        onDrawSurface = { drawRect(surface.copy(alpha = fill)) },
                    )
                    .border(1.dp, rimColor, CircleShape)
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
                        animationSpec = if (animationsOn) {
                            spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow * speed)
                        } else {
                            tween(durationMillis = 0)
                        },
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
                                    if (glass.enabled) {
                                        vibrancy()
                                        lens(6f.dp.toPx(), 12f.dp.toPx())
                                    }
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

            // Search: a separate round glass button next to the dock. Opens the glass search popup.
            val searchInteraction = remember { MutableInteractionSource() }
            val searchPressed by searchInteraction.collectIsPressedAsState()
            val searchScale by animateFloatAsState(if (searchPressed) 0.86f else 1f, tween(ms(120)), label = "searchPress")
            Box(
                Modifier
                    .size(68.dp)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            if (glass.enabled) {
                                vibrancy()
                                if (blurScale > 0.01f) blur(8f.dp.toPx() * blurScale)
                                lens(16f.dp.toPx(), 32f.dp.toPx())
                            }
                        },
                        onDrawSurface = { drawRect(surface.copy(alpha = fill)) },
                    )
                    .border(1.dp, rimColor, CircleShape)
                    .combinedClickable(
                        interactionSource = searchInteraction,
                        indication = null,
                        onClick = onSearch,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(
                    res = com.gitlab.mudlej.MjPdfReader.R.drawable.ic_search,
                    tint = onSurface,
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer {
                            scaleX = searchScale
                            scaleY = searchScale
                        },
                )
            }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassMenuItem(
    index: Int,
    open: Boolean,
    label: String,
    @DrawableRes icon: Int,
    color: Color,
    ms: (Int) -> Int,
    onClick: () -> Unit,
) {
    // Items appear one after another when the menu opens and leave together when it closes.
    val appear by animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = tween(
            durationMillis = ms(220),
            delayMillis = if (open) ms(70 + index * 32) else 0,
            easing = FastOutSlowInEasing,
        ),
        label = "plusMenuItem",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressTint by animateFloatAsState(if (pressed) 0.12f else 0f, tween(ms(90)), label = "plusMenuItemPress")
    Row(
        Modifier
            .graphicsLayer {
                alpha = appear
                translationY = (1f - appear) * 10.dp.toPx()
            }
            .fillMaxWidth()
            .background(color.copy(alpha = pressTint))
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        DrawableIcon(res = icon, tint = color, modifier = Modifier.size(22.dp))
        BasicText(
            text = label,
            style = TextStyle(color = color, fontSize = 15.sp, fontWeight = FontWeight.Medium),
        )
    }
}

/** Open/closed state of the + menu. Shared with the activity so Back can close the menu. */
class GlassBarState {
    var menuOpen by mutableStateOf(false)
}

/** One entry of the + menu. */
class GlassAction(val label: String, @DrawableRes val icon: Int, val onClick: () -> Unit)

/** Draws a regular Android drawable (vector or bitmap) tinted with [tint]. */
@Composable
private fun DrawableIcon(@DrawableRes res: Int, tint: Color, modifier: Modifier) {
    val context = LocalContext.current
    val drawable = remember(res, context) { AppCompatResources.getDrawable(context, res)?.mutate() }
    Canvas(modifier) {
        val icon = drawable ?: return@Canvas
        icon.setTint(tint.toArgb())
        icon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        drawIntoCanvas { icon.draw(it.nativeCanvas) }
    }
}

