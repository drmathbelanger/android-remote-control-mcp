package com.danielealbano.androidremotecontrolmcp.services.assistant

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.Settings
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("AssistantResolverImpl")
class AssistantResolverImplTest {
    private val packageManager = mockk<PackageManager>()
    private val resolver = mockk<ContentResolver>()
    private val context = mockk<Context>()
    private val assistants = AssistantResolverImpl(context)

    @BeforeEach
    fun setUp() {
        mockkStatic(PackageManager.ResolveInfoFlags::class, Settings.Secure::class)
        every { PackageManager.ResolveInfoFlags.of(any()) } returns mockk()
        every { context.packageManager } returns packageManager
        every { context.contentResolver } returns resolver
        candidates(GOOGLE, OTHER)
        resolvesTo(CHOOSER)
        defaultAssistant("")
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(PackageManager.ResolveInfoFlags::class, Settings.Secure::class)
    }

    private fun info(packageName: String) =
        ResolveInfo().apply {
            activityInfo =
                ActivityInfo().apply {
                    this.packageName = packageName
                    name = "$packageName.Assist"
                }
        }

    private fun candidates(vararg packages: String) {
        every {
            packageManager.queryIntentActivities(any<Intent>(), any<PackageManager.ResolveInfoFlags>())
        } returns packages.map { info(it) }
    }

    private fun resolvesTo(packageName: String?) {
        every {
            packageManager.resolveActivity(any<Intent>(), any<PackageManager.ResolveInfoFlags>())
        } returns packageName?.let { info(it) }
    }

    private fun defaultAssistant(value: String?) {
        every { Settings.Secure.getString(resolver, AssistantResolverImpl.SETTING_ASSISTANT) } returns value
    }

    @Test
    @DisplayName("gives the app Android starts on its own")
    fun direct() {
        resolvesTo(GOOGLE)

        assertEquals(AssistantTarget.Direct(GOOGLE), assistants.resolve(Intent.ACTION_ASSIST))
    }

    @Test
    @DisplayName("recognizes Android's app chooser and gives the candidates when no default assistant handles it")
    fun chooser() {
        assertEquals(AssistantTarget.Chooser(listOf(GOOGLE, OTHER)), assistants.resolve(Intent.ACTION_ASSIST))

        defaultAssistant("com.not.installed/.Service")
        assertEquals(AssistantTarget.Chooser(listOf(GOOGLE, OTHER)), assistants.resolve(Intent.ACTION_ASSIST))
    }

    @Test
    @DisplayName("picks the default assistant app over the chooser when it handles the action")
    fun defaultAssistantOverChooser() {
        defaultAssistant("$GOOGLE/com.google.android.voiceinteraction.GsaVoiceInteractionService")

        assertEquals(AssistantTarget.DefaultAssistant(GOOGLE), assistants.resolve(Intent.ACTION_ASSIST))
    }

    @Test
    @DisplayName("reads an unreadable default assistant setting as none")
    fun unreadableSetting() {
        every { Settings.Secure.getString(any(), any()) } throws SecurityException("not readable")

        assertEquals(AssistantTarget.Chooser(listOf(GOOGLE, OTHER)), assistants.resolve(Intent.ACTION_ASSIST))
    }

    @Test
    @DisplayName("says no app handles the action")
    fun unhandled() {
        candidates()
        resolvesTo(null)

        assertEquals(AssistantTarget.Unhandled, assistants.resolve(Intent.ACTION_ASSIST))
    }

    private companion object {
        const val GOOGLE = "com.google.android.googlequicksearchbox"
        const val OTHER = "com.example.assistant"
        const val CHOOSER = "android"
    }
}
