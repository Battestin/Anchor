package app.anchor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Handles the buttons of the quick-controls notification. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AnchorService.ACTION_TOGGLE_AWAKE -> Config.toggleAwake(Config.prefs(context))
            AnchorService.ACTION_LOCK -> AnchorService.instance?.lockTouch()
        }
    }
}
