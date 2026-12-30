package com.osesantos.bobiverse

import android.content.Context
import com.osesantos.bobiverse.data.API_BASE
import com.osesantos.bobiverse.data.Api
import com.osesantos.bobiverse.data.Budget
import com.osesantos.bobiverse.data.Catalogue
import com.osesantos.bobiverse.data.CommsLog
import com.osesantos.bobiverse.data.actionBudget
import com.osesantos.bobiverse.data.Feed
import com.osesantos.bobiverse.data.JsonCache
import com.osesantos.bobiverse.data.KeystoreTokenStore
import com.osesantos.bobiverse.data.StarMemory
import com.osesantos.bobiverse.data.TokenStore
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Manual dependency container; everything is constructor-injected from here. */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val tokens: TokenStore by lazy { KeystoreTokenStore(app) }
    private val http by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }
    private val cache by lazy { JsonCache(File(app.cacheDir, "api"), System::currentTimeMillis) }
    val api by lazy { Api(API_BASE, http, tokens::get, Budget(System::currentTimeMillis), cache) }
    val feed by lazy { Feed(api, StarMemory(File(app.filesDir, "stars.json")), comms = CommsLog(File(app.filesDir, "comms.jsonl"))) }
    val catalogue by lazy { Catalogue.parse(app.assets.open("commands.json").bufferedReader().use { it.readText() }) }
    val actions by lazy { actionBudget(System::currentTimeMillis) }
    val notified by lazy { com.osesantos.bobiverse.data.NotifiedStore(File(app.filesDir, "notified.txt")) }
}
