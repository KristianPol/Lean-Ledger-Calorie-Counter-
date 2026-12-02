package local.caloriecounter

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.AggregateRecordsGroupedByPeriodResponse
import android.health.connect.AggregateRecordsRequest
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.LocalTimeRangeFilter
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.datatypes.DataOrigin
import android.health.connect.datatypes.StepsRecord
import android.os.Build
import android.os.OutcomeReceiver
import android.widget.LinearLayout
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate
import java.time.Period

// Reads daily step totals from Health Connect, which is part of Android 14 and newer.

/** Health Connect only allows reading back 30 days before access was first given. */
private const val SYNC_DAYS = 30L

@get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
val hasHealthConnect get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

fun Context.canReadSteps() = hasHealthConnect &&
    checkSelfPermission(HealthPermissions.READ_STEPS) == PackageManager.PERMISSION_GRANTED

/** Refreshes the saved step totals. Without access, saved steps are removed so they stop counting. */
fun MainActivity.syncSteps(announce: Boolean = false) {
    if (!canReadSteps()) {
        if (store.hasSteps()) {
            store.clearSteps()
            render()
        }
        return
    }
    if (hasHealthConnect) readSteps(announce)
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun MainActivity.readSteps(announce: Boolean) {
    val manager = getSystemService(HealthConnectManager::class.java) ?: return
    val first = LocalDate.now().minusDays(SYNC_DAYS - 1)
    val range = LocalTimeRangeFilter.Builder()
        .setStartTime(first.atStartOfDay())
        .setEndTime(LocalDate.now().plusDays(1).atStartOfDay())
        .build()
    val builder = AggregateRecordsRequest.Builder<Long>(range).addAggregationType(StepsRecord.STEPS_COUNT_TOTAL)
    store.stepSource?.let { builder.addDataOriginsFilter(DataOrigin.Builder().setPackageName(it).build()) }
    val request = builder.build()
    // The total from Health Connect avoids counting the same steps twice when several apps record them.
    manager.aggregateGroupByPeriod(
        request, Period.ofDays(1), mainExecutor,
        object : OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<Long>>, HealthConnectException> {
            override fun onResult(result: List<AggregateRecordsGroupedByPeriodResponse<Long>>) {
                val found = result.associate {
                    it.startTime.toLocalDate().toString() to (it.get(StepsRecord.STEPS_COUNT_TOTAL) ?: 0L)
                }
                val window = (0 until SYNC_DAYS).map { first.plusDays(it).toString() }
                if (store.setSteps(window.associateWith { found[it] ?: 0L }) && !isDestroyed) render()
                if (announce) toast("Steps synced")
            }

            override fun onError(error: HealthConnectException) {
                if (announce) toast("Could not read steps from Health Connect.")
            }
        },
    )
}

/** The app's name, or its package name when Android does not reveal it. */
private fun Context.appName(source: String) = runCatching {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(source, 0)).toString()
}.getOrDefault(source)

/** Shows what each app recorded today, so the user can count only one of them, for example the watch. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private fun MainActivity.chooseStepSource() {
    val manager = getSystemService(HealthConnectManager::class.java) ?: return
    val today = LocalTimeRangeFilter.Builder()
        .setStartTime(LocalDate.now().atStartOfDay())
        .setEndTime(LocalDate.now().plusDays(1).atStartOfDay())
        .build()
    // ponytail: one page of 5000 records is read. Follow nextPageToken if a day ever has more.
    val request = ReadRecordsRequestUsingFilters.Builder(StepsRecord::class.java)
        .setTimeRangeFilter(today).setPageSize(5000).build()
    manager.readRecords(
        request, mainExecutor,
        object : OutcomeReceiver<ReadRecordsResponse<StepsRecord>, HealthConnectException> {
            override fun onResult(result: ReadRecordsResponse<StepsRecord>) {
                if (isFinishing || isDestroyed) return
                val totals = result.records.groupBy { it.metadata.dataOrigin.packageName }
                    .mapValues { (_, records) -> records.sumOf { it.count } }
                // Keep the current choice selectable even if it has nothing today.
                val sources = (totals.keys + listOfNotNull(store.stepSource)).toList()
                if (sources.isEmpty()) return toast("No app has recorded steps today.")
                val labels = listOf("All apps combined") +
                    sources.map { "${appName(it)}: ${totals[it] ?: 0} steps today" }
                MaterialAlertDialogBuilder(this@chooseStepSource).setTitle("Count steps from")
                    .setSingleChoiceItems(labels.toTypedArray(), sources.indexOf(store.stepSource) + 1) { dialog, i ->
                        store.stepSource = if (i == 0) null else sources[i - 1]
                        // Old totals came from the previous source.
                        store.clearSteps()
                        render()
                        syncSteps(announce = true)
                        dialog.dismiss()
                    }
                    .setNegativeButton("Cancel", null).show()
            }

            override fun onError(error: HealthConnectException) = toast("Could not read steps from Health Connect.")
        },
    )
}

fun MainActivity.stepsCard(box: LinearLayout, day: String, connect: () -> Unit) {
    box.addView(heading("Steps"))
    if (!hasHealthConnect) {
        box.addView(muted("Step syncing needs Android 14 or newer."), spaced(top = R.dimen.space_xs))
        return
    }
    if (!canReadSteps()) {
        box.addView(muted("Read your steps from Health Connect and add the calories they burn."),
            spaced(top = R.dimen.space_xs))
        box.addView(button("Connect Health Connect", onClick = connect), spaced(top = R.dimen.space_s))
        box.addView(link("Open Health Connect access") { openHealthAccess() }, spaced())
        return
    }
    box.addView(text("${store.steps(day)} steps", com.google.android.material.R.attr.textAppearanceHeadlineSmall), spaced(top = R.dimen.space_xs))
    val noWeight = store.weights().isEmpty() && store.body == null
    box.addView(muted(
        if (noWeight) "Log your weight to estimate calories."
        else "About ${store.stepCalories(day).whole()} kcal burned (estimate)" +
            if (store.body == null) ", assuming a height of ${DEFAULT_HEIGHT_CM.whole()} cm" else "",
    ), spaced())
    box.addView(muted("Source: ${store.stepSource?.let { appName(it) } ?: "all apps combined"}"), spaced())
    box.addView(outlined("Sync now") { syncSteps(announce = true) }, spaced(top = R.dimen.space_s))
    box.addView(link("Choose step source") { if (hasHealthConnect) chooseStepSource() }, spaced())
}

/** The system page where access can be given or removed. Needed after the permission prompt was declined twice. */
fun MainActivity.openHealthAccess() {
    if (!hasHealthConnect) return
    runCatching {
        startActivity(Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS)
            .putExtra(Intent.EXTRA_PACKAGE_NAME, packageName))
    }.onFailure { toast("Open Health Connect in your phone's settings.") }
}
