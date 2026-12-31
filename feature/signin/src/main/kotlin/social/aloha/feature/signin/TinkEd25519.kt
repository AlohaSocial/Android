// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.feature.signin

import com.google.crypto.tink.subtle.Ed25519Verify
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.security.GeneralSecurityException
import javax.inject.Inject
import social.aloha.core.data.directory.Ed25519Verifier

/** Ed25519 by Tink, which the UnifiedPush connector brings into the app: older Android versions have none. */
internal class TinkEd25519 @Inject constructor() : Ed25519Verifier {
    override fun verifies(signature: ByteArray, message: ByteArray, publicKey: ByteArray): Boolean = try {
        Ed25519Verify(publicKey).verify(signature, message)
        true
    } catch (_: GeneralSecurityException) {
        false
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface DirectoryModule {
    @Binds
    fun ed25519(tink: TinkEd25519): Ed25519Verifier
}
