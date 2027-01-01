
package com.furasco.recents

import android.app.Activity
import android.os.Bundle
import android.os.IBinder
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import rikka.shizuku.Shizuku
import rikka.shizuku.Shizuku.UserServiceArgs
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val executor = Executors.newSingleThreadExecutor()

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
            .version(2)
    }

    private val serviceConnection = object : ServiceConnection {

        override fun onServiceConnected(
            name: ComponentName?,
            service: IBinder?
        ) {
            commandService =
                service?.let { ICommandService.Stub.asInterface(it) }

            serviceBinding = commandService != null

            if (commandService != null) {
                refreshTasks()
            } else {
                showStatus("Errore: Binder Shizuku non valido.")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            commandService = null
            serviceBinding = false

            showStatus("Connessione Shizuku interrotta.")

            runOnUiThread {
                refreshTasks()
            }
        }
    }

    private data class RecentTask(
        val id: Int,
        val packageName: String
    )

    private data class RecentStack(
        val id: Int,
        val taskId: Int,
        val packageName: String
    )

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener {
            requestCode, grantResult ->

            if (requestCode == 1001) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    refreshTasks()
                } else {
                    showStatus("Autorizzazione Shizuku negata.")
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Shizuku.addRequestPermissionResultListener(permissionListener)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundColor(Color.rgb(25, 25, 25))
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

        val refresh = Button(this).apply {
            text = "Aggiorna"
            setOnClickListener {
                refreshTasks()
            }
        }

        val closeAll = Button(this).apply {
            text = "Chiudi tutte"
            setOnClickListener {
                closeAllTasks()
            }
        }

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(this).apply {
            addView(container)
        }

        root.addView(title)
        root.addView(status)
        root.addView(refresh)
        root.addView(closeAll)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(root)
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

        if (Shizuku.checkSelfPermission() !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Shizuku.requestPermission(1001)
            showStatus("In attesa dell'autorizzazione Shizuku.")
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

                    showStatus("Connessione a Shizuku...")

                } catch (e: Exception) {
                    serviceBinding = false
                    showStatus("Errore Shizuku: ${e.message}")
                }
            }

            return
        }

        showStatus("Lettura delle app recenti...")

        executor.execute {
            try {
                val output = runShell("dumpsys activity recents")
                val tasks = parseTasks(output)

                runOnUiThread {
                    displayTasks(tasks)
                }

            } catch (e: Exception) {
                showStatus("Errore: ${e.message}")
            }
        }
    }

    private fun parseTasks(output: String): List<RecentTask> {

        val result = mutableMapOf<Int, String>()
        var currentId: Int? = null

        val taskRegex = Regex(
            """(?:TaskRecord|Task)\{[^}]*#(\d+)"""
        )

        val packageRegex = Regex(
            """\bA=([A-Za-z0-9_.]+)"""
        )

        val activityRegex = Regex(
            """realActivity=ComponentInfo\{([A-Za-z0-9_.]+)/"""
        )

        for (line in output.lines()) {

            val taskMatch = taskRegex.find(line)

            if (taskMatch != null) {
                currentId =
                    taskMatch.groupValues[1].toIntOrNull()
            }

            val id = currentId ?: continue

            val pkg = packageRegex.find(line)
                ?.groupValues?.get(1)
                ?: activityRegex.find(line)
                    ?.groupValues?.get(1)

            if (pkg != null && pkg != packageName) {
                result[id] = pkg
            }
        }

        return result.map {
            RecentTask(it.key, it.value)
        }
    }

    private fun parseStacks(output: String): List<RecentStack> {

        val result = mutableListOf<RecentStack>()

        var stackId: Int? = null

        val stackRegex = Regex(
            """Stack id=(\d+)"""
        )

        val taskRegex = Regex(
            """taskId=(\d+):\s+([A-Za-z0-9_.]+)/"""
        )

        for (line in output.lines()) {

            val stackMatch = stackRegex.find(line)

            if (stackMatch != null) {
                stackId =
                    stackMatch.groupValues[1].toIntOrNull()
                continue
            }

            val taskMatch = taskRegex.find(line)

            if (taskMatch != null) {

                val sid = stackId ?: continue

                val taskId =
                    taskMatch.groupValues[1].toIntOrNull()
                        ?: continue

                val pkg = taskMatch.groupValues[2]

                if (pkg != packageName) {
                    result.add(
                        RecentStack(sid, taskId, pkg)
                    )
                }
            }
        }

        return result
    }

    private fun displayTasks(tasks: List<RecentTask>) {

        container.removeAllViews()

        if (tasks.isEmpty()) {
            showStatus("Nessuna app recente trovata.")
            return
        }

        showStatus("${tasks.size} schede recenti")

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
                val info = packageManager.getApplicationInfo(
                    task.packageName,
                    0
                )

                icon.setImageDrawable(
                    packageManager.getApplicationIcon(info)
                )

                label.text =
                    packageManager.getApplicationLabel(info).toString()

            } catch (_: Exception) {
                label.text = task.packageName
            }

            val close = Button(this).apply {
                text = "Chiudi"
                setOnClickListener {
                    removeTask(task.id)
                }
            }

            row.addView(icon, 64, 64)

            row.addView(
                label,
                LinearLayout.LayoutParams(0, -2, 1f)
            )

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

    private fun removeTask(id: Int) {

        executor.execute {
            try {
                val output = runShell("am stack list")
                val stacks = parseStacks(output)

                val stack = stacks.firstOrNull {
                    it.taskId == id
                } ?: throw IllegalStateException(
                    "Stack non trovato per il task $id"
                )

                runShell("am stack remove ${stack.id}")

                Thread.sleep(400)

                runOnUiThread {
                    refreshTasks()
                }

            } catch (e: Exception) {
                showStatus("Errore chiusura: ${e.message}")
            }
        }
    }

    private fun closeAllTasks() {

        executor.execute {
            try {
                val output = runShell("am stack list")
                val stacks = parseStacks(output)

                for (stack in stacks) {
                    runShell("am stack remove ${stack.id}")
                }

                Thread.sleep(500)

                runOnUiThread {
                    refreshTasks()
                }

            } catch (e: Exception) {
                showStatus("Errore: ${e.message}")
            }
        }
    }

    private fun runShell(command: String): String {

        val service = commandService
            ?: throw IllegalStateException(
                "Servizio Shizuku non disponibile"
            )

        return service.execute(command)
    }

    private fun showStatus(message: String) {
        runOnUiThread {
            status.text = message
        }
    }
}
