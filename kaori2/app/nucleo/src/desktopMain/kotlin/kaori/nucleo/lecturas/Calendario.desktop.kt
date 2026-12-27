package kaori.nucleo.lecturas

import java.time.Instant
import java.time.ZoneId

actual fun desfaseLocalSegundos(epochSegundos: Long): Int =
    ZoneId.systemDefault().rules.getOffset(Instant.ofEpochSecond(epochSegundos)).totalSeconds
