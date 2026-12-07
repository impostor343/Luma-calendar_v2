package io.github.impostor343.luma.ui.components

import io.github.impostor343.luma.domain.LumaTime
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats a saved epoch-millisecond timestamp as local time, e.g. "8:37 AM". */
fun formatEpochTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(LumaTime.zone()).toLocalTime()
        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
