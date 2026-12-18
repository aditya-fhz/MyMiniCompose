package com.example.minicompose.engine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed class AlignmentSpec {
    data class HorizontalOnly(val value: Alignment.Horizontal) : AlignmentSpec()
    data class VerticalOnly(val value: Alignment.Vertical) : AlignmentSpec()
    data class BoxOnly(val value: Alignment) : AlignmentSpec()
}

sealed class ArrangementSpec {
    data class Both(val value: Arrangement.HorizontalOrVertical) : ArrangementSpec()
    data class VerticalOnly(val value: Arrangement.Vertical) : ArrangementSpec()
    data class HorizontalOnly(val value: Arrangement.Horizontal) : ArrangementSpec()
}

data object ColorNamespace
data object FontWeightNamespace
data object TextAlignNamespace
data object AlignmentNamespace
data object ArrangementNamespace
data object ModifierRoot

data class ResolvedArgs(
    val positional: List<Any?>,
    val named: Map<String, Any?>,
    val trailingLambda: Closure?,
) {
    fun get(index: Int, name: String): Any? = named[name] ?: positional.getOrNull(index)
}

object Bindings {
    val composableComponents = setOf(
        "Text",
        "Button",
        "OutlinedButton",
        "TextButton",
        "Column",
        "Row",
        "Box",
        "Spacer",
        "Card",
        "Surface",
        "OutlinedTextField",
        "TextField",
        "Checkbox",
        "Switch",
        "RadioButton",
        "Slider",
        "HorizontalDivider",
    )

    fun resolveTopLevelNamespace(name: String): Any? = when (name) {
        "Color" -> ColorNamespace
        "FontWeight" -> FontWeightNamespace
        "TextAlign" -> TextAlignNamespace
        "Alignment" -> AlignmentNamespace
        "Arrangement" -> ArrangementNamespace
        "Modifier" -> ModifierRoot
        "CircleShape" -> CircleShape
        "RectangleShape" -> RectangleShape
        else -> null
    }

    fun resolveMember(target: Any?, member: String, pos: SourcePos): Any? = when (target) {
        ColorNamespace -> resolveColor(member, pos)
        FontWeightNamespace -> resolveFontWeight(member, pos)
        TextAlignNamespace -> resolveTextAlign(member, pos)
        AlignmentNamespace -> resolveAlignment(member, pos)
        ArrangementNamespace -> resolveArrangement(member, pos)
        else -> throw RuntimeEvalException("Properti '$member' tidak dikenali.", pos.line, pos.column)
    }

    private fun resolveColor(name: String, pos: SourcePos): Color = when (name) {
        "Black" -> Color.Black
        "DarkGray" -> Color.DarkGray
        "Gray" -> Color.Gray
        "LightGray" -> Color.LightGray
        "White" -> Color.White
        "Red" -> Color.Red
        "Green" -> Color.Green
        "Blue" -> Color.Blue
        "Yellow" -> Color.Yellow
        "Cyan" -> Color.Cyan
        "Magenta" -> Color.Magenta
        "Transparent" -> Color.Transparent
        "Unspecified" -> Color.Unspecified
        "Orange" -> Color(0xFFFF9800)
        "Purple" -> Color(0xFF9C27B0)
        "Pink" -> Color(0xFFE91E63)
        "Teal" -> Color(0xFF009688)
        "Amber" -> Color(0xFFFFC107)
        "Indigo" -> Color(0xFF3F51B5)
        else -> throw RuntimeEvalException("Warna Color.$name tidak didukung.", pos.line, pos.column)
    }

    private fun resolveFontWeight(name: String, pos: SourcePos): FontWeight = when (name) {
        "Thin", "W100" -> FontWeight.Thin
        "ExtraLight", "W200" -> FontWeight.ExtraLight
        "Light", "W300" -> FontWeight.Light
        "Normal", "W400" -> FontWeight.Normal
        "Medium", "W500" -> FontWeight.Medium
        "SemiBold", "W600" -> FontWeight.SemiBold
        "Bold", "W700" -> FontWeight.Bold
        "ExtraBold", "W800" -> FontWeight.ExtraBold
        "Black", "W900" -> FontWeight.Black
        else -> throw RuntimeEvalException("FontWeight.$name tidak didukung.", pos.line, pos.column)
    }

    private fun resolveTextAlign(name: String, pos: SourcePos): TextAlign = when (name) {
        "Left" -> TextAlign.Left
        "Right" -> TextAlign.Right
        "Center" -> TextAlign.Center
        "Justify" -> TextAlign.Justify
        "Start" -> TextAlign.Start
        "End" -> TextAlign.End
        else -> throw RuntimeEvalException("TextAlign.$name tidak didukung.", pos.line, pos.column)
    }

    private fun resolveAlignment(name: String, pos: SourcePos): AlignmentSpec = when (name) {
        "CenterHorizontally" -> AlignmentSpec.HorizontalOnly(Alignment.CenterHorizontally)
        "Start" -> AlignmentSpec.HorizontalOnly(Alignment.Start)
        "End" -> AlignmentSpec.HorizontalOnly(Alignment.End)
        "CenterVertically" -> AlignmentSpec.VerticalOnly(Alignment.CenterVertically)
        "Top" -> AlignmentSpec.VerticalOnly(Alignment.Top)
        "Bottom" -> AlignmentSpec.VerticalOnly(Alignment.Bottom)
        "TopStart" -> AlignmentSpec.BoxOnly(Alignment.TopStart)
        "TopCenter" -> AlignmentSpec.BoxOnly(Alignment.TopCenter)
        "TopEnd" -> AlignmentSpec.BoxOnly(Alignment.TopEnd)
        "CenterStart" -> AlignmentSpec.BoxOnly(Alignment.CenterStart)
        "Center" -> AlignmentSpec.BoxOnly(Alignment.Center)
        "CenterEnd" -> AlignmentSpec.BoxOnly(Alignment.CenterEnd)
        "BottomStart" -> AlignmentSpec.BoxOnly(Alignment.BottomStart)
        "BottomCenter" -> AlignmentSpec.BoxOnly(Alignment.BottomCenter)
        "BottomEnd" -> AlignmentSpec.BoxOnly(Alignment.BottomEnd)
        else -> throw RuntimeEvalException("Alignment.$name tidak didukung.", pos.line, pos.column)
    }

    private fun resolveArrangement(name: String, pos: SourcePos): ArrangementSpec = when (name) {
        "Center" -> ArrangementSpec.Both(Arrangement.Center)
        "Top" -> ArrangementSpec.VerticalOnly(Arrangement.Top)
        "Bottom" -> ArrangementSpec.VerticalOnly(Arrangement.Bottom)
        "Start" -> ArrangementSpec.HorizontalOnly(Arrangement.Start)
        "End" -> ArrangementSpec.HorizontalOnly(Arrangement.End)
        "SpaceBetween" -> ArrangementSpec.Both(Arrangement.SpaceBetween)
        "SpaceAround" -> ArrangementSpec.Both(Arrangement.SpaceAround)
        "SpaceEvenly" -> ArrangementSpec.Both(Arrangement.SpaceEvenly)
        else -> throw RuntimeEvalException("Arrangement.$name tidak didukung.", pos.line, pos.column)
    }

    fun callArrangementMethod(name: String, args: ResolvedArgs, pos: SourcePos): ArrangementSpec = when (name) {
        "spacedBy" -> {
            val space = args.get(0, "space")
            val dp = asDp(space, "space", pos)
            ArrangementSpec.Both(Arrangement.spacedBy(dp))
        }
        else -> throw RuntimeEvalException("Method Arrangement.$name() tidak didukung.", pos.line, pos.column)
    }

    fun callColorConstructor(args: ResolvedArgs, pos: SourcePos): Color {
        val count = args.positional.size + args.named.size
        return when {
            count == 1 -> {
                val raw = args.get(0, "color")
                when (raw) {
                    is Long -> Color(raw)
                    is Int -> Color(raw.toLong() and 0xFFFFFFFFL)
                    else -> throw RuntimeEvalException(
                        "Color() membutuhkan nilai hex seperti Color(0xFF2196F3).",
                        pos.line,
                        pos.column,
                    )
                }
            }
            count == 3 || count == 4 -> {
                val r = args.get(0, "red")
                val g = args.get(1, "green")
                val b = args.get(2, "blue")
                val a = args.get(3, "alpha")
                if (r is Float || g is Float || b is Float || r is Double || g is Double || b is Double) {
                    Color(
                        red = asFloat(r, "red", pos),
                        green = asFloat(g, "green", pos),
                        blue = asFloat(b, "blue", pos),
                        alpha = if (a != null) asFloat(a, "alpha", pos) else 1f,
                    )
                } else {
                    Color(
                        red = asInt(r, "red", pos),
                        green = asInt(g, "green", pos),
                        blue = asInt(b, "blue", pos),
                        alpha = if (a != null) asInt(a, "alpha", pos) else 255,
                    )
                }
            }
            else -> throw RuntimeEvalException("Jumlah argumen Color() tidak valid.", pos.line, pos.column)
        }
    }

    fun callRoundedCornerShape(args: ResolvedArgs, pos: SourcePos): RoundedCornerShape {
        val named = args.named
        if (named.containsKey("topStart") || named.containsKey("topEnd") ||
            named.containsKey("bottomStart") || named.containsKey("bottomEnd")
        ) {
            return RoundedCornerShape(
                topStart = named["topStart"]?.let { asDp(it, "topStart", pos) } ?: 0.dp,
                topEnd = named["topEnd"]?.let { asDp(it, "topEnd", pos) } ?: 0.dp,
                bottomEnd = named["bottomEnd"]?.let { asDp(it, "bottomEnd", pos) } ?: 0.dp,
                bottomStart = named["bottomStart"]?.let { asDp(it, "bottomStart", pos) } ?: 0.dp,
            )
        }
        val size = args.get(0, "size")
        return when (size) {
            is Dp -> RoundedCornerShape(size)
            is Number -> RoundedCornerShape(size.toFloat().dp)
            else -> throw RuntimeEvalException(
                "RoundedCornerShape() membutuhkan ukuran Dp, contoh: RoundedCornerShape(16.dp).",
                pos.line,
                pos.column,
            )
        }
    }

    fun applyModifier(
        base: Modifier,
        method: String,
        args: ResolvedArgs,
        pos: SourcePos,
        invokeCallback: (Closure) -> Unit,
    ): Modifier = when (method) {
        "fillMaxSize" -> {
            val fraction = args.get(0, "fraction")?.let { asFloat(it, "fraction", pos) } ?: 1f
            base.fillMaxSize(fraction)
        }
        "fillMaxWidth" -> {
            val fraction = args.get(0, "fraction")?.let { asFloat(it, "fraction", pos) } ?: 1f
            base.fillMaxWidth(fraction)
        }
        "fillMaxHeight" -> {
            val fraction = args.get(0, "fraction")?.let { asFloat(it, "fraction", pos) } ?: 1f
            base.fillMaxHeight(fraction)
        }
        "width" -> {
            val dp = asDp(args.get(0, "width"), "width", pos)
            base.width(dp)
        }
        "height" -> {
            val dp = asDp(args.get(0, "height"), "height", pos)
            base.height(dp)
        }
        "size" -> {
            val w = args.get(0, "width") ?: args.get(0, "size")
            val h = args.get(1, "height")
            if (h != null) {
                base.size(asDp(w, "width", pos), asDp(h, "height", pos))
            } else {
                base.size(asDp(w, "size", pos))
            }
        }
        "padding" -> {
            val named = args.named
            when {
                named.containsKey("horizontal") || named.containsKey("vertical") -> {
                    val h = named["horizontal"]?.let { asDp(it, "horizontal", pos) } ?: 0.dp
                    val v = named["vertical"]?.let { asDp(it, "vertical", pos) } ?: 0.dp
                    base.padding(horizontal = h, vertical = v)
                }
                named.containsKey("start") || named.containsKey("top") ||
                    named.containsKey("end") || named.containsKey("bottom") -> {
                    base.padding(
                        start = named["start"]?.let { asDp(it, "start", pos) } ?: 0.dp,
                        top = named["top"]?.let { asDp(it, "top", pos) } ?: 0.dp,
                        end = named["end"]?.let { asDp(it, "end", pos) } ?: 0.dp,
                        bottom = named["bottom"]?.let { asDp(it, "bottom", pos) } ?: 0.dp,
                    )
                }
                args.positional.size == 2 -> {
                    base.padding(
                        horizontal = asDp(args.positional[0], "horizontal", pos),
                        vertical = asDp(args.positional[1], "vertical", pos),
                    )
                }
                args.positional.size == 4 -> {
                    base.padding(
                        start = asDp(args.positional[0], "start", pos),
                        top = asDp(args.positional[1], "top", pos),
                        end = asDp(args.positional[2], "end", pos),
                        bottom = asDp(args.positional[3], "bottom", pos),
                    )
                }
                else -> {
                    val all = args.get(0, "all")
                    base.padding(asDp(all, "all", pos))
                }
            }
        }
        "background" -> {
            val color = asColor(args.get(0, "color"), "color", pos)
            val shape = args.get(1, "shape")?.let { asShape(it, "shape", pos) } ?: RectangleShape
            base.background(color = color, shape = shape)
        }
        "border" -> {
            val width = asDp(args.get(0, "width"), "width", pos)
            val color = asColor(args.get(1, "color"), "color", pos)
            val shape = args.get(2, "shape")?.let { asShape(it, "shape", pos) } ?: RectangleShape
            base.border(width = width, color = color, shape = shape)
        }
        "clip" -> {
            val shape = asShape(args.get(0, "shape"), "shape", pos)
            base.clip(shape)
        }
        "alpha" -> {
            val value = asFloat(args.get(0, "alpha"), "alpha", pos).coerceIn(0f, 1f)
            base.alpha(value)
        }
        "clickable" -> {
            val enabled = args.named["enabled"]?.let { asBoolean(it, "enabled", pos) } ?: true
            val onClick = args.trailingLambda ?: (args.named["onClick"] as? Closure)
                ?: throw RuntimeEvalException(
                    "Modifier.clickable membutuhkan lambda, contoh: Modifier.clickable { count++ }.",
                    pos.line,
                    pos.column,
                )
            base.clickable(enabled = enabled) { invokeCallback(onClick) }
        }
        else -> throw RuntimeEvalException("Modifier.$method() tidak didukung.", pos.line, pos.column)
    }

    fun toHorizontalAlignment(value: Any?, pos: SourcePos): Alignment.Horizontal = when (value) {
        is AlignmentSpec.HorizontalOnly -> value.value
        else -> throw RuntimeEvalException(
            "horizontalAlignment untuk Column membutuhkan Alignment.Start, Alignment.CenterHorizontally, atau Alignment.End.",
            pos.line,
            pos.column,
        )
    }

    fun toVerticalAlignment(value: Any?, pos: SourcePos): Alignment.Vertical = when (value) {
        is AlignmentSpec.VerticalOnly -> value.value
        else -> throw RuntimeEvalException(
            "verticalAlignment untuk Row membutuhkan Alignment.Top, Alignment.CenterVertically, atau Alignment.Bottom.",
            pos.line,
            pos.column,
        )
    }

    fun toBoxAlignment(value: Any?, pos: SourcePos): Alignment = when (value) {
        is AlignmentSpec.BoxOnly -> value.value
        else -> throw RuntimeEvalException(
            "contentAlignment untuk Box membutuhkan Alignment.Center, Alignment.TopStart, dsb.",
            pos.line,
            pos.column,
        )
    }

    fun toVerticalArrangement(value: Any?, pos: SourcePos): Arrangement.Vertical = when (value) {
        is ArrangementSpec.VerticalOnly -> value.value
        is ArrangementSpec.Both -> value.value
        else -> throw RuntimeEvalException(
            "verticalArrangement untuk Column membutuhkan Arrangement.Top, Bottom, Center, SpaceBetween, atau spacedBy().",
            pos.line,
            pos.column,
        )
    }

    fun toHorizontalArrangement(value: Any?, pos: SourcePos): Arrangement.Horizontal = when (value) {
        is ArrangementSpec.HorizontalOnly -> value.value
        is ArrangementSpec.Both -> value.value
        else -> throw RuntimeEvalException(
            "horizontalArrangement untuk Row membutuhkan Arrangement.Start, End, Center, SpaceBetween, atau spacedBy().",
            pos.line,
            pos.column,
        )
    }

    fun asModifier(value: Any?, pos: SourcePos): Modifier = when (value) {
        null, ModifierRoot -> Modifier
        is Modifier -> value
        else -> throw RuntimeEvalException("Nilai modifier tidak valid.", pos.line, pos.column)
    }

    fun asDp(value: Any?, name: String, pos: SourcePos): Dp = when (value) {
        is Dp -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan nilai Dp (contoh: 16.dp).", pos.line, pos.column)
    }

    fun asSp(value: Any?, name: String, pos: SourcePos): TextUnit = when (value) {
        is TextUnit -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan nilai TextUnit (contoh: 16.sp).", pos.line, pos.column)
    }

    fun asColor(value: Any?, name: String, pos: SourcePos): Color = when (value) {
        is Color -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan nilai Color.", pos.line, pos.column)
    }

    fun asShape(value: Any?, name: String, pos: SourcePos): Shape = when (value) {
        is Shape -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan Shape (contoh: RoundedCornerShape(16.dp)).", pos.line, pos.column)
    }

    fun asFontWeight(value: Any?, name: String, pos: SourcePos): FontWeight = when (value) {
        is FontWeight -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan FontWeight.", pos.line, pos.column)
    }

    fun asTextAlign(value: Any?, name: String, pos: SourcePos): TextAlign = when (value) {
        is TextAlign -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan TextAlign.", pos.line, pos.column)
    }

    fun asFloat(value: Any?, name: String, pos: SourcePos): Float = when (value) {
        is Number -> value.toFloat()
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan angka (Float).", pos.line, pos.column)
    }

    fun asInt(value: Any?, name: String, pos: SourcePos): Int = when (value) {
        is Number -> value.toInt()
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan bilangan bulat (Int).", pos.line, pos.column)
    }

    fun asBoolean(value: Any?, name: String, pos: SourcePos): Boolean = when (value) {
        is Boolean -> value
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan Boolean (true/false).", pos.line, pos.column)
    }

    @Suppress("UNCHECKED_CAST")
    fun asFloatRange(value: Any?, name: String, pos: SourcePos): ClosedFloatingPointRange<Float> = when (value) {
        is ClosedFloatingPointRange<*> -> {
            val start = (value.start as Number).toFloat()
            val end = (value.endInclusive as Number).toFloat()
            start..end
        }
        is IntRange -> value.first.toFloat()..value.last.toFloat()
        else -> throw RuntimeEvalException("Parameter '$name' membutuhkan range (contoh: 0f..1f).", pos.line, pos.column)
    }
}
