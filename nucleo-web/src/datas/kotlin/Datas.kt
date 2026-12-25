@file:Suppress("PackageDirectoryMismatch")

package java.time

import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.format.months
import java.util.Locale

/*
 * Só o pedaço de java.time que o motor usa, para ele compilar no navegador sem mudar uma linha.
 * As contas de calendário são conferidas contra o calendário do JavaScript em teste/datas.mjs.
 */

private fun floorDiv(a: Long, b: Long): Long = a.floorDiv(b)

private fun pad(n: Int, size: Int) = n.toString().padStart(size, '0')

private fun leap(year: Int) = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

private fun daysIn(year: Int, month: Int) = when (month) { 2 -> if (leap(year)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }

class DateTimeException(message: String) : RuntimeException(message)

enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY; val value get() = ordinal + 1 }

enum class Month { JANUARY, FEBRUARY, MARCH, APRIL, MAY, JUNE, JULY, AUGUST, SEPTEMBER, OCTOBER, NOVEMBER, DECEMBER;
    val value get() = ordinal + 1
    @Suppress("UNUSED_PARAMETER") fun getDisplayName(style: TextStyle, locale: Locale) = months[ordinal]
}

class LocalDate private constructor(val year: Int, val monthValue: Int, val dayOfMonth: Int) : Comparable<LocalDate> {
    val month get() = Month.entries[monthValue - 1]
    val dayOfWeek get() = DayOfWeek.entries[(toEpochDay() + 3).mod(7L).toInt()]
    val dayOfYear get() = (1 until monthValue).sumOf { daysIn(year, it) } + dayOfMonth
    fun lengthOfMonth() = daysIn(year, monthValue)
    fun lengthOfYear() = if (leap(year)) 366 else 365
    fun isLeapYear() = leap(year)

    fun toEpochDay(): Long {
        val y = (if (monthValue <= 2) year - 1 else year).toLong()
        val era = floorDiv(y, 400)
        val yoe = y - era * 400
        val doy = (153 * (monthValue + (if (monthValue > 2) -3 else 9)) + 2) / 5 + dayOfMonth - 1
        return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468
    }

    fun plusDays(days: Long) = ofEpochDay(toEpochDay() + days)
    fun minusDays(days: Long) = plusDays(-days)
    fun plusWeeks(weeks: Long) = plusDays(weeks * 7)
    fun minusWeeks(weeks: Long) = plusDays(-weeks * 7)
    fun plusMonths(months: Long): LocalDate = YearMonth.from(this).plusMonths(months).let { it.atDay(minOf(dayOfMonth, it.lengthOfMonth())) }
    fun minusMonths(months: Long) = plusMonths(-months)
    fun plusYears(years: Long) = plusMonths(years * 12)
    fun minusYears(years: Long) = plusYears(-years)
    fun withDayOfMonth(day: Int) = of(year, monthValue, day)
    fun format(f: DateTimeFormatter) = f.format(this)
    fun isBefore(other: LocalDate) = this < other
    fun isAfter(other: LocalDate) = this > other

    override fun compareTo(other: LocalDate) = compareValuesBy(this, other, { it.year }, { it.monthValue }, { it.dayOfMonth })
    override fun equals(other: Any?) = other is LocalDate && compareTo(other) == 0
    override fun hashCode() = year * 10000 + monthValue * 100 + dayOfMonth
    override fun toString() = "${pad(year, 4)}-${pad(monthValue, 2)}-${pad(dayOfMonth, 2)}"

    companion object {
        /** Longe o bastante para ser antes de tudo; o do Java não cabe nas contas daqui. */
        val MIN = LocalDate(-9999, 1, 1)
        fun of(year: Int, month: Int, day: Int): LocalDate {
            if (month !in 1..12 || day !in 1..daysIn(year, month)) throw DateTimeException("Data inválida: $year-$month-$day")
            return LocalDate(year, month, day)
        }

        fun ofEpochDay(day: Long): LocalDate {
            val z = day + 719468
            val era = floorDiv(z, 146097)
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val month = (if (mp < 10) mp + 3 else mp - 9).toInt()
            return LocalDate((yoe + era * 400 + (if (month <= 2) 1 else 0)).toInt(), month, (doy - (153 * mp + 2) / 5 + 1).toInt())
        }

        fun parse(text: String): LocalDate {
            if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(text)) throw DateTimeException("Data inválida: $text")
            return text.split("-").let { (y, m, d) -> of(y.toInt(), m.toInt(), d.toInt()) }
        }
    }
}

class YearMonth private constructor(val year: Int, val monthValue: Int) : Comparable<YearMonth> {
    val month get() = Month.entries[monthValue - 1]
    internal val index get() = year * 12L + monthValue - 1
    fun lengthOfMonth() = daysIn(year, monthValue)
    fun atDay(day: Int) = LocalDate.of(year, monthValue, day)
    fun atEndOfMonth() = atDay(lengthOfMonth())
    fun plusMonths(months: Long) = (index + months).let { YearMonth(floorDiv(it, 12).toInt(), it.mod(12L).toInt() + 1) }
    fun minusMonths(months: Long) = plusMonths(-months)
    fun plusYears(years: Long) = plusMonths(years * 12)
    fun minusYears(years: Long) = plusMonths(-years * 12)
    fun isBefore(other: YearMonth) = this < other
    fun isAfter(other: YearMonth) = this > other

    override fun compareTo(other: YearMonth) = index.compareTo(other.index)
    override fun equals(other: Any?) = other is YearMonth && index == other.index
    override fun hashCode() = index.toInt()
    override fun toString() = "${pad(year, 4)}-${pad(monthValue, 2)}"

    companion object {
        fun of(year: Int, month: Int): YearMonth {
            if (month !in 1..12) throw DateTimeException("Mês inválido: $month")
            return YearMonth(year, month)
        }
        fun from(date: LocalDate) = YearMonth(date.year, date.monthValue)
        fun parse(text: String): YearMonth {
            if (!Regex("\\d{4}-\\d{2}").matches(text)) throw DateTimeException("Mês inválido: $text")
            return text.split("-").let { (y, m) -> of(y.toInt(), m.toInt()) }
        }
    }
}
