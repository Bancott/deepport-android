package io.github.bancott.deepport.ui.call

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.bancott.deepport.ui.common.AppText as Text
import io.github.bancott.deepport.ui.common.DsSwitch
import io.github.bancott.deepport.ui.common.GlobeGlyph
import io.github.bancott.deepport.ui.settings.FluidCapsule
import io.github.bancott.deepport.ui.settings.VoiceTones
import io.github.bancott.deepport.ui.settings.interpolatePalette
import io.github.bancott.deepport.ui.theme.DsDarkColors
import io.github.bancott.deepport.ui.theme.DsLightColors
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.LocalDsColors
import kotlinx.coroutines.launch

/**
 * 通话中右上角滑杆打开的设置面板。
 *
 * 内容与官方 2.10.3 一致：朗读音色（四档流体胶囊）、回答设置 > 智能搜索、确认。
 * 通话中不能开深度思考，所以这里没有深度思考项。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallSettingsSheet(
    initialVoice: String,
    smartSearch: Boolean,
    darkTheme: Boolean,
    onConfirm: (voice: String, smartSearch: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val initialIndex = VoiceTones.indexOfFirst { it.id == initialVoice }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initialIndex) { VoiceTones.size }
    var draftVoice by remember(initialVoice) {
        mutableStateOf(VoiceTones.getOrNull(initialIndex)?.id ?: "stella")
    }
    var draftSearch by remember(smartSearch) { mutableStateOf(smartSearch) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 与设置 → 朗读音色面板（VoiceToneDialog）的胶囊保持同尺寸、同圆角：
    // 180×100dp，圆角取高度的一半。
    val capsuleWidth = 180.dp
    val capsuleHeight = 100.dp
    val sheetColors = if (darkTheme) CallSheetDarkColors else CallSheetLightColors

    LaunchedEffect(pager.currentPage) {
        VoiceTones.getOrNull(pager.currentPage)?.let { draftVoice = it.id }
    }

    // 设置面板跟随通话页的深浅主题。
    CompositionLocalProvider(
        LocalDsColors provides if (darkTheme) DsDarkColors else DsLightColors,
    ) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = sheetColors.sheet,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = null,
            scrimColor = sheetColors.scrim,
            contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = "朗读音色",
                    style = DsText.caption.copy(
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = sheetColors.sectionLabel,
                    modifier = Modifier.padding(start = 22.dp, top = 24.dp),
                )
                Spacer(Modifier.height(53.dp))

                // 流体胶囊 + 透明 Pager：胶囊本身固定，翻页时颜色在两档之间平滑插值。
                val phaseExtra = remember { Animatable(0f) }
                val settledPage = remember { mutableIntStateOf(-1) }
                LaunchedEffect(pager.currentPage) {
                    if (settledPage.intValue == -1) {
                        settledPage.intValue = pager.currentPage
                    } else if (pager.currentPage != settledPage.intValue) {
                        settledPage.intValue = pager.currentPage
                        phaseExtra.animateTo(
                            targetValue = phaseExtra.value + 0.32f,
                            animationSpec = tween(
                                durationMillis = 1800,
                                easing = Easing { t -> 1f - (1f - t) * (1f - t) },
                            ),
                        )
                    }
                }

                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val side = ((maxWidth - capsuleWidth) / 2).coerceAtLeast(0.dp)
                    val position = pager.currentPage + pager.currentPageOffsetFraction
                    val rawPalette = interpolatePalette(
                        VoiceTones[position.toInt().coerceIn(0, VoiceTones.lastIndex)].palette,
                        VoiceTones[(position.toInt() + 1).coerceIn(0, VoiceTones.lastIndex)].palette,
                        position - position.toInt(),
                    )
                    val palette = listOf(
                        rawPalette[0],
                        lerp(rawPalette[1], rawPalette[0], 0.35f),
                        lerp(rawPalette[2], rawPalette[0], 0.35f),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(capsuleHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        FluidCapsule(
                            modifier = Modifier
                                .size(capsuleWidth, capsuleHeight)
                                .clip(RoundedCornerShape(capsuleHeight / 2)),
                            palette = palette,
                            timeOffset = phaseExtra.value,
                        )
                    }
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(capsuleHeight),
                        contentPadding = PaddingValues(horizontal = side),
                        pageSpacing = 20.dp,
                    ) { }
                }

                Spacer(Modifier.height(18.dp))
                Text(
                    text = VoiceTones.firstOrNull { it.id == draftVoice }?.name.orEmpty(),
                    style = DsText.titleBar.copy(
                        fontSize = 21.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = sheetColors.text,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = VoiceTones.firstOrNull { it.id == draftVoice }?.subtitle.orEmpty(),
                    style = DsText.caption.copy(
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = sheetColors.secondary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    VoiceTones.forEachIndexed { index, _ ->
                        val active = index == pager.currentPage
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (active) sheetColors.primary else sheetColors.dot)
                                .clickable(role = Role.Button) {
                                    scope.launch { pager.animateScrollToPage(index) }
                                },
                        )
                    }
                }

                Spacer(Modifier.height(30.dp))
                Text(
                    text = "回答设置",
                    style = DsText.caption.copy(
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = sheetColors.sectionLabel,
                    modifier = Modifier.padding(start = 22.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(sheetColors.row)
                        .clickable(role = Role.Switch) { draftSearch = !draftSearch }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlobeGlyph(
                        color = sheetColors.text,
                        iconSize = 20.dp,
                    )
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = "智能搜索",
                        style = DsText.label.copy(fontSize = 16.sp),
                        color = sheetColors.text,
                        modifier = Modifier.weight(1f),
                    )
                    DsSwitch(
                        checked = draftSearch,
                        onCheckedChange = { draftSearch = it },
                    )
                }

                Spacer(Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .height(50.dp)
                        .clip(RoundedCornerShape(25.dp))
                        .background(sheetColors.primary)
                        .clickable(role = Role.Button) {
                            onConfirm(draftVoice, draftSearch)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "确认",
                        style = DsText.button.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium),
                        color = Color.White,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private data class CallSheetPalette(
    val sheet: Color,
    val scrim: Color,
    val text: Color,
    val secondary: Color,
    val sectionLabel: Color,
    val row: Color,
    val primary: Color,
    val dot: Color,
)

private val CallSheetDarkColors = CallSheetPalette(
    sheet = Color(0xFF1C1C1E),
    scrim = Color.Black.copy(alpha = 0.50f),
    text = Color(0xFFF5F5F6),
    secondary = Color(0xFF8E9095),
    sectionLabel = Color(0xFFA1A2A6),
    row = Color(0xFF141416),
    primary = Color(0xFF5068F5),
    dot = Color(0xFF5B5D62),
)

private val CallSheetLightColors = CallSheetPalette(
    sheet = Color(0xFFFFFFFF),
    scrim = Color(0xFF13213B).copy(alpha = 0.24f),
    text = Color(0xFF111318),
    secondary = Color(0xFF6B7280),
    sectionLabel = Color(0xFF6B7280),
    row = Color(0xFFF2F4F8),
    primary = Color(0xFF4C6EF6),
    dot = Color(0xFFC5CAD4),
)
