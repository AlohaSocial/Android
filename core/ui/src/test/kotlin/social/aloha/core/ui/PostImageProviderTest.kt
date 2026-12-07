// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PostImageProviderTest {
    @Test
    fun `the provider names its folders where FileProvider's links look for them`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val provider = context.packageManager.resolveContentProvider(
            context.packageName + PostImageProvider.AUTHORITY,
            PackageManager.GET_META_DATA,
        )
        assertEquals(R.xml.post_images, provider?.metaData?.getInt("android.support.FILE_PROVIDER_PATHS"))
    }
}
