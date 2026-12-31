package org.kagaz.scanner.ui

import androidx.compose.ui.res.stringResource
import org.kagaz.scanner.R
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class Slide(
    val icon: ImageVector,
    val accentIcons: List<ImageVector>,
    val title: Int,
    val body: Int,
    val top: Color,
    val bottom: Color,
    val chips: List<Int> = emptyList(),
)

private val slides = listOf(
    Slide(
        Icons.Outlined.DocumentScanner, listOf(Icons.Outlined.Crop, Icons.Outlined.AutoFixHigh, Icons.Outlined.PictureAsPdf),
        R.string.intro1_title,
        R.string.intro1_body,
        Color(0xFF0E4D40), Color(0xFF1F8A6E),
    ),
    Slide(
        Icons.Outlined.TextFields, listOf(Icons.Outlined.ContentCopy, Icons.Outlined.Translate, Icons.Outlined.Share),
        R.string.intro2_title,
        R.string.intro2_body,
        Color(0xFF123A6B), Color(0xFF2F6FB8),
    ),
    Slide(
        Icons.Outlined.QrCodeScanner, listOf(Icons.Outlined.Wifi, Icons.Outlined.Link, Icons.Outlined.ShoppingBag),
        R.string.intro3_title,
        R.string.intro3_body,
        Color(0xFF6B2E12), Color(0xFFC2611F),
    ),
    Slide(
        Icons.Outlined.Shield, listOf(Icons.Outlined.Lock, Icons.Outlined.Draw, Icons.Outlined.Block),
        R.string.intro4_title,
        R.string.intro4_body,
        Color(0xFF3A1B5C), Color(0xFF7B47B3),
        chips = listOf(R.string.chip_no_ads, R.string.chip_password, R.string.chip_esign),
    ),
)

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val current = slides[pager.currentPage]
    val top by animateColorAsState(current.top, tween(500), label = "top")
    val bottom by animateColorAsState(current.bottom, tween(500), label = "bottom")
    val last = pager.currentPage == slides.lastIndex

    // Light status/nav bar icons over the dark gradient; restore when leaving.
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as Activity).window
        val bars = WindowCompat.getInsetsController(window, view)
        val prevStatus = bars.isAppearanceLightStatusBars
        val prevNav = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = prevStatus
            bars.isAppearanceLightNavigationBars = prevNav
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, bottom)))
    ) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(appName(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Spacer(Modifier.weight(1f))
                if (!last) TextButton(onClick = onDone) { Text(stringResource(R.string.skip), color = Color.White.copy(alpha = 0.85f)) }
                else Spacer(Modifier.height(48.dp))
            }

            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                val offset = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                SlideContent(
                    slides[page],
                    Modifier.graphicsLayer {
                        alpha = lerp(1f, 0.3f, offset)
                        val s = lerp(1f, 0.85f, offset)
                        scaleX = s; scaleY = s
                    },
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Dots(pager.currentPage, slides.size)
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = bottom),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    shape = RoundedCornerShape(50),
                ) {
                    Text(if (last) stringResource(R.string.get_started) else stringResource(R.string.next), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlideContent(slide: Slide, modifier: Modifier) {
    // When the words need more room than the phone has, the picture gets smaller by that much (down to half).
    val scroll = rememberScrollState()
    val full = LocalDensity.current
    val heroPx = with(full) { 308.dp.toPx() } // picture and the gap under it
    var scale by remember(slide) { mutableFloatStateOf(1f) }
    LaunchedEffect(scroll.maxValue) {
        if (scroll.maxValue in 1 until Int.MAX_VALUE && scale > 0.5f) scale = (scale - scroll.maxValue / heroPx).coerceAtLeast(0.5f)
    }
    Column(
        modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 32.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(LocalDensity provides Density(full.density * scale, full.fontScale)) {
            Hero(slide)
            Spacer(Modifier.height(48.dp))
        }
        val title = stringResource(slide.title)
        ShrinkText(
            title, TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            lines = title.count { it == '\n' } + 1, min = 18,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(slide.body), color = Color.White.copy(alpha = 0.82f), fontSize = 16.sp, lineHeight = 24.sp,
            textAlign = TextAlign.Center,
        )
        if (slide.chips.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                slide.chips.forEach {
                    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.16f)) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = Color.White)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(it), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

/** Big floating icon in glowing rings with three orbiting feature badges. */
@Composable
private fun Hero(slide: Slide) {
    val t = rememberInfiniteTransition(label = "hero")
    val float by t.animateFloat(-8f, 8f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "float")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "spin")

    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(260.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)))
        Box(Modifier.size(200.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.09f)))
        Box(
            Modifier.size(132.dp).graphicsLayer { translationY = float * density }
                .clip(RoundedCornerShape(36.dp)).background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Icon(slide.icon, null, Modifier.size(64.dp), tint = slide.bottom)
        }
        // orbiting badges
        Box(Modifier.size(260.dp).rotate(spin)) {
            slide.accentIcons.forEachIndexed { i, icon ->
                val angle = Math.toRadians(i * 120.0 - 90.0)
                val r = 115.dp
                Box(
                    Modifier.align(Alignment.Center)
                        .offset(x = r * kotlin.math.cos(angle).toFloat(), y = r * kotlin.math.sin(angle).toFloat())
                        .rotate(-spin)
                        .size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, Modifier.size(22.dp), tint = slide.top)
                }
            }
        }
    }
}

@Composable
private fun Dots(current: Int, count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 24.dp else 8.dp, spring(dampingRatio = 0.7f), label = "dot")
            Box(
                Modifier.height(8.dp).width(w).clip(CircleShape)
                    .background(Color.White.copy(alpha = if (i == current) 1f else 0.4f))
            )
        }
    }
}
