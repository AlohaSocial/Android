// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.data.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import social.aloha.core.data.AccountRemovalListener
import social.aloha.core.data.TokenRenewalListener
import social.aloha.core.data.directory.ServerDirectory
import social.aloha.core.data.directory.SignedServerDirectory
import social.aloha.core.html.RichTextCache

/** A scope that lives as long as the process, for state shared across screens. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
internal object DataModule {
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** One parse cache for the process, so a post seen on two screens is parsed once. */
    @Provides
    @Singleton
    fun richTextCache(): RichTextCache = RichTextCache()
}

@Module
@InstallIn(SingletonComponent::class)
internal interface DataBindings {
    /** Whoever has to hear that an account left the device joins this set; signing out needs none. */
    @Multibinds
    fun removalListeners(): Set<AccountRemovalListener>

    /** Whoever holds a copy of an account's token joins this set, to hear of the token that replaced it. */
    @Multibinds
    fun renewalListeners(): Set<TokenRenewalListener>

    @Binds
    fun serverDirectory(directory: SignedServerDirectory): ServerDirectory
}
