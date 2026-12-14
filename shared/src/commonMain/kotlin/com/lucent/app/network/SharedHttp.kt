package com.lucent.app.network

import java.net.InetAddress
import java.util.concurrent.TimeUnit
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.IOException

object SharedHttp {

    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val safeDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val resolved = Dns.SYSTEM.lookup(hostname)
            if (resolved.any { isAlwaysBlocked(it) }) {
                throw IOException("Blocked request to restricted address for $hostname")
            }
            return resolved
        }
    }

    private fun isAlwaysBlocked(addr: InetAddress): Boolean =
        addr.isLinkLocalAddress || addr.isAnyLocalAddress || addr.isMulticastAddress

    internal fun isInternalAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress || isAlwaysBlocked(addr)) return true
        val raw = addr.address
        if (raw.size == 4) {
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            if (b0 == 0) return true
            if (b0 == 100 && (b1 and 0xC0) == 64) return true
        } else if (raw.size == 16) {
            val b0 = raw[0].toInt() and 0xFE
            if (b0 == 0xFC) return true
        }
        return false
    }

    private class SsrfRedirectInterceptor(private val followRedirects: Boolean) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var currentRequest = chain.request()
            val initialAddrs = safeDns.lookup(currentRequest.url.host)
            val initialWasPublic = initialAddrs.isNotEmpty() && initialAddrs.none { isInternalAddress(it) }
            var response = chain.proceed(currentRequest)
            if (!followRedirects) return response
            var hops = 0
            while (hops < 10 && response.code in REDIRECT_CODES) {
                val location = response.header("Location") ?: return response
                val nextUrl = currentRequest.url.resolve(location) ?: return response
                if (nextUrl.scheme != "http" && nextUrl.scheme != "https") return response
                val nextAddrs = try {
                    safeDns.lookup(nextUrl.host)
                } catch (t: Throwable) {
                    response.close()
                    throw t
                }
                if (initialWasPublic && nextAddrs.any { isInternalAddress(it) }) {
                    response.close()
                    throw IOException("Blocked unsafe redirect to internal address (${nextUrl.host})")
                }
                val builder = currentRequest.newBuilder().url(nextUrl)
                if (response.code != 307 && response.code != 308 &&
                    currentRequest.method != "GET" && currentRequest.method != "HEAD"
                ) {
                    builder.method("GET", null)
                    builder.removeHeader("Transfer-Encoding")
                    builder.removeHeader("Content-Length")
                    builder.removeHeader("Content-Type")
                }
                if (!nextUrl.host.equals(currentRequest.url.host, ignoreCase = true) ||
                    nextUrl.port != currentRequest.url.port ||
                    nextUrl.scheme != currentRequest.url.scheme
                ) {
                    builder.removeHeader("Authorization")
                    builder.removeHeader("Cookie")
                }
                response.close()
                currentRequest = builder.build()
                response = chain.proceed(currentRequest)
                hops++
            }
            return response
        }
    }

    fun client(
        connectSeconds: Long = 30L,
        readSeconds: Long = 60L,
        writeSeconds: Long = 60L,
        callSeconds: Long = 0L,
        followRedirects: Boolean = true,
        retryOnConnectionFailure: Boolean = true,
        cookieJar: CookieJar? = null
    ): OkHttpClient {
        val builder = baseClient.newBuilder()
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeSeconds, TimeUnit.SECONDS)
            .callTimeout(callSeconds, TimeUnit.SECONDS)
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .retryOnConnectionFailure(retryOnConnectionFailure)
        if (cookieJar != null) builder.cookieJar(cookieJar)
        return builder.build()
    }

    fun untrustedClient(
        connectSeconds: Long = 30L,
        readSeconds: Long = 60L,
        writeSeconds: Long = 60L,
        callSeconds: Long = 0L,
        followRedirects: Boolean = true,
        retryOnConnectionFailure: Boolean = true
    ): OkHttpClient = baseClient.newBuilder()
        .connectTimeout(connectSeconds, TimeUnit.SECONDS)
        .readTimeout(readSeconds, TimeUnit.SECONDS)
        .writeTimeout(writeSeconds, TimeUnit.SECONDS)
        .callTimeout(callSeconds, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(retryOnConnectionFailure)
        .dns(safeDns)
        .addInterceptor(SsrfRedirectInterceptor(followRedirects))
        .build()
}
