package com.luminus.dsuloader.install

object InstallCommand {
    fun build(imagePath: String, systemSizeBytes: Long, userdataSizeBytes: Long): String {
        require(imagePath.isNotBlank())
        require(systemSizeBytes > 0L)
        require(userdataSizeBytes > 0L)
        val uri = "file://${imagePath}"
        return "am start-activity -n com.android.dynsystem/com.android.dynsystem.VerificationActivity " +
            "-a android.os.image.action.START_INSTALL -d ${shellQuote(uri)} " +
            "--el KEY_SYSTEM_SIZE $systemSizeBytes --el KEY_USERDATA_SIZE $userdataSizeBytes"
    }

    fun adb(imagePath: String, systemSizeBytes: Long, userdataSizeBytes: Long): String =
        "adb shell ${build(imagePath, systemSizeBytes, userdataSizeBytes)}"

    fun root(imagePath: String, systemSizeBytes: Long, userdataSizeBytes: Long): Array<String> =
        arrayOf("su", "-c", build(imagePath, systemSizeBytes, userdataSizeBytes))

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"
}
