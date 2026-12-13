package com.flowchat.app.presentation.chat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FeedbackEmailTest {
    @Test fun sendsComposeRequestsOnlyToTheChosenMailApp() {
        val requests = mutableListOf<Intent>()
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun startActivity(intent: Intent) { requests += intent }
        }

        assertTrue(launchFeedbackEmail(context, FeedbackEmail.Gmail))
        assertTrue(launchFeedbackEmail(context, FeedbackEmail.QqMail))
        assertEquals(listOf(Intent.ACTION_SENDTO, Intent.ACTION_SENDTO), requests.map { it.action })
        assertEquals(listOf("com.google.android.gm", "com.tencent.androidqqmail"), requests.map { it.`package` })
        assertEquals(listOf("mailto:annyw333@gmail.com", "mailto:3257660870@qq.com"), requests.map { it.dataString })
    }

    @Test fun unavailableOrBlockedMailAppLetsTheDialogShowTheAddress() {
        for (failure in listOf(ActivityNotFoundException(), SecurityException())) {
            var attempts = 0
            val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
                override fun startActivity(intent: Intent) {
                    attempts++
                    throw failure
                }
            }
            assertFalse(launchFeedbackEmail(context, FeedbackEmail.QqMail))
            assertEquals(1, attempts)
        }
    }
}
