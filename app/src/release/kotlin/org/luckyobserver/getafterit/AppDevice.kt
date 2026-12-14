package org.luckyobserver.getafterit

import android.content.Context
import org.luckyobserver.getafterit.recording.AndroidDevice
import org.luckyobserver.getafterit.recording.Device

fun appDevice(context: Context): Device = AndroidDevice(context)
