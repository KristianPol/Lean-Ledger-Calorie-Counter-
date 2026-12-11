package local.caloriecounter

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

/** Health Connect requires a screen that explains how the app uses health data. */
class PrivacyActivity : AppCompatActivity() {
    override fun onCreate(state: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(state)
        setContentView(column(R.dimen.space_l).apply {
            addView(title("How steps are used"))
            addView(text(
                "LeanLedger only reads your step counts from Health Connect. It uses them to show daily " +
                    "steps and to estimate the calories they burn. Daily totals are stored by the app on this phone. " +
                    "They are not sent anywhere unless you share your diary yourself. Android backup may copy " +
                    "app data if it is turned on. You can remove access in Health Connect at any time.",
            ), spaced(top = R.dimen.space_m))
            padForSystemBars()
        })
    }
}
