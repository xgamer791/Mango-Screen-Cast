package com.mangoscreencast.tv.shell

/**
 * What Mango asks the TV's shell to delete an app, or put one back, and how it reads the answer. Only a
 * package name Android could have (letters, digits, `_`, dots) ever goes into a command.
 *
 * An app the TV came with: its updates first (`pm uninstall-system-updates`, the copies of it Google Play
 * put in the TV's storage), then the app for this user (`pm uninstall --user`), with everything it keeps;
 * what's left is the copy in the TV's read-only system partition, which no app or shell can remove and
 * which `cmd package install-existing` puts back. Any other app: uninstalled, for every user.
 */
object RemovalCommands {
    private val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    fun isPackage(name: String) = PACKAGE.matches(name)

    fun delete(packageName: String, builtIn: Boolean, updated: Boolean, user: Int): List<String> {
        require(isPackage(packageName)) { "not a package name: $packageName" }
        return if (builtIn) {
            listOfNotNull("pm uninstall-system-updates $packageName".takeIf { updated }, "pm uninstall --user $user $packageName")
        } else {
            listOf("pm uninstall $packageName")
        }
    }

    fun putBack(packageName: String, user: Int): String {
        require(isPackage(packageName)) { "not a package name: $packageName" }
        return "cmd package install-existing --user $user $packageName"
    }

    /** `pm uninstall` says "Success", or "Failure [why]". */
    fun deleted(output: String) = output.lineSequence().any { it.trim() == "Success" }

    /** `install-existing` says "Package … installed for user: 0". */
    fun putBack(output: String) = output.contains("installed for user")

    /** What went wrong, from the shell's answer: its "Failure [why]", or its last line. */
    fun why(output: String): String =
        Regex("Failure \\[([^\\]]+)]").find(output)?.groupValues?.get(1)
            ?: output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }
            ?: "no answer"
}
