package com.energiaex2.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.energiaex2.app.R
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Componentes base de UI do Energia EX2.
 * 1 dp aqui corresponde a 1 px no design base (1280 dp escalado para a largura da tela).
 */

// ---------------- fontes oficiais Geely NZ (Geely principal + Inter secundária) ----------------
val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Light),
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
    Font(R.font.inter_700, FontWeight.ExtraBold),
)
val GeelyFont = FontFamily(
    Font(R.font.geely_bold, FontWeight.Light),
    Font(R.font.geely_bold, FontWeight.Normal),
    Font(R.font.geely_bold, FontWeight.Medium),
    Font(R.font.geely_bold, FontWeight.SemiBold),
    Font(R.font.geely_bold, FontWeight.Bold),
    Font(R.font.geely_bold, FontWeight.ExtraBold),
)
/** Alias compatível: todo número/KPI do app e do Dash usa a fonte principal oficial da Geely. */
val Barlow: FontFamily = GeelyFont
val BaseText = TextStyle(fontFamily = Inter, platformStyle = PlatformTextStyle(includeFontPadding = false))

// ---------------- formatação pt-BR ----------------
private val BR = Locale.forLanguageTag("pt-BR")
fun n0(v: Number) = NumberFormat.getIntegerInstance(BR).format(v.toDouble().roundToInt())
fun n1(v: Number) = String.format(BR, "%.1f", v.toDouble())
fun n2(v: Number) = String.format(BR, "%.2f", v.toDouble())
private val MONEY = NumberFormat.getNumberInstance(BR).apply { minimumFractionDigits = 2; maximumFractionDigits = 2 }
fun money(v: Double) = "R$ " + MONEY.format(v)
fun brl(v: Double) = if (v < 0.005) I18n.t("Grátis") else money(v)
fun dur(hours: Double): String {
    val m = (hours * 60).roundToInt()
    return if (m < 60) "$m min" else "${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
}
fun parseBR(s: String): Double? {
    var v = s.trim().removePrefix("R$").trim()
    if (v.isEmpty()) return null
    if (v.contains(',')) v = v.replace(".", "").replace(',', '.')
    return v.toDoubleOrNull()
}
fun fmtIn(v: Double) = n2(v)

// ---------------- texto ----------------
@Composable
fun Txt(
    text: String, size: TextUnit = 14.sp, weight: FontWeight = FontWeight.Normal, color: Color = T.c.ink,
    modifier: Modifier = Modifier, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, strike: Boolean = false,
    lineHeight: TextUnit = TextUnit.Unspecified, family: FontFamily = Inter,
) {
    @Suppress("UNUSED_VARIABLE")
    val lang = LocalAppLang.current
    val resolved = if (lang == "pt") text else I18n.t(text)
    Text(
        resolved, modifier, color = color, fontSize = size, fontWeight = weight, textAlign = align, maxLines = maxLines,
        overflow = TextOverflow.Ellipsis, lineHeight = lineHeight, fontFamily = family, style = BaseText,
        textDecoration = if (strike) TextDecoration.LineThrough else null,
    )
}

/** Texto cinza (.cdesc: 13px, line-height 1.4). */
@Composable fun Muted(text: String, size: TextUnit = 13.sp, modifier: Modifier = Modifier, color: Color = T.c.muted, align: TextAlign? = null) =
    Txt(text, size, color = color, modifier = modifier, lineHeight = size * 1.4f, align = align)

/** Número no Barlow. */
@Composable fun Num(text: String, size: TextUnit = 20.sp, color: Color = T.c.ink, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier) =
    Txt(text, size, weight, color, modifier, maxLines = 1, family = Barlow)

/** Número grande com unidade menor ao lado (ex.: "303" + "km"). */
@Composable
fun NumUnit(v: String, unit: String, size: TextUnit, unitSize: TextUnit, color: Color = T.c.ink, unitColor: Color = T.c.muted, weight: FontWeight = FontWeight.Normal, unitFamily: FontFamily = Inter, gap: Dp = 4.dp) {
    val lang = LocalAppLang.current
    val ru = if (lang == "pt") unit else I18n.t(unit)
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontFamily = Barlow, fontSize = size, fontWeight = weight, color = color)) { append(v) }
            withStyle(SpanStyle(fontFamily = unitFamily, fontSize = unitSize, color = unitColor)) { append(" " + ru) }
        }, style = BaseText.copy(lineHeight = size), maxLines = 1
    )
}

/** Remove espaço de baixo (margem negativa do CSS). */
fun Modifier.trimBottom(d: Dp) = layout { m, c ->
    val p = m.measure(c); val cut = d.roundToPx()
    layout(p.width, (p.height - cut).coerceAtLeast(0)) { p.place(0, 0) }
}

// ---------------- blocos ----------------
/** .card — fundo card, raio 14, padding 16/18. */
@Composable
fun Card(
    modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    outline: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    var m = modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(T.c.card)
    if (outline != null) m = m.border(1.5.dp, outline.copy(alpha = .55f), RoundedCornerShape(14.dp))
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(padding), content = content)
}

/** .cardhead com .t (16px, 500). */
@Composable
fun CardHead(title: String, modifier: Modifier = Modifier, tip: String? = null, size: TextUnit = 16.sp, weight: FontWeight = FontWeight.Medium, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Txt(title, size, weight)
            if (tip != null) { Spacer(Modifier.width(8.dp)); Info(tip) }
        }
        trailing()
    }
}

/** .ctitle (16px, normal) com ⓘ e extras. */
@Composable
fun CTitle(text: String, tip: String? = null, extra: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt(text, 16.sp); if (tip != null) Info(tip); extra()
    }
}

/** .cdesc */
@Composable fun CDesc(text: String, modifier: Modifier = Modifier) = Muted(text, 13.sp, modifier.padding(top = 5.dp))

/** .lbl — rótulo cinza entre os cartões (14px, margem 10 4 -4). */
@Composable
fun Lbl(text: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp).trimBottom(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(text, 14.sp, color = T.c.muted, modifier = Modifier.weight(1f)); trailing()
    }
}

/** .pill e variações. */
enum class PillKind { BLUE, DC, LIVE, TESTING, MUTED, ST }

@Composable
fun Pill(text: String, kind: PillKind = PillKind.BLUE, modifier: Modifier = Modifier) {
    val (bg, fg) = when (kind) {
        PillKind.BLUE -> T.c.blue.copy(alpha = .14f) to T.c.blue
        PillKind.DC -> T.c.e4.copy(alpha = .18f) to T.c.e4
        PillKind.LIVE -> T.c.batt.copy(alpha = .16f) to T.c.batt
        PillKind.TESTING -> T.c.test.copy(alpha = .18f) to T.c.test
        PillKind.MUTED -> T.c.card2 to T.c.muted
        PillKind.ST -> T.c.card2 to T.c.ink
    }
    Row(modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (kind == PillKind.LIVE) {
            val a by rememberInfiniteTransition(label = "blink").animateFloat(1f, .25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "b")
            Box(Modifier.size(7.dp).alpha(a).clip(CircleShape).background(T.c.batt)); Spacer(Modifier.width(6.dp))
        }
        Txt(text, 12.sp, FontWeight.Medium, fg, maxLines = 1)
    }
}

/** .ghost — botão cinza (ou azul com pri). */
@Composable
fun Ghost(
    text: String, pri: Boolean = false, modifier: Modifier = Modifier,
    leading: @Composable (() -> Unit)? = null, danger: Boolean = false, enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = when {
        danger -> T.c.miss
        pri -> T.c.blue
        else -> T.c.card2
    }
    val fg = if (pri || danger) Color.White else T.c.ink
    Row(
        modifier.alpha(if (enabled) 1f else 0.38f).clip(RoundedCornerShape(10.dp)).background(bg)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        leading?.invoke()
        Txt(text, 14.sp, FontWeight.Medium, fg, maxLines = 1)
    }
}

/** .act — botões grandes lado a lado. */
@Composable
fun Act(
    text: String, pri: Boolean = false, modifier: Modifier = Modifier,
    danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit,
) {
    val bg = when {
        danger -> T.c.miss
        pri -> T.c.blue
        else -> T.c.card2
    }
    val fg = if (pri || danger) Color.White else T.c.ink
    Box(
        modifier.alpha(if (enabled) 1f else 0.38f).clip(RoundedCornerShape(10.dp)).background(bg)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) { Txt(text, 15.sp, FontWeight.Medium, fg, maxLines = 1) }
}

/** .chev — seta "›" desenhada. */
@Composable
fun Chev() {
    val c = T.c.muted
    Canvas(Modifier.padding(end = 6.dp).size(10.dp, 14.dp)) {
        val w = 2.dp.toPx()
        val p = Path().apply { moveTo(size.width * .15f, 0f); lineTo(size.width * .85f, size.height / 2); lineTo(size.width * .15f, size.height) }
        drawPath(p, c, style = Stroke(w))
    }
}

/** .row — linha de menu (cartão com padding 18). */
@Composable
fun RowItem(
    title: String, desc: String? = null, leading: @Composable (() -> Unit)? = null, tip: String? = null,
    outline: Color? = null, chevron: Boolean = false, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null,
) {
    var m = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(T.c.card)
    if (outline != null) m = m.border(1.5.dp, outline.copy(alpha = .55f), RoundedCornerShape(14.dp))
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Txt(title, 16.sp); if (tip != null) { Spacer(Modifier.width(8.dp)); Info(tip) } }
            if (desc != null) Muted(desc, 13.sp, Modifier.padding(top = 5.dp))
        }
        trailing?.invoke()
        if (chevron) Chev()
    }
}

// ---------------- grades de números ----------------
data class Stat(val value: String, val label: String, val color: Color? = null, val tip: String? = null)

/** .stats — números centrados com divisória (3 colunas, ou 2 com two=true). */
@Composable
fun Stats(items: List<Stat>, two: Boolean = false, modifier: Modifier = Modifier) {
    val cols = if (two) 2 else 3
    Column(modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        items.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                row.forEachIndexed { i, s ->
                    if (i > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(T.c.line))
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Num(s.value, 17.sp, s.color ?: T.c.ink)
                        Txt(s.label, 12.5.sp, color = T.c.muted, align = TextAlign.Center)
                    }
                }
            }
        }
    }
}

/** .kv / .tri — caixinhas card2 com número (500 20px) e legenda (12px). */
@Composable
fun KV(items: List<Stat>, cols: Int = 3, modifier: Modifier = Modifier, top: Dp = 12.dp) {
    Column(modifier.fillMaxWidth().padding(top = top), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { s ->
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(T.c.card2).padding(horizontal = 11.dp, vertical = 10.dp)) {
                        Txt(s.value, if (cols >= 3) 15.5.sp else 18.sp, FontWeight.Medium, s.color ?: T.c.ink, family = Barlow, maxLines = 1, lineHeight = 20.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Txt(s.label, 12.sp, color = T.c.muted, modifier = Modifier.weight(1f, fill = false))
                            if (s.tip != null) { Spacer(Modifier.width(6.dp)); Info(s.tip) }
                        }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** .tot — 3 números centrados (400 22px). */
@Composable
fun Tot(items: List<Stat>) {
    val sz = if (items.size >= 4) 15.5.sp else 19.sp
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { s ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Num(s.value, sz, s.color ?: T.c.ink); Txt(s.label, 12.sp, color = T.c.muted)
            }
        }
    }
}

/** .li — linha de lista com divisória. */
@Composable
fun Li(title: String, small: String? = null, right: String? = null, last: Boolean = false, rightColor: Color? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Column {
        Row(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 2.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Txt(title, 14.sp)
                if (small != null) Txt(small, 12.sp, color = T.c.muted, modifier = Modifier.padding(top = 2.dp))
            }
            if (right != null) Txt(right, 16.sp, FontWeight.Medium, rightColor ?: T.c.ink, family = Barlow, maxLines = 1)
            trailing?.invoke()
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
    }
}

/** .socbar — barra de bateria de/para. */
@Composable
fun SocBar(from: Float, to: Float, color: Color, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(T.c.track)) {
        val a = minOf(from, to).coerceIn(0f, 100f) / 100f; val z = maxOf(from, to).coerceIn(0f, 100f) / 100f
        Box(Modifier.offset(x = maxWidth * a).width((maxWidth * (z - a)).coerceAtLeast(3.dp)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color))
    }
}

@Composable
fun Meter(pct: Float, color: Color = T.c.batt, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(T.c.track)) {
        Box(Modifier.fillMaxWidth((pct / 100f).coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

/** .sbar — barra empilhada (7px). */
@Composable
fun SBar(parts: List<Pair<Float, Color>>, height: Dp = 7.dp) {
    val tot = parts.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.0001f)
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(height).clip(RoundedCornerShape(4.dp)).background(T.c.track)) {
        parts.forEach { (v, c) -> if (v > 0) Box(Modifier.weight(v / tot).fillMaxHeight().background(c)) }
    }
}

/** .tlleg — legenda com quadradinhos. */
@Composable
fun TlLeg(items: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (t, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.dp)).background(c)); Spacer(Modifier.width(5.dp)); Txt(t, 12.sp, color = T.c.muted)
            }
        }
    }
}

// ---------------- controles ----------------
/** .seg — botões segmentados; selecionado = azul. sm = inline 14px; fullw = ocupa a largura. */
@Composable
fun <K> Seg(
    options: List<Pair<K, String>>, selected: K, onSelect: (K) -> Unit,
    sm: Boolean = false, fullw: Boolean = false, modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    val stretch = !sm || fullw
    Row(
        (if (stretch) modifier.fillMaxWidth() else modifier)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(12.dp)).background(T.c.card2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (k, l) ->
            val on = k == selected
            Box(
                (if (stretch) Modifier.weight(1f) else Modifier).clip(RoundedCornerShape(9.dp))
                    .background(if (on) T.c.blue else Color.Transparent)
                    .then(if (enabled) Modifier.clickable { onSelect(k) } else Modifier)
                    .padding(horizontal = if (sm) 14.dp else 12.dp, vertical = if (sm) 8.dp else 12.dp),
                contentAlignment = Alignment.Center
            ) { Txt(l, if (sm) 14.sp else 16.sp, FontWeight.Medium, if (on) Color.White else T.c.ink, maxLines = 1) }
        }
    }
}

/** .seg.grid2 — 2 colunas. */
@Composable
fun <K> SegGrid2(options: List<Pair<K, String>>, selected: K, onSelect: (K) -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(T.c.card2).padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { (k, l) ->
                    val on = k == selected
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) T.c.blue else Color.Transparent).clickable { onSelect(k) }
                        .padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Txt(l, 14.sp, FontWeight.Medium, if (on) Color.White else T.c.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** .tabs3 — abas de texto. */
@Composable
fun <K> Tabs3(options: List<Pair<K, String>>, selected: K, onSelect: (K) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { (k, l) ->
            Txt(l, 16.sp, FontWeight.Medium, if (k == selected) T.c.ink else T.c.muted,
                Modifier.weight(1f).clickable { onSelect(k) }.padding(vertical = 2.dp), align = TextAlign.Center)
        }
    }
}

/** .tog — chave 46×26. */
@Composable
fun Tog(on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.alpha(if (enabled) 1f else 0.38f).size(46.dp, 26.dp).clip(RoundedCornerShape(13.dp))
            .background(if (on) T.c.blue else T.c.tog)
            .then(if (enabled) Modifier.clickable { onChange(!on) } else Modifier),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) { Box(Modifier.padding(3.dp).size(20.dp).clip(CircleShape).background(Color.White)) }
}

/** .mini — chave + texto (14px). */
@Composable
fun Mini(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tog(on, onChange = onChange); Txt(text, 14.sp)
    }
}

/** .fl — rótulo de campo (13px cinza, margem 14). */
@Composable
fun Fl(text: String, tip: String? = null) {
    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(text, 13.sp, color = T.c.muted); if (tip != null) Info(tip)
    }
}

/** .seek — barra de arrastar: preenchimento azul, valor dentro, risquinho no fim. */
@Composable
fun Seek(value: Int, min: Int, max: Int, unit: String, onChange: (Int) -> Unit, sm: Boolean = false, enabled: Boolean = true) {
    val cb by rememberUpdatedState(onChange)
    Column(Modifier.fillMaxWidth().padding(top = if (sm) 8.dp else 14.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(if (sm) 40.dp else 50.dp).clip(RoundedCornerShape(10.dp)).background(T.c.track)) {
            val wPx = constraints.maxWidth.toFloat()
            fun at(x: Float) = (min + ((x / wPx).coerceIn(0f, 1f) * (max - min))).roundToInt()
            val p = ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(T.c.blue))
            if (p > .04f) Box(Modifier.offset(x = maxWidth * p - 10.dp).align(Alignment.CenterStart).size(2.dp, 22.dp).alpha(.8f).background(Color.White))
            Txt("$value$unit", 15.sp, color = if (p < .12f) T.c.ink else Color.White, modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp), maxLines = 1)
            if (enabled) Box(Modifier.fillMaxWidth().fillMaxHeight()
                .pointerInput(min, max) { detectTapGestures { cb(at(it.x)) } }
                .pointerInput(min, max) { detectDragGestures { ch, _ -> cb(at(ch.position.x)) } })
        }
        Row(Modifier.fillMaxWidth().padding(top = 7.dp)) {
            Txt("$min$unit", 12.5.sp, color = T.c.muted); Spacer(Modifier.weight(1f)); Txt("$max$unit", 12.5.sp, color = T.c.muted)
        }
    }
}

/** .numin — [−] [campo] unidade [+]. O campo aceita digitação. */
@Composable
fun NumIn(value: String, unit: String, onMinus: () -> Unit, onPlus: () -> Unit, onType: (String) -> Unit, keyboard: KeyboardType = KeyboardType.Number) {
    var text by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SqBtn("−", 44.dp, onMinus)
        BasicTextField(
            text, { text = it; onType(it) },
            Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(T.c.card2).border(1.dp, T.c.line, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            textStyle = BaseText.copy(fontFamily = Barlow, fontSize = 26.sp, color = T.c.ink, textAlign = TextAlign.Center),
            singleLine = true, cursorBrush = SolidColor(T.c.blue), keyboardOptions = KeyboardOptions(keyboardType = keyboard)
        )
        Txt(unit, 13.sp, color = T.c.muted)
        SqBtn("+", 44.dp, onPlus)
    }
}

@Composable
fun SqBtn(t: String, size: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(T.c.card2).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Txt(t, 20.sp)
    }
}

/** .stepper — [−] valor [+]. */
@Composable
fun Stepper(text: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SqBtn("−", 42.dp, onMinus)
        Num(text, 22.sp, modifier = Modifier.widthIn(min = 86.dp))
        SqBtn("+", 42.dp, onPlus)
    }
}

/** .fld — campo de formulário. */
@Composable
fun Fld(label: String, value: String, placeholder: String, type: KeyboardType = KeyboardType.Text, top: Dp = 12.dp, onChange: (String) -> Unit) {
    var text by remember(label) { mutableStateOf(value) }
    Column(Modifier.padding(top = top), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(label, 13.sp, color = T.c.muted)
        BasicTextField(
            text, { text = it; onChange(it) },
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(T.c.card2).border(1.dp, T.c.line, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            textStyle = BaseText.copy(color = T.c.ink, fontSize = 17.sp), singleLine = true, cursorBrush = SolidColor(T.c.blue),
            keyboardOptions = KeyboardOptions(keyboardType = type),
            decorationBox = { inner -> Box { if (text.isEmpty()) Txt(placeholder, 17.sp, color = T.c.muted, maxLines = 1); inner() } }
        )
    }
}

/** .res — caixa de resultado com faixa colorida à esquerda. */
@Composable
fun Res(color: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(T.c.card2)
            .drawBehind { drawRect(color, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) }
            .padding(horizontal = 14.dp, vertical = 12.dp), content = content
    )
}

/** .sub — cabeçalho das telas internas: [‹] título, extras, texto pequeno. */
@Composable
fun Sub(title: String, onBack: (() -> Unit)?, small: String? = null, extras: @Composable RowScope.() -> Unit = {}, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(T.c.card2).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
            Txt("‹", 20.sp)
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Txt(title, 18.sp, FontWeight.Bold, family = GeelyFont, maxLines = 1)
            extras()
            if (small != null) Txt(small, 13.sp, color = T.c.muted, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
        }
        trailing()
    }
}

/** .hero — número grande das telas ao vivo/detalhe. */
@Composable
fun Hero(k: String, v: String, unit: String = "", color: Color = T.c.ink, tip: String? = null, last: Boolean = false, vSize: TextUnit = 42.sp, below: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(bottom = if (last) 0.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Txt(k, 13.sp, color = T.c.muted); if (tip != null) Info(tip) }
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(v, vSize, color = color, family = Barlow, maxLines = 1, lineHeight = vSize * 1.05f)
                if (unit.isNotEmpty()) Txt(unit, 16.sp, color = T.c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            }
            below()
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
    }
}

/** .chart — cartão de gráfico (padding 12 16 8; título 15px). */
@Composable
fun ChartCard(title: String, small: String, tip: String? = null, content: @Composable () -> Unit) {
    Card(padding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt(title, 15.sp, FontWeight.Medium); if (tip != null) { Spacer(Modifier.width(6.dp)); Info(tip) }
            Spacer(Modifier.weight(1f)); Txt(small, 11.5.sp, color = T.c.muted)
        }
        content()
    }
}

/** .sig — lista de detalhes (rótulo à esquerda, número à direita). */
@Composable
fun Sig(label: String, value: String, small: String? = null, tip: String? = null, last: Boolean = false) {
    Column {
        Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { Txt(label, 13.sp); if (tip != null) { Spacer(Modifier.width(6.dp)); Info(tip) } }
                Txt(value, 16.sp, FontWeight.Medium, family = Barlow, maxLines = 1)
            }
            if (small != null) Txt(small, 11.5.sp, color = T.c.muted, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(T.c.line))
    }
}

// ---------------- ⓘ explicações (.info e .tip) ----------------
@Composable
fun Info(key: String) {
    val tip = Tips[key] ?: return
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(15.dp).clip(CircleShape).border(1.3.dp, T.c.muted, CircleShape).clickable { open = !open },
            contentAlignment = Alignment.Center
        ) { Txt("i", 9.5.sp, FontWeight.SemiBold, T.c.muted) }
        if (open) Popup(offset = IntOffset(-20, 40), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
            Column(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(10.dp)).background(T.c.ink).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Txt(tip.first, 13.sp, FontWeight.Bold, T.c.scr)
                Spacer(Modifier.height(3.dp))
                Txt(tip.second, 13.sp, color = T.c.scr, lineHeight = 18.85.sp)
            }
        }
    }
}

/** Aviso curto (mesmo visual do .tip) em cima de um botão. */
@Composable
fun TipPopup(text: String, onDismiss: () -> Unit) {
    Popup(offset = IntOffset(0, -60), onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(10.dp)).background(T.c.ink).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Txt(text, 13.sp, color = T.c.scr, lineHeight = 18.85.sp)
        }
    }
}

// ---------------- gráfico de linha ----------------
/**
 * Desenha no sistema de coordenadas w×h escalado para a largura disponível,
 * mantendo textos e linhas proporcionais.
 */
@Composable
fun LineChart(
    data: List<Float>, min: Float, max: Float, color: Color, w: Float = 560f, h: Float = 120f,
    xLabels: List<String>? = null, zero: Boolean = false, fmt: (Float) -> String = { fmtAxis(it) },
) {
    val tm = rememberTextMeasurer()
    val line = T.c.line; val muted = T.c.muted
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val s = maxWidth.value / w
        Canvas(Modifier.fillMaxWidth().height((h * s).dp)) {
            val k = size.width / w
            val l = 36f; val r = 8f; val t = 8f; val b = if (xLabels != null) 20f else 8f
            val pw = w - l - r; val ph = h - t - b
            fun y(v: Float) = (t + ph * (max - v.coerceIn(min, max)) / (max - min)) * k
            fun x(i: Int) = (l + pw * i / (data.size - 1).coerceAtLeast(1)) * k
            val st = TextStyle(fontSize = (10.5f * s).sp, color = muted, fontFamily = Inter)
            listOf(max, (min + max) / 2, min).forEach { v ->
                drawLine(line, Offset(l * k, y(v)), Offset((w - r) * k, y(v)), 1f * k,
                    pathEffect = if (v == min) null else PathEffect.dashPathEffect(floatArrayOf(2f * k, 4f * k)))
                val lay = tm.measure(fmt(v), st)
                drawText(lay, topLeft = Offset((l - 6f) * k - lay.size.width, y(v) + 4f * k - lay.size.height * .8f))
            }
            if (zero && min < 0) drawLine(muted.copy(alpha = .5f), Offset(l * k, y(0f)), Offset((w - r) * k, y(0f)), 1f * k)
            xLabels?.forEachIndexed { i, sx ->
                val lay = tm.measure(I18n.t(sx), st)
                val xx = (l + pw * i / (xLabels.size - 1).coerceAtLeast(1)) * k
                val ox = when (i) { 0 -> 0f; xLabels.lastIndex -> -lay.size.width.toFloat(); else -> -lay.size.width / 2f }
                drawText(lay, topLeft = Offset(xx + ox, (h - 5f) * k - lay.size.height * .8f))
            }
            if (data.size < 2) return@Canvas
            val p = Path().apply { data.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
            val area = Path().apply { addPath(p); lineTo(x(data.lastIndex), y(min)); lineTo(x(0), y(min)); close() }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = .35f), color.copy(alpha = .03f)), t * k, (t + ph) * k))
            drawPath(p, color, style = Stroke(2f * k, cap = StrokeCap.Round))
            drawCircle(color, 3.5f * k, Offset(x(data.lastIndex), y(data.last())))
        }
    }
}

fun fmtAxis(v: Float): String = if (v == v.roundToInt().toFloat()) v.roundToInt().toString() else n1(v).replace(",", ".")

/**
 * Roleta: arrasta para cima ou para baixo (com impulso) e o valor do centro é escolhido ao parar.
 * [label] diz o texto de cada item; [rows] é quantas linhas aparecem (ímpar).
 */
@Composable
fun Wheel(count: Int, index: Int, label: (Int) -> String, onIndex: (Int) -> Unit, rows: Int = 5, modifier: Modifier = Modifier) {
    val rowH = 44.dp
    val rowPx = with(LocalDensity.current) { rowH.toPx() }
    val haptic = LocalHapticFeedback.current
    val bg = T.c.track
    val scope = rememberCoroutineScope()
    val pos = remember { Animatable(index.toFloat()) }
    val onPick by rememberUpdatedState(onIndex)
    val last = (count - 1).coerceAtLeast(0)
    val half = rows / 2
    LaunchedEffect(index) { if (pos.value != index.toFloat()) pos.animateTo(index.toFloat()) }
    Box(
        modifier.fillMaxWidth().height(rowH * rows).clip(RoundedCornerShape(12.dp)).background(T.c.track)
            .pointerInput(count) {
                val vt = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = { vt.resetTracking(); scope.launch { pos.stop() } },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        vt.addPosition(change.uptimeMillis, change.position)
                        scope.launch { pos.snapTo((pos.value - dy / rowPx).coerceIn(0f, last.toFloat())) }
                    },
                    onDragEnd = {
                        val vy = vt.calculateVelocity().y
                        val target = (pos.value - vy / rowPx * 0.25f).roundToInt().coerceIn(0, last)
                        scope.launch {
                            pos.animateTo(target.toFloat(), spring(stiffness = Spring.StiffnessMediumLow))
                            onPick(target)
                        }
                    },
                    onDragCancel = { scope.launch { pos.animateTo(pos.value.roundToInt().coerceIn(0, last).toFloat()) } },
                )
            },
    ) {
        // Destaque do valor escolhido, no centro.
        Box(Modifier.fillMaxWidth().padding(top = rowH * half).height(rowH).padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(10.dp)).background(T.c.card2))
        val p = pos.value
        val from = (floor(p).toInt() - half - 1).coerceAtLeast(0)
        val to = (ceil(p).toInt() + half + 1).coerceAtMost(last)
        for (i in from..to) {
            val d = i - p
            val a = abs(d)
            // Estilo do relógio: itens afastados ficam menores, mais apagados e inclinados como num cilindro.
            val rowsOff = half + d - 0.08f * d * a
            Box(
                Modifier.fillMaxWidth().height(rowH)
                    .offset { IntOffset(0, (rowsOff * rowPx).roundToInt()) }
                    .graphicsLayer {
                        val s = (1f - 0.14f * a).coerceIn(0.55f, 1f)
                        scaleX = s; scaleY = s
                        alpha = (1f - 0.32f * a).coerceIn(0f, 1f)
                        rotationX = -d * 24f
                        cameraDistance = 14f * density
                    },
                contentAlignment = Alignment.Center
            ) {
                val near = a < .5f
                Txt(
                    label(i), if (near) 22.sp else 18.sp,
                    if (near) FontWeight.SemiBold else FontWeight.Normal,
                    if (near) T.c.ink else T.c.muted, maxLines = 1,
                )
            }
        }
        // Bordas que somem: o topo e a base escurecem para o fundo.
        Box(
            Modifier.fillMaxWidth().height(rowH * rows).drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(listOf(bg, Color.Transparent, Color.Transparent, bg), 0f, size.height))
            }
        )
    }
    // Um tique de vibração a cada valor que passa pelo centro.
    LaunchedEffect(Unit) {
        snapshotFlow { pos.value.roundToInt() }.distinctUntilChanged().drop(1).collect {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
}

/**
 * Janela do app. O Dialog do Compose volta à densidade do sistema e perde a escala do
 * layout (1280 unidades); aqui a escala de fora é repassada para dentro da janela.
 */
@Composable
fun AppDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    Dialog(onDismissRequest = onDismissRequest) {
        CompositionLocalProvider(LocalDensity provides d) { content() }
    }
}

/** Roleta dentro de uma janela: Cancelar, ou Usar o valor do centro. */
@Composable
fun WheelDialog(
    title: String, count: Int, index: Int, label: (Int) -> String, onPick: (Int) -> Unit, onDismiss: () -> Unit,
    footer: @Composable ColumnScope.() -> Unit = {},
) {
    var cur by remember(index) { mutableStateOf(index) }
    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(340.dp).clip(RoundedCornerShape(14.dp)).background(T.c.card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Txt(title, 16.sp, FontWeight.Medium)
            Wheel(count, index, label, { cur = it })
            footer()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ghost("Cancelar", modifier = Modifier.weight(1f), onClick = onDismiss)
                Ghost("Usar", pri = true, modifier = Modifier.weight(1f)) { onPick(cur) }
            }
        }
    }
}

/** Valor em reais com duas roletas separadas: reais (0 a maxReais) e centavos (00 a 99). */
@Composable
fun PriceWheel(value: Double, maxReais: Int, rows: Int = 3, onValue: (Double) -> Unit) {
    val total = Math.round(value.coerceIn(0.0, maxReais + 0.99) * 100).toInt()
    var reais by remember { mutableStateOf(total / 100) }
    var cents by remember { mutableStateOf(total % 100) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Txt("R$", 15.sp, color = T.c.muted)
        Wheel(maxReais + 1, reais, { "$it" }, { reais = it; onValue(reais + cents / 100.0) }, rows = rows, modifier = Modifier.weight(1f))
        Txt(",", 22.sp, FontWeight.SemiBold)
        Wheel(100, cents, { "%02d".format(it) }, { cents = it; onValue(reais + cents / 100.0) }, rows = rows, modifier = Modifier.weight(1f))
    }
}

/** Janela com [PriceWheel]: Cancelar, ou Usar o valor escolhido. */
@Composable
fun PriceWheelDialog(title: String, value: Double, maxReais: Int, onPick: (Double) -> Unit, onDismiss: () -> Unit) {
    var cur by remember { mutableStateOf(value) }
    AppDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(340.dp).clip(RoundedCornerShape(14.dp)).background(T.c.card).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Txt(title, 16.sp, FontWeight.Medium)
            PriceWheel(value, maxReais, rows = 5) { cur = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ghost("Cancelar", modifier = Modifier.weight(1f), onClick = onDismiss)
                Ghost("Usar", pri = true, modifier = Modifier.weight(1f)) { onPick(cur) }
            }
        }
    }
}

/** Cabeçalho que abre e fecha um bloco (para deixar as telas menos cheias). */
@Composable
fun Expander(title: String, open: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Txt(title, 14.sp, FontWeight.Medium, modifier = Modifier.weight(1f))
            Txt(if (open) "▴" else "▾", 14.sp, color = T.c.muted)
        }
        if (open) Column(content = content)
    }
}

@Suppress("unused") private val noIndication = MutableInteractionSource()
