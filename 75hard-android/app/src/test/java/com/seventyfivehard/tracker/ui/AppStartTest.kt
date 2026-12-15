package com.seventyfivehard.tracker.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The view model must come up cleanly: a crash here is a crash on every app start. Blocks the APK. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppStartTest {
    @Test fun viewModelStarts() {
        val vm = TrackerViewModel(ApplicationProvider.getApplicationContext<Application>())
        assertNotNull(vm.data.value)
        assertFalse(vm.cloud.value.connected)
        vm.onAppResume()
        vm.syncCloud(manual = false)
    }
}
