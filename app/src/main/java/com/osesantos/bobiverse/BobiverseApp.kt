package com.osesantos.bobiverse

import android.app.Application

class BobiverseApp : Application() {
    val container by lazy { AppContainer(this) }
}
