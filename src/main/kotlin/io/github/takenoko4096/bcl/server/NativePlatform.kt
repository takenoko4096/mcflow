package io.github.takenoko4096.bcl.server;

import java.util.Locale

enum class NativePlatform(val directory: String) {
    WINDOWS_X86_64("windows-x86_64"),
    WINDOWS_AARCH64("windows-aarch64"),
    LINUX_X86_64("linux-x86_64"),
    LINUX_AARCH64("linux-aarch64"),
    MACOS_X86_64("macos-x86_64"),
    MACOS_AARCH64("macos-aarch64");

    companion object {
        fun current(): NativePlatform {
            val os = System.getProperty("os.name")
                .lowercase(Locale.ROOT)

            val arch = System.getProperty("os.arch")
                .lowercase(Locale.ROOT)

            val architecture = when (arch) {
                "amd64", "x86_64" -> "x86_64"
                "aarch64", "arm64" -> "aarch64"
                else -> throw UnsupportedOperationException(
                    "Unsupported architecture: $arch"
                )
            }

            val operatingSystem = when {
                os.startsWith("windows") -> "windows"
                os.startsWith("linux") -> "linux"
                os.startsWith("mac") -> "macos"
                else -> throw UnsupportedOperationException(
                    "Unsupported OS: $os"
                )
            }

            return entries.first {
                it.directory == "$operatingSystem-$architecture"
            }
        }
    }
}
