package com.newoether.agora.di

/**
 * Bridges the asynchronous, database-validated [AppContainer] into Koin.
 *
 * The startup gate owns construction (it must run migrations and schema checks before the app
 * is allowed to touch the database), so Koin cannot create the container itself. Instead the
 * gate publishes the finished instance here and Koin resolves it lazily via [require], which
 * throws until startup has completed.
 */
class ContainerHolder {
    @Volatile
    private var container: AppContainer? = null

    fun set(value: AppContainer) {
        container = value
    }

    fun clear() {
        container = null
    }

    fun require(): AppContainer = container
        ?: error("AppContainer is not ready; the database startup gate has not published it yet")
}