package com.example

import de.blinkt.openvpn.core.ICSOpenVPNApplication
import de.blinkt.openvpn.core.OpenVPNService

class TrpApplication : ICSOpenVPNApplication() {

    override fun onCreate() {
        super.onCreate()
        OpenVPNService.setNotificationActivityClass(MainActivity::class.java)
    }

    override fun getMainClass(): Class<*> = MainActivity::class.java
}
