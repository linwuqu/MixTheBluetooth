package com.biosensor.migratedev.translation.auth

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.biosensor.migratedev.decisioncore.auth.AuthEffect
import com.biosensor.migratedev.decisioncore.auth.AuthEvent
import com.biosensor.migratedev.decisioncore.auth.AuthSession
import com.biosensor.migratedev.decisioncore.auth.User
import com.biosensor.migratedev.port.auth.AuthPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthTranslationTest {

    @Test
    fun `reports authentication and completed session clearing once`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            val store = ViewModelStore()
            val outputs = mutableListOf<AuthOutput>()
            val session = AuthSession(
                user = User(
                    id = "user-1",
                    userName = "alice",
                    telephone = "13800000000"
                ),
                token = "token-1"
            )
            val port = object : AuthPort {
                override fun execute(
                    effect: AuthEffect
                ): Flow<AuthEvent> = when (effect) {
                    is AuthEffect.ReadSession ->
                        flowOf(AuthEvent.SessionFound(session))

                    is AuthEffect.ValidateSession ->
                        flowOf(AuthEvent.SessionVerified(session))

                    is AuthEffect.ClearSession ->
                        flowOf(AuthEvent.SessionCleared)

                    else -> emptyFlow()
                }
            }
            try {
                val translation = ViewModelProvider(
                    store,
                    AuthTranslation.factory(
                        port = port,
                        report = outputs::add
                    )
                )[AuthTranslation::class.java]
                advanceUntilIdle()

                translation.submit(AuthIntent.Logout)
                advanceUntilIdle()

                assertEquals(
                    listOf(
                        AuthOutput.Authenticated("user-1"),
                        AuthOutput.SessionCleared
                    ),
                    outputs
                )
            } finally {
                store.clear()
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `creation enters session restoration once`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val store = ViewModelStore()
        try {
            val translation = ViewModelProvider(
                store,
                AuthTranslation.factory(EmptyAuthPort)
            )[AuthTranslation::class.java]

            advanceUntilIdle()

            assertEquals(
                AuthUiState.RestoringSession,
                translation.uiState.value
            )
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `missing session leaves the auto login splash for the form`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        val port = object : AuthPort {
            override fun execute(effect: AuthEffect): Flow<AuthEvent> = when (effect) {
                is AuthEffect.ReadSession -> flowOf(AuthEvent.SessionMissing)
                else -> emptyFlow()
            }
        }
        try {
            val translation = ViewModelProvider(
                store,
                AuthTranslation.factory(port)
            )[AuthTranslation::class.java]

            advanceUntilIdle()

            assertEquals(AuthUiState.Idle, translation.uiState.value)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private object EmptyAuthPort : AuthPort {
        override fun execute(
            effect: AuthEffect
        ): Flow<AuthEvent> = emptyFlow()
    }
}
