package com.newoether.agora.di

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Core Koin definitions for the application layer.
 *
 * The Android [android.content.Context] is registered by `androidContext(...)` in the
 * `startKoin { }` block; this module exposes the startup-gated [AppContainer] built by
 * [com.newoether.agora.AgoraApplication] through the shared [ContainerHolder].
 */
fun appModule(containerHolder: ContainerHolder): Module = module {
    single { containerHolder }
    factory<AppContainer> { containerHolder.require() }
}