package com.camidefteri.app

import android.app.Application
import com.camidefteri.app.data.LocationHelper
import com.camidefteri.app.data.MosqueRepository
import com.camidefteri.app.data.db.AppDatabase
import com.camidefteri.app.social.CloudBackup
import com.camidefteri.app.social.GroupsRepository
import com.camidefteri.app.social.SharedGoalsRepository
import com.camidefteri.app.social.SocialRepository
import org.maplibre.android.MapLibre

class CamiDefteriApp : Application() {
    lateinit var repository: MosqueRepository
        private set
    lateinit var location: LocationHelper
        private set
    lateinit var social: SocialRepository
        private set
    lateinit var cloud: CloudBackup
        private set
    lateinit var goals: SharedGoalsRepository
        private set
    lateinit var groups: GroupsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
        repository = MosqueRepository(this, AppDatabase.create(this))
        location = LocationHelper(this)
        social = SocialRepository(this)
        cloud = CloudBackup(this, social, repository)
        goals = SharedGoalsRepository(this, social)
        groups = GroupsRepository(social)
    }
}
