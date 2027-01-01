
package com.furasco.recents

import android.os.RemoteException

class CommandUserService : ICommandService.Stub() {

    override fun execute(command: String): String {
        val process = Runtime.getRuntime().exec(
            arrayOf("sh", "-c", command)
        )

        val output = process.inputStream.bufferedReader().use {
            it.readText()
        }

        val error = process.errorStream.bufferedReader().use {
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
