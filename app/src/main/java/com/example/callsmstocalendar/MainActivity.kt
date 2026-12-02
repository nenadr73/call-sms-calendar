package com.example.callsmstocalendar

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.callsmstocalendar.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PrefsManager
    private val executor = Executors.newSingleThreadExecutor()
    private var calendars: List<CalendarInfo> = emptyList()

    private val requiredPermissions = arrayOf(
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_SMS,
        Manifest.permission.RECEIVE_SMS,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.READ_CALENDAR,
        Manifest.permission.WRITE_CALENDAR
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        updatePermissionStatus()
        loadCalendars()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySafeInsetsForHonor()

        prefs = PrefsManager(this)

        setupLookbackControls()
        setupSwitches()
        setupButtons()
        updatePermissionStatus()
        loadCalendars()
        updateLastSyncLabel()

        if (prefs.autoSyncEnabled) {
            SyncWorker.schedulePeriodic(this)
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
        loadCalendars()
        updateLastSyncLabel()
        if (prefs.autoSyncEnabled && hasAllPermissions() && prefs.targetCalendarId > 0) {
            runSyncInBackground(silent = true, source = "Otvaranje")
        }
    }

    private fun applySafeInsetsForHonor() {
        val density = resources.displayMetrics.density
        val extraTopPx = (28 * density).toInt()
        val sidePx = (20 * density).toInt()
        val bottomPx = (24 * density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootScroll) { _, insets ->
            val sysBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            binding.mainContainer.setPadding(
                sidePx + sysBars.left,
                sysBars.top + extraTopPx,
                sidePx + sysBars.right,
                bottomPx + sysBars.bottom
            )
            insets
        }
    }

    private fun setupLookbackControls() {
        binding.etLookbackDays.setText(prefs.lookbackDays.toString())

        binding.etLookbackDays.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val parsed = s?.toString()?.toIntOrNull()
                if (parsed != null && parsed in 1..365) {
                    prefs.lookbackDays = parsed
                }
            }
        })

        binding.btnDays7.setOnClickListener { setLookbackDays(7) }
        binding.btnDays30.setOnClickListener { setLookbackDays(30) }
        binding.btnDays90.setOnClickListener { setLookbackDays(90) }
    }

    private fun setLookbackDays(days: Int) {
        prefs.lookbackDays = days
        binding.etLookbackDays.setText(days.toString())
        binding.etLookbackDays.setSelection(binding.etLookbackDays.text?.length ?: 0)
    }

    private fun setupSwitches() {
        binding.switchAutoSync.isChecked = prefs.autoSyncEnabled
        binding.switchTrackCalls.isChecked = prefs.trackCalls
        binding.switchTrackMissed.isChecked = prefs.trackMissedCalls
        binding.switchTrackSms.isChecked = prefs.trackSms
        binding.switchIncludeSmsBody.isChecked = prefs.includeSmsBody

        binding.switchAutoSync.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoSyncEnabled = isChecked
            if (isChecked) {
                SyncWorker.schedulePeriodic(this)
            } else {
                SyncWorker.cancelPeriodic(this)
            }
        }
        binding.switchTrackCalls.setOnCheckedChangeListener { _, isChecked ->
            prefs.trackCalls = isChecked
        }
        binding.switchTrackMissed.setOnCheckedChangeListener { _, isChecked ->
            prefs.trackMissedCalls = isChecked
        }
        binding.switchTrackSms.setOnCheckedChangeListener { _, isChecked ->
            prefs.trackSms = isChecked
        }
        binding.switchIncludeSmsBody.setOnCheckedChangeListener { _, isChecked ->
            prefs.includeSmsBody = isChecked
        }
    }

    private fun setupButtons() {
        binding.btnGrantPermissions.setOnClickListener {
            permissionLauncher.launch(requiredPermissions)
        }

        binding.btnBatterySettings.setOnClickListener {
            showHonorBatteryDialog()
        }

        binding.btnRefreshCalendars.setOnClickListener {
            SyncEngine.requestAllGoogleCalendarSync(this)
            loadCalendars()
            Toast.makeText(this, "Lista kalendara osvežena (${calendars.size}).", Toast.LENGTH_SHORT).show()
        }

        binding.btnClearLog.setOnClickListener {
            prefs.clearSyncLog()
            updateLastSyncLabel()
        }

        binding.btnSyncNow.setOnClickListener {
            if (!hasAllPermissions()) {
                Toast.makeText(this, "Prvo dodeli sve dozvole.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (prefs.targetCalendarId <= 0L) {
                Toast.makeText(this, "Izaberi ciljni kalendar.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val typed = binding.etLookbackDays.text?.toString()?.toIntOrNull()
            if (typed == null || typed !in 1..365) {
                Toast.makeText(this, "Unesi broj dana između 1 i 365.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.lookbackDays = typed
            runSyncInBackground(silent = false, source = "Ručno")
        }
    }

    private fun runSyncInBackground(silent: Boolean, source: String) {
        binding.btnSyncNow.isEnabled = false
        binding.btnSyncNow.text = "Sinhronizujem..."
        executor.execute {
            var added = 0
            var errorMsg: String? = null
            try {
                added = SyncEngine.syncNow(this, source = source)
            } catch (e: Exception) {
                errorMsg = "${e.javaClass.simpleName}: ${e.message}"
                prefs.appendSyncLog("[$source] Greška: $errorMsg")
            }
            runOnUiThread {
                binding.btnSyncNow.isEnabled = true
                binding.btnSyncNow.text = "Sinhronizuj sada"
                updateLastSyncLabel()
                if (!silent) {
                    val msg = if (errorMsg != null) {
                        "Greška: $errorMsg"
                    } else {
                        "Sinhronizovano novih događaja: $added"
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadCalendars() {
        calendars = SyncEngine.getWritableCalendars(this)
        if (calendars.isEmpty()) {
            val emptyAdapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                listOf("Nema dostupnih kalendara (dodeli dozvolu)")
            )
            emptyAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            binding.spinnerCalendars.adapter = emptyAdapter
            return
        }

        val labels = calendars.map {
            val tag = if (it.accountType == "com.google") "Google" else it.accountType
            val syncWarn = if (it.syncEvents == 0) " [SYNC OFF]" else ""
            "${it.displayName} (${it.accountName} • $tag)$syncWarn"
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerCalendars.adapter = adapter

        val savedId = prefs.targetCalendarId
        val savedIdx = calendars.indexOfFirst { it.id == savedId }
        binding.spinnerCalendars.onItemSelectedListener = null
        if (savedIdx >= 0) {
            binding.spinnerCalendars.setSelection(savedIdx, false)
        } else if (savedId <= 0L) {
            val defaultCal = calendars.firstOrNull { it.accountType == "com.google" } ?: calendars.first()
            prefs.targetCalendarId = defaultCal.id
            val idx = calendars.indexOf(defaultCal)
            if (idx >= 0) binding.spinnerCalendars.setSelection(idx, false)
        }

        var ignoreFirstSelection = true
        binding.spinnerCalendars.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignoreFirstSelection) {
                    ignoreFirstSelection = false
                    return
                }
                if (position in calendars.indices) {
                    prefs.targetCalendarId = calendars[position].id
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun updatePermissionStatus() {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        binding.tvPermissionStatus.text = if (missing.isEmpty()) {
            "Status: Sve dozvole su odobrene."
        } else {
            "Nedostaju dozvole (${missing.size}). Klikni na 'Dodeli dozvole'."
        }
        binding.btnGrantPermissions.isEnabled = missing.isNotEmpty()
    }

    private fun hasAllPermissions(): Boolean {
        return requiredPermissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun updateLastSyncLabel() {
        val ts = prefs.lastSyncRunTime
        binding.tvLastSync.text = if (ts <= 0L) {
            "Poslednja sinhronizacija: nikad"
        } else {
            val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault())
            "Poslednja sinhronizacija: ${fmt.format(Date(ts))}"
        }
        val log = prefs.lastSyncLog
        binding.tvSyncDiag.text = if (log.isBlank()) {
            "Dijagnostika: još nije pokrenuto."
        } else {
            log
        }
    }

    @SuppressLint("BatteryLife")
    private fun showHonorBatteryDialog() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val ignoring = pm.isIgnoringBatteryOptimizations(packageName)

        val message = buildString {
            append("Za pouzdan rad na Honor MagicOS sistemu:\n\n")
            append("1. Podešavanja > Baterija > Pokretanje aplikacija > isključi 'Automatski' za ovu aplikaciju i uključi sva 3 prekidača.\n")
            append("2. Optimizacija baterije > Ne dozvoli.\n")
            append("3. U pregledu nedavnih aplikacija (Recents) prevuci karticu nadole da je zaključaš.")
        }

        AlertDialog.Builder(this)
            .setTitle("Honor MagicOS podešavanja")
            .setMessage(message)
            .setPositiveButton(if (ignoring) "Otvori podešavanja baterije" else "Isključi optimizaciju") { _, _ ->
                if (!ignoring) {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } else {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            .setNegativeButton("Zatvori", null)
            .show()
    }
}
