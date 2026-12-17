package io.github.bancott.deepport.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Velocity
import io.github.bancott.deepport.R
import io.github.bancott.deepport.ui.common.SvgIcon
import io.github.bancott.deepport.ui.share.ShareCard
import io.github.bancott.deepport.ui.theme.DsText
import io.github.bancott.deepport.ui.theme.DsTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SLICE_HEIGHT_PX = 2048

/**
 * 长截图预览：与「用量」卡片同款 ModalBottomSheet。
 * 内容区可滚动；滚到顶部后继续下滑会拖动整张卡片收起；顶部小白条也能拖。
 * 外层卡片底色与主题相反：浅色 → rgb(30,30,30)，深色 → rgb(244,244,244)。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePreviewScreen(
    file: File,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val colors = DsTheme.colors
    val context = LocalContext.current
    BackHandler(enabled = true) { onClose() }

    val dark = colors.bg.luminance() < 0.5f
    val sheetColor = if (dark) Color(0xFF1E1E1E) else Color(0xFFF4F4F4)
    val cardColor = if (dark) Color(0xFF292929) else Color(0xFFFFFFFF)
    val onSheet = if (dark) Color(0xFFFFFFFF) else Color(0xFF1A1A1A)

    val screenH = LocalConfiguration.current.screenHeightDp.dp
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // 小白条约 11dp；卡片最高到顶栏下边缘
    val maxContentHeight = (screenH - statusTop - 56.dp - 14.dp).coerceAtLeast(240.dp)

    val decoder = remember(file) {
        runCatching { BitmapRegionDecoder.newInstance(file.inputStream(), false) }.getOrNull()
    }
    DisposableEffect(decoder) {
        onDispose { decoder?.recycle() }
    }
    val imgW = decoder?.width ?: 0
    val imgH = decoder?.height ?: 0
    val sliceCount = if (imgH > 0) (imgH + SLICE_HEIGHT_PX - 1) / SLICE_HEIGHT_PX else 0
    val listState = rememberLazyListState()
    val atTop by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
    }
    // M3 ModalBottomSheet 在内部列表滚停/拖动时偶尔会提前接管下滑手势。
    // 列表未到顶部时，把它没消费完的下滑量和惯性消费掉，不让外层卡片动。
    val sheetScrollGate = remember {
        object : NestedScrollConnection {
            private fun listAtTop(): Boolean =
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                return if (!listAtTop() && available.y > 0f) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                return if (!listAtTop()) available else Velocity.Zero
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        containerColor = sheetColor,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(width = 36.dp, height = 5.dp)
                    .background(Color(0xFF5F6064), CircleShape),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxContentHeight),
        ) {
            // 固定的顶部间距：露出外层底色，不随内容滚动
            Spacer(
                Modifier
                    .height(12.dp)
                    // 内容没到顶部时，从这里起手下滑也不能拖走整张卡片
                    .pointerInput(atTop) {
                        if (!atTop) {
                            detectVerticalDragGestures { change, _ -> change.consume() }
                        }
                    },
            )
            if (decoder == null || sliceCount == 0) {
                Box(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("图片加载失败", color = onSheet.copy(alpha = 0.7f))
                }
            } else {
                // 固定的内容卡片：圆角、底色、位置都不参与滚动
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cardColor),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().nestedScroll(sheetScrollGate),
                    ) {
                        items(sliceCount) { idx ->
                            SliceItem(decoder, idx, SLICE_HEIGHT_PX, imgW, imgH, cardColor)
                        }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .border(1.dp, onSheet.copy(alpha = 0.35f), RoundedCornerShape(26.dp))
                        .clickable {
                            if (!ShareCard.share(context, listOf(file))) onToast("分享失败，请重试")
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    SvgIcon(R.drawable.ic_action_share, tint = onSheet, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("分享", color = onSheet, style = DsText.label.copy(fontSize = 16.sp))
                }
                Row(
                    Modifier
                        .weight(1.6f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(colors.primary)
                        .clickable {
                            val saved = ShareCard.saveToGallery(context, listOf(file))
                            if (saved > 0) {
                                onToast("已保存图片")
                                scope.launch {
                                    sheetState.hide()
                                    onClose()
                                }
                            } else {
                                onToast("保存失败，请检查存储权限")
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    SvgIcon(R.drawable.ic_download_outline_20, tint = Color.White, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("保存图片", color = Color.White, style = DsText.label.copy(fontSize = 16.sp))
                }
            }
        }
    }
}

@Composable
private fun SliceItem(
    decoder: BitmapRegionDecoder,
    idx: Int,
    sliceH: Int,
    imgW: Int,
    imgH: Int,
    cardColor: Color,
) {
    val top = idx * sliceH
    val thisH = minOf(sliceH, imgH - top).coerceAtLeast(1)
    var bmp by remember(idx, decoder) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(idx, decoder) {
        bmp = withContext(Dispatchers.IO) {
            runCatching {
                decoder.decodeRegion(Rect(0, top, imgW, top + thisH), BitmapFactory.Options())
            }.getOrNull()
        }
    }
    val ratio = imgW.toFloat() / thisH
    val bmp0 = bmp
    if (bmp0 != null) {
        Image(
            bitmap = bmp0.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().aspectRatio(ratio),
        )
    } else {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .background(cardColor),
        )
    }
}
