
package com.furasco.recents

import android.app.Activity
import android.os.Bundle
import android.os.IBinder
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import rikka.shizuku.Shizuku
import rikka.shizuku.Shizuku.UserServiceArgs
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val executor =
        Executors.newSingleThreadExecutor()

    private lateinit var container: LinearLayout
    private lateinit var status: TextView

    @Volatile
    private var commandService: ICommandService? = null

    private var serviceBinding = false

    private val userServiceArgs by lazy {
        UserServiceArgs(
            ComponentName(
                packageName,
                CommandUserService::class.java.name
            )
        )
            .daemon(false)
            .processNameSuffix("furasco_command")
            .version(4)
    }

    private data class RecentTask(
        val taskId: Int,
        val stackId: Int,
        val packageName: String,
        val component: String
    )

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener {
                requestCode, grantResult ->

            if (requestCode == 1001) {
                if (
                    grantResult ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    refreshTasks()
                } else {
                    showStatus(
                        "Autorizzazione Shizuku negata."
                    )
                }
            }
        }

    private val serviceConnection =
        object : ServiceConnection {

            override fun onServiceConnected(
                name: ComponentName?,
                service: IBinder?
            ) {

                commandService =
                    service?.let {
                        ICommandService.Stub.asInterface(it)
                    }

                serviceBinding =
                    commandService != null

                if (commandService != null) {
                    refreshTasks()
                } else {
                    showStatus(
                        "Errore: Binder Shizuku non valido."
                    )
                }
            }

            override fun onServiceDisconnected(
                name: ComponentName?
            ) {

                commandService = null
                serviceBinding = false

                showStatus(
                    "Connessione Shizuku interrotta."
                )

                runOnUiThread {
                    refreshTasks()
                }
            }
        }

    override fun onCreate(
        savedInstanceState: Bundle?
    ) {
        super.onCreate(savedInstanceState)

        Shizuku.addRequestPermissionResultListener(
            permissionListener
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 12)
            setBackgroundColor(
                Color.rgb(25, 25, 25)
            )
        }

        val title = TextView(this).apply {
            text = "Furasco Recents"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 15, 0, 20)
        }

        status = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 15)
        }

        val closeAll = Button(this).apply {
            text = "Chiudi tutte"
            setOnClickListener {
                closeAllTasks()
            }
        }

        val exitApp = Button(this).apply {
            text = "Esci da Furasco Recents"
            setOnClickListener {
                confirmExitApp()
            }
        }

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(this).apply {
            addView(container)
        }

        val footerDivider = View(this).apply {
            setBackgroundColor(Color.DKGRAY)
        }

        val credits = TextView(this).apply {
            text = "Fatto da Orlando Giammarino"
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 5)
        }

        val github = TextView(this).apply {
            text = "GitHub · Furasco Recents"
            textSize = 13f
            setTextColor(Color.rgb(100, 181, 246))
            gravity = Gravity.CENTER
            setPadding(0, 5, 0, 5)
            setOnClickListener {
                openLink(
                    "https://github.com/Furasco/Furasco-Recents"
                )
            }
        }

        val email = TextView(this).apply {
            text = "orlando.giammarino87@gmail.com"
            textSize = 13f
            setTextColor(Color.rgb(100, 181, 246))
            gravity = Gravity.CENTER
            setPadding(0, 5, 0, 8)
            setOnClickListener {
                openLink(
                    "mailto:orlando.giammarino87@gmail.com"
                )
            }
        }

        root.addView(title)
        root.addView(status)
        root.addView(closeAll)
        root.addView(exitApp)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                -1,
                0,
                1f
            )
        )

        root.addView(
            footerDivider,
            LinearLayout.LayoutParams(-1, 1)
        )

        root.addView(credits)
        root.addView(github)
        root.addView(email)

        setContentView(root)
    }

    private fun confirmExitApp() {

        android.app.AlertDialog.Builder(this)
            .setTitle("Chiudere Furasco Recents?")
            .setMessage(
                "Furasco Recents verrà chiusa e rimossa " +
                "dalle app recenti. Shizuku resterà attivo " +
                "e l'autorizzazione verrà mantenuta."
            )
            .setNegativeButton("Annulla", null)
            .setPositiveButton("Esci") { _, _ ->
                finishAndRemoveTask()
            }
            .show()
    }

    private fun openLink(url: String) {
        try {
            val intent =
                if (url.startsWith("mailto:")) {
                    Intent(
                        Intent.ACTION_SENDTO,
                        Uri.parse(url)
                    )
                } else {
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(url)
                    )
                }

            startActivity(intent)

        } catch (_: Exception) {
            Toast.makeText(
                this,
                "Nessuna applicazione disponibile per aprire il collegamento.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTasks()
    }

    override fun onDestroy() {

        Shizuku.removeRequestPermissionResultListener(
            permissionListener
        )

        if (serviceBinding) {
            Shizuku.unbindUserService(
                userServiceArgs,
                serviceConnection,
                true
            )

            serviceBinding = false
            commandService = null
        }

        executor.shutdown()

        super.onDestroy()
    }

    private fun refreshTasks() {

        if (!Shizuku.pingBinder()) {
            showStatus("Shizuku non è avviato.")
            return
        }

        if (
            Shizuku.checkSelfPermission() !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Shizuku.requestPermission(1001)
            showStatus(
                "In attesa dell'autorizzazione Shizuku."
            )
            return
        }

        if (commandService == null) {

            if (!serviceBinding) {
                try {
                    serviceBinding = true

                    Shizuku.bindUserService(
                        userServiceArgs,
                        serviceConnection
                    )

                    showStatus(
                        "Connessione a Shizuku..."
                    )

                } catch (e: Exception) {
                    serviceBinding = false
                    showStatus(
                        "Errore Shizuku: ${e.message}"
                    )
                }
            }

            return
        }

        showStatus(
            "Lettura delle schede recenti..."
        )

        executor.execute {
            try {
                val output =
                    runShell("__RECENTS__")

                val tasks = parseTasks(output)

                runOnUiThread {
                    displayTasks(tasks)
                }

            } catch (e: Exception) {
                showStatus(
                    "Errore lettura: ${e.message}"
                )
            }
        }
    }

    private fun parseTasks(
        output: String
    ): List<RecentTask> {

        return output.lines()
            .mapNotNull { line ->

                val parts =
                    line.trim().split("|")

                if (parts.size < 4) {
                    return@mapNotNull null
                }

                val taskId =
                    parts[0].toIntOrNull()
                        ?: return@mapNotNull null

                val stackId =
                    parts[1].toIntOrNull() ?: -1

                val pkg = parts[2]
                val component = parts[3]

                if (
                    pkg.isBlank() ||
                    pkg == packageName
                ) {
                    return@mapNotNull null
                }

                RecentTask(
                    taskId,
                    stackId,
                    pkg,
                    component
                )
            }
            .distinctBy { it.taskId }
    }

    private fun displayTasks(
        tasks: List<RecentTask>
    ) {

        container.removeAllViews()

        if (tasks.isEmpty()) {
            showStatus(
                "Nessuna scheda recente trovata."
            )
            return
        }

        showStatus(
            "${tasks.size} schede recenti"
        )

        for (task in tasks) {

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(5, 12, 5, 12)
            }

            val icon = ImageView(this)

            val label = TextView(this).apply {
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding(12, 0, 5, 0)
            }

            try {
                val info =
                    packageManager.getApplicationInfo(
                        task.packageName,
                        0
                    )

                icon.setImageDrawable(
                    packageManager.getApplicationIcon(info)
                )

                label.text =
                    packageManager.getApplicationLabel(
                        info
                    ).toString()

            } catch (_: Exception) {
                label.text = task.packageName
            }

            val open = Button(this).apply {
                text = "Apri"
                setOnClickListener {
                    openTask(task)
                }
            }

            val close = Button(this).apply {
                text = "Chiudi"
                setOnClickListener {
                    removeTask(task)
                }
            }

            row.addView(icon, 64, 64)

            row.addView(
                label,
                LinearLayout.LayoutParams(
                    0,
                    -2,
                    1f
                )
            )

            row.addView(open)
            row.addView(close)

            container.addView(row)

            val divider = View(this).apply {
                setBackgroundColor(Color.DKGRAY)
            }

            container.addView(
                divider,
                LinearLayout.LayoutParams(-1, 1)
            )
        }
    }

    private fun openTask(
        task: RecentTask
    ) {

        executor.execute {
            try {
                val result = runShell(
                    "__MOVE_TASK__:${task.taskId}"
                )

                if (!result.startsWith("OK|")) {
                    throw IllegalStateException(
                        "Impossibile aprire il task: $result"
                    )
                }

                runOnUiThread {
                    showStatus(
                        "Richiesta di apertura inviata."
                    )
                }

            } catch (e: Exception) {
                showStatus(
                    "Errore apertura: ${e.message}"
                )
            }
        }
    }

    private fun removeTask(
        task: RecentTask
    ) {

        executor.execute {
            try {
                val result = runShell(
                    "__REMOVE_TASK__:${task.taskId}"
                )

                if (!result.startsWith("OK|")) {
                    throw IllegalStateException(
                        "Il task ${task.taskId} non è stato rimosso: $result"
                    )
                }

                Thread.sleep(300)

                runOnUiThread {
                    refreshTasks()
                }

            } catch (e: Exception) {
                showStatus(
                    "Errore chiusura: ${e.message}"
                )
            }
        }
    }

    private fun closeAllTasks() {

        executor.execute {
            try {
                showStatus(
                    "Chiusura delle schede recenti..."
                )

                val result =
                    runShell("__CLOSE_ALL__")

                val parts =
                    result.trim().split("|")

                if (
                    parts.size >= 3 &&
                    parts[0] == "RESULT"
                ) {

                    val closed = parts[1]
                    val failed = parts[2]

                    runOnUiThread {
                        showStatus(
                            "Chiuse: $closed  |  Non chiuse: $failed"
                        )

                        refreshTasks()
                    }

                } else {
                    throw IllegalStateException(
                        "Risposta inattesa: $result"
                    )
                }

            } catch (e: Exception) {
                showStatus(
                    "Errore chiusura collettiva: ${e.message}"
                )
            }
        }
    }

    private fun runShell(
        command: String
    ): String {

        val service = commandService
            ?: throw IllegalStateException(
                "Servizio Shizuku non disponibile"
            )

        return service.execute(command)
            ?: throw IllegalStateException(
                "Il servizio Shizuku ha restituito null"
            )
    }

    private fun showStatus(
        message: String
    ) {
        runOnUiThread {
            status.text = message
        }
    }
}
