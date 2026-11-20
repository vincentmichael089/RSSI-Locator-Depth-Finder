package io.github.vincentmichael089.rssidepth.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private const val MARKER = "\u0001"

/**
 * A "label: value" string resource (one %1$s) where the value is bold with tabular digits and the
 * label stays regular, so the number reads before the word ("Accuracy: **+/-4 m**").
 */
@Composable
fun emphasizedValue(resId: Int, value: String): AnnotatedString {
    val template = stringResource(resId, MARKER)
    return buildAnnotatedString {
        val at = template.indexOf(MARKER)
        if (at < 0) {
            append(template)
        } else {
            append(template.substring(0, at))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")) { append(value) }
            append(template.substring(at + MARKER.length))
        }
    }
}
