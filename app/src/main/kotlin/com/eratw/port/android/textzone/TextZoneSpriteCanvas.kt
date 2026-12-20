package com.eratw.port.android.textzone

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.eratw.port.render.canvas.CanvasConsoleView
import com.eratw.port.render.canvas.VisibleSpriteCard
import com.eratw.port.render.canvas.liveSurfaceBitmap
import com.eratw.port.render.canvas.resolveSpriteSlice
import kotlin.math.min

private val PORTRAIT_FRAME_SHAPE = RoundedCornerShape(2.dp)
private val PORTRAIT_GRADIENT = Brush.verticalGradient(
    colors = listOf(Color(0xFF131317), Color(0xFF0E0E11)),
)
private const val TALL_STANDING_RATIO = 1.35f

/**
 * 引擎同源多图层立绘 / 横幅 CG 渲染组件。
 *
 * 直接以原生分辨率（`resolveSpriteSlice(resource, 0, 0)`）读取 `SpriteBitmapSource` 的源图集子矩形
 * 或 `GCREATE`/`GDRAWSPRITE` 动态合成位图，消除二次整型缩放失真，并在 [spriteDecodeTick] 更新时
 * 即时重绘异步解码完成的 WebP 精灵图层。
 */
@Composable
internal fun EngineSpriteCardCanvas(
    consoleView: CanvasConsoleView,
    card: VisibleSpriteCard,
    frameRevision: Long,
    spriteDecodeTick: Long = 0L,
    fitTopCropSquare: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }
    val srcRect = remember { Rect() }
    val dstRect = remember { RectF() }

    Canvas(modifier = modifier) {
        // 读取 frameRevision 与 spriteDecodeTick，确保合成缓冲重绘或异步 WebP 解码完成后立即刷新
        val revisionSignal = frameRevision xor spriteDecodeTick
        if (revisionSignal == Long.MIN_VALUE && frameRevision == Long.MIN_VALUE) return@Canvas

        val canvasW = size.width
        val canvasH = size.height
        val cardW = card.widthPx.coerceAtLeast(1f)
        val cardH = card.heightPx.coerceAtLeast(1f)
        if (canvasW <= 1f || canvasH <= 1f) return@Canvas

        val isTallStanding = cardH > cardW * TALL_STANDING_RATIO
        val scale: Float
        val originX: Float
        val originY: Float
        if (fitTopCropSquare) {
            // 头像 / 半身框裁切模式：按短边填满，对高瘦站立立绘温和跳过顶部留白以对准面部与上半身
            scale = maxOf(canvasW / cardW, canvasH / cardH)
            originX = (canvasW - cardW * scale) * 0.5f
            val overflowH = (cardH * scale - canvasH).coerceAtLeast(0f)
            originY = if (isTallStanding && overflowH > 0f) {
                -(overflowH * 0.10f).coerceIn(0f, overflowH)
            } else {
                0f
            }
        } else {
            // 完整立绘 / 横幅模式：等比完整居中适配
            scale = min(canvasW / cardW, canvasH / cardH)
            originX = (canvasW - cardW * scale) * 0.5f
            originY = (canvasH - cardH * scale) * 0.5f
        }

        drawIntoCanvas { composeCanvas ->
            val native = composeCanvas.nativeCanvas
            val saveCount = native.save()
            native.clipRect(0f, 0f, canvasW, canvasH)

            for (layer in card.layers) {
                val bands = layer.bandResources
                val layerLeft = originX + layer.xOffsetPx * scale
                val layerTop = originY + layer.yOffsetPx * scale
                val layerW = layer.widthPx * scale
                val layerH = layer.heightPx * scale

                if (!bands.isNullOrEmpty()) {
                    val slices = bands.map { consoleView.resolveSpriteSlice(it, 0, 0) }
                    var totalSrcH = 0
                    for (s in slices) {
                        if (s != null) totalSrcH += (s.srcBottom - s.srcTop).coerceAtLeast(1)
                    }
                    if (totalSrcH > 0) {
                        var curY = layerTop
                        for (s in slices) {
                            if (s == null || s.bitmap.isRecycled) continue
                            val sh = (s.srcBottom - s.srcTop).coerceAtLeast(1)
                            val dh = layerH * sh / totalSrcH
                            srcRect.set(s.srcLeft, s.srcTop, s.srcRight, s.srcBottom)
                            dstRect.set(layerLeft, curY, layerLeft + layerW, curY + dh)
                            runCatching {
                                if (!s.bitmap.isRecycled) {
                                    native.drawBitmap(s.bitmap, srcRect, dstRect, paint)
                                }
                            }
                            curY += dh
                        }
                    }
                } else {
                    // 原生分辨率解析：零整型二次缩放，确保多层立绘与表情精准对齐且清晰锐利
                    val slice = consoleView.resolveSpriteSlice(layer.resource, 0, 0) ?: continue
                    if (slice.bitmap.isRecycled) continue
                    val ratioX = if (slice.baseWidth > 0) layerW / slice.baseWidth else scale
                    val ratioY = if (slice.baseHeight > 0) layerH / slice.baseHeight else scale
                    val drawLeft = layerLeft + slice.placeLeft * ratioX
                    val drawTop = layerTop + slice.placeTop * ratioY
                    val drawW = slice.placeWidth * ratioX
                    val drawH = slice.placeHeight * ratioY

                    srcRect.set(slice.srcLeft, slice.srcTop, slice.srcRight, slice.srcBottom)
                    dstRect.set(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
                    if (layer.flipX || layer.flipY) {
                        val flipSave = native.save()
                        native.scale(
                            if (layer.flipX) -1f else 1f,
                            if (layer.flipY) -1f else 1f,
                            dstRect.centerX(),
                            dstRect.centerY(),
                        )
                        runCatching {
                            if (!slice.bitmap.isRecycled) {
                                native.drawBitmap(slice.bitmap, srcRect, dstRect, paint)
                            }
                        }
                        native.restoreToCount(flipSave)
                    } else {
                        runCatching {
                            if (!slice.bitmap.isRecycled) {
                                native.drawBitmap(slice.bitmap, srcRect, dstRect, paint)
                            }
                        }
                    }
                }
            }
            native.restoreToCount(saveCount)
        }
    }
}

/**
 * 将当前屏提取出的角色立绘卡片与当前检视目标（VM 精确身份 + 屏面按钮元数据）严格 1 对 1 匹配：
 * - 若玩家在游戏内关闭了 `[显示立绘]`（`portraitDisplayOn == false`），直接折叠不显示；
 * - 带 `buttonValue` 或 `tooltip` 的多人场景立绘，按 `1000 + charIndex` → `ID:charaNo` → `callName/name`
 *   精确匹配当前目标；
 * - 切到自机（你）时仅匹配自机立绘，不把其他少女立绘挂在自机状态旁；
 * - 若当前屏未打印该目标立绘（如仅当前 TARGET 显示、子菜单、切人检视），回退到 VM `SpritePool` 兜底卡。
 */
internal fun selectPortraitsForCharacter(
    portraits: List<VisibleSpriteCard>,
    activeCharName: String?,
    activeCharIsProtagonist: Boolean,
    activeCharButtonValue: String?,
    activeCharCallName: String? = null,
    activeCharIndex: Int? = null,
    activeCharaNo: Int? = null,
    fallbackCard: VisibleSpriteCard? = null,
    portraitDisplayOn: Boolean = true,
    preferFallbackCard: Boolean = false,
): List<VisibleSpriteCard> {
    if (!portraitDisplayOn) return emptyList()
    if (preferFallbackCard && !activeCharIsProtagonist && fallbackCard != null) {
        return listOf(fallbackCard)
    }
    if (portraits.isEmpty()) {
        return if (!activeCharIsProtagonist && fallbackCard != null) listOf(fallbackCard) else emptyList()
    }
    val hasIdentityMetadata = portraits.any { !it.buttonValue.isNullOrBlank() || !it.tooltip.isNullOrBlank() }
    if (!hasIdentityMetadata) {
        return if (activeCharIsProtagonist) emptyList() else portraits
    }

    if (activeCharIsProtagonist) {
        return portraits.filter { card ->
            val tip = card.tooltip.orEmpty()
            card.buttonValue == "1000" ||
                tip.contains("你") ||
                tip.contains("主角") ||
                tip.contains("自机")
        }
    }

    val targetName = activeCharName?.trim().orEmpty()
    val targetCall = activeCharCallName?.trim().orEmpty()
    if (targetName.isEmpty() && targetCall.isEmpty() && activeCharIndex == null && activeCharaNo == null) {
        return portraits
    }

    // 1. 最权威：VM charIndex 直接对应 EraTW 立绘按钮值 `1000 + charIndex`（或屏面匹配到的目标按钮值）
    val expectedVmBtn = activeCharIndex?.takeIf { it > 0 }?.let { (1000 + it).toString() }
    if (expectedVmBtn != null) {
        val byVmBtn = portraits.filter { it.buttonValue == expectedVmBtn }
        if (byVmBtn.isNotEmpty()) return byVmBtn
    }
    if (!activeCharButtonValue.isNullOrBlank()) {
        val byBtn = portraits.filter { it.buttonValue == activeCharButtonValue }
        if (byBtn.isNotEmpty()) return byBtn
    }

    // 2. 次权威：按 tooltip 中的 `ID:<charaNo>` 精确数字边界匹配（避免 ID:1 误匹配 ID:11）
    if (activeCharaNo != null && activeCharaNo > 0) {
        val byNo = portraits.filter { card -> matchesPortraitCharaNo(card.tooltip, activeCharaNo) }
        if (byNo.isNotEmpty()) return byNo
    }

    // 3. 次选：按 tooltip 首行角色名同时比对 VM `CALLNAME` 与 `NAME`（兼容全名、中点名、前缀简称）
    val byTooltip = portraits.filter { card ->
        (targetCall.isNotEmpty() && matchesPortraitTooltip(card.tooltip, targetCall)) ||
            (targetName.isNotEmpty() && matchesPortraitTooltip(card.tooltip, targetName))
    }
    if (byTooltip.isNotEmpty()) return byTooltip

    // 4. 若当前屏无该目标角色立绘（如仅显示 TARGET、切去检视同室另一角色或子菜单），用 VM SpritePool 兜底卡
    if (fallbackCard != null) return listOf(fallbackCard)

    // 5. 若所有立绘都明确带有其他角色身份标签且无兜底卡，绝不张冠李戴
    return emptyList()
}

/**
 * 从 VM `SpritePool` 解析出的兜底资源构造一张标准 [VisibleSpriteCard]，
 * 经同一套 [EngineSpriteCardCanvas] 渲染管线呈现。
 */
internal fun buildVmFallbackPortraitCard(activeChar: InspectedCharacter?): VisibleSpriteCard? {
    if (activeChar == null || activeChar.isProtagonist) return null
    val specLayers = activeChar.fallbackSpriteLayers
    val layers = if (specLayers.isNotEmpty()) {
        specLayers.map { spec ->
            com.eratw.port.render.canvas.VisibleSpriteLayer(
                resource = spec.resource,
                widthPx = spec.width.coerceAtLeast(180),
                heightPx = spec.height.coerceAtLeast(180),
                xOffsetPx = spec.offsetX,
                yOffsetPx = spec.offsetY,
            )
        }
    } else {
        val resource = activeChar.fallbackSpriteResource?.takeIf { it.isNotBlank() } ?: return null
        val w = activeChar.fallbackSpriteWidth.coerceAtLeast(180)
        val h = activeChar.fallbackSpriteHeight.coerceAtLeast(180)
        listOf(
            com.eratw.port.render.canvas.VisibleSpriteLayer(
                resource = resource,
                widthPx = w,
                heightPx = h,
            ),
        )
    }
    val primary = layers.first()
    val label = activeChar.callName?.takeIf { it.isNotBlank() } ?: activeChar.name
    val idSuffix = activeChar.charaNo?.takeIf { it > 0 }?.let { " ID:$it" } ?: ""
    return VisibleSpriteCard(
        id = "vm_gpu_${activeChar.charaNo ?: activeChar.charIndex ?: 0}_${primary.resource}_${layers.size}",
        widthPx = primary.widthPx.toFloat(),
        heightPx = primary.heightPx.toFloat(),
        layers = layers,
        buttonValue = activeChar.charIndex?.takeIf { it > 0 }?.let { (1000 + it).toString() },
        tooltip = "$label$idSuffix",
        kind = if (activeChar.fallbackSpriteIsFace) {
            com.eratw.port.render.canvas.SpriteCardKind.FACE_PORTRAIT
        } else {
            com.eratw.port.render.canvas.SpriteCardKind.STANDING_PORTRAIT
        },
    )
}

private fun matchesPortraitCharaNo(tooltip: String?, charaNo: Int): Boolean {
    if (tooltip.isNullOrBlank() || charaNo <= 0) return false
    val num = charaNo.toString()
    var searchFrom = 0
    while (searchFrom < tooltip.length) {
        val idx = tooltip.indexOf("ID:", searchFrom, ignoreCase = true)
        if (idx < 0) return false
        var pos = idx + 3
        while (pos < tooltip.length && tooltip[pos] == ' ') pos++
        val end = pos + num.length
        if (end <= tooltip.length && tooltip.regionMatches(pos, num, 0, num.length)) {
            val nextOk = end == tooltip.length || !tooltip[end].isDigit()
            if (nextOk) return true
        }
        searchFrom = idx + 3
    }
    return false
}

private fun matchesPortraitTooltip(tooltip: String?, targetName: String): Boolean {
    if (tooltip.isNullOrBlank() || targetName.isEmpty()) return false
    val firstLine = tooltip.lineSequence().firstOrNull()?.trim().orEmpty()
    if (firstLine.isEmpty()) return false
    if (CharacterStatusParser.isSameCharacterName(firstLine, targetName)) return true
    // 形如 `魅魔 ID:4` / `本居 小铃 (好感度:...)` — 拆出前段角色名部分
    val beforeId = firstLine
        .substringBefore("ID:")
        .substringBefore("id:")
        .substringBefore('(')
        .substringBefore('（')
        .trim()
    if (beforeId.isNotEmpty() && CharacterStatusParser.isSameCharacterName(beforeId, targetName)) {
        return true
    }
    val compactTarget = targetName.replace(" ", "").replace("　", "")
    val compactTip = firstLine.replace(" ", "").replace("　", "")
    return compactTarget.length >= 2 && compactTip.contains(compactTarget)
}

/**
 * 右上角状态窗内嵌的紧凑型 Obsidian-Gold 角色立绘框（无立绘时完全折叠，零空框占位）。
 */
@Composable
internal fun PortraitStageBox(
    consoleView: CanvasConsoleView,
    portraits: List<VisibleSpriteCard>,
    frameRevision: Long,
    copy: TextZoneCopy,
    onOption: (String) -> Unit,
    modifier: Modifier = Modifier,
    spriteDecodeTick: Long = 0L,
    maximized: Boolean = false,
    isPrimaryStage: Boolean = false,
    activeCharKey: String = "",
) {
    if (portraits.isEmpty()) return

    var selectedIdx by remember(activeCharKey, portraits.size) { mutableIntStateOf(0) }
    val safeIdx = selectedIdx.coerceIn(0, portraits.lastIndex)
    val active = portraits[safeIdx]
    var zoomOpen by remember { mutableStateOf(false) }

    val frameWidth = when {
        maximized -> 124.dp
        isPrimaryStage -> 88.dp
        else -> 64.dp
    }
    val frameHeight = when {
        maximized -> 156.dp
        isPrimaryStage -> 112.dp
        else -> 82.dp
    }
    val useBustCrop = !maximized && !isPrimaryStage && active.heightPx > active.widthPx * TALL_STANDING_RATIO

    Column(
        modifier = modifier.width(frameWidth),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(frameWidth)
                .height(frameHeight)
                .clip(PORTRAIT_FRAME_SHAPE)
                .background(PORTRAIT_GRADIENT)
                .clickable(onClickLabel = copy.portraitZoomHint) { zoomOpen = true },
            contentAlignment = Alignment.Center,
        ) {
            EngineSpriteCardCanvas(
                consoleView = consoleView,
                card = active,
                frameRevision = frameRevision,
                spriteDecodeTick = spriteDecodeTick,
                fitTopCropSquare = useBustCrop,
                modifier = Modifier.fillMaxSize(),
            )
            // Crisp monochrome zoom badge (borderless minimalist)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .background(SglPalette.PillDarkBg, RoundedCornerShape(2.dp))
                    .padding(2.5.dp),
            ) {
                SglIcon(
                    kind = SglIconKind.ZOOM_IN,
                    tint = SglPalette.InkSecondary,
                    size = 9.5.dp,
                )
            }
        }

        if (portraits.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.Recessed, RoundedCornerShape(2.dp))
                    .padding(horizontal = 2.dp, vertical = 1.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "<",
                    color = SglPalette.Gold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .clickable {
                            selectedIdx = if (safeIdx == 0) portraits.lastIndex else safeIdx - 1
                        }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
                Text(
                    text = "${safeIdx + 1}/${portraits.size}",
                    color = SglPalette.InkSecondary,
                    fontSize = 9.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Text(
                    text = ">",
                    color = SglPalette.Gold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .clickable {
                            selectedIdx = (safeIdx + 1) % portraits.size
                        }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        } else if (active.buttonValue != null) {
            Text(
                text = active.tooltip?.lineSequence()?.firstOrNull()?.take(8) ?: copy.targetBadge,
                color = SglPalette.InkSecondary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SglPalette.BtnBg, RoundedCornerShape(2.dp))
                    .clip(RoundedCornerShape(2.dp))
                    .clickable { onOption(active.buttonValue!!) }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
    }

    if (zoomOpen) {
        PortraitLightboxDialog(
            consoleView = consoleView,
            portraits = portraits,
            initialIndex = safeIdx,
            frameRevision = frameRevision,
            spriteDecodeTick = spriteDecodeTick,
            copy = copy,
            onOption = onOption,
            onDismiss = { zoomOpen = false },
        )
    }
}

/**
 * 全屏高清立绘鉴赏弹窗（带空集合安全守卫，支持多角色切换与触发立绘绑定指令）。
 */
@Composable
private fun PortraitLightboxDialog(
    consoleView: CanvasConsoleView,
    portraits: List<VisibleSpriteCard>,
    initialIndex: Int,
    frameRevision: Long,
    spriteDecodeTick: Long,
    copy: TextZoneCopy,
    onOption: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (portraits.isEmpty()) {
        onDismiss()
        return
    }
    var idx by remember(portraits.size) { mutableIntStateOf(initialIndex.coerceIn(0, portraits.lastIndex)) }
    val safeIdx = idx.coerceIn(0, portraits.lastIndex)
    val card = portraits[safeIdx]

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SglPalette.Surface, RoundedCornerShape(4.dp))
                .border(0.5.dp, SglPalette.BorderMuted, RoundedCornerShape(4.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = card.tooltip?.replace("<br>", " ")?.take(32)
                        ?: "${copy.targetBadge} (${safeIdx + 1}/${portraits.size})",
                    color = SglPalette.GoldBright,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .semantics { contentDescription = copy.closeLabel }
                        .clip(PILL_SHAPE)
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(6.dp),
                ) {
                    SglIcon(
                        kind = SglIconKind.CLOSE,
                        tint = SglPalette.InkSecondary,
                        size = 13.dp,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(PORTRAIT_GRADIENT),
                contentAlignment = Alignment.Center,
            ) {
                EngineSpriteCardCanvas(
                    consoleView = consoleView,
                    card = card,
                    frameRevision = frameRevision,
                    spriteDecodeTick = spriteDecodeTick,
                    fitTopCropSquare = false,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (portraits.size > 1) {
                    HeaderPill(
                        text = "<",
                        accent = SglPalette.Gold,
                        onClick = { idx = if (safeIdx <= 0) portraits.lastIndex else safeIdx - 1 },
                    )
                    Text(
                        text = "${safeIdx + 1} / ${portraits.size}",
                        color = SglPalette.InkSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    HeaderPill(
                        text = ">",
                        accent = SglPalette.Gold,
                        onClick = { idx = (safeIdx + 1) % portraits.size },
                    )
                }
                card.buttonValue?.let { btnVal ->
                    HeaderPill(
                        text = copy.detailButtonLabel,
                        accent = SglPalette.Gold,
                        active = true,
                        onClick = {
                            onOption(btnVal)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

/**
 * 引擎原画等比交互视窗（`StageDisplayMode.CANVAS`）：
 * - 将底层全尺寸 [CanvasConsoleView.liveSurfaceBitmap] 按原始纵横比完整缩放到左栏舞台内；
 * - 点击视窗内任意像素自动逆映射到 [CanvasConsoleView] 真实客户区坐标，驱动 `CBG`、`<div>` 与原版地图交互。
 */
@Composable
internal fun LiveEngineCanvasStage(
    consoleView: CanvasConsoleView,
    frameRevision: Long,
    copy: TextZoneCopy,
    onForwardCanvasTap: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    spriteDecodeTick: Long = 0L,
) {
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    val srcRect = remember { Rect() }
    val dstRect = remember { RectF() }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SglPalette.HeaderBg)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SglIcon(
                kind = SglIconKind.CANVAS,
                tint = SglPalette.CanvasAccent,
                size = 13.dp,
            )
            Text(
                text = copy.canvasInteractiveHint,
                color = SglPalette.InkMuted,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            HeaderPill(
                text = copy.scrollUpLabel,
                accent = SglPalette.InkSecondary,
                onClick = { consoleView.scrollRows(8) },
            )
            HeaderPill(
                text = copy.scrollDownLabel,
                accent = SglPalette.InkSecondary,
                onClick = { consoleView.scrollRows(-8) },
            )
            HeaderPill(
                text = copy.scrollLatestLabel,
                accent = SglPalette.Gold,
                active = true,
                onClick = { consoleView.scrollToLatest() },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(SglPalette.BorderSubtle),
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(SglPalette.Backdrop)
                .pointerInput(consoleView, frameRevision) {
                    detectTapGestures { tapOffset ->
                        val bmp = consoleView.liveSurfaceBitmap() ?: return@detectTapGestures
                        val boxW = size.width.toFloat()
                        val boxH = size.height.toFloat()
                        val bmpW = bmp.width.toFloat().coerceAtLeast(1f)
                        val bmpH = bmp.height.toFloat().coerceAtLeast(1f)
                        val scale = min(boxW / bmpW, boxH / bmpH)
                        val drawnW = bmpW * scale
                        val drawnH = bmpH * scale
                        val left = (boxW - drawnW) * 0.5f
                        val top = (boxH - drawnH) * 0.5f
                        if (drawnW > 0f && drawnH > 0f) {
                            val normX = ((tapOffset.x - left) / drawnW).coerceIn(0f, 1f)
                            val normY = ((tapOffset.y - top) / drawnH).coerceIn(0f, 1f)
                            onForwardCanvasTap(normX, normY)
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val revisionSignal = frameRevision xor spriteDecodeTick
                if (revisionSignal == Long.MIN_VALUE && frameRevision == Long.MIN_VALUE) return@Canvas
                val bmp = consoleView.liveSurfaceBitmap() ?: return@Canvas
                if (bmp.isRecycled) return@Canvas
                val boxW = size.width
                val boxH = size.height
                val bmpW = bmp.width.toFloat()
                val bmpH = bmp.height.toFloat()
                if (boxW <= 1f || boxH <= 1f || bmpW <= 1f || bmpH <= 1f) return@Canvas

                val scale = min(boxW / bmpW, boxH / bmpH)
                val drawnW = bmpW * scale
                val drawnH = bmpH * scale
                val left = (boxW - drawnW) * 0.5f
                val top = (boxH - drawnH) * 0.5f

                drawIntoCanvas { composeCanvas ->
                    runCatching {
                        if (!bmp.isRecycled) {
                            srcRect.set(0, 0, bmp.width, bmp.height)
                            dstRect.set(left, top, left + drawnW, top + drawnH)
                            composeCanvas.nativeCanvas.drawBitmap(bmp, srcRect, dstRect, paint)
                        }
                    }
                }
            }
        }
    }
}
