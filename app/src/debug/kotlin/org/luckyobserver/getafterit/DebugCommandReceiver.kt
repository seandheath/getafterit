package org.luckyobserver.getafterit

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import org.luckyobserver.getafterit.debug.Commands
import org.luckyobserver.getafterit.debug.ScriptedDevice

/**
 * Runs a [Commands] command sent over adb, its name in "cmd" and its arguments as the other string extras:
 *
 *     adb shell am broadcast -n org.luckyobserver.getafterit.debug/org.luckyobserver.getafterit.DebugCommandReceiver \
 *         --es cmd fix --es lat 40.78 --es lon -73.96 --es speed 3
 *
 * The JSON answer is the broadcast's data.
 */
class DebugCommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        val commands = Commands(app.settings, app.runs, app.courses, app.backup, app.tracker, app.device as ScriptedDevice, Path(context.dataDir.path))
        val extras = intent.extras!!
        val args = extras.keySet().associateWith { extras.getString(it)!! }
        val result = goAsync()
        scope.launch {
            result.setResult(Activity.RESULT_OK, commands.run(args.getValue("cmd"), args - "cmd"), null)
            result.finish()
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    }
}
