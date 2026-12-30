package dev.blahaj.apollo.ui.events

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Material DatePicker reports the chosen day as UTC midnight millis. Converting it through the
 * device zone would shift the date in negative-offset zones, so both directions stay in UTC.
 */
fun datePickerUtcMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun localDateFromPickerUtcMillis(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

fun epochSecondsFor(date: LocalDate, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
    date.atTime(hour, minute).atZone(zone).toEpochSecond()

/** The next full hour strictly after [nowSeconds], in the local zone. */
fun nextFullHour(nowSeconds: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime {
    val now = Instant.ofEpochSecond(nowSeconds).atZone(zone).toLocalDateTime()
    val plusHour = now.plusHours(1)
    return plusHour.withMinute(0).withSecond(0).withNano(0)
}
