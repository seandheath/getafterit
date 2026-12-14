package org.luckyobserver.getafterit

import android.content.Context
import org.luckyobserver.getafterit.debug.ScriptedDevice
import org.luckyobserver.getafterit.recording.AndroidDevice
import org.luckyobserver.getafterit.recording.Device

/** Debug builds take GPS fixes from [DebugCommandReceiver] too. */
fun appDevice(context: Context): Device = ScriptedDevice(AndroidDevice(context))
