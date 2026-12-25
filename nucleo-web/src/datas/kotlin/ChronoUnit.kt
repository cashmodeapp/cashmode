@file:Suppress("PackageDirectoryMismatch")

package java.time.temporal

import java.time.LocalDate
import java.time.YearMonth

enum class ChronoUnit {
    DAYS, WEEKS, MONTHS, YEARS;

    /** Como no Java: mês incompleto não conta. */
    fun between(from: LocalDate, to: LocalDate): Long = when (this) {
        DAYS -> to.toEpochDay() - from.toEpochDay()
        WEEKS -> (to.toEpochDay() - from.toEpochDay()) / 7
        MONTHS -> ((to.year * 12L + to.monthValue) * 32 + to.dayOfMonth - (from.year * 12L + from.monthValue) * 32 - from.dayOfMonth) / 32
        YEARS -> MONTHS.between(from, to) / 12
    }

    fun between(from: YearMonth, to: YearMonth): Long = ((to.year - from.year) * 12L + to.monthValue - from.monthValue).let {
        when (this) { MONTHS -> it; YEARS -> it / 12; else -> error("sem sentido entre meses") }
    }
}
