package com.osesantos.bobiverse

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.net.InetAddress

/**
 * Tests must never reach the real Replicant Space API: every client built for a test goes through this,
 * which fails any request to a host that is not loopback before it leaves the machine.
 */
object LoopbackGuard : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        val loopback = host == "localhost" || runCatching { InetAddress.getByName(host).isLoopbackAddress }.getOrDefault(false)
        check(loopback) { "test tried to reach $host; tests may only call loopback servers" }
        return chain.proceed(chain.request())
    }
}

fun guardedClient(): OkHttpClient = OkHttpClient.Builder().addInterceptor(LoopbackGuard).build()
