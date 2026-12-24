package com.myagkov.whenthen

import android.app.Activity
import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.text.format.DateFormat
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.myagkov.whenthen.data.Store
import com.myagkov.whenthen.event.Notifier
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Мова застосунку: як у телефоні або вибрана в налаштуваннях. Невідома мова – англійська. */
object Language {
    /** Коди й назви самими мовами. Ті самі коди – у res/xml/locales.xml і в папках values-*. */
    val ALL = listOf(
        "en" to "English", "uk" to "Українська", "cs" to "Čeština", "de" to "Deutsch",
        "es" to "Español", "fr" to "Français", "it" to "Italiano", "pl" to "Polski",
        "pt" to "Português", "ro" to "Română", "tr" to "Türkçe",
    )

    private lateinit var app: Application

    /** Звідки беремо тексти. До Android 13 вибрану мову підставляємо самі. */
    lateinit var context: Context
        private set

    fun init(application: Application) {
        app = application
        refresh()
    }

    /** Код вибраної мови; порожній – як у телефоні. */
    fun chosen(): String {
        val tag = if (Build.VERSION.SDK_INT >= 33) {
            app.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags()
        } else {
            Store.language
        }
        return tag.substringBefore(',').substringBefore('-')
    }

    fun choose(activity: Activity, tag: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            // Android сам перезапустить екран і покаже цей вибір у налаштуваннях телефона.
            app.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            Store.language = tag
            refresh()
            Notifier.createChannels(app)
            activity.recreate()
        }
    }

    private fun refresh() {
        val tag = if (Build.VERSION.SDK_INT >= 33) "" else Store.language
        context = if (tag.isEmpty()) app else app.createConfigurationContext(
            Configuration(app.resources.configuration).apply { setLocale(Locale(tag, country())) }
        )
    }

    /** Країна телефона, а не вибраної мови: від неї залежать милі й перший день тижня. */
    fun country(): String {
        val phone = if (Build.VERSION.SDK_INT >= 33) {
            app.getSystemService(LocaleManager::class.java).systemLocales
        } else {
            Resources.getSystem().configuration.locales
        }
        return if (phone.isEmpty) "" else phone[0].country
    }

    /** Мова текстів, які людина бачить насправді, разом із країною телефона. */
    fun locale(): Locale = Locale(tr(R.string.lang), country())
}

fun tr(@StringRes id: Int, vararg args: String): String =
    if (args.isEmpty()) Language.context.getString(id) else Language.context.getString(id, *args)

fun trCount(@PluralsRes id: Int, count: Int): String =
    Language.context.resources.getQuantityString(id, count, count)

private fun format(skeleton: String, date: Date): String {
    val locale = Language.locale()
    val hours = if (DateFormat.is24HourFormat(Language.context)) "Hm" else "hm"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton + hours), locale).format(date)
}

fun timeText(time: Long): String = format("", Date(time))

fun dateTimeText(time: Long): String = format("dMMM", Date(time))

/** [minutes] від початку доби. */
fun clockText(minutes: Int): String = format(
    "",
    Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }.time,
)

/** Дні тижня (1 – понеділок) у звичному для країни порядку. */
fun weekDays(): List<Pair<Int, String>> {
    val locale = Language.locale()
    val first = WeekFields.of(locale).firstDayOfWeek
    return (0L..6L).map { shift ->
        val day: DayOfWeek = first.plus(shift)
        day.value to day.getDisplayName(TextStyle.SHORT_STANDALONE, locale)
            .replaceFirstChar { it.titlecase(locale) }
    }
}

private val MILES = setOf("US", "LR")

fun distanceText(meters: Int): String {
    val number = NumberFormat.getNumberInstance(Language.locale()).apply { maximumFractionDigits = 2 }
    if (Language.country() in MILES) {
        val feet = meters * 3.28084
        return if (feet < 1000) tr(R.string.dist_ft, number.format((feet / 10).roundToInt() * 10L))
        else tr(R.string.dist_mi, number.format(feet / 5280))
    }
    return if (meters < 1000) tr(R.string.dist_m, number.format(meters.toLong()))
    else tr(R.string.dist_km, number.format(meters / 1000.0))
}

fun errorText(meters: Int): String = "±" + distanceText(meters)
