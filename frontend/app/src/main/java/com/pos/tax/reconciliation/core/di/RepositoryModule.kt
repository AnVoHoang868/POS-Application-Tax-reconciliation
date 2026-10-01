package com.pos.tax.reconciliation.core.di

import com.pos.tax.reconciliation.data.repository.AuthRepositoryImpl
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAuthRepository(
        authRepositoryImpl: AuthRepositoryImpl
    ): AuthRepository

    @Binds
    @Singleton
    abstract fun bindAccountRepository(
        accountRepositoryImpl: com.pos.tax.reconciliation.data.repository.AccountRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.AccountRepository
}
