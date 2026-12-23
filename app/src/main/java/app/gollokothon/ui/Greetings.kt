package app.gollokothon.ui

import java.util.Calendar
import kotlin.random.Random

/** Friendly one-liners for the home header, picked by time of day (and sometimes day of week) each time the app opens. */
object Greetings {
    private val lateNight = listOf(
        "Hello, Night Owl", "Still up? Story time", "Midnight tales await", "The quiet hours",
        "Shh... stories are awake", "Moonlight and a tale", "Can't sleep? Listen",
        "Owls approve of this", "Night shift: stories", "The city sleeps, we listen",
    )
    private val dawn = listOf(
        "Early bird, hello!", "Sunrise and stories", "শুভ সকাল!", "Fresh dawn, fresh tale",
        "Tea and a tale?", "Birdsong, then a story", "The day is still new", "Up with the sun",
    )
    private val morning = listOf(
        "Good morning!", "A tale with your chai?", "Morning commute stories?", "Rise, shine, listen",
        "Start the day with a story", "Breakfast and a book?", "শুভ সকাল, গল্পপ্রেমী", "Hello, bright and early",
    )
    private val midday = listOf(
        "Lunch break tale?", "Good afternoon!", "A story for the midday lull", "শুভ দুপুর",
        "Take five, take a story", "Sun's high, stories higher", "Rice, rest, and a tale",
    )
    private val afternoon = listOf(
        "Golden hour listening", "Tea time, tale time", "Snack time, story time",
        "Lazy afternoon, perfect", "Soft light, soft stories", "The afternoon is yours",
    )
    private val evening = listOf(
        "Good evening!", "Unwind with a tale", "শুভ সন্ধ্যা", "Dusk and a good story",
        "Welcome home, listener", "Lights on, story on", "The day deserves a story",
    )
    private val night = listOf(
        "Hello, Night Owl", "Time to wind down", "Lights low, story on", "শুভ রাত্রি, গল্প শুনবে?",
        "Cosy up, press play", "A story before bed?", "The night is young", "Blanket, tea, tale",
    )
    private val byDay = mapOf(
        Calendar.FRIDAY to listOf("Happy Friday, slow day", "Friday: a long story day", "জুমার দিন, শান্ত দিন"),
        Calendar.SATURDAY to listOf("Lazy Saturday story?", "Saturday, stretch out", "Weekend mode: on"),
        Calendar.SUNDAY to listOf("Sunday and a good story", "New week soon, one more tale", "Easy Sunday, easy tale"),
        Calendar.MONDAY to listOf("Monday needs a story", "Monday? Story first", "Fresh week, fresh tale"),
        Calendar.TUESDAY to listOf("Tuesday tales", "Mid-week-ish, story time"),
        Calendar.WEDNESDAY to listOf("Halfway there. Story?", "Wednesday wind-down"),
        Calendar.THURSDAY to listOf("Almost weekend, almost", "Thursday: the good stuff"),
    )

    fun pick(rnd: Random = Random): String {
        val c = Calendar.getInstance()
        val hour = c.get(Calendar.HOUR_OF_DAY)
        val pool = when (hour) {
            in 0..3 -> lateNight
            in 4..6 -> dawn
            in 7..10 -> morning
            in 11..14 -> midday
            in 15..17 -> afternoon
            in 18..20 -> evening
            else -> night
        }
        val day = byDay[c.get(Calendar.DAY_OF_WEEK)].orEmpty()
        // One time in three, a day-of-week line instead of a time-of-day one.
        return if (day.isNotEmpty() && rnd.nextInt(3) == 0) day.random(rnd) else pool.random(rnd)
    }
}
