package io.github.takenoko4096.bcl.server

import java.net.URISyntaxException
import java.nio.file.Path


object NativeLibraryResolver {
    val EXTENSION_PATH: Path = try {
        Path.of(NativeLibraryResolver::class.java.protectionDomain.codeSource.location.toURI()).parent.parent
    }
    catch (e: URISyntaxException) {
        throw ExceptionInInitializerError(e)
    }

    fun resolve(fileName: String): Path {
        return EXTENSION_PATH
            .resolve("native")
            .resolve(NativePlatform.current().directory)
            .resolve(fileName)
            .toAbsolutePath()
    }
}
