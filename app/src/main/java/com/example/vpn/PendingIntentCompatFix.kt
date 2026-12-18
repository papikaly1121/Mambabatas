package com.example.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build

/**
 * Runtime compatibility helpers injected via Gradle ASM instrumentation into
 * prebuilt `de.blinkt.openvpn` classes compiled against older targetSdk levels.
 */
object PendingIntentCompatFix {
    private const val FLAG_MUTABLE_BIT = 1 shl 25   // PendingIntent.FLAG_MUTABLE
    private const val FLAG_IMMUTABLE_BIT = 1 shl 26 // PendingIntent.FLAG_IMMUTABLE

    @JvmStatic
    fun ensureMutabilityFlag(flags: Int): Int {
        val hasMutable = (flags and FLAG_MUTABLE_BIT) != 0
        val hasImmutable = (flags and FLAG_IMMUTABLE_BIT) != 0
        return if (hasMutable || hasImmutable) flags else (flags or FLAG_IMMUTABLE_BIT)
    }

    @JvmStatic
    fun registerReceiverCompat(
        context: Context,
        receiver: BroadcastReceiver?,
        filter: IntentFilter?
    ): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
    }
}
