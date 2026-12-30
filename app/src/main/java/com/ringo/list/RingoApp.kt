package com.ringo.list

import android.app.Application
import com.ringo.list.data.EntryRepository
import com.ringo.list.data.RepoHolder

class RingoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RepoHolder.repo = EntryRepository(this)
    }
}
