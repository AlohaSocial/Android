// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton
import social.aloha.core.network.RequestCounter

/** Debug builds count the requests they make and log the tally, for checking how much the app asks. */
@Module
@InstallIn(SingletonComponent::class)
object RequestCountingModule {
    @Provides
    @Singleton
    fun requestCounter(clock: Clock): RequestCounter = RequestCounter(nowMillis = clock::millis)
}
