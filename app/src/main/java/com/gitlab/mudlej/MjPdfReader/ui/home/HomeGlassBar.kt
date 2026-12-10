// Written for H PDF. License is GPLv3.
// Liquid glass uses Kyant0's Backdrop library (Apache-2.0): https://github.com/Kyant0/AndroidLiquidGlass

package com.gitlab.mudlej.MjPdfReader.ui.home

import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
    onOpenPdf: () -> Unit,
    onOpenPdfIncognito: () -> Unit,
) {
    val hostView = LocalView.current
    val surface = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorSurface, android.graphics.Color.WHITE))
    val onSurface = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorOnSurface, android.graphics.Color.BLACK))
    val primary = Color(MaterialColors.getColor(hostView, com.google.android.material.R.attr.colorPrimary, android.graphics.Color.DKGRAY))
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

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Open PDF button, tinted glass.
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
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenPdf,
                        onLongClick = onOpenPdfIncognito,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(
                    res = com.gitlab.mudlej.MjPdfReader.R.drawable.ic_add,
                    tint = onPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }

            // Tab bar.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            blur(4f.dp.toPx())
                            lens(16f.dp.toPx(), 32f.dp.toPx())
                        },
                        onDrawSurface = { drawRect(surface.copy(alpha = 0.5f)) },
                    )
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(5.dp)) {
                    val count = titles.size.coerceAtLeast(1)
                    val itemWidth = maxWidth / count
                    val indicatorX by animateDpAsState(
                        targetValue = itemWidth * selected,
                        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                        label = "glassTabIndicator",
                    )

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
                                    lens(10f.dp.toPx(), 20f.dp.toPx())
                                },
                                onDrawSurface = { drawRect(onSurface.copy(alpha = 0.12f)) },
                            )
                    )

                    Row(Modifier.fillMaxSize()) {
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
        }
    }
}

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

