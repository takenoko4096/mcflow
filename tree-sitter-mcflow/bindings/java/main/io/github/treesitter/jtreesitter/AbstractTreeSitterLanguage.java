package io.github.treesitter.jtreesitter;

import io.github.takenoko4096.bcl.server.NativeLibraryResolver;

import java.lang.foreign.*;
import java.util.Locale;

public abstract class AbstractTreeSitterLanguage {
    private static final ValueLayout VOID_PTR = ValueLayout.ADDRESS.withTargetLayout(MemoryLayout.sequenceLayout(Long.MAX_VALUE, ValueLayout.JAVA_BYTE));

    private static final FunctionDescriptor FUNC_DESC = FunctionDescriptor.of(VOID_PTR);

    private static final Linker LINKER = Linker.nativeLinker();

    private final Arena arena = Arena.ofAuto();

    private volatile SymbolLookup lookup = null;

    protected AbstractTreeSitterLanguage() {}

    /**
     * Get the tree-sitter language for this grammar.
     */
    protected final MemorySegment language() {
        if (lookup == null)
            lookup = findLibrary();

        return language(lookup);
    }

    /**
     * Get the tree-sitter language for this grammar.
     * <strong>The {@linkplain Arena} used in the {@code lookup}
     * must not be closed while the language is being used.</strong>
     */
    protected final MemorySegment language(SymbolLookup lookup) {
        return call(lookup, symbolName());
    }

    /**
     * Get the native library name.
     */
    protected abstract String libraryName();

    /**
     * Get the exported tree-sitter language function name.
     */
    protected abstract String symbolName();

    private SymbolLookup findLibrary() {
        try {
            final var filename = System.mapLibraryName(libraryName());
            final var path = NativeLibraryResolver.INSTANCE.resolve(filename);

            return SymbolLookup.libraryLookup(path, arena);
            /*final var library = System.mapLibraryName(libraryName());
            return SymbolLookup.libraryLookup(library, arena);*/
        }
        catch (IllegalArgumentException ex1) {
            try {
                System.loadLibrary(libraryName());
                return SymbolLookup.loaderLookup();
            }
            catch (UnsatisfiedLinkError ex2) {
                ex1.addSuppressed(ex2);
                throw ex1;
            }
        }
    }

    private static MemorySegment call(SymbolLookup lookup, String name) throws UnsatisfiedLinkError {
        final var address = lookup.find(name)
            .orElseThrow(() -> new UnsatisfiedLinkError("Unresolved symbol: %s".formatted(name)));

        try {
            var function = LINKER.downcallHandle(address, FUNC_DESC);
            return (MemorySegment) function.invokeExact();
        }
        catch (Throwable e) {
            throw new RuntimeException("Call to %s failed".formatted(name), e);
        }
    }
}
