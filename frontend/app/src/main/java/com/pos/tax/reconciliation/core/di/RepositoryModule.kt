package com.pos.tax.reconciliation.core.di

import com.pos.tax.reconciliation.data.repository.AuthRepositoryImpl
import com.pos.tax.reconciliation.data.repository.StaffRepositoryImpl
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import com.pos.tax.reconciliation.domain.repository.StaffRepository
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
    abstract fun bindStaffRepository(
        staffRepositoryImpl: StaffRepositoryImpl
    ): StaffRepository

    @Binds
    @Singleton
    abstract fun bindStoreRepository(
        storeRepositoryImpl: com.pos.tax.reconciliation.data.repository.StoreRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.StoreRepository

    @Binds
    @Singleton
    abstract fun bindAccountRepository(
        accountRepositoryImpl: com.pos.tax.reconciliation.data.repository.AccountRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.AccountRepository

    @Binds
    @Singleton
    abstract fun bindProductRepository(
        productRepositoryImpl: com.pos.tax.reconciliation.data.repository.ProductRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.ProductRepository

    @Binds
    @Singleton
    abstract fun bindCustomerRepository(
        impl: com.pos.tax.reconciliation.data.repository.CustomerRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.CustomerRepository

    @Binds
    @Singleton
    abstract fun bindVoucherRepository(
        impl: com.pos.tax.reconciliation.data.repository.VoucherRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.VoucherRepository

    @Binds
    @Singleton
    abstract fun bindSupplierRepository(
        impl: com.pos.tax.reconciliation.data.repository.SupplierRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.SupplierRepository

    @Binds
    @Singleton
    abstract fun bindImportReceiptRepository(
        impl: com.pos.tax.reconciliation.data.repository.ImportReceiptRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository

    @Binds
    @Singleton
    abstract fun bindSupplierDebtRepository(
        impl: com.pos.tax.reconciliation.data.repository.SupplierDebtRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.SupplierDebtRepository

    @Binds
    @Singleton
    abstract fun bindCatalogRepository(
        catalogRepositoryImpl: com.pos.tax.reconciliation.data.repository.CatalogRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.CatalogRepository

    @Binds
    @Singleton
    abstract fun bindPosRepository(
        posRepositoryImpl: com.pos.tax.reconciliation.data.repository.PosRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.PosRepository

    @Binds
    @Singleton
    abstract fun bindWarrantyRepository(
        impl: com.pos.tax.reconciliation.data.repository.WarrantyRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.WarrantyRepository

    @Binds
    @Singleton
    abstract fun bindNotificationRepository(
        impl: com.pos.tax.reconciliation.data.repository.NotificationRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.NotificationRepository

    @Binds
    @Singleton
    abstract fun bindReturnRepository(
        impl: com.pos.tax.reconciliation.data.repository.ReturnRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.ReturnRepository

    @Binds
    @Singleton
    abstract fun bindStockAdjustmentRepository(
        impl: com.pos.tax.reconciliation.data.repository.StockAdjustmentRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository

    @Binds
    @Singleton
    abstract fun bindCashbookRepository(
        impl: com.pos.tax.reconciliation.data.repository.CashbookRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.CashbookRepository

    @Binds
    @Singleton
    abstract fun bindTaxRepository(
        impl: com.pos.tax.reconciliation.data.repository.TaxRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.TaxRepository

    @Binds
    @Singleton
    abstract fun bindReconciliationRepository(
        impl: com.pos.tax.reconciliation.data.repository.ReconciliationRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.ReconciliationRepository

    @Binds
    @Singleton
    abstract fun bindReportsRepository(
        impl: com.pos.tax.reconciliation.data.repository.ReportsRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.ReportsRepository

    @Binds
    @Singleton
    abstract fun bindAiRepository(
        impl: com.pos.tax.reconciliation.data.repository.AiRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.AiRepository

    @Binds
    @Singleton
    abstract fun bindAiConversationRepository(
        impl: com.pos.tax.reconciliation.data.repository.AiConversationRepositoryImpl
    ): com.pos.tax.reconciliation.domain.repository.AiConversationRepository
}
