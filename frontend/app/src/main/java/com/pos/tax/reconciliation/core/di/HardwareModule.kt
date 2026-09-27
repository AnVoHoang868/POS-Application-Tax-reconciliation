package com.pos.tax.reconciliation.core.di

import android.content.Context
import com.pos.tax.reconciliation.core.hardware.printer.EscPosPrinter
import com.pos.tax.reconciliation.core.hardware.scanner.HardwareBarcodeHandler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object HardwareModule {

    @Provides
    @Singleton
    fun provideEscPosPrinter(@ApplicationContext context: Context): EscPosPrinter {
        return EscPosPrinter(context)
    }

    @Provides
    @Singleton
    fun provideHardwareBarcodeHandler(): HardwareBarcodeHandler {
        return HardwareBarcodeHandler()
    }
}
