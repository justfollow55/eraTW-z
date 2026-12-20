package com.eratw.port.render.canvas

import android.graphics.Bitmap
import com.eratw.port.render.DisplayRow
import com.eratw.port.render.Grid
import com.eratw.port.render.RunKind
import com.eratw.port.render.TextRun
import com.eratw.port.render.adapter.HtmlRunFlatten
import com.eratw.port.render.displaylist.InlineGraphic
import com.eratw.port.render.view.GraphicGeometry
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 可见精灵卡片的语义类别。
 */
enum class SpriteCardKind {
    FACE_PORTRAIT,
    STANDING_PORTRAIT,
    BANNER,
    OTHER_GRAPHIC,
}

/**
 * 单个精灵资源在引擎同源几何口径下的只读裁剪与落位快照。
 *
 * 与 [CanvasConsoleView] 的内联图绘制共用 [GraphicGeometry.sourceRectClipped] 与
 * [GraphicGeometry.spriteDestRect]，同时支持整图资源、CSV 图集子矩形（`srcX/srcY/srcW/srcH`
 * + `basePosX/basePosY`）、动画当前帧（`offsetX/offsetY`）以及 `GCREATE`/`GDRAWSPRITE`
 * 动态合成缓冲位图。
 */
data class ResolvedSpriteSlice(
    val bitmap: Bitmap,
    val srcLeft: Int,
    val srcTop: Int,
    val srcRight: Int,
    val srcBottom: Int,
    val baseWidth: Int,
    val baseHeight: Int,
    val placeLeft: Float,
    val placeTop: Float,
    val placeWidth: Float,
    val placeHeight: Float,
)

/**
 * 立绘或场景图组内的一层图形（支持多图层叠加与 `ImageBandMerge` 竖带切片栈）。
 */
data class VisibleSpriteLayer(
    val resource: String,
    val bandResources: List<String>? = null,
    val widthPx: Int,
    val heightPx: Int,
    val xOffsetPx: Float = 0f,
    val yOffsetPx: Float = 0f,
    val flipX: Boolean = false,
    val flipY: Boolean = false,
)

/**
 * 当前可见屏提取出的一张完整角色立绘 / 颜绘 / 标题横幅 / 事件 CG。
 *
 * - 同一行通过负宽 `<shape type='space'>` 或 `pos` 叠在同一列区间的多层 `<img>`（素体+服装+表情+腮红）
 *   自动归并为同一张 [VisibleSpriteCard] 的有序 [layers]；
 * - 同一行并排站立的多名角色因列区间不重叠，自动拆分为多张独立的 [VisibleSpriteCard]；
 * - 跨连续行按等宽竖条切片打印的立绘（未被单行 `ImageBandMerge` 合并的多角色并排切片）自动纵向拼接。
 */
data class VisibleSpriteCard(
    val id: String,
    val startRow: Int = 0,
    val endRow: Int = 0,
    val widthPx: Float,
    val heightPx: Float,
    val layers: List<VisibleSpriteLayer>,
    val buttonValue: String? = null,
    val tooltip: String? = null,
    val kind: SpriteCardKind = SpriteCardKind.OTHER_GRAPHIC,
) {
    val isBanner: Boolean get() = kind == SpriteCardKind.BANNER
    val isCharacterPortrait: Boolean
        get() = kind == SpriteCardKind.FACE_PORTRAIT || kind == SpriteCardKind.STANDING_PORTRAIT
}

/**
 * 取异步精灵解码与纸娃娃合成重建的联合节拍（供分区覆层感知 WebP 解码完成与
 * `GCREATE`/`GDRAWSPRITE` 合成画布写稳重建，确保纸娃娃立绘绝不卡在空白/半成品帧）。
 */
fun CanvasConsoleView.currentSpriteDecodeTick(): Long {
    val decode = spriteDecodeTick.get()
    val rebuilds = frameSource?.cacheRebuilds ?: 0L
    return decode + (rebuilds * 1_000_003L)
}

/** 当前是否存在尚未过写稳期的纸娃娃合成画布（`GCREATE`/`GDRAWSPRITE` 写进行中）。 */
fun CanvasConsoleView.hasPendingSpriteRebuild(): Boolean = frameSource?.hasPendingRebuild == true

/** 在底层 [CanvasConsoleView] 被分区面板遮挡期间主动拉齐一次控制台馈送，确保 `visibleRows()` 最新。 */
fun CanvasConsoleView.pumpFeedForProbe() {
    runCatching { feed?.pump() }
}

/**
 * 判断精灵卡是否至少存在一层可实际绘制且含非透明像素的位图，同时预热该卡片所有图层以并行触发异步 WebP 解码。
 *
 * 彻底过滤 EraTW 多人同屏时为无立绘角色占位的全透明 `ダミー` / 空缓冲图块，杜绝右侧出现黑底空框。
 */
fun CanvasConsoleView.hasRenderableSpriteBitmap(card: VisibleSpriteCard): Boolean {
    var hasVisible = false
    for (layer in card.layers) {
        val bands = layer.bandResources
        if (!bands.isNullOrEmpty()) {
            for (b in bands) {
                val slice = resolveSpriteSlice(b)
                if (!hasVisible && slice != null && sliceHasVisiblePixels(slice)) {
                    hasVisible = true
                }
            }
        } else {
            val slice = resolveSpriteSlice(layer.resource)
            if (!hasVisible && slice != null && sliceHasVisiblePixels(slice)) {
                hasVisible = true
            }
        }
    }
    return hasVisible
}

private val visibleSliceCache = java.util.concurrent.ConcurrentHashMap<Long, Boolean>()
private const val VISIBLE_SLICE_CACHE_MAX = 2048

private fun sliceHasVisiblePixels(slice: ResolvedSpriteSlice): Boolean {
    val bmp = slice.bitmap
    if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return false
    // 硬件位图直接调用 getPixel 会抛 IllegalStateException（直接杀死进程）；交由绘制管线处理。
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
        bmp.config == Bitmap.Config.HARDWARE
    ) {
        return true
    }
    val left = slice.srcLeft.coerceIn(0, bmp.width - 1)
    val top = slice.srcTop.coerceIn(0, bmp.height - 1)
    val right = slice.srcRight.coerceIn(left + 1, bmp.width)
    val bottom = slice.srcBottom.coerceIn(top + 1, bmp.height)
    val w = right - left
    val h = bottom - top
    if (w <= 0 || h <= 0) return false
    val cacheKey = run {
        var k = bmp.generationId.toLong() * 31L + left.toLong()
        k = k * 31L + top.toLong()
        k = k * 31L + right.toLong()
        k = k * 31L + bottom.toLong()
        k
    }
    visibleSliceCache[cacheKey]?.let { return it }
    // 7x7 稀疏网格采样（最多 49 次单像素 alpha 读取，耗时 < 0.05ms），精准识别全透明占位图。
    val visible = runCatching {
        if (bmp.isRecycled) return@runCatching false
        val steps = 7
        for (gy in 0 until steps) {
            val py = (top + ((gy + 0.5f) * h / steps).toInt()).coerceIn(top, bottom - 1)
            for (gx in 0 until steps) {
                val px = (left + ((gx + 0.5f) * w / steps).toInt()).coerceIn(left, right - 1)
                val alpha = (bmp.getPixel(px, py) ushr 24) and 0xFF
                if (alpha > 12) return@runCatching true
            }
        }
        false
    }.getOrDefault(false)
    if (visibleSliceCache.size >= VISIBLE_SLICE_CACHE_MAX) {
        visibleSliceCache.clear()
    }
    visibleSliceCache[cacheKey] = visible
    return visible
}

/** 取当前保留面的只读快照位图（用于引擎原画缩放视窗，不拷贝像素、不改渲染状态）。 */
fun CanvasConsoleView.liveSurfaceBitmap(): Bitmap? =
    screenSurface?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

/** 当前屏是否存在活跃的 CBG 图层、图像覆盖层或 `<div>` 交互命中块。 */
fun CanvasConsoleView.hasActiveVisualCanvas(): Boolean =
    !graphicsLayer?.cbgLayers.isNullOrEmpty() ||
        !graphicsLayer?.imageLayers.isNullOrEmpty() ||
        divTargetCount() > 0

/**
 * 按引擎 `SpriteBitmapSource` + [GraphicGeometry] 同源解析单张精灵切片（只读）。
 *
 * 始终按精灵原生分辨率（`frame.width` / `frame.height`，缺省回落裁剪源尺寸）调用
 * [GraphicGeometry.spriteDestRect]，避免用被控制台字格压小的尺寸做整数除法二次缩放导致模糊与像素漂移。
 */
fun CanvasConsoleView.resolveSpriteSlice(
    resource: String,
    targetWidthPx: Int = 0,
    targetHeightPx: Int = 0,
): ResolvedSpriteSlice? {
    if (resource.isEmpty()) return null
    val source = frameSource ?: return null
    val frame = source.frame(resource) ?: return null
    val bitmap = frame.handle as? Bitmap ?: return null
    val (bmpW, bmpH) = runCatching {
        if (bitmap.isRecycled) return null
        bitmap.width to bitmap.height
    }.getOrNull() ?: return null
    val src = GraphicGeometry.sourceRectClipped(
        frame.srcX,
        frame.srcY,
        frame.srcW,
        frame.srcH,
        bmpW,
        bmpH,
    ) ?: return null
    val srcClipW = src[2] - src[0]
    val srcClipH = src[3] - src[1]
    val w = frame.width.takeIf { it > 0 } ?: srcClipW.takeIf { it > 0 } ?: targetWidthPx
    val h = frame.height.takeIf { it > 0 } ?: srcClipH.takeIf { it > 0 } ?: targetHeightPx
    if (w <= 0 || h <= 0) return null
    val place = GraphicGeometry.spriteDestRect(
        w,
        h,
        frame.destW,
        frame.destH,
        frame.basePosX,
        frame.basePosY,
        frame.offsetX,
        frame.offsetY,
        frame.srcW,
        frame.srcH,
        frame.anime,
    )
    return ResolvedSpriteSlice(
        bitmap = bitmap,
        srcLeft = src[0],
        srcTop = src[1],
        srcRight = src[2],
        srcBottom = src[3],
        baseWidth = w,
        baseHeight = h,
        placeLeft = place[0].toFloat(),
        placeTop = place[1].toFloat(),
        placeWidth = place[2].toFloat(),
        placeHeight = place[3].toFloat(),
    )
}

/**
 * 从当前可见控制台屏提取所有角色立绘、颜绘与横幅 CG（只读，覆盖 `PRINT_IMG`、`HTML_PRINT <img>`、
 * `ImageBandMerge`、`<div>` 子行立绘以及 `SETIMAGELAYERL` / `CBGSETSPRITE`）。
 *
 * 返回列表按最新出现行（`endRow` 降序）排列；若屏幕上方残留旧回合角色立绘（距最底端立绘超过 10 行），
 * 自动仅保留最新一簇角色立绘。
 */
fun CanvasConsoleView.visibleSpriteCards(): List<VisibleSpriteCard> {
    pumpFeedForProbe()
    val console = activeConsoleScreen() ?: return emptyList()
    val halfCell = cellMetrics().cellPixelWidth.coerceAtLeast(1f)
    val lineH = lineHeightPx().coerceAtLeast(1f)
    val fontPx = fontPixelSize.coerceAtLeast(1f)
    val minIconThreshold = max(fontPx * 1.75f, lineH * 1.5f)

    val rowClusters = ArrayList<RowImageCluster>()
    val visibleRows = console.visibleRows()
    val activeTurnStartRow = findLatestTurnHeaderRow(visibleRows)
    val activeTurnRetainedStart = if (activeTurnStartRow >= 0) {
        console.visibleRowBase + activeTurnStartRow
    } else {
        -1
    }
    for (rowIdx in visibleRows.indices) {
        extractRowClusters(visibleRows[rowIdx], rowIdx, halfCell, rowClusters)
    }

    // 合并跨连续行的等宽竖条切片（例如多名角色并排按 8~10 行切片打印的经典立绘）
    val mergedClusters = mergeVerticalStripClusters(rowClusters, lineH)
    val out = ArrayList<VisibleSpriteCard>(mergedClusters.size + 4)
    for (cluster in mergedClusters) {
        val card = cluster.toCard(halfCell, fontPx)
        if (card.widthPx < minIconThreshold && card.heightPx < minIconThreshold) continue
        // 人物离开房间进入新回合后，丢弃新回合日期头之上的旧回合残留角色立绘
        if (activeTurnStartRow >= 0 && card.isCharacterPortrait && card.endRow < activeTurnStartRow) {
            continue
        }
        out += card
    }

    // 提取逃逸 <div> 覆盖块内的角色立绘（使用局部 HtmlRunFlatten 实例，不污染 CanvasConsoleView.divFlattener）
    val divScan = console.divOverlayScan((contentHeightPx() / lineH).toInt() + 1)
    if (divScan.isNotEmpty()) {
        val localFlattener = HtmlRunFlatten(
            cellMetrics(),
            sizeSource = divSizeSource,
            scriptFontPixelSize = sourceFontPixelSize,
        )
        val overlayRowBase = visibleRows.size
        var divIdx = 0
        for (entry in divScan) {
            if (activeTurnRetainedStart >= 0 && entry.retainedIndex < activeTurnRetainedStart) {
                continue
            }
            for (block in entry.blocks) {
                if (!block.isEscaped) continue
                val divLayers = ArrayList<PlacedRawImage>()
                var childRowIdx = 0
                for (child in block.children) {
                    val runs = localFlattener.flattenAll(
                        listOf(
                            TextRun(
                                text = child.html,
                                fore = 0xC0C0C0,
                                back = null,
                                styleMask = 0,
                                fontName = "",
                                kind = RunKind.HTML,
                            ),
                        ),
                    )
                    collectRunsImages(runs, childRowIdx, divLayers)
                    childRowIdx++
                }
                if (divLayers.isNotEmpty()) {
                    val divClusters = ArrayList<RowImageCluster>()
                    groupPlacedImagesIntoClusters(divLayers, halfCell, divClusters)
                    val mergedDiv = mergeVerticalStripClusters(divClusters, lineH)
                    for (c in mergedDiv) {
                        val card = c.toCard(
                            halfCell = halfCell,
                            fontPx = fontPx,
                            idPrefix = "div-${divIdx++}",
                            rowOffset = overlayRowBase,
                        )
                        if (card.widthPx >= minIconThreshold || card.heightPx >= minIconThreshold) {
                            out += card
                        }
                    }
                }
            }
        }
    }

    // 若正文与 div 均无立绘，回落检查 SETIMAGELAYERL 与具名 CBG 精灵
    if (out.isEmpty()) {
        val layerRow = visibleRows.size
        graphicsLayer?.imageLayers?.forEachIndexed { idx, snap ->
            val slice = resolveSpriteSlice(snap.spriteName)
            if (slice != null) {
                val cardW = if (snap.width > 0) snap.width else slice.baseWidth
                val cardH = if (snap.height > 0) snap.height else slice.baseHeight
                if (cardW >= minIconThreshold || cardH >= minIconThreshold) {
                    val layer = VisibleSpriteLayer(
                        resource = snap.spriteName,
                        widthPx = cardW,
                        heightPx = cardH,
                    )
                    val layers = listOf(layer)
                    out += VisibleSpriteCard(
                        id = "imglayer-$idx-${snap.spriteName}",
                        startRow = layerRow,
                        endRow = layerRow,
                        widthPx = cardW.toFloat(),
                        heightPx = cardH.toFloat(),
                        layers = layers,
                        kind = classifySpriteCardKind(layers, cardW.toFloat(), cardH.toFloat(), fontPx),
                    )
                }
            }
        }
        graphicsLayer?.cbgLayers?.forEachIndexed { idx, cbg ->
            val name = cbg.spriteName?.takeIf { it.isNotEmpty() } ?: return@forEachIndexed
            val slice = resolveSpriteSlice(name)
            if (slice != null && (slice.baseWidth >= minIconThreshold || slice.baseHeight >= minIconThreshold)) {
                val layer = VisibleSpriteLayer(
                    resource = name,
                    widthPx = slice.baseWidth,
                    heightPx = slice.baseHeight,
                )
                val layers = listOf(layer)
                out += VisibleSpriteCard(
                    id = "cbg-$idx-$name",
                    startRow = layerRow,
                    endRow = layerRow,
                    widthPx = slice.baseWidth.toFloat(),
                    heightPx = slice.baseHeight.toFloat(),
                    layers = layers,
                    buttonValue = if (cbg.isButton) cbg.buttonValue.toString() else null,
                    kind = classifySpriteCardKind(layers, slice.baseWidth.toFloat(), slice.baseHeight.toFloat(), fontPx),
                )
            }
        }
    }

    if (out.isEmpty()) return emptyList()

    // 仅保留最新一簇角色立绘（与最底端角色立绘相距超过 10 行的旧回合立绘自动过滤）
    val maxPortraitEndRow = out
        .filter { it.isCharacterPortrait }
        .maxOfOrNull { it.endRow }
    val filtered = if (maxPortraitEndRow != null) {
        out.filter { card ->
            !card.isCharacterPortrait || (maxPortraitEndRow - card.endRow) <= PORTRAIT_CLUSTER_ROW_WINDOW
        }
    } else {
        out
    }

    // 按最新行（endRow 降序）稳定排序，确保当前回合立绘优先且同行并排角色保持从左到右顺序
    return filtered.sortedByDescending { it.endRow }
}

/**
 * 定位当前可见屏中最新一帧回合日期/HUD 头行下标，用于过滤人物离开后残留在视口上方的旧回合立绘。
 * 无正则、仅在文本 run 上做轻量扫描。
 */
private fun findLatestTurnHeaderRow(visibleRows: List<DisplayRow>): Int {
    if (visibleRows.isEmpty()) return -1
    val sb = StringBuilder(96)
    for (rowIdx in visibleRows.lastIndex downTo 0) {
        val runs = visibleRows[rowIdx].runs
        if (runs.isEmpty()) continue
        sb.setLength(0)
        for (run in runs) {
            if (run.graphic == null && run.text.isNotEmpty()) {
                sb.append(run.text)
            }
        }
        if (sb.length < 6) continue
        val text = sb.toString().trim()
        if (text.length < 6) continue
        if (text.startsWith('「') || text.startsWith('『') || text.indexOf('「') >= 0 || text.indexOf('『') >= 0) {
            continue
        }
        if (isEraTwTurnDateLine(text)) {
            return rowIdx
        }
    }
    return -1
}

private fun isEraTwTurnDateLine(text: String): Boolean {
    val hasSeason = text.contains("春之月") ||
        text.contains("夏之月") ||
        text.contains("秋之月") ||
        text.contains("冬之月")
    if (hasSeason && text.contains('日') &&
        (text.contains('时') || text.contains('分') || text.contains("气温"))
    ) {
        return true
    }
    if (text.startsWith('第') && text.length >= 4 && text[1].isDigit() && text.contains('日') &&
        (text.contains("所持金") || (text.contains('时') && text.contains('分')))
    ) {
        return true
    }
    return false
}

private const val BANNER_ASPECT_RATIO = 1.85f
private const val STRIP_MAX_LINE_FACTOR = 1.65f
private const val STRIP_WIDTH_TOLERANCE_PX = 4
private const val PORTRAIT_CLUSTER_ROW_WINDOW = 10

private val BANNER_NAME_KEYWORDS = listOf("title", "banner", "logo")
private val EXCLUDED_GRAPHIC_KEYWORDS = listOf(
    "bodygraph", "map", "icon", "button", "btn", "bar", "gauge", "heart", "mark", "frame", "bg_",
    "ダミー", "dummy", "blank", "empty", "transparent",
)
private val FACE_PORTRAIT_KEYWORDS = listOf("顔絵", "別顔", "face", "kao")
private val STANDING_PORTRAIT_KEYWORDS = listOf("立絵", "立ち絵", "別立ち", "stand", "tachi")

private fun classifySpriteCardKind(
    layers: List<VisibleSpriteLayer>,
    widthPx: Float,
    heightPx: Float,
    fontPx: Float,
): SpriteCardKind {
    val aspect = widthPx / heightPx.coerceAtLeast(1f)
    val primaryRes = layers.firstOrNull()?.resource ?: ""
    val hasBand = layers.any { !it.bandResources.isNullOrEmpty() }

    if (anyResourceMatches(layers, BANNER_NAME_KEYWORDS) ||
        (aspect >= BANNER_ASPECT_RATIO && (hasBand || widthPx >= fontPx * 6f))
    ) {
        return SpriteCardKind.BANNER
    }

    if (widthPx < fontPx * 2.2f && heightPx < fontPx * 2.2f) {
        return SpriteCardKind.OTHER_GRAPHIC
    }

    if (containsAnyKeyword(primaryRes, EXCLUDED_GRAPHIC_KEYWORDS)) {
        return SpriteCardKind.OTHER_GRAPHIC
    }

    if (anyResourceMatches(layers, FACE_PORTRAIT_KEYWORDS)) {
        return SpriteCardKind.FACE_PORTRAIT
    }

    if (anyResourceMatches(layers, STANDING_PORTRAIT_KEYWORDS)) {
        return SpriteCardKind.STANDING_PORTRAIT
    }

    if (anyResourceMatches(layers, EXCLUDED_GRAPHIC_KEYWORDS)) {
        return SpriteCardKind.OTHER_GRAPHIC
    }

    if (aspect in 0.72f..1.45f) {
        return SpriteCardKind.FACE_PORTRAIT
    }

    if (aspect < 0.72f && heightPx >= fontPx * 3.0f) {
        return SpriteCardKind.STANDING_PORTRAIT
    }

    if (aspect <= 1.78f && heightPx >= fontPx * 3.5f) {
        return SpriteCardKind.STANDING_PORTRAIT
    }

    return SpriteCardKind.OTHER_GRAPHIC
}

private fun anyResourceMatches(layers: List<VisibleSpriteLayer>, keywords: List<String>): Boolean {
    for (layer in layers) {
        if (containsAnyKeyword(layer.resource, keywords)) return true
        val bands = layer.bandResources
        if (bands != null) {
            for (b in bands) {
                if (containsAnyKeyword(b, keywords)) return true
            }
        }
    }
    return false
}

private fun containsAnyKeyword(name: String, keywords: List<String>): Boolean {
    if (name.isEmpty()) return false
    for (kw in keywords) {
        if (name.contains(kw, ignoreCase = true)) return true
    }
    return false
}

private data class PlacedRawImage(
    val rowIdx: Int,
    val startCol: Int,
    val endCol: Int,
    val image: InlineGraphic.Image,
    val buttonValue: String?,
    val tooltip: String?,
)

private class RowImageCluster(
    val startRow: Int,
    var endRow: Int,
    var minCol: Int,
    var maxCol: Int,
    val items: ArrayList<PlacedRawImage> = ArrayList(4),
    val rowOffsetsPx: HashMap<Int, Float> = HashMap(4),
) {
    val primaryWidthPx: Int
        get() = items.firstOrNull()?.image?.widthPx ?: 0

    val isSingleStripRow: Boolean
        get() = startRow == endRow && items.all { it.image.bandResources == null }

    fun maxItemHeightPx(): Int = items.maxOfOrNull { it.image.heightPx } ?: 0

    fun toCard(
        halfCell: Float,
        fontPx: Float,
        idPrefix: String = "row",
        rowOffset: Int = 0,
    ): VisibleSpriteCard {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        val rawOffsets = ArrayList<Pair<Float, Float>>(items.size)
        for (item in items) {
            // 吸收 EraTW 负宽 <shape type='space' param='-1000'> 叠图时 widthCells ±1 半格取整偏差
            val colDelta = item.startCol - minCol
            val x = if (colDelta <= 1) 0f else colDelta * halfCell
            val rowBaseY = rowOffsetsPx[item.rowIdx] ?: 0f
            val y = rowBaseY + item.image.yOffsetPx.toFloat()
            rawOffsets += x to y
            minX = min(minX, x)
            minY = min(minY, y)
            maxX = max(maxX, x + item.image.widthPx.coerceAtLeast(1))
            maxY = max(maxY, y + item.image.heightPx.coerceAtLeast(1))
        }
        val normW = (maxX - minX).coerceAtLeast(1f)
        val normH = (maxY - minY).coerceAtLeast(1f)
        val layers = items.mapIndexed { i, item ->
            val (rx, ry) = rawOffsets[i]
            VisibleSpriteLayer(
                resource = item.image.resource,
                bandResources = item.image.bandResources,
                widthPx = item.image.widthPx.coerceAtLeast(1),
                heightPx = item.image.heightPx.coerceAtLeast(1),
                xOffsetPx = rx - minX,
                yOffsetPx = ry - minY,
                flipX = item.image.flipX,
                flipY = item.image.flipY,
            )
        }
        val btn = items.firstNotNullOfOrNull { it.buttonValue }
        val tip = items.firstNotNullOfOrNull { it.tooltip }
        val firstRes = items.first().image.resource
        val kind = classifySpriteCardKind(layers, normW, normH, fontPx)
        return VisibleSpriteCard(
            id = "$idPrefix-$startRow-$minCol-$firstRes-${layers.size}",
            startRow = startRow + rowOffset,
            endRow = endRow + rowOffset,
            widthPx = normW,
            heightPx = normH,
            layers = layers,
            buttonValue = btn,
            tooltip = tip,
            kind = kind,
        )
    }
}

private fun extractRowClusters(
    line: DisplayRow,
    rowIdx: Int,
    halfCell: Float,
    out: MutableList<RowImageCluster>,
) {
    if (line.runs.isEmpty()) return
    val raw = ArrayList<PlacedRawImage>()
    collectRunsImages(line.runs, rowIdx, raw)
    if (raw.isEmpty()) return
    groupPlacedImagesIntoClusters(raw, halfCell, out)
}

private fun collectRunsImages(
    runs: List<TextRun>,
    rowIdx: Int,
    out: MutableList<PlacedRawImage>,
) {
    var col = 0
    for (run in runs) {
        val g = run.graphic
        if (g is InlineGraphic.Image) {
            val span = g.widthCells.coerceAtLeast(1)
            out += PlacedRawImage(
                rowIdx = rowIdx,
                startCol = col,
                endCol = col + span,
                image = g,
                buttonValue = run.buttonValue?.toString(),
                tooltip = run.tooltip,
            )
            col += g.widthCells
        } else {
            col += g?.widthCells ?: Grid.cells(run.text)
        }
    }
}

private fun groupPlacedImagesIntoClusters(
    placed: List<PlacedRawImage>,
    @Suppress("UNUSED_PARAMETER") halfCell: Float,
    out: MutableList<RowImageCluster>,
) {
    var rowStart = 0
    while (rowStart < placed.size) {
        val r = placed[rowStart].rowIdx
        var rowEnd = rowStart + 1
        while (rowEnd < placed.size && placed[rowEnd].rowIdx == r) rowEnd++

        val clustersForRow = ArrayList<RowImageCluster>()
        for (i in rowStart until rowEnd) {
            val item = placed[i]
            val hit = clustersForRow.firstOrNull { c ->
                item.startCol < c.maxCol && c.minCol < item.endCol
            }
            if (hit != null) {
                hit.minCol = min(hit.minCol, item.startCol)
                hit.maxCol = max(hit.maxCol, item.endCol)
                hit.items += item
                hit.rowOffsetsPx.putIfAbsent(r, 0f)
            } else {
                val c = RowImageCluster(
                    startRow = r,
                    endRow = r,
                    minCol = item.startCol,
                    maxCol = item.endCol,
                )
                c.items += item
                c.rowOffsetsPx[r] = 0f
                clustersForRow += c
            }
        }
        out += clustersForRow
        rowStart = rowEnd
    }
}

private fun mergeVerticalStripClusters(
    clusters: List<RowImageCluster>,
    lineHeightPx: Float,
): List<RowImageCluster> {
    if (clusters.size <= 1) return clusters
    val maxStripHeight = lineHeightPx * STRIP_MAX_LINE_FACTOR
    val active = ArrayList<RowImageCluster>(clusters.size)
    for (c in clusters) {
        val canAttachAsStrip = c.isSingleStripRow && c.maxItemHeightPx() <= maxStripHeight
        val parent = if (canAttachAsStrip) {
            active.lastOrNull { prev ->
                prev.endRow == c.startRow - 1 &&
                    abs(prev.minCol - c.minCol) <= 1 &&
                    abs(prev.primaryWidthPx - c.primaryWidthPx) <= STRIP_WIDTH_TOLERANCE_PX &&
                    prev.items.all { it.image.bandResources == null && it.image.heightPx <= maxStripHeight }
            }
        } else {
            null
        }
        if (parent != null) {
            val prevOffset = parent.rowOffsetsPx[parent.endRow] ?: 0f
            val prevRowHeight = parent.items
                .filter { it.rowIdx == parent.endRow }
                .maxOfOrNull { it.image.heightPx }
                ?.toFloat()
                ?: lineHeightPx
            parent.endRow = c.endRow
            parent.minCol = min(parent.minCol, c.minCol)
            parent.maxCol = max(parent.maxCol, c.maxCol)
            parent.rowOffsetsPx[c.startRow] = prevOffset + prevRowHeight
            parent.items += c.items
        } else {
            active += c
        }
    }
    return active
}
