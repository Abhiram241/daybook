package com.daybook.app.di

import com.daybook.app.util.time.SystemTimeSource
import com.daybook.app.util.time.TimeSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object TimeModule {
    @Provides
    @Singleton
    fun provideTimeSource(): TimeSource = SystemTimeSource
}
