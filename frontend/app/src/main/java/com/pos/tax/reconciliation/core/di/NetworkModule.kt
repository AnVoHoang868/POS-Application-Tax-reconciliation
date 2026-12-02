package com.pos.tax.reconciliation.core.di

import android.content.Context
import com.pos.tax.reconciliation.BuildConfig
import com.pos.tax.reconciliation.core.network.AuthInterceptor
import com.pos.tax.reconciliation.core.network.LongTimeoutInterceptor
import com.pos.tax.reconciliation.core.network.SessionEventBus
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.remote.api.AuthApiService
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideMoshi(): Moshi {
        return Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()
    }

    @Provides
    @Singleton
    fun provideAuthInterceptor(tokenManager: TokenManager, eventBus: SessionEventBus): AuthInterceptor {
        return AuthInterceptor(tokenManager, eventBus)
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(authInterceptor: AuthInterceptor): OkHttpClient {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BODY
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        return OkHttpClient.Builder()
            .addInterceptor(LongTimeoutInterceptor())
            .addInterceptor(authInterceptor)
            .addInterceptor(loggingInterceptor)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, moshi: Moshi): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BuildConfig.BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
    }

    @Provides
    @Singleton
    fun provideAuthApiService(retrofit: Retrofit): AuthApiService {
        return retrofit.create(AuthApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideStoreApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.StoreApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.StoreApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideAccountApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.AccountApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.AccountApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideUsersApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.UsersApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.UsersApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideProductApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.ProductApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.ProductApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideNotificationApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.NotificationApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.NotificationApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideCustomerApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.CustomerApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.CustomerApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideVoucherApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.VoucherApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.VoucherApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideSupplierApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.SupplierApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.SupplierApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideImportReceiptApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.ImportReceiptApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.ImportReceiptApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideSupplierDebtApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.SupplierDebtApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.SupplierDebtApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideCatalogApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.CatalogApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.CatalogApiService::class.java)
    }

    @Provides
    @Singleton
    fun providePosApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.PosApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.PosApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideWarrantyApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.WarrantyApiService =
        retrofit.create(com.pos.tax.reconciliation.data.remote.api.WarrantyApiService::class.java)

    @Provides
    @Singleton
    fun provideReturnApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.ReturnApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.ReturnApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideStockAdjustmentApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.StockAdjustmentApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.StockAdjustmentApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideCashbookApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.CashbookApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.CashbookApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideTaxApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.TaxApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.TaxApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideReconciliationApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideReportsApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.ReportsApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.ReportsApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideAiApiService(retrofit: Retrofit): com.pos.tax.reconciliation.data.remote.api.AiApiService {
        return retrofit.create(com.pos.tax.reconciliation.data.remote.api.AiApiService::class.java)
    }
}
