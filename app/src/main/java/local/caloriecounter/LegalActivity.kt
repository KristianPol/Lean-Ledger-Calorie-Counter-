package local.caloriecounter

import android.content.Intent
import android.os.Bundle
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

/** Shows one of the policy files, or the changelog, from the assets. They are plain Markdown, so only the markers are removed. */
class LegalActivity : AppCompatActivity() {
    override fun onCreate(state: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        super.onCreate(state)
        val file = intent.getStringExtra(FILE).orEmpty()
        val body = if (file == CHANGELOG || file in FILES.map { it.second }) assets.open(file).bufferedReader().use { it.readText() } else ""
        val box = column(R.dimen.space_l).apply {
            for (line in body.lines()) when {
                line.startsWith("# ") -> addView(title(line.drop(2)), spaced(top = R.dimen.space_s))
                line.startsWith("## ") -> addView(heading(line.drop(3)), spaced(top = R.dimen.space_m))
                line.isBlank() -> {}
                line.startsWith("- ") -> addView(text("• " + line.drop(2).replace("**", "").replace("`", "")), spaced(top = R.dimen.space_xs))
                else -> addView(text(line.replace("**", "").replace("`", "")), spaced(top = R.dimen.space_xs))
            }
            padForSystemBars()
        }
        setContentView(ScrollView(this).apply { addView(box) })
    }

    companion object {
        const val FILE = "file"
        const val CHANGELOG = "CHANGELOG.md"
        val FILES = listOf(
            "Privacy policy" to "PRIVACY.md",
            "Terms and health disclaimer" to "TERMS.md",
            "Credits and licences" to "THIRD_PARTY.md",
            "Security" to "SECURITY.md",
        )
    }
}

fun MainActivity.legalCard(box: android.widget.LinearLayout, showHeading: Boolean = true) {
    if (showHeading) box.addView(heading("Legal and privacy"))
    box.addView(muted(
        "Your data stays on this phone. LeanLedger gives estimates, not medical advice. For people aged 14 and over. " +
            "Not affiliated with MyFitnessPal, Open Food Facts, Apple or Google.",
    ), spaced(top = R.dimen.space_xs))
    for ((name, file) in LegalActivity.FILES) {
        box.addView(link(name) {
            startActivity(Intent(this, LegalActivity::class.java).putExtra(LegalActivity.FILE, file))
        }, spaced())
    }
}
