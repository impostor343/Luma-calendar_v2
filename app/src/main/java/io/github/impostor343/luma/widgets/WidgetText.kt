package io.github.impostor343.luma.widgets

import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan

/** Widget text with a line through it when the item is completed. RemoteViews accepts styled text. */
fun struckText(text: String, done: Boolean): CharSequence {
    if (!done) return text
    return SpannableString(text).apply {
        setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
    }
}
