package ru.ngknn.nibby.data.di

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import retrofit2.Retrofit
import ru.ngknn.nibby.data.BuildConfig
import ru.ngknn.nibby.data.remote.api.AccountApi
import ru.ngknn.nibby.data.remote.api.AuthApi
import ru.ngknn.nibby.data.remote.api.BuyoutsApi
import ru.ngknn.nibby.data.remote.api.CatalogApi
import ru.ngknn.nibby.data.remote.api.DebtsApi
import ru.ngknn.nibby.data.remote.api.GroupsApi
import ru.ngknn.nibby.data.remote.api.HistoryApi
import ru.ngknn.nibby.data.remote.api.StockApi
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.remote.http.httpClient
import ru.ngknn.nibby.data.remote.http.retrofit
import ru.ngknn.nibby.data.remote.http.wireJson
import javax.inject.Qualifier
import javax.inject.Singleton

/** Выбирает клиент с отдельным тайм-аутом обновления токена */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class RefreshTransport

/** Подключает HTTP-клиенты и API к графу приложения */
@Module
@InstallIn(SingletonComponent::class)
internal object NetworkModule {
    /** Адрес выбранного окружения */
    @Provides
    @Singleton
    fun baseUrl(): HttpUrl = BuildConfig.API_BASE_URL.toHttpUrl()

    /** JSON для HTTP и локального хранения сессии */
    @Provides
    @Singleton
    fun json(): Json = wireJson

    /** Проверяет наличие активной сети, включая локальное подключение */
    @Provides
    @Singleton
    fun network(
        @ApplicationContext context: Context,
    ): NetworkStatus {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return NetworkStatus { manager?.activeNetwork != null }
    }

    /** Клиент защищенных маршрутов */
    @Provides
    @Singleton
    fun applicationRetrofit(
        url: HttpUrl,
        json: Json,
    ): Retrofit = retrofit(url, httpClient(url, debug = BuildConfig.DEBUG, writeLog = ::log), json)

    /** Клиент с отдельным тайм-аутом для обновления токена */
    @Provides
    @Singleton
    @RefreshTransport
    fun refreshRetrofit(
        url: HttpUrl,
        json: Json,
    ): Retrofit = retrofit(url, httpClient(url, debug = BuildConfig.DEBUG, callSeconds = 20, readSeconds = 20, writeLog = ::log), json)

    /** Публичные маршруты входа и восстановления доступа */
    @Provides
    @Singleton
    fun auth(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)

    /** Публичный маршрут обновления сессии с отдельным тайм-аутом */
    @Provides
    @Singleton
    @RefreshTransport
    fun refreshAuth(
        @RefreshTransport retrofit: Retrofit,
    ): AuthApi = retrofit.create(AuthApi::class.java)

    /** Защищенные маршруты учетной записи */
    @Provides @Singleton
    fun account(retrofit: Retrofit): AccountApi = retrofit.create(AccountApi::class.java)

    /** Маршруты групп */
    @Provides @Singleton
    fun groups(retrofit: Retrofit): GroupsApi = retrofit.create(GroupsApi::class.java)

    /** Маршрут каталога продуктов */
    @Provides @Singleton
    fun catalog(retrofit: Retrofit): CatalogApi = retrofit.create(CatalogApi::class.java)

    /** Маршруты покупок и запасов */
    @Provides @Singleton
    fun stock(retrofit: Retrofit): StockApi = retrofit.create(StockApi::class.java)

    /** Маршруты долгов */
    @Provides @Singleton
    fun debts(retrofit: Retrofit): DebtsApi = retrofit.create(DebtsApi::class.java)

    /** Маршрут журнала */
    @Provides @Singleton
    fun history(retrofit: Retrofit): HistoryApi = retrofit.create(HistoryApi::class.java)

    /** Маршруты выкупов */
    @Provides @Singleton
    fun buyouts(retrofit: Retrofit): BuyoutsApi = retrofit.create(BuyoutsApi::class.java)

    private fun log(message: String) {
        if (BuildConfig.DEBUG) Log.d("NibbyHttp", message) else Log.w("NibbyHttp", message)
    }
}
