package com.termux.app.di

import android.content.Context
import com.termux.app.pkg.backup.PackageBackupManager
import com.termux.app.pkg.doctor.PackageDoctor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module for Package Management dependencies.
 *
 * The settings screen has no dependency module of its own: `TerminalSettingsStore` and
 * `StylingManager` are injected by their own `@Inject` constructors, and the profile database that used
 * to be provided here is gone with the profile feature.
 */
@Module
@InstallIn(SingletonComponent::class)
object PackageManagementModule {
    
    @Provides
    @Singleton
    fun providePackageBackupManager(
        @ApplicationContext context: Context
    ): PackageBackupManager {
        return PackageBackupManager(context)
    }
    
    @Provides
    @Singleton
    fun providePackageDoctor(
        @ApplicationContext context: Context
    ): PackageDoctor {
        return PackageDoctor(context)
    }
}
