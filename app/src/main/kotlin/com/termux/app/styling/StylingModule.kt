package com.termux.app.styling

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Hilt wiring for the styling screen's catalogues. */
@Module
@InstallIn(SingletonComponent::class)
object StylingModule {

    @Provides
    @Singleton
    fun provideStylingManager(fonts: TerminalFonts): StylingManager = StylingManager(fonts)
}
