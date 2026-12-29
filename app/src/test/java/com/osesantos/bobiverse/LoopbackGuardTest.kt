package com.osesantos.bobiverse

import okhttp3.Request
import org.junit.Assert.assertThrows
import org.junit.Test

class LoopbackGuardTest {
    @Test
    fun aRequestToTheRealApiNeverLeaves() {
        val call = guardedClient().newCall(Request.Builder().url("https://api.replicant.space/v1/accounts/me").build())
        val e = assertThrows(IllegalStateException::class.java) { call.execute() }
        check("api.replicant.space" in e.message.orEmpty())
    }
}
