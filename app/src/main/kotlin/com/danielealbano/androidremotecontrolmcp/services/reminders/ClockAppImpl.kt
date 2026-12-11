package com.danielealbano.androidremotecontrolmcp.services.reminders

import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.danielealbano.androidremotecontrolmcp.services.intents.IntentDenialExplainer
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val TAG = "MCP:ClockApp"

/** [ClockApp] through the [AlarmClock] intents, started like the intent tools start an activity. */
class ClockAppImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val denials: IntentDenialExplainer,
    ) : ClockApp {
        override fun setAlarm(request: ClockAlarmRequest): Result<Unit> {
            val intent =
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, request.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, request.minutes)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, request.skipUi)
            request.label?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            request.vibrate?.let { intent.putExtra(AlarmClock.EXTRA_VIBRATE, it) }
            if (request.days.isNotEmpty()) {
                intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(request.days.map { it.calendarDay }))
            }
            return start(intent)
        }

        override fun setTimer(request: ClockTimerRequest): Result<Unit> {
            val intent =
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, request.seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, request.skipUi)
            request.label?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
            return start(intent)
        }

        override fun showAlarms(): Result<Unit> = start(Intent(AlarmClock.ACTION_SHOW_ALARMS))

        override fun dismissAlarm(selector: AlarmSelector): Result<Unit> {
            val intent = Intent(AlarmClock.ACTION_DISMISS_ALARM)
            when (selector) {
                AlarmSelector.Next -> {
                    intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_NEXT)
                }

                AlarmSelector.All -> {
                    intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_ALL)
                }

                is AlarmSelector.AtTime -> {
                    intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME)
                    intent.putExtra(AlarmClock.EXTRA_HOUR, selector.hour)
                    intent.putExtra(AlarmClock.EXTRA_MINUTES, selector.minutes)
                }

                is AlarmSelector.WithLabel -> {
                    intent.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_LABEL)
                    intent.putExtra(AlarmClock.EXTRA_MESSAGE, selector.label)
                }
            }
            return start(intent)
        }

        override fun snoozeAlarm(minutes: Int?): Result<Unit> {
            val intent = Intent(AlarmClock.ACTION_SNOOZE_ALARM)
            minutes?.let { intent.putExtra(AlarmClock.EXTRA_ALARM_SNOOZE_DURATION, it) }
            return start(intent)
        }

        override fun nextAlarm(): NextAlarm? =
            context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let { info ->
                NextAlarm(info.triggerTime, info.showIntent?.creatorPackage)
            }

        private fun start(intent: Intent): Result<Unit> =
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Logger.i(TAG, "Clock app intent started: ${intent.action}")
                Result.success(Unit)
            } catch (_: ActivityNotFoundException) {
                Result.failure(IllegalStateException("No clock app on this phone handles ${intent.action}"))
            } catch (e: SecurityException) {
                Result.failure(IllegalStateException(denials.explain(e, "Android refused to start the clock app")))
            }
    }
