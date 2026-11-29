package io.github.treesitter.jtreesitter.mcfunction;

import io.github.treesitter.jtreesitter.AbstractTreeSitterLanguage;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;

public final class TreeSitterMcfunction extends AbstractTreeSitterLanguage {
    private static final TreeSitterMcfunction INSTANCE = new TreeSitterMcfunction();

    private TreeSitterMcfunction() {}

    public static MemorySegment mcfunction() {
        return INSTANCE.language();
    }

    public static MemorySegment mcfunction(SymbolLookup lookup) {
        return INSTANCE.language(lookup);
    }

    @Override
    protected String libraryName() {
        return "tree-sitter-mcfunction";
    }

    @Override
    protected String symbolName() {
        return "tree_sitter_mcfunction";
    }
}
