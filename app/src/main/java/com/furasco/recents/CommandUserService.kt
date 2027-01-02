
package com.furasco.recents

import android.os.RemoteException
import android.os.Bundle
import android.content.ComponentName
import android.content.Intent
import java.lang.reflect.InvocationTargetException

class CommandUserService : ICommandService.Stub() {

    companion object {
        private const val CMD_RECENTS = "__RECENTS__"
        private const val CMD_CLOSE_ALL = "__CLOSE_ALL__"
        private const val CMD_REMOVE_PREFIX = "__REMOVE_TASK__:"
        private const val CMD_MOVE_PREFIX = "__MOVE_TASK__:"

        private const val RECENT_IGNORE_UNAVAILABLE = 2
        private const val ACTIVITY_TYPE_HOME = 2
    }

    override fun execute(command: String): String {
        return try {
            when {
                command == CMD_RECENTS -> getRecentTasks()

                command == CMD_CLOSE_ALL -> closeAllRecentTasks()

                command.startsWith(CMD_REMOVE_PREFIX) -> {
                    val id = command.substring(
                        CMD_REMOVE_PREFIX.length
                    ).toInt()
                    removeRecentTask(id)
                }

                command.startsWith(CMD_MOVE_PREFIX) -> {
                    val id = command.substring(
                        CMD_MOVE_PREFIX.length
                    ).toInt()
                    moveRecentTaskToFront(id)
                }

                else -> executeShell(command)
            }
        } catch (e: Exception) {
            throw RemoteException(
                e.cause?.message ?: e.message ?: "Errore servizio"
            )
        }
    }

    private fun getActivityTaskManager(): Pair<Class<*>, Any> {
        val managerClass =
            Class.forName("android.app.ActivityTaskManager")

        val getService =
            managerClass.getDeclaredMethod("getService")

        getService.isAccessible = true

        val service = getService.invoke(null)
            ?: throw IllegalStateException(
                "ActivityTaskManager non disponibile"
            )

        val interfaceClass =
            Class.forName("android.app.IActivityTaskManager")

        return Pair(interfaceClass, service)
    }

    private fun invokeSystem(
        methodName: String,
        vararg args: Any?
    ): Any? {

        val (interfaceClass, service) =
            getActivityTaskManager()

        val method = when (methodName) {

            "getRecentTasks" -> interfaceClass.getMethod(
                methodName,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            )

            "removeTask" -> interfaceClass.getMethod(
                methodName,
                Int::class.javaPrimitiveType
            )

            "moveTaskToFront" -> interfaceClass.getMethod(
                methodName,
                Class.forName("android.app.IApplicationThread"),
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Bundle::class.java
            )

            else -> throw IllegalArgumentException(
                "Metodo non supportato: $methodName"
            )
        }

        return try {
            method.invoke(service, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    private fun getApplicationThread(): Any {

        val activityThreadClass =
            Class.forName("android.app.ActivityThread")

        val currentActivityThread =
            activityThreadClass.getDeclaredMethod(
                "currentActivityThread"
            )

        currentActivityThread.isAccessible = true

        val activityThread =
            currentActivityThread.invoke(null)
                ?: throw IllegalStateException(
                    "ActivityThread non disponibile"
                )

        val getApplicationThread =
            activityThreadClass.getDeclaredMethod(
                "getApplicationThread"
            )

        getApplicationThread.isAccessible = true

        return getApplicationThread.invoke(activityThread)
            ?: throw IllegalStateException(
                "ApplicationThread non disponibile"
            )
    }

    private fun readIntField(
        obj: Any,
        name: String
    ): Int? {
        return try {
            obj.javaClass.getField(name).getInt(obj)
        } catch (_: Exception) {
            null
        }
    }

    private fun readObjectField(
        obj: Any,
        name: String
    ): Any? {
        return try {
            obj.javaClass.getField(name).get(obj)
        } catch (_: Exception) {
            null
        }
    }

    private fun getTaskComponent(
        info: Any
    ): ComponentName? {

        val top = readObjectField(info, "topActivity")

        if (top is ComponentName) return top

        val baseIntent =
            readObjectField(info, "baseIntent")

        if (baseIntent is Intent) {
            baseIntent.component?.let {
                return it
            }
        }

        val original =
            readObjectField(info, "origActivity")

        return original as? ComponentName
    }

    private fun readRecentTasks(): List<RecentEntry> {

        val result = invokeSystem(
            "getRecentTasks",
            100,
            RECENT_IGNORE_UNAVAILABLE,
            0
        ) ?: return emptyList()

        val list = result.javaClass
            .getMethod("getList")
            .invoke(result) as? List<*>
            ?: return emptyList()

        val entries = mutableListOf<RecentEntry>()

        for (info in list) {

            if (info == null) continue

            val taskId =
                readIntField(info, "persistentId")
                    ?: readIntField(info, "id")
                    ?: continue

            val stackId =
                readIntField(info, "stackId") ?: -1

            val activityType =
                readIntField(info, "activityType")

            if (activityType == ACTIVITY_TYPE_HOME) {
                continue
            }

            val component =
                getTaskComponent(info) ?: continue

            val packageName = component.packageName

            if (
                packageName.isBlank() ||
                packageName == "com.furasco.recents"
            ) {
                continue
            }

            entries.add(
                RecentEntry(
                    taskId,
                    stackId,
                    packageName,
                    component.flattenToString()
                )
            )
        }

        return entries.distinctBy { it.taskId }
    }

    private data class RecentEntry(
        val taskId: Int,
        val stackId: Int,
        val packageName: String,
        val component: String
    )

    private fun getRecentTasks(): String {
        return readRecentTasks().joinToString("\n") {
            "${it.taskId}|${it.stackId}|${it.packageName}|${it.component}"
        }
    }

    private fun removeRecentTask(taskId: Int): String {

        val removed =
            invokeSystem("removeTask", taskId) as? Boolean
                ?: false

        return if (removed) {
            "OK|$taskId"
        } else {
            "NOT_FOUND|$taskId"
        }
    }

    private fun moveRecentTaskToFront(
        taskId: Int
    ): String {

        val taskExists =
            readRecentTasks().any {
                it.taskId == taskId
            }

        if (!taskExists) {
            return "NOT_FOUND|$taskId"
        }

        val applicationThread =
            getApplicationThread()

        invokeSystem(
            "moveTaskToFront",
            applicationThread,
            "com.android.shell",
            taskId,
            0,
            null
        )

        return "OK|$taskId"
    }

    private fun closeAllRecentTasks(): String {

        val tasks = readRecentTasks()

        var closed = 0
        var failed = 0

        for (task in tasks) {
            try {
                val removed =
                    invokeSystem(
                        "removeTask",
                        task.taskId
                    ) as? Boolean ?: false

                if (removed) {
                    closed++
                } else {
                    failed++
                }

            } catch (_: Exception) {
                failed++
            }
        }

        return "RESULT|$closed|$failed"
    }

    private fun executeShell(
        command: String
    ): String {

        val process = Runtime.getRuntime().exec(
            arrayOf("sh", "-c", command)
        )

        val output =
            process.inputStream.bufferedReader().use {
                it.readText()
            }

        val error =
            process.errorStream.bufferedReader().use {
                it.readText()
            }

        val exitCode = process.waitFor()

        if (exitCode != 0) {
            throw RemoteException(error)
        }

        return output
    }

    override fun destroy() {
        System.exit(0)
    }
}
