package com.timat.repartfin

import android.app.Application

class RepartFinApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
