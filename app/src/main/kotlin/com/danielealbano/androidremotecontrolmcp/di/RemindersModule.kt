package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPosterImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmScheduler
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmSchedulerImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockApp
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockAppImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.McpServerState
import com.danielealbano.androidremotecontrolmcp.services.reminders.McpServerStateImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderClock
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderManagerImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderRepository
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderRepositoryImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.RemindersFileLocator
import com.danielealbano.androidremotecontrolmcp.services.reminders.RemindersFileLocatorImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionLauncher
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionLauncherImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionManagerImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionRepository
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionRepositoryImpl
import com.danielealbano.androidremotecontrolmcp.services.reminders.SystemReminderClock
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The bindings of the reminders and scheduling tools: notifications, alarms, the clock app, scheduled actions. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RemindersModule {
    @Binds
    abstract fun bindRemindersFileLocator(impl: RemindersFileLocatorImpl): RemindersFileLocator

    @Binds
    abstract fun bindReminderClock(impl: SystemReminderClock): ReminderClock

    @Binds
    abstract fun bindAlarmScheduler(impl: AlarmSchedulerImpl): AlarmScheduler

    @Binds
    abstract fun bindAgentNotificationPoster(impl: AgentNotificationPosterImpl): AgentNotificationPoster

    @Binds
    @Singleton
    abstract fun bindReminderRepository(impl: ReminderRepositoryImpl): ReminderRepository

    @Binds
    abstract fun bindReminderManager(impl: ReminderManagerImpl): ReminderManager

    @Binds
    abstract fun bindClockApp(impl: ClockAppImpl): ClockApp
}

/** The bindings of the scheduled actions: their store, their alarms, their runs, and the server they need. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ScheduledActionsModule {
    @Binds
    @Singleton
    abstract fun bindScheduledActionRepository(impl: ScheduledActionRepositoryImpl): ScheduledActionRepository

    @Binds
    abstract fun bindScheduledActionManager(impl: ScheduledActionManagerImpl): ScheduledActionManager

    @Binds
    abstract fun bindScheduledActionLauncher(impl: ScheduledActionLauncherImpl): ScheduledActionLauncher

    @Binds
    abstract fun bindMcpServerState(impl: McpServerStateImpl): McpServerState
}
