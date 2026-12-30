package com.lianwenqi.app.ui.screens

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import com.lianwenqi.app.data.AppDatabase
import com.lianwenqi.app.data.PhoneShelf
import com.lianwenqi.sync.*
import kotlinx.coroutines.flow.MutableStateFlow

internal class LanSyncViewModel(db: AppDatabase, prefs: SharedPreferences? = null, wifi: android.net.wifi.WifiManager? = null, covers: java.io.File? = null) : ViewModel() {
    private val settings = object : DeviceSettings {
        override fun get(key: String) = prefs?.getString(key,null)
        override fun set(key: String, value: String) { prefs?.edit()?.putString(key,value)?.apply() }
    }
    private val id = settings.get("phoneId") ?: newId().also { settings.set("phoneId",it) }
    val state = MutableStateFlow(LinkState(""))
    private val multicast = wifi?.createMulticastLock("lwl-discovery")?.apply { setReferenceCounted(false) }
    val link = ShelfLink(true,id,settings,PhoneShelf(db,covers)) { next ->
        // Some Wi-Fi chipsets suppress incoming discovery broadcasts when the screen is idle.
        if (state.value.visible != next.visible) runCatching {
            if (next.visible) multicast?.acquire() else if (multicast?.isHeld == true) multicast.release()
        }
        state.value = next
    }.also { state.value = it.state }
    override fun onCleared() = link.close()
}
