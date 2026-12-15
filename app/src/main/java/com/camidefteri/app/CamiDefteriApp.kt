package com.camidefteri.app

import android.app.Application
import com.camidefteri.app.data.LocationHelper
import com.camidefteri.app.data.MosqueRepository
import com.camidefteri.app.data.db.AppDatabase
import org.maplibre.android.MapLibre

class CamiDefteriApp : Application() {
    lateinit var repository: MosqueRepository
        private set
    lateinit var location: LocationHelper
        private set

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        repository = MosqueRepository(this, AppDatabase.create(this))
        location = LocationHelper(this)
    }
}
