package io.github.impostor343.luma.domain

import java.time.ZoneId

/** The one place the app reads the device time zone. Every screen and worker uses this. */
object LumaTime {
    fun zone(): ZoneId = ZoneId.systemDefault()
}
