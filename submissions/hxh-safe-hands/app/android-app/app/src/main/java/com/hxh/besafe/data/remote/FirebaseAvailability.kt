package com.hxh.besafe.data.remote

import android.content.Context
import com.google.firebase.FirebaseApp

object FirebaseAvailability {
    fun isAvailable(context: Context): Boolean {
        return runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    }
}
